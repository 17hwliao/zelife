package com.zelife.android.voice

import com.zelife.android.data.model.*

enum class SleepClockVoiceAction(val label: String) { START_SLEEP("开始入睡"), WAKE_UP("起床"), TOGGLE("切换打卡") }
enum class VoiceNavTarget(val label: String) {
    TODAY("今天"), TODO("待办"), FINANCE("资金"), SLEEP("睡眠"), TRACKERS("自定义记录"), VAULT("密码本"), SETTINGS("设置")
}
enum class RecordOperation(val label: String) { SEARCH("查询"), EDIT("修改"), DELETE("删除") }

enum class RecordTargetScope { MATCH, LATEST, ALL }
enum class RecordSubTarget { DEFAULT, ACCOUNT, TRACKER_TABLE, TRACKER_ENTRY }

internal fun recordLabel(module: VoiceNavTarget, sub: RecordSubTarget) = when (sub) {
    RecordSubTarget.ACCOUNT -> "账户"
    RecordSubTarget.TRACKER_TABLE -> "记录表"
    RecordSubTarget.TRACKER_ENTRY -> "打卡记录"
    RecordSubTarget.DEFAULT -> when (module) {
        VoiceNavTarget.FINANCE -> "流水"
        VoiceNavTarget.SLEEP -> "睡眠历史"
        VoiceNavTarget.VAULT -> "密码本凭证"
        VoiceNavTarget.TRACKERS -> "打卡记录"
        else -> module.label
    }
}

private fun clock(m: Int) = java.time.LocalTime.ofSecondOfDay(m * 60L).toString()

data class VoiceRoutingContext(
    val accounts: List<FinanceAccount> = emptyList(),
    val pendingTodos: List<TodoItem> = emptyList(),
    val customTrackers: List<CustomTracker> = emptyList(),
    val sleepTargetMinutes: Int = 450,
    val activeTab: VoiceNavTarget = VoiceNavTarget.TODAY
)

data class VoiceCommandPlan(val actions: List<ParsedVoiceIntent>) : List<ParsedVoiceIntent> by actions

sealed interface ParsedVoiceIntent {
    val isDestructive: Boolean get() = false
    val summaryTitle: String
    val summaryDetail: String

    data class CreateTodo(
        val title: String,
        val notes: String = "",
        val remindAtMillis: Long?,
        val repeatRule: RepeatRule = RepeatRule.NONE,
        val priority: TodoPriority = TodoPriority.NORMAL,
        val category: String = "日程",
        override val summaryTitle: String,
        override val summaryDetail: String
    ) : ParsedVoiceIntent

    data class CreateTransaction(
        val type: TransactionType,
        val amountCents: Long,
        val category: String,
        val accountHint: String?,
        val note: String,
        override val summaryTitle: String,
        override val summaryDetail: String,
        val toAccountHint: String? = null
    ) : ParsedVoiceIntent

    data class CreateVaultEntry(
        val serviceName: String,
        val username: String,
        val passwordPlain: String,
        val category: VaultCategory = VaultCategory.COMMON,
        override val summaryTitle: String,
        override val summaryDetail: String
    ) : ParsedVoiceIntent

    data class CreateSleepRecord(
        val bedTimeMillis: Long,
        val wakeTimeMillis: Long,
        val qualityScore: Int,
        val note: String,
        override val summaryTitle: String,
        override val summaryDetail: String
    ) : ParsedVoiceIntent

    data class CompleteTodo(
        val queryTitle: String,
        override val summaryTitle: String = "完成待办",
        override val summaryDetail: String = "$queryTitle"
    ) : ParsedVoiceIntent

    data class DeleteTodo(
        val queryTitle: String,
        override val summaryTitle: String = "删除待办",
        override val summaryDetail: String = "$queryTitle"
    ) : ParsedVoiceIntent {
        override val isDestructive get() = true
    }

    data class RescheduleTodo(
        val queryTitle: String,
        val newRemindAtMillis: Long,
        override val summaryTitle: String = "调整待办时间",
        override val summaryDetail: String = "$queryTitle · ${Formatters.formatDateTime(newRemindAtMillis)}"
    ) : ParsedVoiceIntent

    data class DeleteLastTransaction(
        override val summaryTitle: String = "撤销最近一笔流水",
        override val summaryDetail: String = "同时回滚账户余额"
    ) : ParsedVoiceIntent {
        override val isDestructive get() = true
    }

    data class CreateAccount(
        val name: String,
        val type: AccountType,
        val initialBalanceCents: Long,
        override val summaryTitle: String = "新增账户",
        override val summaryDetail: String = "$name · ${type.label} · ${Formatters.formatCurrency(initialBalanceCents)}"
    ) : ParsedVoiceIntent

    data class UpdateMonthlyBudget(
        val budgetCents: Long,
        override val summaryTitle: String = "设置月预算",
        override val summaryDetail: String = "${Formatters.formatCurrency(budgetCents)}"
    ) : ParsedVoiceIntent

    data class SetHideAmounts(
        val hide: Boolean,
        override val summaryTitle: String = "金额显示",
        override val summaryDetail: String = "${if (hide) "隐藏" else "显示"}金额"
    ) : ParsedVoiceIntent

    data class ToggleSleepClock(
        val actionMode: SleepClockVoiceAction,
        override val summaryTitle: String = "睡眠打卡",
        override val summaryDetail: String = "${actionMode.label}"
    ) : ParsedVoiceIntent

    data class UpdateSleepTarget(
        val targetMinutes: Int,
        val bedtimeGoalMinutes: Int? = null,
        val wakeGoalMinutes: Int? = null,
        override val summaryTitle: String = "设置睡眠目标",
        override val summaryDetail: String = "$targetMinutes 分钟${bedtimeGoalMinutes?.let { " · 入睡 ${clock(it)}" }.orEmpty()}${wakeGoalMinutes?.let { " · 起床 ${clock(it)}" }.orEmpty()}"
    ) : ParsedVoiceIntent

    data class LockVault(
        override val summaryTitle: String = "锁定密码本",
        override val summaryDetail: String = "再次查看需要解锁"
    ) : ParsedVoiceIntent

    data class CreateCustomTracker(
        val name: String,
        val description: String,
        val mode: TrackerMode,
        val unit: String,
        val voiceKeywords: String = "",
        override val summaryTitle: String = "新建记录表",
        override val summaryDetail: String = "$name · ${mode.label} · $unit · $description · $voiceKeywords"
    ) : ParsedVoiceIntent

    data class LogCustomTracker(
        val trackerHint: String,
        val count: Int = 1,
        val numericValue: Double? = null,
        val occurredDate: String? = null,
        val note: String = "",
        override val summaryTitle: String = "记录 · $trackerHint",
        override val summaryDetail: String = "${occurredDate ?: "今天"} · $count 次${numericValue?.let { " · $it" }.orEmpty()} $note"
    ) : ParsedVoiceIntent

    data class RunAnalysis(
        val scope: AnalysisScope,
        val trackerHint: String? = null,
        override val summaryTitle: String = "${scope.label}",
        override val summaryDetail: String = "${trackerHint.orEmpty()} · 启用云端时将发送已授权的分析数据"
    ) : ParsedVoiceIntent

    data class NavigateTo(
        val targetRoute: VoiceNavTarget,
        override val summaryTitle: String = "打开页面",
        override val summaryDetail: String = "${targetRoute.label}"
    ) : ParsedVoiceIntent

    data class UpdateTheme(
        val preference: ThemePreference,
        override val summaryTitle: String = "切换主题",
        override val summaryDetail: String = "${preference.label}"
    ) : ParsedVoiceIntent

    data class SetButtonSound(
        val enabled: Boolean,
        override val summaryTitle: String = "按钮音效",
        override val summaryDetail: String = "${if (enabled) "开启" else "关闭"}"
    ) : ParsedVoiceIntent

    data class ManageRecord(
        val operation: RecordOperation,
        val module: VoiceNavTarget,
        val query: String,
        val replacement: String = "",
        val targetScope: RecordTargetScope = RecordTargetScope.MATCH,
        val subTarget: RecordSubTarget = RecordSubTarget.DEFAULT,
        val field: String = "",
        val previewIds: List<Long>? = null,
        val previewChildren: List<Long> = emptyList(),
        override val summaryTitle: String = when {
            operation == RecordOperation.DELETE && targetScope == RecordTargetScope.ALL && query.isBlank() ->
                "将清空全部" + recordLabel(module, subTarget)
            else -> operation.label + " · " + recordLabel(module, subTarget)
        },
        override val summaryDetail: String = listOfNotNull(
            when (targetScope) {
                RecordTargetScope.ALL -> "全部匹配记录"
                RecordTargetScope.LATEST -> "最新一条"
                RecordTargetScope.MATCH -> null
            },
            query.ifBlank { null },
            if (operation != RecordOperation.EDIT) null else if (module == VoiceNavTarget.VAULT)
                "更新${field.ifBlank { "凭证" }}（内容已隐藏）" else "$field → $replacement"
        ).joinToString(" · ").ifBlank { "查看全部" }
    ) : ParsedVoiceIntent {
        override val isDestructive get() = operation == RecordOperation.DELETE
    }

    data class Unrecognized(
        val rawText: String,
        val suggestion: String,
        override val summaryTitle: String = "暂未识别到具体指令",
        override val summaryDetail: String = suggestion
    ) : ParsedVoiceIntent
}

data class VoiceRouteResult(
    val actions: List<ParsedVoiceIntent>,
    val sourceLabel: String,
    val rawTranscript: String
) {
    constructor(intent: ParsedVoiceIntent, sourceLabel: String, rawTranscript: String) :
        this(listOf(intent), sourceLabel, rawTranscript)

    val intent get() = actions.firstOrNull() ?: ParsedVoiceIntent.Unrecognized(rawTranscript, "未解析到指令")
}

interface SpeechToTextProvider {
    val providerId: String
    suspend fun transcribe(audioBytes: ByteArray, mimeType: String, config: VoiceApiConfig): Result<String>
}

/**
 * Extension point for LLM Tool Calling intent extraction.
 */
interface RemoteIntentProvider {
    suspend fun parseActions(transcript: String, config: VoiceApiConfig, context: VoiceRoutingContext): Result<List<ParsedVoiceIntent>> =
        parseIntent(transcript, config).map { listOf(it) }

    suspend fun parseIntent(transcript: String, config: VoiceApiConfig): Result<ParsedVoiceIntent>
}
