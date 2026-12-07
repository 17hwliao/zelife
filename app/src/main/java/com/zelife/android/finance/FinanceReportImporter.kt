package com.zelife.android.finance

import com.zelife.android.data.model.FinanceAccount
import com.zelife.android.data.model.FinanceTransaction
import com.zelife.android.data.model.TransactionType
import com.zelife.android.data.model.VoiceApiConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToLong

interface RemoteFinanceReportParser {
    suspend fun parse(
        rawContent: String,
        accounts: List<FinanceAccount>,
        config: VoiceApiConfig
    ): Result<JSONObject>
}

class OpenAiCompatibleFinanceReportParser : RemoteFinanceReportParser {
    override suspend fun parse(
        rawContent: String,
        accounts: List<FinanceAccount>,
        config: VoiceApiConfig
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.enabled && config.apiKey.isNotBlank() && config.baseUrl.isNotBlank()) {
                "AI API not enabled"
            }
            val endpoint = config.baseUrl.trimEnd('/') + "/chat/completions"
            val accountNames = accounts.joinToString("、") { it.name }
            val trimmedInput = rawContent.take(12_000)

            val systemPrompt = """
                你是 zelife 的财报智能导入解析引擎。用户现有本地账户：$accountNames 。
                请把用户提供的财报、账单 CSV 或流水文本拆解为严格 JSON（不要输出 Markdown 代码块）：
                {
                  "detected_format": "AI 识别账单格式说明",
                  "warnings": ["整体缺失或需确认的说明"],
                  "records": [
                    {
                      "line": 1,
                      "type": "EXPENSE|INCOME|TRANSFER|null",
                      "amount_yuan": 38.5 或 null,
                      "category": "餐饮" 或 null,
                      "account_hint": "支付宝" 或 null,
                      "to_account_hint": null,
                      "occurred_at_iso": "YYYY-MM-DDTHH:MM:SS" 或 null,
                      "note": "原始摘要",
                      "missing_reason": "若关键信息不足请直接指出缺少哪项"
                    }
                  ]
                }
                规则：宁可返回 null 并在 missing_reason 指出缺失字段，绝不编造金额、日期或账户。
            """.trimIndent()

            val payload = JSONObject().apply {
                put("model", config.llmModel.ifBlank { "gpt-4o-mini" })
                put("temperature", 0.1)
                put(
                    "messages",
                    JSONArray().apply {
                        put(JSONObject().put("role", "system").put("content", systemPrompt))
                        put(JSONObject().put("role", "user").put("content", trimmedInput))
                    }
                )
            }

            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 25_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Authorization", "Bearer ${config.apiKey.trim()}")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            require(code in 200..299) { "HTTP $code: $body" }

            val content = JSONObject(body)
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
                .trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()

            JSONObject(content)
        }
    }
}

/**
 * Intelligent financial report importer supporting:
 * 1) Proprietary zelife.finance.report.v1 JSON (with SHA-256 integrity verification)
 * 2) Cloud AI intelligent parsing (OpenAI-compatible LLM) when configured
 * 3) Offline CSV (WeChat / Alipay / generic) & freeform text bill parser
 * Every row is checked for completeness and surfaces actionable feedback immediately when info is missing.
 */
class FinanceReportImporter(
    private val remoteParser: RemoteFinanceReportParser = OpenAiCompatibleFinanceReportParser()
) {
    suspend fun analyze(
        rawContent: String,
        accounts: List<FinanceAccount>,
        existingTransactions: List<FinanceTransaction>,
        voiceApiConfig: VoiceApiConfig,
        preferAi: Boolean = true,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): FinanceImportAnalysis {
        val text = rawContent.trim()
        if (text.isBlank()) {
            return FinanceImportAnalysis(
                sourceEngine = "输入校验",
                detectedFormat = "空内容",
                readiness = ImportReadiness.BLOCKED,
                drafts = emptyList(),
                issues = listOf(
                    ImportFeedbackIssue(
                        lineNumber = null,
                        severity = "错误",
                        message = "导入内容为空，未检测到任何财报或账单记录。",
                        suggestion = "请选择 .zelife.json / CSV 财报文件，或粘贴包含金额、收支方向与时间的账单文本。"
                    )
                )
            )
        }

        // 1. Proprietary zelife fixed report format takes top priority (deterministic lossless path)
        if (text.startsWith("{")) {
            runCatching { JSONObject(text) }.getOrNull()?.let { root ->
                if (root.optString("format") == ZelifeFinanceReportCodec.FORMAT_ID) {
                    return parseProprietaryReport(root, accounts, existingTransactions, zoneId)
                }
            }
        }

        // 2. Cloud AI intelligent parsing when enabled & preferred
        if (preferAi && voiceApiConfig.enabled && voiceApiConfig.apiKey.isNotBlank()) {
            val aiResp = remoteParser.parse(text, accounts, voiceApiConfig)
            if (aiResp.isSuccess) {
                return buildAnalysisFromAiJson(
                    json = aiResp.getOrThrow(),
                    modelName = voiceApiConfig.llmModel.ifBlank { "AI" },
                    accounts = accounts,
                    existingTransactions = existingTransactions,
                    zoneId = zoneId
                )
            }
        }

        // 3. Offline intelligent parser (CSV headers / WeChat & Alipay bills / freeform lines)
        val csvAttempt = tryParseStructuredCsv(text, accounts, existingTransactions, zoneId)
        if (csvAttempt != null) return csvAttempt

        return parseFreeformLines(text, accounts, existingTransactions, zoneId)
    }

    fun applyQuickFixes(
        analysis: FinanceImportAnalysis,
        fallbackAccountId: Long?,
        fallbackDateMillis: Long?,
        fallbackType: TransactionType? = null
    ): FinanceImportAnalysis {
        val updatedDrafts = analysis.drafts.map { d ->
            val acctId = d.matchedAccountId ?: fallbackAccountId
            val dt = d.occurredAtMillis ?: fallbackDateMillis
            val tp = d.type ?: fallbackType
            val cat = d.category?.takeIf { it.isNotBlank() } ?: if (tp == TransactionType.INCOME) "其他收入" else "日常"
            val missing = evaluateMissingFields(tp, d.amountCents, acctId, dt, cat)
            d.copy(
                type = tp,
                matchedAccountId = acctId,
                occurredAtMillis = dt,
                category = cat,
                missingFields = missing
            )
        }
        return rebuildFeedback(
            sourceEngine = analysis.sourceEngine,
            detectedFormat = analysis.detectedFormat,
            drafts = updatedDrafts,
            extraIssues = emptyList(),
            integrityVerified = analysis.integrityVerified
        )
    }

    internal fun buildAnalysisFromAiJson(
        json: JSONObject,
        modelName: String,
        accounts: List<FinanceAccount>,
        existingTransactions: List<FinanceTransaction>,
        zoneId: ZoneId
    ): FinanceImportAnalysis {
        val detected = json.optString("detected_format").ifBlank { "AI 智能识别财报" }
        val extraIssues = mutableListOf<ImportFeedbackIssue>()
        val warningsArr = json.optJSONArray("warnings")
        if (warningsArr != null) {
            for (i in 0 until warningsArr.length()) {
                val w = warningsArr.optString(i).trim()
                if (w.isNotBlank()) {
                    extraIssues.add(ImportFeedbackIssue(null, "提示", w, "请核对下方明细或补充缺失字段"))
                }
            }
        }

        val recordsArr = json.optJSONArray("records") ?: JSONArray()
        val drafts = mutableListOf<ImportedTransactionDraft>()
        for (i in 0 until recordsArr.length()) {
            val obj = recordsArr.optJSONObject(i) ?: continue
            val lineNo = obj.optInt("line", i + 1)
            val typeStr = obj.optString("type").takeIf { it.isNotBlank() && !it.equals("null", true) }
            val type = typeStr?.let { parseTransactionType(it) }
            val amountYuan = if (obj.isNull("amount_yuan")) null else obj.optDouble("amount_yuan", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
            val amountCents = amountYuan?.let { (it * 100.0).roundToLong() }
            val category = obj.optString("category").takeIf { it.isNotBlank() && !it.equals("null", true) }
            val acctHint = obj.optString("account_hint").takeIf { it.isNotBlank() && !it.equals("null", true) }
            val toHint = obj.optString("to_account_hint").takeIf { it.isNotBlank() && !it.equals("null", true) }
            val matchedAcct = matchAccount(acctHint, accounts)?.id
            val matchedTo = matchAccount(toHint, accounts)?.id
            val iso = obj.optString("occurred_at_iso").takeIf { it.isNotBlank() && !it.equals("null", true) }
            val occurredMs = iso?.let { parseFlexibleDateTime(it, zoneId) }
            val note = obj.optString("note").orEmpty()
            val missingReason = obj.optString("missing_reason").takeIf { it.isNotBlank() && !it.equals("null", true) }

            val missing = evaluateMissingFields(type, amountCents, matchedAcct, occurredMs, category)
            if (missingReason != null && missing.isNotEmpty()) {
                extraIssues.add(ImportFeedbackIssue(lineNo, "缺项", "第 $lineNo 条：$missingReason", "可在下方一键补全或修改后再导入"))
            }
            val dup = isDuplicate(type, amountCents, occurredMs, note, existingTransactions)
            drafts.add(
                ImportedTransactionDraft(
                    draftId = i + 1,
                    lineNumber = lineNo,
                    rawLine = note.ifBlank { obj.toString() },
                    type = type,
                    amountCents = amountCents,
                    category = category,
                    accountHint = acctHint,
                    matchedAccountId = matchedAcct,
                    toAccountHint = toHint,
                    matchedToAccountId = matchedTo,
                    note = note,
                    occurredAtMillis = occurredMs,
                    missingFields = missing,
                    isDuplicateSuspect = dup,
                    selected = !dup
                )
            )
        }

        return rebuildFeedback(
            sourceEngine = "云端 AI 智能导入 ($modelName)",
            detectedFormat = detected,
            drafts = drafts,
            extraIssues = extraIssues,
            integrityVerified = null
        )
    }

    private fun parseProprietaryReport(
        root: JSONObject,
        accounts: List<FinanceAccount>,
        existingTransactions: List<FinanceTransaction>,
        zoneId: ZoneId
    ): FinanceImportAnalysis {
        val verified = ZelifeFinanceReportCodec.verifyDigest(root)
        val extraIssues = mutableListOf<ImportFeedbackIssue>()
        if (!verified) {
            extraIssues.add(
                ImportFeedbackIssue(
                    lineNumber = null,
                    severity = "警告",
                    message = "报表 SHA-256 完整性校验未通过，文件可能被手动编辑过。",
                    suggestion = "请仔细核对下方金额与账户明细后再确认导入。"
                )
            )
        }

        val recordsArr = root.optJSONArray("records") ?: JSONArray()
        val drafts = mutableListOf<ImportedTransactionDraft>()
        for (i in 0 until recordsArr.length()) {
            val obj = recordsArr.optJSONObject(i) ?: continue
            val type = parseTransactionType(obj.optString("type"))
            val cents = if (obj.has("amount_cents")) {
                obj.optLong("amount_cents", 0L).takeIf { it > 0L }
            } else {
                obj.optString("amount_yuan").toDoubleOrNull()?.takeIf { it > 0.0 }?.let { (it * 100.0).roundToLong() }
            }
            val cat = obj.optString("category").takeIf { it.isNotBlank() }
            val acctHint = obj.optString("account_name").takeIf { it.isNotBlank() }
            val toHint = obj.optString("to_account_name").takeIf { it.isNotBlank() }
            val matchedAcct = matchAccount(acctHint, accounts)?.id
            val matchedTo = matchAccount(toHint, accounts)?.id
            val millis = if (obj.has("occurred_at_millis") && obj.optLong("occurred_at_millis") > 0L) {
                obj.optLong("occurred_at_millis")
            } else {
                parseFlexibleDateTime(obj.optString("occurred_at_iso"), zoneId)
            }
            val note = obj.optString("note").orEmpty()
            val missing = evaluateMissingFields(type, cents, matchedAcct, millis, cat)
            val dup = isDuplicate(type, cents, millis, note, existingTransactions)
            drafts.add(
                ImportedTransactionDraft(
                    draftId = i + 1,
                    lineNumber = i + 1,
                    rawLine = obj.optString("record_id").ifBlank { note },
                    type = type,
                    amountCents = cents,
                    category = cat,
                    accountHint = acctHint,
                    matchedAccountId = matchedAcct,
                    toAccountHint = toHint,
                    matchedToAccountId = matchedTo,
                    note = note,
                    occurredAtMillis = millis,
                    missingFields = missing,
                    isDuplicateSuspect = dup,
                    selected = !dup
                )
            )
        }

        return rebuildFeedback(
            sourceEngine = "zelife 专有报表解析器",
            detectedFormat = ZelifeFinanceReportCodec.FORMAT_ID,
            drafts = drafts,
            extraIssues = extraIssues,
            integrityVerified = verified
        )
    }

    private fun tryParseStructuredCsv(
        text: String,
        accounts: List<FinanceAccount>,
        existingTransactions: List<FinanceTransaction>,
        zoneId: ZoneId
    ): FinanceImportAnalysis? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size < 2) return null

        // Locate header row (supports WeChat / Alipay bills which put metadata banners on top rows)
        val headerIdx = lines.indexOfFirst { line ->
            val cols = splitCsvRow(line)
            cols.size >= 3 && cols.any { it.contains("金额") || it.equals("amount", true) }
        }
        if (headerIdx < 0) return null

        val headers = splitCsvRow(lines[headerIdx]).map { it.trim().trimStart('\uFEFF') }
        val colTime = headers.indexOfFirst { it.contains("时间") || it.contains("日期") || it.equals("date", true) || it.equals("time", true) }
        val colType = headers.indexOfFirst { it.contains("收/支") || it.contains("收支") || it.equals("direction", true) }
            .takeIf { it >= 0 }
            ?: headers.indexOfFirst { (it.contains("类型") && !it.contains("交易类型")) || it.equals("type", true) }
        val colAmount = headers.indexOfFirst { it.contains("金额") || it.equals("amount", true) }
        val colCategory = headers.indexOfFirst { it.contains("分类") || it.contains("交易类型") || it.equals("category", true) }
        val colAccount = headers.indexOfFirst { it.contains("支付方式") || it.contains("付款方式") || it.contains("账户") || it.equals("account", true) }
        val colNote = headers.indexOfFirst { it.contains("商品") || it.contains("备注") || it.contains("说明") || it.contains("对方") || it.equals("note", true) }

        val drafts = mutableListOf<ImportedTransactionDraft>()
        for (idx in (headerIdx + 1) until lines.size) {
            val row = lines[idx]
            if (row.startsWith("---") || row.startsWith("===")) continue
            val cols = splitCsvRow(row)
            if (cols.size < 2) continue

            val rawTime = cols.getOrNull(colTime)?.trim().orEmpty()
            val rawType = cols.getOrNull(colType)?.trim().orEmpty()
            val rawAmt = cols.getOrNull(colAmount)?.trim().orEmpty()
            val rawCat = cols.getOrNull(colCategory)?.trim().orEmpty()
            val rawAcct = cols.getOrNull(colAccount)?.trim().orEmpty()
            val rawNote = cols.getOrNull(colNote)?.trim().orEmpty()

            val amountCents = parseAmountCents(rawAmt)
            val type = parseTransactionType(rawType) ?: inferTypeFromSignedAmount(rawAmt)
            val category = rawCat.takeIf { it.isNotBlank() && it != "/" }
                ?: inferCategory(rawNote, type)
            val acctHint = rawAcct.takeIf { it.isNotBlank() && it != "/" }
            val matchedAcct = matchAccount(acctHint, accounts)?.id
            val occurredMs = parseFlexibleDateTime(rawTime, zoneId)
            val missing = evaluateMissingFields(type, amountCents, matchedAcct, occurredMs, category)
            val dup = isDuplicate(type, amountCents, occurredMs, rawNote, existingTransactions)

            drafts.add(
                ImportedTransactionDraft(
                    draftId = drafts.size + 1,
                    lineNumber = idx + 1,
                    rawLine = row,
                    type = type,
                    amountCents = amountCents,
                    category = category,
                    accountHint = acctHint,
                    matchedAccountId = matchedAcct,
                    note = rawNote.ifBlank { rawCat },
                    occurredAtMillis = occurredMs,
                    missingFields = missing,
                    isDuplicateSuspect = dup,
                    selected = !dup
                )
            )
        }

        val formatLabel = when {
            text.contains("微信支付账单") -> "微信支付 CSV 账单"
            text.contains("支付宝") -> "支付宝 CSV 账单"
            else -> "结构化 CSV 财务报表"
        }

        return rebuildFeedback(
            sourceEngine = "本地智能财报引擎",
            detectedFormat = formatLabel,
            drafts = drafts,
            extraIssues = emptyList(),
            integrityVerified = null
        )
    }

    private fun parseFreeformLines(
        text: String,
        accounts: List<FinanceAccount>,
        existingTransactions: List<FinanceTransaction>,
        zoneId: ZoneId
    ): FinanceImportAnalysis {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val drafts = mutableListOf<ImportedTransactionDraft>()
        val extraIssues = mutableListOf<ImportFeedbackIssue>()

        lines.forEachIndexed { idx, line ->
            val amountCents = extractAmountFromFreeText(line)
            val type = inferTypeFromFreeText(line)
            val acctHint = extractAccountHintFromText(line, accounts)
            val matchedAcct = matchAccount(acctHint, accounts)?.id
            val occurredMs = extractDateFromFreeText(line, zoneId)
            val category = inferCategory(line, type)

            if (amountCents == null && type == null && occurredMs == null) {
                extraIssues.add(
                    ImportFeedbackIssue(
                        lineNumber = idx + 1,
                        severity = "无法识别",
                        message = "第 ${idx + 1} 行“${line.take(28)}”缺少金额、收支方向与日期信息。",
                        suggestion = "请补充金额与收支方向，例如：2026-12-07 午饭 支出 38.5元 支付宝"
                    )
                )
                return@forEachIndexed
            }

            val missing = evaluateMissingFields(type, amountCents, matchedAcct, occurredMs, category)
            val dup = isDuplicate(type, amountCents, occurredMs, line, existingTransactions)
            drafts.add(
                ImportedTransactionDraft(
                    draftId = drafts.size + 1,
                    lineNumber = idx + 1,
                    rawLine = line,
                    type = type,
                    amountCents = amountCents,
                    category = category,
                    accountHint = acctHint,
                    matchedAccountId = matchedAcct,
                    note = line,
                    occurredAtMillis = occurredMs,
                    missingFields = missing,
                    isDuplicateSuspect = dup,
                    selected = !dup
                )
            )
        }

        return rebuildFeedback(
            sourceEngine = "本地智能财报引擎",
            detectedFormat = "自由文本账单流水",
            drafts = drafts,
            extraIssues = extraIssues,
            integrityVerified = null
        )
    }

    private fun rebuildFeedback(
        sourceEngine: String,
        detectedFormat: String,
        drafts: List<ImportedTransactionDraft>,
        extraIssues: List<ImportFeedbackIssue>,
        integrityVerified: Boolean?
    ): FinanceImportAnalysis {
        val issues = extraIssues.toMutableList()

        if (drafts.isEmpty()) {
            if (issues.isEmpty()) {
                issues.add(
                    ImportFeedbackIssue(
                        lineNumber = null,
                        severity = "错误",
                        message = "未从财报内容中解析出有效流水记录。",
                        suggestion = "请确认文件包含金额与收支明细，或开启云端 AI 智能导入以解析非标准格式。"
                    )
                )
            }
            return FinanceImportAnalysis(
                sourceEngine = sourceEngine,
                detectedFormat = detectedFormat,
                readiness = ImportReadiness.BLOCKED,
                drafts = emptyList(),
                issues = issues,
                integrityVerified = integrityVerified
            )
        }

        val missingAccountCount = drafts.count { it.missingFields.contains(ImportMissingField.ACCOUNT) }
        val missingDateCount = drafts.count { it.missingFields.contains(ImportMissingField.DATE) }
        val missingAmountCount = drafts.count { it.missingFields.contains(ImportMissingField.AMOUNT) }
        val missingTypeCount = drafts.count { it.missingFields.contains(ImportMissingField.TYPE) }

        if (missingAmountCount > 0) {
            issues.add(
                ImportFeedbackIssue(
                    lineNumber = null,
                    severity = "信息不足",
                    message = "有 $missingAmountCount 条记录缺少有效金额，无法直接入账。",
                    suggestion = "请检查原财报中的金额列或补充具体金额数字后重新解析。"
                )
            )
        }
        if (missingTypeCount > 0) {
            issues.add(
                ImportFeedbackIssue(
                    lineNumber = null,
                    severity = "信息不足",
                    message = "有 $missingTypeCount 条记录未标明是支出还是收入。",
                    suggestion = "可点击下方“统一补齐为支出”或补充“支出/收入”关键词。"
                )
            )
        }
        if (missingAccountCount > 0) {
            issues.add(
                ImportFeedbackIssue(
                    lineNumber = null,
                    severity = "需确认账户",
                    message = "有 $missingAccountCount 条记录未匹配到你的本地账户。",
                    suggestion = "可在下方一键指定默认入账账户（如支付宝/微信零钱/储蓄卡）。"
                )
            )
        }
        if (missingDateCount > 0) {
            issues.add(
                ImportFeedbackIssue(
                    lineNumber = null,
                    severity = "需补充时间",
                    message = "有 $missingDateCount 条记录缺少明确交易日期。",
                    suggestion = "可点击“一键补全当前时间”或补充 YYYY-MM-DD 日期。"
                )
            )
        }

        val hasAnyBlocking = drafts.any { it.isBlocking }
        val hasAnyMissing = drafts.any { !it.isComplete }
        val readiness = when {
            drafts.all { it.isBlocking } -> ImportReadiness.BLOCKED
            hasAnyBlocking || hasAnyMissing -> ImportReadiness.NEEDS_CLARIFICATION
            else -> ImportReadiness.READY
        }

        return FinanceImportAnalysis(
            sourceEngine = sourceEngine,
            detectedFormat = detectedFormat,
            readiness = readiness,
            drafts = drafts,
            issues = issues,
            integrityVerified = integrityVerified
        )
    }

    private fun evaluateMissingFields(
        type: TransactionType?,
        amountCents: Long?,
        matchedAccountId: Long?,
        occurredAtMillis: Long?,
        category: String?
    ): Set<ImportMissingField> = buildSet {
        if (amountCents == null || amountCents <= 0L) add(ImportMissingField.AMOUNT)
        if (type == null) add(ImportMissingField.TYPE)
        if (matchedAccountId == null) add(ImportMissingField.ACCOUNT)
        if (occurredAtMillis == null) add(ImportMissingField.DATE)
        if (category.isNullOrBlank()) add(ImportMissingField.CATEGORY)
    }

    private fun isDuplicate(
        type: TransactionType?,
        amountCents: Long?,
        occurredAtMillis: Long?,
        note: String,
        existing: List<FinanceTransaction>
    ): Boolean {
        if (type == null || amountCents == null || occurredAtMillis == null) return false
        return existing.any { tx ->
            tx.type == type &&
                tx.amountCents == amountCents &&
                abs(tx.occurredAtMillis - occurredAtMillis) <= 120_000L &&
                (note.isBlank() || tx.note.isBlank() || tx.note.equals(note, ignoreCase = true))
        }
    }

    private fun matchAccount(hint: String?, accounts: List<FinanceAccount>): FinanceAccount? {
        if (hint.isNullOrBlank()) return null
        val h = hint.trim()
        accounts.firstOrNull { it.name.equals(h, ignoreCase = true) }?.let { return it }
        accounts.firstOrNull { h.contains(it.name, ignoreCase = true) || it.name.contains(h, ignoreCase = true) }?.let { return it }
        return accounts.firstOrNull { h.contains(it.type.label) }
    }

    private fun parseTransactionType(raw: String): TransactionType? = when {
        raw.equals("EXPENSE", true) || raw.contains("支出") || raw.contains("消费") || raw.contains("扣款") -> TransactionType.EXPENSE
        raw.equals("INCOME", true) || raw.contains("收入") || raw.contains("进账") || raw.contains("入账") -> TransactionType.INCOME
        raw.equals("TRANSFER", true) || raw.contains("转账") || raw.contains("不计收支") -> TransactionType.TRANSFER
        else -> null
    }

    private fun inferTypeFromSignedAmount(raw: String): TransactionType? = when {
        raw.trim().startsWith("-") -> TransactionType.EXPENSE
        raw.trim().startsWith("+") -> TransactionType.INCOME
        else -> null
    }

    private fun parseAmountCents(raw: String): Long? {
        val cleaned = raw.replace("¥", "")
            .replace("￥", "")
            .replace(",", "")
            .replace("元", "")
            .replace("+", "")
            .replace("-", "")
            .trim()
        val value = cleaned.toDoubleOrNull() ?: return null
        if (value <= 0.0) return null
        return (value * 100.0).roundToLong()
    }

    private fun extractAmountFromFreeText(line: String): Long? {
        val regex = Regex("""(?:¥|￥)?\s*(\d+(?:\.\d{1,2})?)\s*(?:元|块|CNY|RMB)?""")
        val match = regex.findAll(line).firstOrNull { m ->
            val after = line.substring((m.range.last + 1).coerceAtMost(line.length)).take(1)
            val before = if (m.range.first > 0) line[m.range.first - 1] else ' '
            after !in listOf("-", "/", "年", "月", "日", ":", "：", "点") && before !in listOf('-', '/', ':')
        } ?: return null
        val value = match.groupValues[1].toDoubleOrNull() ?: return null
        return if (value > 0.0) (value * 100.0).roundToLong() else null
    }

    private fun inferTypeFromFreeText(line: String): TransactionType? = when {
        listOf("转账", "转到", "转入").any { line.contains(it) } -> TransactionType.TRANSFER
        listOf("收入", "工资", "报销", "到账", "进账", "收款", "分红", "退款").any { line.contains(it) } -> TransactionType.INCOME
        listOf("支出", "消费", "花了", "花", "买了", "买", "扣款", "支付", "午饭", "晚饭", "咖啡", "打车", "地铁", "房租").any { line.contains(it) } -> TransactionType.EXPENSE
        else -> null
    }

    private fun extractAccountHintFromText(line: String, accounts: List<FinanceAccount>): String? {
        accounts.firstOrNull { line.contains(it.name, ignoreCase = true) }?.let { return it.name }
        return when {
            line.contains("微信") -> "微信"
            line.contains("支付宝") -> "支付宝"
            line.contains("储蓄卡") || line.contains("银行卡") || line.contains("工资卡") -> "储蓄卡"
            line.contains("信用卡") -> "信用卡"
            line.contains("现金") -> "现金"
            else -> null
        }
    }

    private fun inferCategory(text: String, type: TransactionType?): String? {
        if (type == TransactionType.INCOME) {
            return when {
                text.contains("工资") || text.contains("薪资") -> "工资"
                text.contains("报销") -> "报销"
                text.contains("理财") || text.contains("分红") -> "理财"
                else -> "其他收入"
            }
        }
        return when {
            listOf("饭", "餐", "咖啡", "奶茶", "外卖", "水果", "零食").any { text.contains(it) } -> "餐饮"
            listOf("地铁", "打车", "滴滴", "公交", "高铁", "加油").any { text.contains(it) } -> "交通"
            listOf("房租", "水电", "物业", "宽带", "话费").any { text.contains(it) } -> "居住"
            listOf("电影", "游戏", "会员", "娱乐").any { text.contains(it) } -> "娱乐"
            listOf("医院", "药", "体检").any { text.contains(it) } -> "医疗"
            listOf("淘宝", "京东", "购物", "超市").any { text.contains(it) } -> "购物"
            else -> if (text.isBlank()) null else "日常"
        }
    }

    private fun extractDateFromFreeText(line: String, zoneId: ZoneId): Long? {
        Regex("""(\d{4}[-/]\d{1,2}[-/]\d{1,2}(?:[ T]\d{1,2}:\d{2}(?::\d{2})?)?)""").find(line)?.let { m ->
            parseFlexibleDateTime(m.groupValues[1], zoneId)?.let { return it }
        }
        Regex("""(\d{1,2})月(\d{1,2})[日号]""").find(line)?.let { m ->
            val nowYear = LocalDate.now(zoneId).year
            val month = m.groupValues[1].toInt().coerceIn(1, 12)
            val day = m.groupValues[2].toInt().coerceIn(1, 31)
            return runCatching { LocalDate.of(nowYear, month, day).atTime(12, 0).atZone(zoneId).toInstant().toEpochMilli() }.getOrNull()
        }
        return null
    }

    internal fun parseFlexibleDateTime(raw: String, zoneId: ZoneId): Long? {
        val s = raw.trim()
        if (s.isBlank()) return null

        val dateTimePatterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm",
            "yyyy/MM/dd HH:mm:ss",
            "yyyy/MM/dd HH:mm",
            "yyyy-M-d H:mm",
            "yyyy/M/d H:mm"
        )
        for (p in dateTimePatterns) {
            runCatching {
                LocalDateTime.parse(s, DateTimeFormatter.ofPattern(p)).atZone(zoneId).toInstant().toEpochMilli()
            }.getOrNull()?.let { return it }
        }

        val datePatterns = listOf("yyyy-MM-dd", "yyyy/MM/dd", "yyyy-M-d", "yyyy/M/d")
        for (p in datePatterns) {
            runCatching {
                LocalDate.parse(s, DateTimeFormatter.ofPattern(p)).atTime(12, 0).atZone(zoneId).toInstant().toEpochMilli()
            }.getOrNull()?.let { return it }
        }

        return null
    }

    internal fun splitCsvRow(line: String): List<String> {
        val result = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == ',' && !inQuotes -> {
                    result.add(sb.toString())
                    sb.clear()
                }
                else -> sb.append(ch)
            }
            i++
        }
        result.add(sb.toString())
        return result
    }
}
