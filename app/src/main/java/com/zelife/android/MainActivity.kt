package com.zelife.android

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zelife.android.finance.ExportedFinanceReport
import com.zelife.android.reminder.ExactReminderScheduler
import com.zelife.android.ui.LifeButlerViewModel
import com.zelife.android.ui.components.AppTab
import com.zelife.android.ui.components.AppleFloatingNavBar
import com.zelife.android.ui.screens.*
import com.zelife.android.ui.theme.AppleTheme
import com.zelife.android.ui.theme.LifeButlerTheme
import com.zelife.android.voice.OfflineAsrState
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.Locale

class MainActivity : FragmentActivity() {

    private val viewModel: LifeButlerViewModel by viewModels()

    private var exactAlarmGrantedState by mutableStateOf(true)
    private var voiceTranscriptState by mutableStateOf("")
    private var showVoiceSheetState by mutableStateOf(false)
    private var importRawTextState by mutableStateOf("")
    private var showImportSheetState by mutableStateOf(false)
    private var showExportDialogState by mutableStateOf(false)
    private var pendingExportReport: ExportedFinanceReport? = null

    private val openReportLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        runCatching {
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
            decodeReportBytes(bytes)
        }.onSuccess { text ->
            importRawTextState = text
            showImportSheetState = true
            val aiEnabled = viewModel.snapshot.value.settings.voiceApiConfig.enabled
            viewModel.analyzeFinanceReport(text, preferAi = aiEnabled)
        }.onFailure { err ->
            viewModel.emitNotice("读取财报文件失败：${err.message ?: "请检查文件格式"}")
        }
    }

    private val createReportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val report = pendingExportReport ?: return@registerForActivityResult
        pendingExportReport = null
        if (uri == null) return@registerForActivityResult
        runCatching {
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(report.jsonContent.toByteArray(StandardCharsets.UTF_8))
                out.flush()
            }
        }.onSuccess {
            viewModel.emitNotice("已导出专有财报：${report.fileName}（${report.recordCount} 条）")
        }.onFailure { err ->
            viewModel.emitNotice("保存专有报表失败：${err.message ?: "请重试"}")
        }
    }

    private val audioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startOfflineMicRecording()
        } else {
            viewModel.emitNotice("未授予麦克风权限，请在系统设置中允许 zelife 使用麦克风")
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            viewModel.emitNotice("未授予通知权限，提醒可能无法弹窗显示")
        }
    }

    private val speechRecognizerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
        val spoken = matches?.firstOrNull().orEmpty()
        if (spoken.isNotBlank()) {
            voiceTranscriptState = spoken
            showVoiceSheetState = true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()
        exactAlarmGrantedState = ExactReminderScheduler.canScheduleExactAlarms(this)

        setContent {
            val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
            val vaultUnlocked by viewModel.vaultUnlocked.collectAsStateWithLifecycle()
            val voiceParsing by viewModel.voiceParsing.collectAsStateWithLifecycle()
            val voiceResult by viewModel.voiceResult.collectAsStateWithLifecycle()
            val micState by viewModel.micState.collectAsStateWithLifecycle()
            val lastTranscribedText by viewModel.lastTranscribedText.collectAsStateWithLifecycle()
            val importAnalyzing by viewModel.importAnalyzing.collectAsStateWithLifecycle()
            val importAnalysis by viewModel.importAnalysis.collectAsStateWithLifecycle()

            var selectedTab by remember { mutableStateOf(AppTab.TODAY) }
            var showSettings by remember { mutableStateOf(false) }
            val snackbarHostState = remember { SnackbarHostState() }

            LaunchedEffect(Unit) {
                viewModel.toastMessage.collect { msg ->
                    snackbarHostState.showSnackbar(msg)
                }
            }

            LifeButlerTheme(preference = snapshot.settings.themePreference) {
                val c = AppleTheme.colors
                Scaffold(
                    containerColor = c.background,
                    snackbarHost = {
                        SnackbarHost(
                            hostState = snackbarHostState,
                            modifier = Modifier.padding(bottom = 86.dp)
                        ) { data ->
                            Snackbar(
                                snackbarData = data,
                                shape = RoundedCornerShape(18.dp),
                                containerColor = c.textPrimary,
                                contentColor = c.card
                            )
                        }
                    }
                ) { _ ->
                    Box(modifier = Modifier.fillMaxSize()) {
                        when (selectedTab) {
                            AppTab.TODAY -> DashboardScreen(
                                snapshot = snapshot,
                                exactAlarmGranted = exactAlarmGrantedState,
                                onRequestExactAlarm = { openExactAlarmSettings() },
                                onNavigateTab = { selectedTab = it },
                                onToggleTodo = { viewModel.toggleTodo(it) },
                                onOpenSettings = { showSettings = true },
                                onOpenVoice = {
                                    voiceTranscriptState = ""
                                    viewModel.clearTranscribedText()
                                    viewModel.clearVoiceResult()
                                    viewModel.warmUpOfflineAsr()
                                    showVoiceSheetState = true
                                },
                                onToggleHideAmounts = { viewModel.toggleHideAmounts() }
                            )

                            AppTab.TODO -> TodoScreen(
                                todos = snapshot.todos,
                                exactAlarmGranted = exactAlarmGrantedState,
                                onRequestExactAlarm = { openExactAlarmSettings() },
                                onAddTodo = { t, n, r, rep, p, cat ->
                                    viewModel.addTodo(t, n, r, rep, p, cat)
                                },
                                onToggleTodo = { viewModel.toggleTodo(it) },
                                onDeleteTodo = { viewModel.deleteTodo(it) }
                            )

                            AppTab.FINANCE -> FinanceScreen(
                                accounts = snapshot.accounts,
                                transactions = snapshot.transactions,
                                summary = snapshot.financeSummary,
                                hideAmounts = snapshot.settings.hideAmounts,
                                onToggleHideAmounts = { viewModel.toggleHideAmounts() },
                                onAddTransaction = { type, yuan, cat, acct, toAcct, note ->
                                    viewModel.addTransaction(type, yuan, cat, acct, toAcct, note)
                                },
                                onDeleteTransaction = { viewModel.deleteTransaction(it) },
                                onAddAccount = { name, type, yuan, hex ->
                                    viewModel.addAccount(name, type, yuan, hex)
                                },
                                onOpenImportReport = {
                                    importRawTextState = ""
                                    viewModel.clearImportAnalysis()
                                    showImportSheetState = true
                                },
                                onOpenExportReport = {
                                    showExportDialogState = true
                                }
                            )

                            AppTab.VAULT -> VaultScreen(
                                entries = snapshot.vaultEntries,
                                unlocked = vaultUnlocked,
                                onRequestUnlock = { authenticateVault() },
                                onLockVault = {
                                    viewModel.setVaultUnlocked(false)
                                    viewModel.emitNotice("密码本已重新锁定")
                                },
                                onAddEntry = { s, u, p, w, n, cat ->
                                    viewModel.addVaultEntry(s, u, p, w, n, cat)
                                },
                                onDeleteEntry = { viewModel.deleteVaultEntry(it) },
                                onNotice = { viewModel.emitNotice(it) }
                            )

                            AppTab.SLEEP -> SleepScreen(
                                records = snapshot.sleepRecords,
                                summary = snapshot.sleepSummary,
                                activeSleepStartMillis = snapshot.settings.activeSleepStartMillis,
                                onToggleSleepClock = { viewModel.toggleSleepClock() },
                                onAddSleepRecord = { bed, wake, q, note ->
                                    viewModel.addSleepRecord(bed, wake, q, note)
                                },
                                onDeleteSleepRecord = { viewModel.deleteSleepRecord(it) }
                            )
                        }

                        AppleFloatingNavBar(
                            selectedTab = selectedTab,
                            onSelectTab = { selectedTab = it },
                            onVoiceClick = {
                                voiceTranscriptState = ""
                                viewModel.clearTranscribedText()
                                viewModel.clearVoiceResult()
                                viewModel.warmUpOfflineAsr()
                                showVoiceSheetState = true
                            },
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }
                }

                if (showVoiceSheetState) {
                    val activeTranscript = lastTranscribedText.ifBlank { voiceTranscriptState }
                    VoiceCommandBottomSheet(
                        initialTranscript = activeTranscript,
                        micState = micState,
                        parsing = voiceParsing,
                        result = voiceResult,
                        cloudEnabled = snapshot.settings.voiceApiConfig.enabled,
                        onDismiss = {
                            viewModel.cancelOfflineMic()
                            showVoiceSheetState = false
                        },
                        onToggleMicRecording = { toggleHardwareMicRecording() },
                        onParseText = { text, forceAi -> viewModel.parseVoiceInput(text, forceAi) },
                        onConfirmIntent = { viewModel.confirmVoiceIntent(it) }
                    )
                }

                if (showSettings) {
                    SettingsDialog(
                        settings = snapshot.settings,
                        exactAlarmGranted = exactAlarmGrantedState,
                        onRequestExactAlarm = { openExactAlarmSettings() },
                        onDismiss = { showSettings = false },
                        onSave = { updated ->
                            viewModel.updateSettings { updated }
                            showSettings = false
                        }
                    )
                }

                if (showImportSheetState) {
                    FinanceImportBottomSheet(
                        initialRawText = importRawTextState,
                        accounts = snapshot.accounts,
                        aiApiEnabled = snapshot.settings.voiceApiConfig.enabled,
                        analyzing = importAnalyzing,
                        analysis = importAnalysis,
                        onDismiss = { showImportSheetState = false },
                        onPickReportFile = {
                            openReportLauncher.launch(arrayOf("application/json", "text/*", "application/octet-stream", "*/*"))
                        },
                        onAnalyze = { raw, preferAi ->
                            viewModel.analyzeFinanceReport(raw, preferAi)
                        },
                        onApplyQuickFix = { acctId, fillDate, fallbackType ->
                            viewModel.applyImportQuickFix(acctId, fillDate, fallbackType)
                        },
                        onToggleDraft = { draftId -> viewModel.toggleImportDraftSelected(draftId) },
                        onCommitImport = { viewModel.commitImportedReport() }
                    )
                }

                if (showExportDialogState) {
                    FinanceExportDialog(
                        buildReport = { scope -> viewModel.buildProprietaryFinanceReport(scope) },
                        onDismiss = { showExportDialogState = false },
                        onExportFile = { report ->
                            pendingExportReport = report
                            createReportLauncher.launch(report.fileName)
                        }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        exactAlarmGrantedState = ExactReminderScheduler.canScheduleExactAlarms(this)
        viewModel.refresh()
    }

    override fun onStop() {
        super.onStop()
        // Auto-lock encrypted password vault whenever the app moves to background
        if (!isChangingConfigurations) {
            viewModel.setVaultUnlocked(false)
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun openExactAlarmSettings() {
        val intent = ExactReminderScheduler.exactAlarmSettingsIntent(this) ?: return
        runCatching { startActivity(intent) }.onFailure {
            viewModel.emitNotice("请在系统设置中为「zelife」开启闹钟与提醒权限")
        }
    }

    private fun authenticateVault() {
        val biometricManager = BiometricManager.from(this)
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL

        val canAuth = biometricManager.canAuthenticate(authenticators)
        if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
            // Device has no lock screen / biometric configured
            viewModel.setVaultUnlocked(true)
            viewModel.emitNotice("设备未配置生物识别/锁屏密码，已临时解锁（建议开启系统锁屏）")
            return
        }

        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    viewModel.setVaultUnlocked(true)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    viewModel.emitNotice("验证未完成：$errString")
                }
            }
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("解锁 zelife 密码本")
            .setSubtitle("通过指纹、面容或系统锁屏凭据验证身份")
            .setAllowedAuthenticators(authenticators)
            .build()

        prompt.authenticate(promptInfo)
    }

    private fun toggleHardwareMicRecording() {
        val currentState = viewModel.micState.value.state
        if (currentState == OfflineAsrState.RECORDING) {
            viewModel.stopOfflineMicAndParse()
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.startOfflineMicRecording()
        } else {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun launchSystemVoiceInput() {
        toggleHardwareMicRecording()
    }

    private fun decodeReportBytes(bytes: ByteArray): String {
        val utf8 = String(bytes, StandardCharsets.UTF_8)
        // Domestic Alipay/WeChat CSV exports sometimes use GB18030/GBK; fall back cleanly if replacement chars appear
        return if (utf8.contains('\uFFFD')) {
            runCatching { String(bytes, Charset.forName("GB18030")) }.getOrDefault(utf8)
        } else {
            utf8
        }
    }
}
