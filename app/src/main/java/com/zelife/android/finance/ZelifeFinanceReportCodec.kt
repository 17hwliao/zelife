package com.zelife.android.finance

import com.zelife.android.data.model.AccountType
import com.zelife.android.data.model.FinanceAccount
import com.zelife.android.data.model.FinanceTransaction
import com.zelife.android.data.model.MonthlyFinanceSummary
import com.zelife.android.data.model.TransactionType
import com.zelife.android.data.model.VoiceApiConfig
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToLong

enum class ReportExportScope(val label: String) {
    CURRENT_MONTH("本月财报"),
    ALL_TIME("全部历史财报")
}

data class ExportedFinanceReport(
    val fileName: String,
    val formatVersion: String,
    val periodLabel: String,
    val recordCount: Int,
    val totalExpenseCents: Long,
    val totalIncomeCents: Long,
    val netCashflowCents: Long,
    val sha256Digest: String,
    val jsonContent: String
)

enum class ImportMissingField(val label: String, val guidance: String) {
    AMOUNT("缺少有效金额", "请补充大于 0 的金额（例如 38.50）"),
    TYPE("收支方向不明", "请确认该条目属于支出、收入还是转账"),
    ACCOUNT("未匹配到本地账户", "请指定归属账户或统一应用默认账户"),
    DATE("缺少交易时间", "未识别到日期时间，可一键补全为当前时间"),
    CATEGORY("缺少消费分类", "已暂用“待分类”，建议确认分类")
}

enum class ImportReadiness {
    READY,
    NEEDS_CLARIFICATION,
    BLOCKED
}

data class ImportedTransactionDraft(
    val draftId: Int,
    val lineNumber: Int,
    val rawLine: String,
    val type: TransactionType?,
    val amountCents: Long?,
    val category: String?,
    val accountHint: String?,
    val matchedAccountId: Long?,
    val toAccountHint: String? = null,
    val matchedToAccountId: Long? = null,
    val note: String,
    val occurredAtMillis: Long?,
    val missingFields: Set<ImportMissingField>,
    val isDuplicateSuspect: Boolean = false,
    val selected: Boolean = true
) {
    val isBlocking: Boolean
        get() = missingFields.contains(ImportMissingField.AMOUNT) ||
            missingFields.contains(ImportMissingField.TYPE) ||
            missingFields.contains(ImportMissingField.ACCOUNT)

    val isComplete: Boolean
        get() = missingFields.isEmpty()
}

data class ImportFeedbackIssue(
    val lineNumber: Int?,
    val severity: String,
    val message: String,
    val suggestion: String
)

data class FinanceImportAnalysis(
    val sourceEngine: String,
    val detectedFormat: String,
    val readiness: ImportReadiness,
    val drafts: List<ImportedTransactionDraft>,
    val issues: List<ImportFeedbackIssue>,
    val integrityVerified: Boolean? = null
) {
    val readyCount: Int get() = drafts.count { !it.isBlocking && it.selected }
    val blockingCount: Int get() = drafts.count { it.isBlocking && it.selected }
    val duplicateCount: Int get() = drafts.count { it.isDuplicateSuspect }
}

/**
 * Proprietary fixed-schema financial report serializer & validator for zelife.
 * Format identifier: "zelife.finance.report.v1"
 */
object ZelifeFinanceReportCodec {
    const val FORMAT_ID = "zelife.finance.report.v1"
    const val SCHEMA_VERSION = 1

    fun exportReport(
        accounts: List<FinanceAccount>,
        transactions: List<FinanceTransaction>,
        monthlyBudgetCents: Long,
        scope: ReportExportScope,
        now: LocalDateTime = LocalDateTime.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ExportedFinanceReport {
        val monthStart = now.toLocalDate().withDayOfMonth(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        val scopedTx = when (scope) {
            ReportExportScope.CURRENT_MONTH -> transactions.filter { it.occurredAtMillis >= monthStart }
            ReportExportScope.ALL_TIME -> transactions
        }.sortedByDescending { it.occurredAtMillis }

        val accountMap = accounts.associateBy { it.id }
        val totalAssets = accounts.sumOf { it.balanceCents }
        val totalExpense = scopedTx.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amountCents }
        val totalIncome = scopedTx.filter { it.type == TransactionType.INCOME }.sumOf { it.amountCents }
        val netCashflow = totalIncome - totalExpense

        val categoryBreakdown = scopedTx
            .filter { it.type == TransactionType.EXPENSE }
            .groupBy { it.category }
            .mapValues { (_, list) -> list.sumOf { it.amountCents } }
            .entries
            .sortedByDescending { it.value }

        val periodLabel = when (scope) {
            ReportExportScope.CURRENT_MONTH -> "${now.year}年${now.monthValue}月财报"
            ReportExportScope.ALL_TIME -> "全部历史财报"
        }
        val fromIso = scopedTx.minOfOrNull { it.occurredAtMillis }?.let { formatIsoLocal(it, zoneId) } ?: ""
        val toIso = scopedTx.maxOfOrNull { it.occurredAtMillis }?.let { formatIsoLocal(it, zoneId) } ?: ""

        val accountsArray = JSONArray()
        accounts.forEach { a ->
            accountsArray.put(
                JSONObject().apply {
                    put("id", a.id)
                    put("name", a.name)
                    put("type", a.type.name)
                    put("balance_cents", a.balanceCents)
                    put("balance_yuan", formatDecimalYuan(a.balanceCents))
                }
            )
        }

        val recordsArray = JSONArray()
        scopedTx.forEachIndexed { idx, tx ->
            val recDate = Instant.ofEpochMilli(tx.occurredAtMillis).atZone(zoneId).toLocalDate()
            val seq = (idx + 1).toString().padStart(4, '0')
            recordsArray.put(
                JSONObject().apply {
                    put("record_id", "ZL-${recDate.format(DateTimeFormatter.BASIC_ISO_DATE)}-$seq")
                    put("occurred_at_iso", formatIsoLocal(tx.occurredAtMillis, zoneId))
                    put("occurred_at_millis", tx.occurredAtMillis)
                    put("type", tx.type.name)
                    put("amount_cents", tx.amountCents)
                    put("amount_yuan", formatDecimalYuan(tx.amountCents))
                    put("category", tx.category)
                    put("account_name", accountMap[tx.accountId]?.name ?: "默认账户")
                    put("to_account_name", tx.toAccountId?.let { accountMap[it]?.name }.orEmpty())
                    put("note", tx.note)
                }
            )
        }

        val breakdownArray = JSONArray()
        val expDenom = totalExpense.coerceAtLeast(1L).toDouble()
        categoryBreakdown.forEach { (cat, cents) ->
            val ratio = ((cents * 1000.0) / expDenom).roundToLong() / 10.0
            breakdownArray.put(
                JSONObject().apply {
                    put("category", cat)
                    put("expense_cents", cents)
                    put("expense_yuan", formatDecimalYuan(cents))
                    put("ratio_percent", ratio)
                }
            )
        }

        val canonicalPayload = "${accountsArray}|${recordsArray}|$totalExpense|$totalIncome"
        val digest = sha256Hex(canonicalPayload)

        val root = JSONObject().apply {
            put("format", FORMAT_ID)
            put("app", "zelife")
            put("schema_version", SCHEMA_VERSION)
            put("exported_at_iso", now.atZone(zoneId).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
            put(
                "period",
                JSONObject().apply {
                    put("scope", scope.name)
                    put("label", periodLabel)
                    put("from_iso", fromIso)
                    put("to_iso", toIso)
                }
            )
            put(
                "summary",
                JSONObject().apply {
                    put("currency", "CNY")
                    put("total_assets_cents", totalAssets)
                    put("total_assets_yuan", formatDecimalYuan(totalAssets))
                    put("total_expense_cents", totalExpense)
                    put("total_expense_yuan", formatDecimalYuan(totalExpense))
                    put("total_income_cents", totalIncome)
                    put("total_income_yuan", formatDecimalYuan(totalIncome))
                    put("net_cashflow_cents", netCashflow)
                    put("net_cashflow_yuan", formatDecimalYuan(netCashflow))
                    put("monthly_budget_cents", monthlyBudgetCents)
                    put("account_count", accounts.size)
                    put("transaction_count", scopedTx.size)
                    put("category_breakdown", breakdownArray)
                }
            )
            put("accounts", accountsArray)
            put("records", recordsArray)
            put(
                "integrity",
                JSONObject().apply {
                    put("algorithm", "SHA-256")
                    put("digest", digest)
                }
            )
        }

        val stamp = now.format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"))
        val fileName = "zelife-finance-report-$stamp.zelife.json"
        return ExportedFinanceReport(
            fileName = fileName,
            formatVersion = FORMAT_ID,
            periodLabel = periodLabel,
            recordCount = scopedTx.size,
            totalExpenseCents = totalExpense,
            totalIncomeCents = totalIncome,
            netCashflowCents = netCashflow,
            sha256Digest = digest,
            jsonContent = root.toString(2)
        )
    }

    fun verifyDigest(root: JSONObject): Boolean {
        val integrity = root.optJSONObject("integrity") ?: return false
        val expected = integrity.optString("digest").orEmpty()
        if (expected.isBlank()) return false
        val summary = root.optJSONObject("summary") ?: return false
        val accounts = root.optJSONArray("accounts") ?: JSONArray()
        val records = root.optJSONArray("records") ?: JSONArray()
        val totalExpense = summary.optLong("total_expense_cents", -1L)
        val totalIncome = summary.optLong("total_income_cents", -1L)
        val canonicalPayload = "${accounts}|${records}|$totalExpense|$totalIncome"
        return sha256Hex(canonicalPayload).equals(expected, ignoreCase = true)
    }

    internal fun formatDecimalYuan(cents: Long): String {
        val sign = if (cents < 0) "-" else ""
        val absVal = abs(cents)
        val yuan = absVal / 100
        val fen = (absVal % 100).toString().padStart(2, '0')
        return "$sign$yuan.$fen"
    }

    internal fun formatIsoLocal(millis: Long, zoneId: ZoneId): String =
        Instant.ofEpochMilli(millis).atZone(zoneId).toLocalDateTime()
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss"))

    internal fun sha256Hex(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(StandardCharsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
