package com.lifebutler.android.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lifebutler.android.LifeButlerApp
import com.lifebutler.android.data.db.LifeDashboardSnapshot
import com.lifebutler.android.data.model.*
import com.lifebutler.android.voice.ParsedVoiceIntent
import com.lifebutler.android.voice.VoiceRouteResult
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class LifeButlerViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as LifeButlerApp
    private val repo = app.repository
    private val voiceRouter = app.voiceRouter

    val snapshot: StateFlow<LifeDashboardSnapshot> = repo.snapshot

    private val _vaultUnlocked = MutableStateFlow(false)
    val vaultUnlocked: StateFlow<Boolean> = _vaultUnlocked.asStateFlow()

    private val _voiceParsing = MutableStateFlow(false)
    val voiceParsing: StateFlow<Boolean> = _voiceParsing.asStateFlow()

    private val _voiceResult = MutableStateFlow<VoiceRouteResult?>(null)
    val voiceResult: StateFlow<VoiceRouteResult?> = _voiceResult.asStateFlow()

    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastMessage: SharedFlow<String> = _toastMessage.asSharedFlow()

    fun refresh() {
        viewModelScope.launch { repo.refreshAll() }
    }

    fun setVaultUnlocked(unlocked: Boolean) {
        _vaultUnlocked.value = unlocked
        viewModelScope.launch { repo.setVaultUnlocked(unlocked) }
    }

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

    fun addAccount(name: String, type: AccountType, initialYuan: Double, accentHex: Long) {
        if (name.isBlank()) return
        val cents = Formatters.yuanToCents(initialYuan)
        viewModelScope.launch {
            repo.addAccount(name, type, cents, accentHex)
            _toastMessage.tryEmit("已新增账户：$name")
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
            repo.addTransaction(type, cents, category, accountId, toAccountId, note)
            _toastMessage.tryEmit("已记录 ${type.label} ${Formatters.formatCurrency(cents)}")
        }
    }

    fun deleteTransaction(txId: Long) {
        viewModelScope.launch {
            repo.deleteTransaction(txId)
            _toastMessage.tryEmit("已撤销记录并回滚余额")
        }
    }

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
            repo.addVaultEntry(serviceName, username, passwordPlain, website, notes, category)
            _toastMessage.tryEmit("已使用硬件 Keystore AES-256 加密保存")
        }
    }

    fun deleteVaultEntry(id: Long) {
        viewModelScope.launch {
            repo.deleteVaultEntry(id)
            _toastMessage.tryEmit("已删除密码条目")
        }
    }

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

    fun deleteSleepRecord(id: Long) {
        viewModelScope.launch {
            repo.deleteSleepRecord(id)
            _toastMessage.tryEmit("已删除睡眠记录")
        }
    }

    fun toggleHideAmounts() {
        viewModelScope.launch {
            repo.updateSettings { it.copy(hideAmounts = !it.hideAmounts) }
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            repo.updateSettings(transform)
            _toastMessage.tryEmit("设置已保存")
        }
    }

    fun parseVoiceInput(transcript: String) {
        if (transcript.isBlank()) return
        viewModelScope.launch {
            _voiceParsing.value = true
            val config = snapshot.value.settings.voiceApiConfig
            val result = voiceRouter.routeText(transcript, config)
            _voiceResult.value = result
            _voiceParsing.value = false
        }
    }

    fun clearVoiceResult() {
        _voiceResult.value = null
    }

    fun confirmVoiceIntent(intent: ParsedVoiceIntent) {
        viewModelScope.launch {
            when (intent) {
                is ParsedVoiceIntent.CreateTodo -> {
                    repo.addTodo(
                        title = intent.title,
                        notes = intent.notes,
                        remindAtMillis = intent.remindAtMillis,
                        repeatRule = intent.repeatRule,
                        priority = intent.priority,
                        category = intent.category
                    )
                    _toastMessage.tryEmit("语音指令已落地：${intent.summaryTitle}")
                }
                is ParsedVoiceIntent.CreateTransaction -> {
                    val accounts = snapshot.value.accounts
                    val matched = intent.accountHint?.let { hint ->
                        accounts.firstOrNull { it.name.contains(hint) || it.type.label.contains(hint) }
                    } ?: accounts.firstOrNull()
                    if (matched != null) {
                        repo.addTransaction(
                            type = intent.type,
                            amountCents = intent.amountCents,
                            category = intent.category,
                            accountId = matched.id,
                            note = intent.note
                        )
                        _toastMessage.tryEmit("语音记账已入账：${intent.summaryTitle}")
                    } else {
                        _toastMessage.tryEmit("请先在资金页创建一个账户")
                    }
                }
                is ParsedVoiceIntent.CreateVaultEntry -> {
                    repo.addVaultEntry(
                        serviceName = intent.serviceName,
                        username = intent.username,
                        passwordPlain = intent.passwordPlain,
                        category = intent.category
                    )
                    _toastMessage.tryEmit("已加密写入密码本：${intent.serviceName}")
                }
                is ParsedVoiceIntent.CreateSleepRecord -> {
                    repo.addSleepRecord(
                        bedTimeMillis = intent.bedTimeMillis,
                        wakeTimeMillis = intent.wakeTimeMillis,
                        qualityScore = intent.qualityScore,
                        note = intent.note
                    )
                    _toastMessage.tryEmit("已记录睡眠：${intent.summaryTitle}")
                }
                is ParsedVoiceIntent.Unrecognized -> Unit
            }
            _voiceResult.value = null
        }
    }

    fun emitNotice(message: String) {
        _toastMessage.tryEmit(message)
    }
}
