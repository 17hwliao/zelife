package com.zelife.android.voice

import com.zelife.android.data.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.DataOutputStream
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlin.math.roundToLong

/**
 * Shared OpenAI-compatible chat completion helper with zero extra SDK dependencies.
 * Masks API keys in error bodies so credentials never leak to UI notices or logs.
 */
suspend fun requestCompletion(
    config: VoiceApiConfig,
    systemPrompt: String,
    userContent: String
): String = withContext(Dispatchers.IO) {
    val apiKey = config.apiKey.trim()
    val baseUrl = config.baseUrl.trim()
    require(config.enabled && apiKey.isNotBlank() && baseUrl.isNotBlank()) {
        "Voice / Agent API is not configured"
    }
    val endpoint = baseUrl.trimEnd('/') + "/chat/completions"

    val payload = JSONObject().apply {
        put("model", config.llmModel.ifBlank { "gpt-4o-mini" })
        put("temperature", 0.15)
        put(
            "messages",
            JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
                put(JSONObject().put("role", "user").put("content", userContent))
            }
        )
    }

    val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 8_000
        readTimeout = 25_000
        doOutput = true
        setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        setRequestProperty("Authorization", "Bearer $apiKey")
    }
    try {
        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val rawBody = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val safeBody = rawBody.replace(apiKey, "***").take(400)
        require(code in 200..299) { "HTTP $code: $safeBody" }

        JSONObject(rawBody)
            .getJSONArray("choices")
            .getJSONObject(0)
            .getJSONObject("message")
            .getString("content")
            .trim()
    } finally {
        conn.disconnect()
    }
}

/**
 * Optional OpenAI Whisper-compatible cloud ASR fallback when offline ASR cannot transcribe.
 */
class OpenAiWhisperSpeechProvider : SpeechToTextProvider {
    override val providerId: String = "openai-whisper"

    override suspend fun transcribe(
        audioBytes: ByteArray,
        mimeType: String,
        config: VoiceApiConfig
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val apiKey = config.apiKey.trim()
            val baseUrl = config.baseUrl.trim()
            require(config.enabled && apiKey.isNotBlank() && baseUrl.isNotBlank()) {
                "Cloud ASR API is not configured"
            }
            require(audioBytes.isNotEmpty()) { "Audio payload is empty" }

            val endpoint = baseUrl.trimEnd('/') + "/audio/transcriptions"
            val boundary = "----zelifeBoundary${UUID.randomUUID().toString().replace("-", "")}"
            val ext = when {
                mimeType.contains("wav", ignoreCase = true) -> "wav"
                mimeType.contains("mp4", ignoreCase = true) || mimeType.contains("m4a", ignoreCase = true) -> "m4a"
                mimeType.contains("mpeg", ignoreCase = true) || mimeType.contains("mp3", ignoreCase = true) -> "mp3"
                mimeType.contains("ogg", ignoreCase = true) -> "ogg"
                else -> "wav"
            }
            val safeMime = mimeType.ifBlank { "audio/wav" }
            val model = config.asrModel.ifBlank { "whisper-1" }

            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 30_000
                doOutput = true
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                setRequestProperty("Authorization", "Bearer $apiKey")
            }

            try {
                DataOutputStream(conn.outputStream).use { out ->
                    fun writeFormField(name: String, value: String) {
                        out.writeBytes("--$boundary\r\n")
                        out.writeBytes("Content-Disposition: form-data; name=\"$name\"\r\n\r\n")
                        out.write(value.toByteArray(Charsets.UTF_8))
                        out.writeBytes("\r\n")
                    }

                    writeFormField("model", model)
                    writeFormField("language", "zh")

                    out.writeBytes("--$boundary\r\n")
                    out.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"speech.$ext\"\r\n")
                    out.writeBytes("Content-Type: $safeMime\r\n\r\n")
                    out.write(audioBytes)
                    out.writeBytes("\r\n")
                    out.writeBytes("--$boundary--\r\n")
                    out.flush()
                }

                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val rawBody = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val safeBody = rawBody.replace(apiKey, "***").take(400)
                require(code in 200..299) { "HTTP $code: $safeBody" }

                val trimmed = rawBody.trim()
                if (trimmed.startsWith("{")) {
                    JSONObject(trimmed).optString("text").trim()
                } else {
                    trimmed
                }
            } finally {
                conn.disconnect()
            }
        }
    }
}

/**
 * OpenAI-compatible LLM intent extractor supporting full-app voice commands, multi-action
 * compound utterances (`{"actions":[...]}`), and dynamic user context injection.
 */
class OpenAiCompatibleIntentProvider(
    private val completionClient: suspend (VoiceApiConfig, String, String) -> String = ::requestCompletion
) : RemoteIntentProvider {

    override suspend fun parseActions(
        transcript: String,
        config: VoiceApiConfig,
        context: VoiceRoutingContext
    ): Result<List<ParsedVoiceIntent>> = withContext(Dispatchers.IO) {
        runCatching {
            val systemPrompt = buildSystemPrompt(context)
            val rawContent = completionClient(config, systemPrompt, transcript)
            decodeJsonToActions(rawContent, transcript, context)
        }
    }

    override suspend fun parseIntent(
        transcript: String,
        config: VoiceApiConfig
    ): Result<ParsedVoiceIntent> = parseActions(transcript, config, VoiceRoutingContext()).map { list ->
        list.firstOrNull() ?: ParsedVoiceIntent.Unrecognized(transcript, "未解析到有效指令")
    }

    internal fun buildSystemPrompt(
        context: VoiceRoutingContext,
        now: LocalDateTime = LocalDateTime.now()
    ): String {
        val nowIso = now.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
        val accountsDesc = if (context.accounts.isEmpty()) {
            "无"
        } else {
            context.accounts.joinToString("；") { "${it.name}(${it.type.label})" }
        }
        val todosDesc = if (context.pendingTodos.isEmpty()) {
            "无"
        } else {
            context.pendingTodos.take(15).joinToString("；") { it.title }
        }
        val trackersDesc = if (context.customTrackers.isEmpty()) {
            "无"
        } else {
            context.customTrackers.filter { it.allowAgentAnalysis }.joinToString("；") { t ->
                val kw = t.voiceKeywords.takeIf { it.isNotBlank() }?.let { "，别名:$it" }.orEmpty()
                val desc = t.description.takeIf { it.isNotBlank() }?.let { "，描述:$it" }.orEmpty()
                "${t.name}(${t.mode.name}/${t.unit}$kw$desc)"
            }
        }

        return """
            你是「zelife」全软件语音操作路由器。当前本地时间：$nowIso 。
            【当前用户上下文】
            - 当前页面 activeTab：${context.activeTab.name}，省略模块时使用此页面。TODAY 和 SETTINGS 不能作为记录目标。
            - 已有账户：$accountsDesc
            - 未完成待办（前15条）：$todosDesc
            - 自定义记录表：$trackersDesc
            - 当前睡眠目标：${context.sleepTargetMinutes} 分钟

            请将用户中文语音拆解并严格输出 JSON（不要 Markdown 代码块，格式为 {"actions":[...]}，支持一句多操作）：
            1. 新增待办: {"action":"todo","title":"...","remind_iso":"YYYY-MM-DDTHH:MM"或null,"repeat":"NONE|DAILY|WEEKDAYS|WEEKLY","priority":"LOW|NORMAL|HIGH","category":"日程"}
            2. 完成待办: {"action":"complete_todo","query_title":"..."}
            3. 删除待办: {"action":"delete_todo","query_title":"..."}
            4. 推迟/改期待办: {"action":"reschedule_todo","query_title":"...","remind_iso":"YYYY-MM-DDTHH:MM"}
            5. 资金记账/转账: {"action":"finance","type":"EXPENSE|INCOME|TRANSFER","amount_yuan":38.5,"category":"餐饮","account_hint":"支付宝","to_account_hint":null,"note":"..."}
            6. 撤销最近一笔流水: {"action":"delete_last_transaction"}
            7. 新增账户: {"action":"create_account","name":"...","type":"WECHAT|ALIPAY|BANK|CREDIT|CASH","initial_balance_yuan":0}
            8. 修改月预算: {"action":"update_budget","budget_yuan":4000}
            9. 隐私金额打码: {"action":"set_hide_amounts","hide":true}
            10. 记录睡眠: {"action":"sleep","bed_iso":"YYYY-MM-DDTHH:MM","wake_iso":"YYYY-MM-DDTHH:MM","quality":4,"note":"..."}
            11. 睡眠打卡: {"action":"toggle_sleep_clock","mode":"START_SLEEP|WAKE_UP|TOGGLE"}
            12. 修改睡眠目标: {"action":"update_sleep_target","target_minutes":480,"bedtime_goal":"23:00","wake_goal":"07:00"}
            13. 新增密码: {"action":"vault","service":"GitHub","username":"...","password":"...","category":"COMMON|FINANCE|WORK|SERVER|SOCIAL"}
            14. 锁定密码本: {"action":"lock_vault"}
            15. 新建自定义记录表: {"action":"create_custom_tracker","name":"...","description":"...","mode":"COUNT|VALUE|DURATION|EVENT","unit":"次","voice_keywords":""}
            16. 自定义记录打卡: {"action":"log_custom_tracker","tracker_hint":"表名","count":1,"numeric_value":null,"occurred_date":"YYYY-MM-DD","note":""}
            17. 触发分析: {"action":"run_analysis","scope":"FINANCE|SLEEP|CUSTOM_TRACKER|LIFE_OVERVIEW","tracker_hint":null}
            18. 页面导航: {"action":"navigate","target":"TODAY|TODO|FINANCE|SLEEP|TRACKERS|VAULT|SETTINGS"}
            19. 切换主题: {"action":"update_theme","preference":"LIGHT|DARK|SYSTEM"}
            20. 按钮音效开关: {"action":"set_button_sound","enabled":true}
            21. 通用查询/修改/删除记录: {"action":"manage_record","operation":"SEARCH|EDIT|DELETE","module":"TODO|FINANCE|SLEEP|TRACKERS|VAULT","query":"关键词或日期","replacement":"新值","field":"修改字段","target_scope":"MATCH|LATEST|ALL","sub_target":"DEFAULT|ACCOUNT|TRACKER_TABLE|TRACKER_ENTRY"}
            当前、最近或未限定的删改用 LATEST；日期或关键词用 MATCH；仅明确清空、全部或所有时用 ALL。
            睡眠历史归 SLEEP。账户用 FINANCE/ACCOUNT，流水用 FINANCE/DEFAULT，表和打卡条目分别用 TRACKER_TABLE、TRACKER_ENTRY，其他用 DEFAULT。
            query 保留平台、表名、已完成等筛选条件，去掉模块和范围词。field 用中文，例如 评分、备注、次数、金额、余额、账号或密码。
        """.trimIndent()
    }

    internal fun decodeJsonToActions(
        rawContent: String,
        rawTranscript: String,
        context: VoiceRoutingContext = VoiceRoutingContext(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<ParsedVoiceIntent> {
        val cleaned = stripMarkdownFences(rawContent)
        if (cleaned.startsWith("[")) {
            val arr = JSONArray(cleaned)
            return decodeJsonArray(arr, rawTranscript, zoneId, context)
        }
        val obj = JSONObject(cleaned)
        if (obj.has("actions") && obj.optJSONArray("actions") != null) {
            return decodeJsonArray(obj.getJSONArray("actions"), rawTranscript, zoneId, context)
        }
        return listOf(decodeJsonToIntent(obj, rawTranscript, zoneId, context))
    }

    private fun decodeJsonArray(
        arr: JSONArray,
        rawTranscript: String,
        zoneId: ZoneId,
        context: VoiceRoutingContext
    ): List<ParsedVoiceIntent> {
        val list = mutableListOf<ParsedVoiceIntent>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            list.add(decodeJsonToIntent(item, rawTranscript, zoneId, context))
        }
        return list.ifEmpty { listOf(ParsedVoiceIntent.Unrecognized(rawTranscript, "云端未返回有效操作")) }
    }

    internal fun decodeJsonToIntent(
        json: JSONObject,
        rawTranscript: String,
        zoneId: ZoneId = ZoneId.systemDefault(),
        context: VoiceRoutingContext = VoiceRoutingContext()
    ): ParsedVoiceIntent {
        return when (json.optString("action").trim().lowercase()) {
            "todo", "create_todo" -> {
                val title = json.optString("title").ifBlank { rawTranscript }
                val remindIso = json.optNullableString("remind_iso")
                val remindMillis = remindIso?.let { parseIsoDateTimeMillis(it, zoneId) }
                val repeat = RepeatRule.fromName(json.optString("repeat"))
                val priority = TodoPriority.fromName(json.optString("priority"))
                val category = json.optString("category").ifBlank { "日程" }
                ParsedVoiceIntent.CreateTodo(
                    title = title,
                    notes = "AI 语音解析：$rawTranscript",
                    remindAtMillis = remindMillis,
                    repeatRule = repeat,
                    priority = priority,
                    category = category,
                    summaryTitle = "创建待办 · $title",
                    summaryDetail = remindMillis?.let { "精确提醒：${Formatters.formatDateTime(it)}" } ?: "无定时提醒"
                )
            }
            "complete_todo" -> {
                val query = json.optString("query_title").ifBlank { json.optString("title") }.trim()
                require(query.isNotBlank()) { "Missing query_title" }
                ParsedVoiceIntent.CompleteTodo(queryTitle = query)
            }
            "delete_todo" -> {
                val query = json.optString("query_title").ifBlank { json.optString("title") }.trim()
                require(query.isNotBlank()) { "Missing query_title" }
                ParsedVoiceIntent.DeleteTodo(queryTitle = query)
            }
            "reschedule_todo" -> {
                val query = json.optString("query_title").ifBlank { json.optString("title") }.trim()
                val remindIso = json.optNullableString("remind_iso")
                val remindMillis = remindIso?.let { parseIsoDateTimeMillis(it, zoneId) }
                require(query.isNotBlank() && remindMillis != null) { "Invalid reschedule_todo payload" }
                ParsedVoiceIntent.RescheduleTodo(queryTitle = query, newRemindAtMillis = remindMillis)
            }
            "finance", "create_transaction" -> {
                val type = TransactionType.fromName(json.optString("type"))
                val amountCents = (json.optDouble("amount_yuan", 0.0) * 100.0).roundToLong()
                require(amountCents > 0L) { "Invalid amount from LLM" }
                val category = json.optString("category").ifBlank { if (type == TransactionType.TRANSFER) "转账" else "日常" }
                val accountHint = json.optNullableString("account_hint")
                val toAccountHint = json.optNullableString("to_account_hint")
                val note = json.optString("note").ifBlank { rawTranscript }
                val detail = if (type == TransactionType.TRANSFER && !toAccountHint.isNullOrBlank()) {
                    "${accountHint ?: "默认账户"} → $toAccountHint"
                } else {
                    "备注：$note"
                }
                ParsedVoiceIntent.CreateTransaction(
                    type = type,
                    amountCents = amountCents,
                    category = category,
                    accountHint = accountHint,
                    note = note,
                    summaryTitle = "${type.label} ${Formatters.formatCurrency(amountCents)} · $category",
                    summaryDetail = detail,
                    toAccountHint = toAccountHint
                )
            }
            "delete_last_transaction" -> ParsedVoiceIntent.DeleteLastTransaction()
            "create_account" -> {
                val name = json.optString("name").trim()
                require(name.isNotBlank()) { "Missing account name" }
                val type = AccountType.fromName(json.optString("type"))
                val balanceCents = (json.optDouble("initial_balance_yuan", 0.0) * 100.0).roundToLong()
                ParsedVoiceIntent.CreateAccount(name = name, type = type, initialBalanceCents = balanceCents)
            }
            "update_budget", "update_monthly_budget" -> {
                val budgetYuan = json.optDouble("budget_yuan", -1.0)
                val budgetCents = if (budgetYuan > 0.0) {
                    (budgetYuan * 100.0).roundToLong()
                } else {
                    json.optLong("budget_cents", 0L)
                }
                require(budgetCents > 0L) { "Invalid budget" }
                ParsedVoiceIntent.UpdateMonthlyBudget(budgetCents = budgetCents)
            }
            "set_hide_amounts" -> {
                val hide = json.optBoolean("hide", true)
                ParsedVoiceIntent.SetHideAmounts(hide = hide)
            }
            "vault", "create_vault" -> {
                val service = json.optString("service").ifBlank { "个人账号" }
                val user = json.optString("username").ifBlank { "默认账号" }
                val pass = json.optString("password")
                require(pass.isNotBlank()) { "Empty password" }
                val cat = VaultCategory.fromName(json.optString("category"))
                ParsedVoiceIntent.CreateVaultEntry(
                    serviceName = service,
                    username = user,
                    passwordPlain = pass,
                    category = cat,
                    summaryTitle = "加密存入密码本 · $service",
                    summaryDetail = "账号：$user · Android Keystore AES-256 加密"
                )
            }
            "lock_vault" -> ParsedVoiceIntent.LockVault()
            "sleep", "create_sleep" -> {
                val bedMs = parseIsoDateTimeMillis(json.getString("bed_iso"), zoneId)
                    ?: throw IllegalArgumentException("Invalid bed_iso")
                val wakeMs = parseIsoDateTimeMillis(json.getString("wake_iso"), zoneId)
                    ?: throw IllegalArgumentException("Invalid wake_iso")
                val quality = json.optInt("quality", 4).coerceIn(1, 5)
                val note = json.optString("note").ifBlank { rawTranscript }
                val durMin = ((wakeMs - bedMs) / 60_000L).toInt().coerceAtLeast(1)
                ParsedVoiceIntent.CreateSleepRecord(
                    bedTimeMillis = bedMs,
                    wakeTimeMillis = wakeMs,
                    qualityScore = quality,
                    note = note,
                    summaryTitle = "记录睡眠 · ${Formatters.formatDurationMinutes(durMin)}",
                    summaryDetail = "${Formatters.formatTimeOnly(bedMs)} → ${Formatters.formatTimeOnly(wakeMs)}"
                )
            }
            "toggle_sleep_clock", "sleep_clock" -> {
                val modeStr = json.optString("mode").uppercase()
                val mode = SleepClockVoiceAction.entries.firstOrNull { it.name == modeStr }
                    ?: SleepClockVoiceAction.TOGGLE
                ParsedVoiceIntent.ToggleSleepClock(actionMode = mode)
            }
            "update_sleep_target" -> {
                val targetMin = json.optInt("target_minutes", context.sleepTargetMinutes).coerceIn(1, 1440)
                val bedtime = parseGoalMinutes(json, "bedtime_goal_minutes", "bedtime_goal")
                val wake = parseGoalMinutes(json, "wake_goal_minutes", "wake_goal")
                ParsedVoiceIntent.UpdateSleepTarget(
                    targetMinutes = targetMin,
                    bedtimeGoalMinutes = bedtime,
                    wakeGoalMinutes = wake
                )
            }
            "create_custom_tracker" -> {
                val name = json.optString("name").trim()
                require(name.isNotBlank()) { "Missing tracker name" }
                val mode = TrackerMode.fromName(json.optString("mode"))
                val unit = json.optString("unit").trim().ifBlank { mode.defaultUnit }
                val desc = json.optString("description").trim()
                val keywords = json.optString("voice_keywords").trim()
                ParsedVoiceIntent.CreateCustomTracker(
                    name = name,
                    description = desc,
                    mode = mode,
                    unit = unit,
                    voiceKeywords = keywords
                )
            }
            "log_custom_tracker" -> {
                val hint = json.optString("tracker_hint").ifBlank { json.optString("tracker_name") }.trim()
                require(hint.isNotBlank()) { "Missing tracker_hint" }
                val count = json.optInt("count", 1).coerceAtLeast(1)
                val numericValue = if (json.isNull("numeric_value") || !json.has("numeric_value")) {
                    null
                } else {
                    json.optDouble("numeric_value").takeIf { it.isFinite() }
                }
                val date = json.optNullableString("occurred_date")?.takeIf {
                    runCatching { LocalDate.parse(it) }.isSuccess
                }
                val note = json.optString("note").trim()
                ParsedVoiceIntent.LogCustomTracker(
                    trackerHint = hint,
                    count = count,
                    numericValue = numericValue,
                    occurredDate = date,
                    note = note
                )
            }
            "run_analysis" -> {
                val scopeStr = json.optString("scope").uppercase()
                val scope = AnalysisScope.entries.firstOrNull { it.name == scopeStr }
                    ?: AnalysisScope.LIFE_OVERVIEW
                val trackerHint = json.optNullableString("tracker_hint")
                ParsedVoiceIntent.RunAnalysis(scope = scope, trackerHint = trackerHint)
            }
            "navigate", "navigate_to" -> {
                val targetStr = json.optString("target").uppercase()
                val target = VoiceNavTarget.entries.firstOrNull { it.name == targetStr }
                    ?: throw IllegalArgumentException("Unknown nav target: $targetStr")
                ParsedVoiceIntent.NavigateTo(targetRoute = target)
            }
            "update_theme" -> {
                val pref = ThemePreference.fromName(json.optString("preference").uppercase())
                ParsedVoiceIntent.UpdateTheme(preference = pref)
            }
            "set_button_sound" -> {
                val enabled = json.optBoolean("enabled", true)
                ParsedVoiceIntent.SetButtonSound(enabled = enabled)
            }
            "manage_record" -> {
                fun invalid() = ParsedVoiceIntent.Unrecognized(rawTranscript, "请核对操作类型和记录范围")
                val op = RecordOperation.entries.find { it.name == json.optString("operation").uppercase() }
                    ?: return invalid()
                val mod = VoiceNavTarget.entries.find {
                    it.name == json.optString("module").ifBlank { context.activeTab.name }.uppercase()
                } ?: return invalid()
                if (mod == VoiceNavTarget.TODAY || mod == VoiceNavTarget.SETTINGS) return invalid()
                val rawQuery = json.optString("query").trim()
                val defaultSub = when {
                    mod == VoiceNavTarget.FINANCE && rawQuery.startsWith("账户") -> RecordSubTarget.ACCOUNT
                    mod == VoiceNavTarget.TRACKERS && rawQuery.startsWith("记录表") -> RecordSubTarget.TRACKER_TABLE
                    mod == VoiceNavTarget.TRACKERS -> RecordSubTarget.TRACKER_ENTRY
                    else -> RecordSubTarget.DEFAULT
                }
                val sub = RecordSubTarget.entries.find {
                    it.name == json.optString("sub_target").ifBlank { defaultSub.name }.uppercase()
                } ?: return invalid()
                if (sub == RecordSubTarget.ACCOUNT && mod != VoiceNavTarget.FINANCE ||
                    sub in listOf(RecordSubTarget.TRACKER_ENTRY, RecordSubTarget.TRACKER_TABLE) &&
                        mod != VoiceNavTarget.TRACKERS) return invalid()
                val query = rawQuery.removePrefix(recordLabel(mod, sub)).removePrefix(mod.label)
                val defaultScope = if (query.isBlank() && op != RecordOperation.SEARCH)
                    RecordTargetScope.LATEST else RecordTargetScope.MATCH
                val scope = RecordTargetScope.entries.find {
                    it.name == json.optString("target_scope").ifBlank { defaultScope.name }.uppercase()
                } ?: return invalid()
                val replacement = json.optString("replacement").trim()
                if (op == RecordOperation.EDIT && replacement.isBlank()) return invalid()
                ParsedVoiceIntent.ManageRecord(op, mod, query, replacement, scope, sub, json.optString("field").trim())
            }
            else -> LocalIntentParser.parse(rawTranscript, context = context)
        }
    }

    private fun stripMarkdownFences(raw: String): String {
        val trimmed = raw.trim()
        val unwrapped = if (trimmed.startsWith("```")) {
            trimmed
                .removePrefix("```json")
                .removePrefix("```JSON")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        } else {
            trimmed
        }
        val firstObj = unwrapped.indexOf('{')
        val firstArr = unwrapped.indexOf('[')
        val start = when {
            firstObj < 0 && firstArr < 0 -> return unwrapped
            firstObj < 0 -> firstArr
            firstArr < 0 -> firstObj
            else -> minOf(firstObj, firstArr)
        }
        val endChar = if (unwrapped[start] == '[') ']' else '}'
        val end = unwrapped.lastIndexOf(endChar)
        return if (end > start) unwrapped.substring(start, end + 1) else unwrapped
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = optString(key).trim()
        return value.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }

    private fun parseIsoDateTimeMillis(iso: String, zoneId: ZoneId): Long? =
        runCatching { LocalDateTime.parse(iso.trim()).atZone(zoneId).toInstant().toEpochMilli() }.getOrNull()

    private fun parseGoalMinutes(json: JSONObject, intKey: String, clockKey: String): Int? {
        if (json.has(intKey) && !json.isNull(intKey)) {
            return json.optInt(intKey, -1).takeIf { it in 0..1439 }
        }
        val clock = json.optNullableString(clockKey) ?: return null
        return runCatching {
            val lt = LocalTime.parse(clock)
            lt.hour * 60 + lt.minute
        }.getOrNull()
    }
}

class VoiceActionRouter(
    private val remoteProvider: RemoteIntentProvider = OpenAiCompatibleIntentProvider()
) {
    /**
     * Local-first hybrid routing:
     * - Runs zero-latency offline compound parsing (`LocalIntentParser.parseAll`) first using live
     *   `VoiceRoutingContext` (accounts, pending todos, custom trackers).
     * - Falls back to context-enriched cloud AI automatically if any segment is unrecognized,
     *   or when the user explicitly requests AI calibration (`forceCloudAi = true`).
     */
    suspend fun routeText(
        transcript: String,
        config: VoiceApiConfig,
        context: VoiceRoutingContext = VoiceRoutingContext(),
        forceCloudAi: Boolean = false
    ): VoiceRouteResult {
        val localPlan = LocalIntentParser.parseAll(transcript, context)
        val localFullyResolved = localPlan.actions.isNotEmpty() &&
            localPlan.actions.none { it is ParsedVoiceIntent.Unrecognized }

        if (!forceCloudAi && localFullyResolved) {
            val source = if (localPlan.actions.size > 1) {
                "本地离线复合引擎（${localPlan.actions.size} 项指令）"
            } else {
                "本地离线极速引擎（无需 AI）"
            }
            return VoiceRouteResult(
                actions = localPlan.actions,
                sourceLabel = source,
                rawTranscript = transcript
            )
        }

        // Credential commands must never send opaque password tails to a remote fallback.
        if (config.enabled && config.apiKey.isNotBlank() && !Regex("密码|凭证").containsMatchIn(transcript) &&
            context.activeTab != VoiceNavTarget.VAULT &&
            context.customTrackers.none { t -> !t.allowAgentAnalysis && t.aliases.any { transcript.contains(it, true) } } &&
            localPlan.actions.none { it is ParsedVoiceIntent.ManageRecord && it.module == VoiceNavTarget.VAULT }) {
            val remote = remoteProvider.parseActions(transcript, config, context)
            if (remote.isSuccess) {
                val actions = remote.getOrThrow()
                if (actions.isNotEmpty() && actions.any { it !is ParsedVoiceIntent.Unrecognized }) {
                    return VoiceRouteResult(
                        actions = actions,
                        sourceLabel = if (forceCloudAi) {
                            "云端 AI 精修 (${config.llmModel})"
                        } else {
                            "云端 AI 兜底校准 (${config.llmModel})"
                        },
                        rawTranscript = transcript
                    )
                }
            }
        }

        return VoiceRouteResult(
            actions = localPlan.actions,
            sourceLabel = "本地离线引擎",
            rawTranscript = transcript
        )
    }
}
