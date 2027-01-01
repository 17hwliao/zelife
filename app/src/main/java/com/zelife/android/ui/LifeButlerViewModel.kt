package com.zelife.android.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zelife.android.LifeButlerApp
import com.zelife.android.analytics.AnalysisInput
import com.zelife.android.analytics.FinanceAnalyticsEngine
import com.zelife.android.analytics.SleepAnalyticsEngine
import com.zelife.android.data.db.LifeDashboardSnapshot
import com.zelife.android.data.model.*
import com.zelife.android.finance.ExportedFinanceReport
import com.zelife.android.finance.FinanceImportAnalysis
import com.zelife.android.finance.ReportExportScope
import com.zelife.android.finance.ZelifeFinanceReportCodec
import com.zelife.android.voice.MicSessionState
import com.zelife.android.voice.OfflineAsrState
import com.zelife.android.voice.VoiceAutoDispatchMode
import com.zelife.android.voice.VoiceAutoDispatchPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import com.zelife.android.voice.ParsedVoiceIntent
import com.zelife.android.voice.RecordOperation
import com.zelife.android.voice.SleepClockVoiceAction
import com.zelife.android.voice.VoiceNavTarget
import com.zelife.android.voice.VoiceRecordCrudEngine
import com.zelife.android.voice.VoiceRouteResult
import com.zelife.android.voice.VoiceRoutingContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

enum class HoldMicState { IDLE, RECORDING, CANCEL_ARMED }

sealed interface UiNavigationEvent {
    data object OpenVoiceSheet : UiNavigationEvent
    data object CloseImport : UiNavigationEvent
    data class NavigateToTab(val target: VoiceNavTarget) : UiNavigationEvent
    data object OpenSettings : UiNavigationEvent
    data class OpenAnalysisResult(val record: AgentAnalysisRecord) : UiNavigationEvent
    data class SearchModuleRecords(val module: VoiceNavTarget, val query: String) : UiNavigationEvent
}

data class AgentAnalysisUiState(
    val running: Boolean = false,
    val scope: AnalysisScope? = null,
    val targetTrackerId: Long? = null,
    val payloadPreviewJson: String = "",
    val latestRecord: AgentAnalysisRecord? = null,
    val errorMessage: String? = null
)

class LifeButlerViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as LifeButlerApp
    private val repo = app.repository
    private val voiceRouter = app.voiceRouter
    private val reportImporter = app.financeReportImporter
    private val offlineSpeech = app.offlineSpeechEngine
    private val agentAnalyzer = app.lifeAgentAnalyzer

    val snapshot: StateFlow<LifeDashboardSnapshot> = repo.snapshot
    val micState: StateFlow<MicSessionState> = offlineSpeech.micState

    private val _financePeriod = MutableStateFlow(FinancePeriod.THIS_MONTH)
    val financePeriod: StateFlow<FinancePeriod> = _financePeriod.asStateFlow()

    private val _sleepWindowDays = MutableStateFlow(7)
    val sleepWindowDays: StateFlow<Int> = _sleepWindowDays.asStateFlow()

    val financeAnalytics: StateFlow<FinanceAnalyticsReport> = combine(snapshot, _financePeriod) { snap, period ->
        FinanceAnalyticsEngine.analyze(
            transactions = snap.transactions,
            monthlyBudgetCents = snap.settings.monthlyBudgetCents,
            period = period
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = snapshot.value.financeAnalytics
    )

    val sleepAnalytics: StateFlow<SleepAnalyticsReport> = combine(snapshot, _sleepWindowDays) { snap, days ->
        SleepAnalyticsEngine.analyze(
            records = snap.sleepRecords,
            config = snap.settings.sleepSchedule,
            windowDays = days
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = snapshot.value.sleepAnalytics
    )

    private val _analysisState = MutableStateFlow(AgentAnalysisUiState())
    val analysisState: StateFlow<AgentAnalysisUiState> = _analysisState.asStateFlow()

    private val _lastTranscribedText = MutableStateFlow("")
    val lastTranscribedText: StateFlow<String> = _lastTranscribedText.asStateFlow()

    private val _vaultUnlocked = MutableStateFlow(false)
    val vaultUnlocked: StateFlow<Boolean> = _vaultUnlocked.asStateFlow()

    private val _voiceParsing = MutableStateFlow(false)
    val voiceParsing: StateFlow<Boolean> = _voiceParsing.asStateFlow()

    private val _voiceResult = MutableStateFlow<VoiceRouteResult?>(null)
    val voiceResult: StateFlow<VoiceRouteResult?> = _voiceResult.asStateFlow()

    private val _importAnalyzing = MutableStateFlow(false)
    val importAnalyzing: StateFlow<Boolean> = _importAnalyzing.asStateFlow()

    private val _importAnalysis = MutableStateFlow<FinanceImportAnalysis?>(null)
    val importAnalysis: StateFlow<FinanceImportAnalysis?> = _importAnalysis.asStateFlow()

    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastMessage: SharedFlow<String> = _toastMessage.asSharedFlow()

    private val _uiEvents = MutableSharedFlow<UiNavigationEvent>(extraBufferCapacity = 8)
    val uiEvents: SharedFlow<UiNavigationEvent> = _uiEvents.asSharedFlow()

    fun refresh() {
        viewModelScope.launch { repo.refreshAll() }
    }

    fun setFinancePeriod(period: FinancePeriod) {
        _financePeriod.value = period
    }

    fun setSleepWindowDays(days: Int) {
        if (days > 0) _sleepWindowDays.value = days
    }

    fun setVaultUnlocked(unlocked: Boolean) {
        _vaultUnlocked.value = unlocked
        viewModelScope.launch { repo.setVaultUnlocked(unlocked) }
    }

    // region Todos
    fun addTodo(
        title: String,
        notes: String,
        remindAtMillis: Long?,
        repeatRule: RepeatRule,
        priority: TodoPriority,
        category: String
    ) {
        if (title.isBlank()) return
        viewModelScope.launch {
            repo.addTodo(title, notes, remindAtMillis, repeatRule, priority, category)
            val msg = if (remindAtMillis != null) {
                "已创建待办并设置 ${Formatters.formatDateTime(remindAtMillis)} 精准提醒"
            } else {
                "已添加到今日待办"
            }
            _toastMessage.tryEmit(msg)
        }
    }

    fun updateTodo(todo: TodoItem) {
        if (todo.title.isBlank()) return
        viewModelScope.launch {
            runCatching { repo.updateTodo(todo) }
                .onSuccess { _toastMessage.tryEmit("已更新待办：${todo.title}") }
                .onFailure { _toastMessage.tryEmit(it.message ?: "更新待办失败") }
        }
    }

    fun rescheduleTodo(todoId: Long, newRemindAtMillis: Long) {
        viewModelScope.launch {
            repo.rescheduleTodoReminder(todoId, newRemindAtMillis)
            _toastMessage.tryEmit("已调整提醒至 ${Formatters.formatDateTime(newRemindAtMillis)}")
        }
    }

    fun toggleTodo(todo: TodoItem) {
        viewModelScope.launch {
            repo.setTodoCompleted(todo.id, !todo.isCompleted)
        }
    }

    fun deleteTodo(todoId: Long) {
        viewModelScope.launch {
            repo.deleteTodo(todoId)
            _toastMessage.tryEmit("已删除待办并取消提醒")
        }
    }
    // endregion

    // region Finance
    fun addAccount(name: String, type: AccountType, initialYuan: Double, accentHex: Long) {
        if (name.isBlank()) return
        val cents = Formatters.yuanToCents(initialYuan)
        viewModelScope.launch {
            repo.addAccount(name, type, cents, accentHex)
            _toastMessage.tryEmit("已新增账户：$name")
        }
    }

    fun updateAccount(account: FinanceAccount) {
        if (account.name.isBlank()) return
        viewModelScope.launch {
            runCatching { repo.updateAccount(account) }
                .onSuccess { _toastMessage.tryEmit("已更新账户：${account.name}") }
                .onFailure { _toastMessage.tryEmit(it.message ?: "更新账户失败") }
        }
    }

    fun deleteAccount(accountId: Long) {
        viewModelScope.launch {
            runCatching { repo.deleteAccount(accountId) }
                .onSuccess { _toastMessage.tryEmit("已删除账户") }
                .onFailure { _toastMessage.tryEmit(it.message ?: "删除账户失败") }
        }
    }

    fun addTransaction(
        type: TransactionType,
        amountYuan: Double,
        category: String,
        accountId: Long,
        toAccountId: Long? = null,
        note: String = ""
    ) {
        val cents = Formatters.yuanToCents(amountYuan)
        if (cents <= 0L) return
        if (type == TransactionType.TRANSFER && (toAccountId == null || toAccountId == accountId)) {
            _toastMessage.tryEmit("转账需要选择两个不同的账户")
            return
        }
        viewModelScope.launch {
            runCatching { repo.addTransaction(type, cents, category, accountId, toAccountId, note) }
                .onSuccess { _toastMessage.tryEmit("已记录 ${type.label} ${Formatters.formatCurrency(cents)}") }
                .onFailure { _toastMessage.tryEmit(it.message ?: "记录流水失败，请检查账户状态") }
        }
    }

    fun updateTransaction(tx: FinanceTransaction) {
        viewModelScope.launch {
            runCatching { repo.updateTransaction(tx) }
                .onSuccess { _toastMessage.tryEmit("已更新流水并同步账户余额") }
                .onFailure { _toastMessage.tryEmit(it.message ?: "更新流水失败") }
        }
    }

    fun deleteTransaction(txId: Long) {
        viewModelScope.launch {
            runCatching { repo.deleteTransaction(txId) }
                .onSuccess { _toastMessage.tryEmit("已撤销记录并回滚余额") }
                .onFailure { _toastMessage.tryEmit(it.message ?: "删除流水失败") }
        }
    }
    // endregion

    // region Vault
    fun addVaultEntry(
        serviceName: String,
        username: String,
        passwordPlain: String,
        website: String,
        notes: String,
        category: VaultCategory
    ) {
        if (serviceName.isBlank() || passwordPlain.isBlank()) return
        viewModelScope.launch {
            runCatching { repo.addVaultEntry(serviceName, username, passwordPlain, website, notes, category) }
                .onSuccess { _toastMessage.tryEmit("已使用硬件 Keystore AES-256 加密保存") }
                .onFailure { _toastMessage.tryEmit("加密保存失败，请检查系统密钥库状态") }
        }
    }

    fun updateVaultEntry(entry: VaultEntry) {
        if (entry.serviceName.isBlank() || entry.passwordPlain.isBlank()) return
        viewModelScope.launch {
            runCatching { repo.updateVaultEntry(entry) }
                .onSuccess { _toastMessage.tryEmit("已更新加密密码条目：${entry.serviceName}") }
                .onFailure { _toastMessage.tryEmit(it.message ?: "更新密码条目失败（请先解锁密码本）") }
        }
    }

    fun deleteVaultEntry(id: Long) {
        viewModelScope.launch {
            repo.deleteVaultEntry(id)
            _toastMessage.tryEmit("已删除密码条目")
        }
    }
    // endregion

    // region Sleep
    fun toggleSleepClock() {
        viewModelScope.launch {
            val msg = when (repo.toggleSleepTracking()) {
                SleepClockResult.STARTED -> "晚安，已开始记录入睡时间"
                SleepClockResult.RECORDED -> "早安！已记录本次睡眠"
                SleepClockResult.TOO_SHORT_DISCARDED -> "本次打卡不足 1 分钟，已取消记录"
            }
            _toastMessage.tryEmit(msg)
        }
    }

    fun addSleepRecord(bedTimeMillis: Long, wakeTimeMillis: Long, quality: Int, note: String) {
        viewModelScope.launch {
            repo.addSleepRecord(bedTimeMillis, wakeTimeMillis, quality, note)
            _toastMessage.tryEmit("已保存睡眠记录")
        }
    }

    fun updateSleepRecord(record: SleepRecord) {
        viewModelScope.launch {
            runCatching { repo.updateSleepRecord(record) }
                .onSuccess { _toastMessage.tryEmit("已更新睡眠记录") }
                .onFailure { _toastMessage.tryEmit(it.message ?: "更新睡眠记录失败") }
        }
    }

    fun deleteSleepRecord(id: Long) {
        viewModelScope.launch {
            repo.deleteSleepRecord(id)
            _toastMessage.tryEmit("已删除睡眠记录")
        }
    }
    // endregion

    // region Custom Trackers & Agent Life Analysis
    fun addCustomTracker(tracker: CustomTracker) {
        if (tracker.name.isBlank()) return
        viewModelScope.launch {
            runCatching { repo.addCustomTracker(tracker) }
                .onSuccess { _toastMessage.tryEmit("已新建自定义记录表：${tracker.name}") }
                .onFailure { _toastMessage.tryEmit(it.message ?: "创建记录表失败（可能重名）") }
        }
    }

    fun updateCustomTracker(tracker: CustomTracker) {
        if (tracker.name.isBlank()) return
        viewModelScope.launch {
            runCatching { repo.updateCustomTracker(tracker) }
                .onSuccess { _toastMessage.tryEmit("已更新记录表：${tracker.name}") }
                .onFailure { _toastMessage.tryEmit(it.message ?: "更新记录表失败") }
        }
    }

    fun deleteCustomTracker(trackerId: Long) {
        viewModelScope.launch {
            runCatching { repo.deleteCustomTracker(trackerId) }
                .onSuccess { _toastMessage.tryEmit("已删除自定义记录表及相关条目") }
                .onFailure { _toastMessage.tryEmit(it.message ?: "删除记录表失败") }
        }
    }

    fun addCustomTrackerEntry(entry: CustomTrackerEntry) {
        viewModelScope.launch {
            runCatching { repo.addCustomTrackerEntry(entry) }
                .onSuccess { _toastMessage.tryEmit("已完成记录打卡") }
                .onFailure { _toastMessage.tryEmit(it.message ?: "记录写入失败") }
        }
    }

    fun updateCustomTrackerEntry(entry: CustomTrackerEntry) {
        viewModelScope.launch {
            runCatching { repo.updateCustomTrackerEntry(entry) }
                .onSuccess { _toastMessage.tryEmit("已更新打卡记录") }
                .onFailure { _toastMessage.tryEmit(it.message ?: "更新打卡记录失败") }
        }
    }

    fun deleteCustomTrackerEntry(entryId: Long) {
        viewModelScope.launch {
            runCatching { repo.deleteCustomTrackerEntry(entryId) }
                .onSuccess { _toastMessage.tryEmit("已删除打卡记录") }
                .onFailure { _toastMessage.tryEmit(it.message ?: "删除打卡记录失败") }
        }
    }

    private fun buildAnalysisInput(): AnalysisInput {
        val snap = snapshot.value
        return AnalysisInput(
            finance = financeAnalytics.value,
            sleep = sleepAnalytics.value,
            trackers = snap.customTrackers.mapNotNull { snap.trackerAnalyticsMap[it.id] },
            entries = snap.customTrackerEntries
        )
    }

    fun previewAnalysisPayload(scope: AnalysisScope, trackerId: Long? = null): String {
        val preview = agentAnalyzer.buildTransparentPayloadPreview(scope, buildAnalysisInput(), trackerId)
        _analysisState.value = _analysisState.value.copy(
            scope = scope,
            targetTrackerId = trackerId,
            payloadPreviewJson = preview,
            errorMessage = null
        )
        return preview
    }

    private var analysisJob: Job? = null

    fun dismissAnalysis() {
        analysisJob?.cancel()
        _analysisState.value = _analysisState.value.copy(running = false)
    }

    fun runAgentAnalysis(scope: AnalysisScope, trackerId: Long? = null) {
        analysisJob?.cancel()
        analysisJob = viewModelScope.launch {
            _analysisState.value = AgentAnalysisUiState(running = true, scope = scope, targetTrackerId = trackerId)
            try {
                val input = buildAnalysisInput()
                val preview = agentAnalyzer.buildTransparentPayloadPreview(scope, input, trackerId)
                _analysisState.value = _analysisState.value.copy(payloadPreviewJson = preview)
                val record = agentAnalyzer.analyze(scope, input, snapshot.value.settings.voiceApiConfig, trackerId)
                coroutineContext.ensureActive()
                val saved = record.copy(id = repo.addAgentAnalysisRecord(record))
                coroutineContext.ensureActive()
                displayAnalysisRecord(saved)
                _uiEvents.tryEmit(UiNavigationEvent.OpenAnalysisResult(saved))
                emitNotice("${saved.title}完成（${saved.sourceEngine}）")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                coroutineContext.ensureActive()
                _analysisState.value = _analysisState.value.copy(running = false, errorMessage = "分析执行失败，请检查数据后重试")
                emitNotice("分析执行失败，请检查数据后重试")
            }
        }
    }

    fun selectAnalysisRecord(record: AgentAnalysisRecord) {
        analysisJob?.cancel()
        displayAnalysisRecord(record)
    }

    private fun displayAnalysisRecord(record: AgentAnalysisRecord) {
        _analysisState.value = _analysisState.value.copy(
            running = false,
            scope = record.scope,
            targetTrackerId = record.targetId,
            payloadPreviewJson = record.payloadJson,
            latestRecord = record,
            errorMessage = null
        )
    }

    fun deleteAnalysisRecord(id: Long) {
        viewModelScope.launch {
            runCatching { repo.deleteAgentAnalysisRecord(id) }
                .onSuccess {
                    if (_analysisState.value.latestRecord?.id == id) {
                        val fallback = snapshot.value.analysisHistory.firstOrNull { it.id != id }
                        _analysisState.value = _analysisState.value.copy(
                            latestRecord = fallback,
                            scope = fallback?.scope ?: _analysisState.value.scope,
                            targetTrackerId = fallback?.targetId,
                            payloadPreviewJson = fallback?.payloadJson.orEmpty()
                        )
                    }
                    _toastMessage.tryEmit("已删除分析记录")
                }
        }
    }

    fun clearLatestAnalysis() {
        _analysisState.value = _analysisState.value.copy(latestRecord = null, errorMessage = null)
    }
    // endregion

    // region Settings
    fun toggleHideAmounts() {
        viewModelScope.launch {
            repo.updateSettings { it.copy(hideAmounts = !it.hideAmounts) }
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            runCatching { repo.updateSettings(transform) }
                .onSuccess { _toastMessage.tryEmit("设置已保存") }
                .onFailure { _toastMessage.tryEmit(it.message ?: "保存设置失败") }
        }
    }
    // endregion

    // region Voice & Multi-Action Execution
    fun warmUpOfflineAsr() {
        offlineSpeech.warmUpAsync()
    }

    private val _holdMic = MutableStateFlow(HoldMicState.IDLE)
    val holdMic = _holdMic.asStateFlow()
    private val _holdVoiceProcessing = MutableStateFlow(false)
    val holdVoiceProcessing = _holdVoiceProcessing.asStateFlow()
    private var manualTranscription: Job? = null
    private var voiceExecution: Job? = null

    fun canOpenVoice(): Boolean = _holdMic.value == HoldMicState.IDLE &&
        !_holdVoiceProcessing.value && !_voiceParsing.value &&
        manualTranscription?.isActive != true && voiceExecution?.isActive != true &&
        micState.value.state != OfflineAsrState.TRANSCRIBING

    fun startHoldMicRecording(): Boolean {
        if (!canOpenVoice()) return false
        clearVoiceResult()
        clearTranscribedText()
        _holdMic.value = HoldMicState.RECORDING
        offlineSpeech.startRecording(onAutoStop = ::stopHoldMicAndAutoDispatch)
        return true
    }

    fun armHoldCancellation(armed: Boolean) {
        if (_holdMic.value != HoldMicState.IDLE) {
            _holdMic.value = if (armed) HoldMicState.CANCEL_ARMED else HoldMicState.RECORDING
        }
    }

    fun cancelHoldMic() {
        if (_holdMic.value == HoldMicState.IDLE) return
        _holdMic.value = HoldMicState.IDLE
        offlineSpeech.cancelRecording()
    }

    // UP and the 30s engine callback both run on Main. Claim the session before suspending.
    fun stopHoldMicAndAutoDispatch() {
        when (_holdMic.value) {
            HoldMicState.IDLE -> return
            HoldMicState.CANCEL_ARMED -> return cancelHoldMic()
            HoldMicState.RECORDING -> _holdMic.value = HoldMicState.IDLE
        }
        _holdVoiceProcessing.value = true
        viewModelScope.launch {
            try {
                val text = offlineSpeech.stopAndTranscribe().getOrThrow().trim()
                if (text.isBlank()) {
                    emitNotice("未听清语音内容，请靠近麦克风重试")
                    return@launch
                }
                _lastTranscribedText.value = text
                val result = routeVoice(text, forceCloudAi = false)
                val decision = VoiceAutoDispatchPolicy.evaluate(result)
                when (decision.mode) {
                    VoiceAutoDispatchMode.AUTO_EXECUTE -> {
                        confirmVoiceActions(decision.executableActions, text)
                        clearTranscribedText()
                    }
                    VoiceAutoDispatchMode.REQUIRE_CONFIRMATION,
                    VoiceAutoDispatchMode.OPEN_REVIEW -> {
                        _voiceResult.value = result
                        _uiEvents.emit(UiNavigationEvent.OpenVoiceSheet)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (_lastTranscribedText.value.isNotBlank()) {
                    _uiEvents.emit(UiNavigationEvent.OpenVoiceSheet)
                    emitNotice("指令解析失败，请检查文字后重试")
                } else {
                    emitNotice(error.message ?: "离线语音转写失败，请重试")
                }
            } finally {
                _holdVoiceProcessing.value = false
            }
        }
    }

    fun startOfflineMicRecording() {
        if (!canOpenVoice()) return
        clearVoiceResult()
        offlineSpeech.startRecording(onAutoStop = ::stopOfflineMicAndParse)
    }

    fun stopOfflineMicAndParse() {
        if (!canOpenVoice()) return
        manualTranscription = viewModelScope.launch {
            offlineSpeech.stopAndTranscribe().onSuccess { text ->
                if (text.isBlank()) {
                    emitNotice("未听清语音内容，请靠近麦克风重试")
                } else {
                    _lastTranscribedText.value = text
                    parseVoiceInput(text, forceCloudAi = false)
                }
            }.onFailure { err ->
                emitNotice(err.message ?: "离线语音转写失败，请重试")
            }
        }
    }

    fun cancelOfflineMic() {
        if (manualTranscription?.isActive != true && _holdMic.value == HoldMicState.IDLE &&
            !_holdVoiceProcessing.value) offlineSpeech.cancelRecording()
    }

    fun clearTranscribedText() {
        _lastTranscribedText.value = ""
    }

    private var activeTab = VoiceNavTarget.TODAY

    fun setActiveTab(tab: VoiceNavTarget) {
        activeTab = tab
    }

    private fun currentVoiceContext(): VoiceRoutingContext {
        val snap = snapshot.value
        return VoiceRoutingContext(
            accounts = snap.accounts,
            pendingTodos = snap.todos.filter { !it.isCompleted },
            customTrackers = snap.customTrackers,
            sleepTargetMinutes = snap.settings.sleepTargetMinutes,
            activeTab = activeTab
        )
    }

    private suspend fun routeVoice(transcript: String, forceCloudAi: Boolean): VoiceRouteResult {
        _voiceParsing.value = true
        return try {
            val result = voiceRouter.routeText(
                transcript = transcript,
                config = snapshot.value.settings.voiceApiConfig,
                context = currentVoiceContext(),
                forceCloudAi = forceCloudAi
            )
            result.copy(actions = result.actions.map { action ->
                val request = VoiceRecordCrudEngine.asRecord(action)
                if (request?.isDestructive == true) repo.previewVoiceRecord(request).preview() else action
            })
        } finally {
            _voiceParsing.value = false
        }
    }

    fun parseVoiceInput(transcript: String, forceCloudAi: Boolean = false) {
        if (transcript.isBlank() || _voiceParsing.value || _holdVoiceProcessing.value) return
        viewModelScope.launch {
            try {
                _voiceResult.value = routeVoice(transcript, forceCloudAi)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emitNotice("指令解析失败，请检查文字后重试")
            }
        }
    }

    fun clearVoiceResult() {
        _voiceResult.value = null
    }

    fun confirmVoiceIntent(intent: ParsedVoiceIntent) {
        confirmVoiceActions(listOf(intent))
    }

    fun confirmVoiceActions(actions: List<ParsedVoiceIntent>) {
        if (actions.isEmpty() || voiceExecution?.isActive == true || _holdVoiceProcessing.value) return
        voiceExecution = viewModelScope.launch { confirmVoiceActions(actions, null) }
    }

    private suspend fun confirmVoiceActions(actions: List<ParsedVoiceIntent>, transcript: String?) {
        val executed = mutableListOf<String>()
        val skipped = mutableListOf<String>()

        for (intent in actions) {
            val feedback = runCatching { executeSingleVoiceIntent(intent) }
                .getOrElse { err ->
                    if (err is CancellationException) throw err
                    val vault = intent is ParsedVoiceIntent.CreateVaultEntry ||
                        intent is ParsedVoiceIntent.ManageRecord && intent.module == VoiceNavTarget.VAULT
                    false to if (vault) "密码本操作失败，请检查解锁状态" else (err.message ?: "执行失败")
                }
            if (feedback.first) {
                executed.add(feedback.second)
            } else if (feedback.second.isNotBlank()) {
                skipped.add(feedback.second)
            }
        }

        _voiceResult.value = null

        val finalMsg = when {
            executed.size == 1 && skipped.isEmpty() -> executed.first()
            executed.isNotEmpty() && skipped.isEmpty() -> "已执行 ${executed.size} 项语音指令：${executed.joinToString("；")}"
            executed.isNotEmpty() -> "已执行 ${executed.size} 项，跳过 ${skipped.size} 项（${skipped.first()}）"
            skipped.isNotEmpty() -> skipped.first()
            else -> ""
        }
        if (finalMsg.isBlank()) return
        if (transcript == null) {
            emitNotice(finalMsg)
            return
        }
        // Never echo spoken credentials in a system Toast.
        val privateCommand = Regex("密码|凭证").containsMatchIn(transcript) || actions.any {
            it is ParsedVoiceIntent.CreateVaultEntry ||
                (it is ParsedVoiceIntent.ManageRecord && it.module == VoiceNavTarget.VAULT)
        }
        val summary = if (privateCommand) "密码本指令" else transcript.take(32)
        android.widget.Toast.makeText(app, "「$summary」→ $finalMsg", android.widget.Toast.LENGTH_LONG).show()
    }

    private suspend fun executeSingleVoiceIntent(intent: ParsedVoiceIntent): Pair<Boolean, String> {
        val snap = snapshot.value
        return when (intent) {
            is ParsedVoiceIntent.CreateTodo -> {
                repo.addTodo(
                    title = intent.title,
                    notes = intent.notes,
                    remindAtMillis = intent.remindAtMillis,
                    repeatRule = intent.repeatRule,
                    priority = intent.priority,
                    category = intent.category
                )
                true to "已创建待办：${intent.title}"
            }
            is ParsedVoiceIntent.CompleteTodo -> {
                val target = findTodoByQuery(snap.todos.filter { !it.isCompleted }, intent.queryTitle)
                    ?: return false to "未找到未完成待办：${intent.queryTitle}"
                repo.setTodoCompleted(target.id, true)
                true to "已完成待办：${target.title}"
            }
            is ParsedVoiceIntent.DeleteTodo -> false to "请重新解析并确认删除目标"
            is ParsedVoiceIntent.RescheduleTodo -> {
                val target = findTodoByQuery(snap.todos.filter { !it.isCompleted }, intent.queryTitle)
                    ?: findTodoByQuery(snap.todos, intent.queryTitle)
                    ?: return false to "未找到待办：${intent.queryTitle}"
                repo.rescheduleTodoReminder(target.id, intent.newRemindAtMillis)
                true to "已调整「${target.title}」至 ${Formatters.formatDateTime(intent.newRemindAtMillis)}"
            }
            is ParsedVoiceIntent.CreateTransaction -> {
                val accounts = snap.accounts
                val fromAcct = findAccountByHint(accounts, intent.accountHint) ?: accounts.firstOrNull()
                    ?: return false to "请先在资金页创建一个账户"
                val toAcct = if (intent.type == TransactionType.TRANSFER) {
                    val dest = findAccountByHint(accounts.filter { it.id != fromAcct.id }, intent.toAccountHint)
                        ?: return false to "未匹配到转入账户：${intent.toAccountHint.orEmpty()}"
                    dest
                } else null
                repo.addTransaction(
                    type = intent.type,
                    amountCents = intent.amountCents,
                    category = intent.category,
                    accountId = fromAcct.id,
                    toAccountId = toAcct?.id,
                    note = intent.note
                )
                true to "已入账：${intent.summaryTitle}"
            }
            is ParsedVoiceIntent.DeleteLastTransaction -> false to "请重新解析并确认删除目标"
            is ParsedVoiceIntent.CreateAccount -> {
                val accent = when (intent.type) {
                    AccountType.WECHAT -> 0xFF34A853L
                    AccountType.ALIPAY -> 0xFF007AFFL
                    AccountType.BANK -> 0xFF5856D6L
                    AccountType.CREDIT -> 0xFFFF3B30L
                    AccountType.CASH -> 0xFFFF9500L
                }
                repo.addAccount(intent.name, intent.type, intent.initialBalanceCents, accent)
                true to "已新增账户：${intent.name}"
            }
            is ParsedVoiceIntent.UpdateMonthlyBudget -> {
                repo.updateSettings { it.copy(monthlyBudgetCents = intent.budgetCents) }
                true to "已将月预算设为 ${Formatters.formatCurrency(intent.budgetCents)}"
            }
            is ParsedVoiceIntent.SetHideAmounts -> {
                repo.updateSettings { it.copy(hideAmounts = intent.hide) }
                true to if (intent.hide) "已开启金额隐私打码" else "已恢复显示金额"
            }
            is ParsedVoiceIntent.CreateSleepRecord -> {
                repo.addSleepRecord(
                    bedTimeMillis = intent.bedTimeMillis,
                    wakeTimeMillis = intent.wakeTimeMillis,
                    qualityScore = intent.qualityScore,
                    note = intent.note
                )
                true to "已记录睡眠：${intent.summaryTitle}"
            }
            is ParsedVoiceIntent.ToggleSleepClock -> {
                val active = snap.settings.activeSleepStartMillis != null
                when (intent.actionMode) {
                    SleepClockVoiceAction.START_SLEEP -> {
                        if (active) return false to "当前已在睡眠打卡中"
                        repo.toggleSleepTracking()
                        true to "晚安，已开始记录入睡时间"
                    }
                    SleepClockVoiceAction.WAKE_UP -> {
                        if (!active) return false to "当前尚未开始入睡打卡"
                        val res = repo.toggleSleepTracking()
                        val msg = if (res == SleepClockResult.RECORDED) "早安！已记录本次睡眠" else "本次睡眠不足1分钟已忽略"
                        true to msg
                    }
                    SleepClockVoiceAction.TOGGLE -> {
                        val msg = when (repo.toggleSleepTracking()) {
                            SleepClockResult.STARTED -> "晚安，已开始记录入睡时间"
                            SleepClockResult.RECORDED -> "早安！已记录本次睡眠"
                            SleepClockResult.TOO_SHORT_DISCARDED -> "本次打卡不足 1 分钟，已取消"
                        }
                        true to msg
                    }
                }
            }
            is ParsedVoiceIntent.UpdateSleepTarget -> {
                repo.updateSettings { old ->
                    old.copy(
                        sleepTargetMinutes = intent.targetMinutes.coerceIn(1, 1440),
                        sleepBedtimeGoalMinutes = intent.bedtimeGoalMinutes ?: old.sleepBedtimeGoalMinutes,
                        sleepWakeGoalMinutes = intent.wakeGoalMinutes ?: old.sleepWakeGoalMinutes
                    )
                }
                true to "已更新睡眠目标：${Formatters.formatDurationMinutes(intent.targetMinutes)}"
            }
            is ParsedVoiceIntent.CreateVaultEntry -> {
                repo.addVaultEntry(
                    serviceName = intent.serviceName,
                    username = intent.username,
                    passwordPlain = intent.passwordPlain,
                    category = intent.category
                )
                true to "已加密写入密码本"
            }
            is ParsedVoiceIntent.LockVault -> {
                setVaultUnlocked(false)
                true to "密码本已锁定"
            }
            is ParsedVoiceIntent.CreateCustomTracker -> {
                repo.addCustomTracker(
                    CustomTracker(
                        name = intent.name,
                        description = intent.description,
                        mode = intent.mode,
                        unit = intent.unit,
                        voiceKeywords = intent.voiceKeywords
                    )
                )
                true to "已新建自定义记录表：${intent.name}"
            }
            is ParsedVoiceIntent.LogCustomTracker -> {
                val tracker = findTrackerByHint(snap.customTrackers, intent.trackerHint)
                    ?: return false to "未找到自定义记录表：${intent.trackerHint}"
                val date = intent.occurredDate?.takeIf { runCatching { LocalDate.parse(it) }.isSuccess }
                    ?: LocalDate.now().toString()
                repo.addCustomTrackerEntry(
                    CustomTrackerEntry(
                        trackerId = tracker.id,
                        occurredDate = date,
                        count = intent.count.coerceAtLeast(1),
                        numericValue = intent.numericValue,
                        note = intent.note
                    )
                )
                true to "已记录「${tracker.name}」${intent.count} 次"
            }
            is ParsedVoiceIntent.RunAnalysis -> {
                val tracker = intent.trackerHint?.let { findTrackerByHint(snap.customTrackers, it) }
                if (intent.scope == AnalysisScope.CUSTOM_TRACKER && tracker == null) {
                    return false to "未找到要分析的自定义记录表：${intent.trackerHint.orEmpty()}"
                }
                runAgentAnalysis(intent.scope, tracker?.id)
                true to "正在生成${tracker?.name ?: intent.scope.label}"
            }
            is ParsedVoiceIntent.NavigateTo -> {
                if (intent.targetRoute == VoiceNavTarget.SETTINGS) {
                    _uiEvents.tryEmit(UiNavigationEvent.OpenSettings)
                } else {
                    _uiEvents.tryEmit(UiNavigationEvent.NavigateToTab(intent.targetRoute))
                }
                true to "已跳转到${intent.targetRoute.label}"
            }
            is ParsedVoiceIntent.UpdateTheme -> {
                repo.updateSettings { it.copy(themePreference = intent.preference) }
                true to "已切换主题为${intent.preference.label}"
            }
            is ParsedVoiceIntent.SetButtonSound -> {
                repo.updateSettings { it.copy(buttonSoundEnabled = intent.enabled) }
                true to if (intent.enabled) "已开启按钮轻触音效" else "已关闭按钮音效"
            }
            is ParsedVoiceIntent.ManageRecord -> executeManageRecord(intent)
            is ParsedVoiceIntent.Unrecognized -> false to ""
        }
    }

    private suspend fun executeManageRecord(intent: ParsedVoiceIntent.ManageRecord): Pair<Boolean, String> {
        VoiceRecordCrudEngine.accessError(intent, _vaultUnlocked.value)?.let { return false to it }
        val plan = repo.applyVoiceRecord(intent)
        if (plan.error) return false to plan.message
        if (intent.operation == RecordOperation.SEARCH) {
            _uiEvents.emit(UiNavigationEvent.NavigateToTab(intent.module))
            _uiEvents.emit(UiNavigationEvent.SearchModuleRecords(intent.module, plan.searchText))
        }
        return true to plan.message.replaceFirst("将删除", "已删除")
    }

    private fun findTodoByQuery(todos: List<TodoItem>, query: String): TodoItem? {
        val q = query.trim()
        if (q.isEmpty()) return null
        return todos.firstOrNull { it.title.equals(q, ignoreCase = true) }
            ?: todos.firstOrNull { it.title.contains(q, ignoreCase = true) }
            ?: todos.firstOrNull { q.contains(it.title, ignoreCase = true) }
    }

    private fun findAccountByHint(accounts: List<FinanceAccount>, hint: String?): FinanceAccount? {
        val h = hint?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val normalizedHint = if (h == "银行卡") "储蓄" else h
        return accounts.firstOrNull { it.name.equals(normalizedHint, ignoreCase = true) }
            ?: accounts.firstOrNull { it.name.contains(normalizedHint, ignoreCase = true) || it.type.label.contains(normalizedHint, ignoreCase = true) }
    }

    private fun findTrackerByHint(trackers: List<CustomTracker>, hint: String): CustomTracker? {
        val h = hint.trim()
        if (h.isEmpty()) return null
        return trackers.firstOrNull { it.name.equals(h, ignoreCase = true) }
            ?: trackers.firstOrNull { tracker -> tracker.aliases.any { it.equals(h, ignoreCase = true) } }
            ?: trackers.firstOrNull { tracker -> tracker.aliases.any { h.contains(it, true) || it.contains(h, true) } }
    }

    fun emitNotice(message: String) {
        _toastMessage.tryEmit(message)
    }
    // endregion

    // region Finance Report Export & AI Import
    fun buildProprietaryFinanceReport(scope: ReportExportScope): ExportedFinanceReport {
        val snap = snapshot.value
        return ZelifeFinanceReportCodec.exportReport(
            accounts = snap.accounts,
            transactions = snap.transactions,
            monthlyBudgetCents = snap.settings.monthlyBudgetCents,
            scope = scope
        )
    }

    private var importJob: Job? = null
    private var committingImport = false

    fun analyzeFinanceReport(rawContent: String, preferAi: Boolean = false) {
        clearImportAnalysis()
        _importAnalyzing.value = true
        importJob = viewModelScope.launch {
            try {
                val snap = snapshot.value
                val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    reportImporter.analyze(rawContent = rawContent, accounts = snap.accounts,
                        existingTransactions = snap.transactions, voiceApiConfig = snap.settings.voiceApiConfig,
                        preferAi = preferAi)
                }
                coroutineContext.ensureActive()
                _importAnalysis.value = result
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                coroutineContext.ensureActive()
                emitNotice("财报解析失败，请检查文件格式后重试")
            } finally {
                if (coroutineContext[Job]?.isActive == true) _importAnalyzing.value = false
            }
        }
    }

    fun applyImportQuickFix(
        fallbackAccountId: Long? = null,
        fillMissingDateNow: Boolean = false,
        fallbackType: TransactionType? = null
    ) {
        val current = _importAnalysis.value ?: return
        val updated = reportImporter.applyQuickFixes(
            analysis = current,
            fallbackAccountId = fallbackAccountId,
            fallbackDateMillis = if (fillMissingDateNow) System.currentTimeMillis() else null,
            fallbackType = fallbackType
        )
        _importAnalysis.value = updated
    }

    fun toggleImportDraftSelected(draftId: Int) {
        val current = _importAnalysis.value ?: return
        _importAnalysis.value = current.copy(
            drafts = current.drafts.map { d ->
                if (d.draftId == draftId) d.copy(selected = !d.selected) else d
            }
        )
    }

    fun clearImportAnalysis() {
        importJob?.cancel()
        _importAnalyzing.value = false
        _importAnalysis.value = null
    }

    fun commitImportedReport() {
        if (committingImport || _importAnalyzing.value) return
        val analysis = _importAnalysis.value ?: return
        val now = System.currentTimeMillis()
        val readyTransactions = analysis.drafts
            .filter { it.selected && !it.isBlocking }
            .mapNotNull { d ->
                val type = d.type ?: return@mapNotNull null
                val amount = d.amountCents?.takeIf { it > 0L } ?: return@mapNotNull null
                val acctId = d.matchedAccountId ?: return@mapNotNull null
                if (type == TransactionType.TRANSFER && (d.matchedToAccountId == null || d.matchedToAccountId == acctId)) {
                    return@mapNotNull null
                }
                FinanceTransaction(
                    type = type,
                    amountCents = amount,
                    category = d.category?.takeIf { it.isNotBlank() } ?: if (type == TransactionType.INCOME) "其他收入" else "日常",
                    accountId = acctId,
                    toAccountId = d.matchedToAccountId,
                    note = d.note,
                    occurredAtMillis = d.occurredAtMillis ?: now
                )
            }

        if (readyTransactions.isEmpty()) {
            _toastMessage.tryEmit("当前没有信息完整的已选记录，请先根据反馈补齐缺失字段")
            return
        }

        committingImport = true
        viewModelScope.launch {
            try {
                val count = repo.addTransactionsBatch(readyTransactions)
                if (_importAnalysis.value === analysis) {
                    _importAnalysis.value = null
                    _uiEvents.emit(UiNavigationEvent.CloseImport)
                }
                val skipped = analysis.drafts.count { it.selected && it.isBlocking }
                emitNotice("已入账 $count 条" + if (skipped == 0) "" else "，跳过 $skipped 条信息不完整的记录")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emitNotice("未能确认导入结果，请核对流水和账户后再试")
            } finally {
                committingImport = false
            }
        }
    }
    // endregion
}
