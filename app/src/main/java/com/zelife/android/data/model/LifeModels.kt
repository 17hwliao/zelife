package com.zelife.android.data.model

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.roundToLong

enum class TodoPriority(val label: String, val weight: Int) {
    LOW("低", 1),
    NORMAL("普通", 2),
    HIGH("重要", 3);

    companion object {
        fun fromName(name: String?): TodoPriority =
            entries.firstOrNull { it.name == name } ?: NORMAL
    }
}

enum class RepeatRule(val label: String) {
    NONE("不重复"),
    DAILY("每天"),
    WEEKDAYS("工作日"),
    WEEKLY("每周");

    companion object {
        fun fromName(name: String?): RepeatRule =
            entries.firstOrNull { it.name == name } ?: NONE
    }
}

data class TodoItem(
    val id: Long = 0L,
    val title: String,
    val notes: String = "",
    val dueAtMillis: Long? = null,
    val remindAtMillis: Long? = null,
    val repeatRule: RepeatRule = RepeatRule.NONE,
    val priority: TodoPriority = TodoPriority.NORMAL,
    val category: String = "日常",
    val isCompleted: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    fun hasFutureReminder(nowMillis: Long = System.currentTimeMillis()): Boolean =
        !isCompleted && remindAtMillis != null && remindAtMillis > nowMillis
}

enum class AccountType(val label: String) {
    WECHAT("微信"),
    ALIPAY("支付宝"),
    BANK("储蓄卡"),
    CREDIT("信用卡"),
    CASH("现金");

    companion object {
        fun fromName(name: String?): AccountType =
            entries.firstOrNull { it.name == name } ?: BANK
    }
}

data class FinanceAccount(
    val id: Long = 0L,
    val name: String,
    val type: AccountType,
    val balanceCents: Long = 0L,
    val accentHex: Long = 0xFF3A876C
)

enum class TransactionType(val label: String) {
    EXPENSE("支出"),
    INCOME("收入"),
    TRANSFER("转账");

    companion object {
        fun fromName(name: String?): TransactionType =
            entries.firstOrNull { it.name == name } ?: EXPENSE
    }
}

data class FinanceTransaction(
    val id: Long = 0L,
    val type: TransactionType,
    val amountCents: Long,
    val category: String,
    val accountId: Long,
    val toAccountId: Long? = null,
    val note: String = "",
    val occurredAtMillis: Long = System.currentTimeMillis()
)

data class MonthlyFinanceSummary(
    val totalAssetsCents: Long = 0L,
    val monthExpenseCents: Long = 0L,
    val monthIncomeCents: Long = 0L,
    val monthlyBudgetCents: Long = 350000L,
    val categoryExpenseCents: List<Pair<String, Long>> = emptyList()
) {
    val budgetUsageRatio: Float
        get() = if (monthlyBudgetCents <= 0L) 0f
        else (monthExpenseCents.toFloat() / monthlyBudgetCents.toFloat()).coerceAtLeast(0f)

    val remainingBudgetCents: Long
        get() = monthlyBudgetCents - monthExpenseCents
}

enum class VaultCategory(val label: String) {
    COMMON("常用"),
    FINANCE("金融"),
    WORK("工作"),
    SERVER("服务器"),
    SOCIAL("社交");

    companion object {
        fun fromName(name: String?): VaultCategory =
            entries.firstOrNull { it.name == name } ?: COMMON
    }
}

data class VaultEntry(
    val id: Long = 0L,
    val serviceName: String,
    val username: String,
    val passwordPlain: String,
    val website: String = "",
    val notes: String = "",
    val category: VaultCategory = VaultCategory.COMMON,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class SleepRecord(
    val id: Long = 0L,
    val bedTimeMillis: Long,
    val wakeTimeMillis: Long,
    val qualityScore: Int = 4,
    val note: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    val durationMinutes: Int
        get() = ((wakeTimeMillis - bedTimeMillis) / 60_000L).toInt().coerceAtLeast(0)

    val wakeLocalDate: LocalDate
        get() = Instant.ofEpochMilli(wakeTimeMillis).atZone(ZoneId.systemDefault()).toLocalDate()
}

data class SleepSummary(
    val averageMinutes: Int = 0,
    val targetMinutes: Int = 450,
    val lastRecord: SleepRecord? = null,
    val recentSevenDays: List<SleepRecord> = emptyList(),
    val goalReachedCount: Int = 0
)

enum class SleepClockResult {
    STARTED,
    RECORDED,
    TOO_SHORT_DISCARDED
}

enum class ThemePreference(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("漫画浅纸"),
    DARK("工作室深灰");

    companion object {
        fun fromName(name: String?): ThemePreference =
            entries.firstOrNull { it.name == name } ?: LIGHT
    }
}

data class VoiceApiConfig(
    val enabled: Boolean = false,
    val providerName: String = "OpenAI 兼容接口",
    val baseUrl: String = "https://api.openai.com/v1",
    val llmModel: String = "gpt-4o-mini",
    val asrModel: String = "whisper-1",
    val apiKey: String = ""
)

data class AppSettings(
    val themePreference: ThemePreference = ThemePreference.LIGHT,
    val monthlyBudgetCents: Long = 350_000L,
    val sleepTargetMinutes: Int = 450,
    val hideAmounts: Boolean = false,
    val activeSleepStartMillis: Long? = null,
    val voiceApiConfig: VoiceApiConfig = VoiceApiConfig(),
    val sleepBedtimeGoalMinutes: Int = 1380,
    val sleepWakeGoalMinutes: Int = 420,
    val sleepBedtimeReminderEnabled: Boolean = false,
    val buttonSoundEnabled: Boolean = true,
    val buttonSoundVolume: Float = 0.85f,
    val pixelTransitionEnabled: Boolean = true
)

object Formatters {
    fun yuanToCents(yuan: Double): Long = (yuan * 100.0).roundToLong()

    fun formatCurrency(cents: Long, hide: Boolean = false, showSign: Boolean = false): String {
        if (hide) return "¥ ****"
        val sign = when {
            cents < 0 -> "-"
            showSign && cents > 0 -> "+"
            else -> ""
        }
        val abs = kotlin.math.abs(cents)
        val yuan = abs / 100
        val fen = abs % 100
        return if (fen == 0L) {
            "${sign}¥$yuan"
        } else {
            "${sign}¥$yuan.${fen.toString().padStart(2, '0')}"
        }
    }

    fun formatDurationMinutes(minutes: Int): String {
        val h = minutes / 60
        val m = minutes % 60
        return if (m == 0) "${h}h" else "${h}h ${m}m"
    }

    fun formatDateTime(millis: Long): String {
        val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault())
        val today = LocalDate.now()
        val datePrefix = when (dt.toLocalDate()) {
            today -> "今天"
            today.plusDays(1) -> "明天"
            today.minusDays(1) -> "昨天"
            else -> "${dt.monthValue}月${dt.dayOfMonth}日"
        }
        val hh = dt.hour.toString().padStart(2, '0')
        val mm = dt.minute.toString().padStart(2, '0')
        return "$datePrefix $hh:$mm"
    }

    fun formatTimeOnly(millis: Long): String {
        val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault())
        return "${dt.hour.toString().padStart(2, '0')}:${dt.minute.toString().padStart(2, '0')}"
    }
}

enum class TrackerMode(val label: String, val defaultUnit: String) {
    COUNT("次数打卡", "次"), VALUE("数值记录", "项"), DURATION("时长记录", "分钟"), EVENT("日期事件", "天");

    companion object {
        fun fromName(name: String?) = entries.firstOrNull { it.name.equals(name, true) } ?: COUNT
    }
}

data class CustomTracker(
    val id: Long = 0L,
    val name: String,
    val description: String = "",
    val mode: TrackerMode = TrackerMode.COUNT,
    val unit: String = mode.defaultUnit,
    val accentHex: Long = 0xFF0F766EL,
    val targetPerWeek: Int? = null,
    val voiceKeywords: String = "",
    val allowAgentAnalysis: Boolean = true,
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    val aliases get() = (listOf(name) + voiceKeywords.split(',', '，', '、')).map { it.trim() }.filter { it.isNotEmpty() }
}

data class CustomTrackerEntry(
    val id: Long = 0L,
    val trackerId: Long,
    val occurredDate: String,
    val occurredAtMillis: Long = System.currentTimeMillis(),
    val count: Int = 1,
    val numericValue: Double? = null,
    val note: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
)

enum class AnalysisScope(val label: String) {
    FINANCE("财务分析"), SLEEP("睡眠分析"), CUSTOM_TRACKER("自定义记录分析"), LIFE_OVERVIEW("生活综合分析")
}

data class AgentAnalysisRecord(
    val id: Long = 0L,
    val scope: AnalysisScope,
    val targetId: Long? = null,
    val title: String,
    val payloadJson: String,
    val reportMarkdown: String,
    val sourceEngine: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)

enum class FinancePeriod(val label: String) {
    THIS_WEEK("本周"), THIS_MONTH("本月"), LAST_30_DAYS("近30天"), ALL("全部")
}

data class DailyAmountPoint(val date: LocalDate, val expenseCents: Long, val incomeCents: Long)

data class CategoryBreakdownItem(
    val category: String,
    val amountCents: Long,
    val shareRatio: Float,
    val transactionCount: Int,
    val previousPeriodCents: Long,
    val momDeltaRatio: Float?
)

data class FinanceAnalyticsReport(
    val period: FinancePeriod,
    val totalExpenseCents: Long,
    val totalIncomeCents: Long,
    val netCashflowCents: Long,
    val savingsRate: Float,
    val previousExpenseCents: Long,
    val expenseMomDeltaRatio: Float?,
    val dailyAverageExpenseCents: Long,
    val projectedMonthEndExpenseCents: Long,
    val safeDailyAllowanceCents: Long,
    val budgetUsageRatio: Float,
    val categoryBreakdown: List<CategoryBreakdownItem>,
    val dailySeries: List<DailyAmountPoint>,
    val topExpenses: List<FinanceTransaction>,
    val alerts: List<String>
)

data class SleepScheduleConfig(
    val targetMinutes: Int = 450,
    val bedtimeGoalMinutes: Int = 1380,
    val wakeGoalMinutes: Int = 420
)

val AppSettings.sleepSchedule get() = SleepScheduleConfig(sleepTargetMinutes, sleepBedtimeGoalMinutes, sleepWakeGoalMinutes)

data class SleepAnalyticsReport(
    val windowDays: Int,
    val sampleCount: Int,
    val averageDurationMinutes: Int,
    val targetDurationMinutes: Int,
    val sleepDebtMinutes: Int,
    val goalReachedCount: Int,
    val sleepScore: Int,
    val averageBedtimeClock: String,
    val averageWakeClock: String,
    val bedtimeStdDevMinutes: Int,
    val lateNightCount: Int,
    val averageQuality: Float,
    val trendDeltaMinutes: Int?,
    val recentRecords: List<SleepRecord>,
    val insights: List<String>
)

data class CustomTrackerDailyPoint(val date: String, val totalCount: Int, val totalValue: Double?)

data class CustomTrackerAnalyticsReport(
    val tracker: CustomTracker,
    val totalEntries: Int,
    val totalCount: Int,
    val totalValue: Double?,
    val activeDays: Int,
    val recent7DaysCount: Int,
    val previous7DaysCount: Int,
    val currentStreakDays: Int,
    val longestStreakDays: Int,
    val averageIntervalDays: Double?,
    val lastOccurredDate: String?,
    val dailyTimeline: List<CustomTrackerDailyPoint>,
    val localSummaryLines: List<String>
)
