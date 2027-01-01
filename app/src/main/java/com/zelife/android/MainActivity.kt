package com.zelife.android

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zelife.android.data.model.AnalysisScope
import com.zelife.android.data.model.CustomTrackerEntry
import com.zelife.android.finance.ExportedFinanceReport
import com.zelife.android.reminder.ExactReminderScheduler
import com.zelife.android.ui.HoldMicState
import com.zelife.android.ui.LifeButlerViewModel
import com.zelife.android.ui.UiNavigationEvent
import com.zelife.android.ui.components.*
import com.zelife.android.ui.screens.*
import com.zelife.android.ui.sound.LocalZineSound
import com.zelife.android.ui.sound.ZineSoundEngine
import com.zelife.android.ui.theme.ZineMetrics
import com.zelife.android.ui.theme.ZineTheme
import com.zelife.android.voice.OfflineAsrState
import com.zelife.android.voice.VoiceNavTarget
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.time.LocalDate

class MainActivity : FragmentActivity() {

    private val viewModel: LifeButlerViewModel by viewModels()
    private lateinit var soundEngine: ZineSoundEngine

    private var exactAlarmGrantedState by mutableStateOf(true)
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
            viewModel.clearImportAnalysis()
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
            if (showVoiceSheetState) viewModel.startOfflineMicRecording()
        } else {
            viewModel.emitNotice("未授予麦克风权限，请在系统设置中允许 zelife 使用麦克风")
        }
    }

    private val holdAudioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        // The permission dialog interrupts the original pointer sequence.
        viewModel.emitNotice(
            if (granted) "已允许使用麦克风，请重新长按说话"
            else "长按说话需要麦克风权限，可在系统设置中开启，或点按输入文字"
        )
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            viewModel.emitNotice("未授予通知权限，提醒可能无法弹窗显示")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        soundEngine = ZineSoundEngine(this)
        viewModel.warmUpOfflineAsr()
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()
        exactAlarmGrantedState = ExactReminderScheduler.canScheduleExactAlarms(this)

        setContent {
            val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
            val financePeriod by viewModel.financePeriod.collectAsStateWithLifecycle()
            val financeAnalytics by viewModel.financeAnalytics.collectAsStateWithLifecycle()
            val sleepWindowDays by viewModel.sleepWindowDays.collectAsStateWithLifecycle()
            val sleepAnalytics by viewModel.sleepAnalytics.collectAsStateWithLifecycle()
            val analysisState by viewModel.analysisState.collectAsStateWithLifecycle()
            val vaultUnlocked by viewModel.vaultUnlocked.collectAsStateWithLifecycle()
            val voiceParsing by viewModel.voiceParsing.collectAsStateWithLifecycle()
            val voiceResult by viewModel.voiceResult.collectAsStateWithLifecycle()
            val micState by viewModel.micState.collectAsStateWithLifecycle()
            val holdMic by viewModel.holdMic.collectAsStateWithLifecycle()
            val holdProcessing by viewModel.holdVoiceProcessing.collectAsStateWithLifecycle()
            val lastTranscribedText by viewModel.lastTranscribedText.collectAsStateWithLifecycle()
            val importAnalyzing by viewModel.importAnalyzing.collectAsStateWithLifecycle()
            val importAnalysis by viewModel.importAnalysis.collectAsStateWithLifecycle()

            var selectedTab by remember { mutableStateOf(AppTab.TODAY) }
            LaunchedEffect(selectedTab) {
                viewModel.setActiveTab(VoiceNavTarget.valueOf(selectedTab.name))
            }
            var showSettings by remember { mutableStateOf(false) }
            var showAnalysisSheet by remember { mutableStateOf(false) }
            var todoSearchQuery by remember { mutableStateOf("") }
            var todoSearchNonce by remember { mutableIntStateOf(0) }
            var financeSearchQuery by remember { mutableStateOf("") }
            var financeSearchNonce by remember { mutableIntStateOf(0) }
            var vaultSearchQuery by remember { mutableStateOf("") }
            var vaultSearchNonce by remember { mutableIntStateOf(0) }
            val snackbarHostState = remember { SnackbarHostState() }
            val transitionController = rememberPixelGridTransitionController()
            val reducedMotion = isSystemReducedMotion()

            LaunchedEffect(snapshot.settings.buttonSoundEnabled, snapshot.settings.buttonSoundVolume) {
                soundEngine.updatePreferences(
                    enabled = snapshot.settings.buttonSoundEnabled,
                    volume = snapshot.settings.buttonSoundVolume
                )
            }

            fun openVoiceEditor() {
                if (!viewModel.canOpenVoice()) return
                viewModel.clearTranscribedText()
                viewModel.clearVoiceResult()
                showVoiceSheetState = true
            }

            LaunchedEffect(micState.state) {
                if (micState.state == OfflineAsrState.ERROR && viewModel.holdMic.value != HoldMicState.IDLE) {
                    viewModel.cancelHoldMic()
                    viewModel.emitNotice(micState.statusMessage)
                }
            }

            fun switchTab(target: AppTab) {
                if (target == selectedTab) return
                transitionController.transition(
                    enabled = snapshot.settings.pixelTransitionEnabled,
                    reduceMotion = reducedMotion,
                    onSwap = { selectedTab = target }
                )
            }

            LaunchedEffect(Unit) {
                viewModel.toastMessage.collect { msg ->
                    snackbarHostState.showSnackbar(msg)
                }
            }

            LaunchedEffect(Unit) {
                viewModel.uiEvents.collect { event ->
                    when (event) {
                        UiNavigationEvent.CloseImport -> showImportSheetState = false
                        UiNavigationEvent.OpenVoiceSheet -> showVoiceSheetState = true
                        UiNavigationEvent.OpenSettings -> showSettings = true
                        is UiNavigationEvent.NavigateToTab -> when (event.target) {
                            VoiceNavTarget.TODAY -> switchTab(AppTab.TODAY)
                            VoiceNavTarget.TODO -> switchTab(AppTab.TODO)
                            VoiceNavTarget.FINANCE -> switchTab(AppTab.FINANCE)
                            VoiceNavTarget.SLEEP -> switchTab(AppTab.SLEEP)
                            VoiceNavTarget.TRACKERS -> switchTab(AppTab.TRACKERS)
                            VoiceNavTarget.VAULT -> switchTab(AppTab.VAULT)
                            VoiceNavTarget.SETTINGS -> showSettings = true
                        }
                        is UiNavigationEvent.OpenAnalysisResult -> {
                            showAnalysisSheet = true
                        }
                        is UiNavigationEvent.SearchModuleRecords -> {
                            when (event.module) {
                                VoiceNavTarget.TODO -> {
                                    todoSearchQuery = event.query
                                    todoSearchNonce++
                                    switchTab(AppTab.TODO)
                                }
                                VoiceNavTarget.FINANCE -> {
                                    financeSearchQuery = event.query
                                    financeSearchNonce++
                                    switchTab(AppTab.FINANCE)
                                }
                                VoiceNavTarget.VAULT -> {
                                    vaultSearchQuery = event.query
                                    vaultSearchNonce++
                                    switchTab(AppTab.VAULT)
                                }
                                else -> Unit
                            }
                        }
                    }
                }
            }

            CompositionLocalProvider(LocalZineSound provides soundEngine) {
                ZineTheme(preference = snapshot.settings.themePreference) {
                    val c = ZineTheme.colors
                    Box(modifier = Modifier.fillMaxSize()) {
                        ZineMangaBackdrop()

                        Scaffold(
                            containerColor = Color.Transparent,
                            contentWindowInsets = WindowInsets(0, 0, 0, 0),
                            snackbarHost = {
                                SnackbarHost(
                                    hostState = snackbarHostState,
                                    modifier = Modifier.padding(bottom = 92.dp, start = 12.dp, end = 12.dp)
                                ) { data ->
                                    Snackbar(
                                        snackbarData = data,
                                        shape = RectangleShape,
                                        containerColor = c.textPrimary,
                                        contentColor = c.surface,
                                        modifier = Modifier.border(ZineMetrics.BorderWidth, c.inkBorder)
                                    )
                                }
                            }
                        ) { innerPadding ->
                            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                                when (selectedTab) {
                                    AppTab.TODAY -> DashboardScreen(
                                        snapshot = snapshot,
                                        financeAnalytics = financeAnalytics,
                                        sleepAnalytics = sleepAnalytics,
                                        exactAlarmGranted = exactAlarmGrantedState,
                                        onRequestExactAlarm = { openExactAlarmSettings() },
                                        onNavigateTab = { switchTab(it) },
                                        onToggleTodo = { viewModel.toggleTodo(it) },
                                        onQuickLogTracker = { tracker ->
                                            viewModel.addCustomTrackerEntry(
                                                CustomTrackerEntry(
                                                    trackerId = tracker.id,
                                                    occurredDate = LocalDate.now().toString(),
                                                    count = 1
                                                )
                                            )
                                        },
                                        onRunLifeOverviewAnalysis = {
                                            showAnalysisSheet = true
                                            viewModel.runAgentAnalysis(AnalysisScope.LIFE_OVERVIEW)
                                        },
                                        onOpenSettings = { showSettings = true },
                                        onOpenVoice = ::openVoiceEditor,
                                        onToggleHideAmounts = { viewModel.toggleHideAmounts() }
                                    )

                                    AppTab.TODO -> TodoScreen(
                                        todos = snapshot.todos,
                                        initialSearchQuery = todoSearchQuery,
                                        searchNonce = todoSearchNonce,
                                        exactAlarmGranted = exactAlarmGrantedState,
                                        onRequestExactAlarm = { openExactAlarmSettings() },
                                        onAddTodo = { t, n, r, rep, p, cat ->
                                            viewModel.addTodo(t, n, r, rep, p, cat)
                                        },
                                        onUpdateTodo = { viewModel.updateTodo(it) },
                                        onRescheduleTodo = { id, ms -> viewModel.rescheduleTodo(id, ms) },
                                        onToggleTodo = { viewModel.toggleTodo(it) },
                                        onDeleteTodo = { viewModel.deleteTodo(it) },
                                        onOpenVault = { switchTab(AppTab.VAULT) }
                                    )

                                    AppTab.FINANCE -> FinanceScreen(
                                        accounts = snapshot.accounts,
                                        transactions = snapshot.transactions,
                                        summary = snapshot.financeSummary,
                                        analytics = financeAnalytics,
                                        selectedPeriod = financePeriod,
                                        initialSearchQuery = financeSearchQuery,
                                        searchNonce = financeSearchNonce,
                                        hideAmounts = snapshot.settings.hideAmounts,
                                        onSelectPeriod = { viewModel.setFinancePeriod(it) },
                                        onToggleHideAmounts = { viewModel.toggleHideAmounts() },
                                        onUpdateMonthlyBudget = { cents ->
                                            viewModel.updateSettings { it.copy(monthlyBudgetCents = cents) }
                                        },
                                        onAddTransaction = { type, yuan, cat, acct, toAcct, note ->
                                            viewModel.addTransaction(type, yuan, cat, acct, toAcct, note)
                                        },
                                        onUpdateTransaction = { viewModel.updateTransaction(it) },
                                        onDeleteTransaction = { viewModel.deleteTransaction(it) },
                                        onAddAccount = { name, type, yuan, hex ->
                                            viewModel.addAccount(name, type, yuan, hex)
                                        },
                                        onUpdateAccount = { viewModel.updateAccount(it) },
                                        onDeleteAccount = { viewModel.deleteAccount(it) },
                                        onRunFinanceAnalysis = {
                                            showAnalysisSheet = true
                                            viewModel.runAgentAnalysis(AnalysisScope.FINANCE)
                                        },
                                        onOpenImportReport = {
                                            importRawTextState = ""
                                            viewModel.clearImportAnalysis()
                                            showImportSheetState = true
                                        },
                                        onOpenExportReport = {
                                            showExportDialogState = true
                                        },
                                        onOpenVault = { switchTab(AppTab.VAULT) }
                                    )

                                    AppTab.SLEEP -> SleepScreen(
                                        records = snapshot.sleepRecords,
                                        analytics = sleepAnalytics,
                                        selectedWindowDays = sleepWindowDays,
                                        settings = snapshot.settings,
                                        onSelectWindowDays = { viewModel.setSleepWindowDays(it) },
                                        onToggleSleepClock = { viewModel.toggleSleepClock() },
                                        onAddSleepRecord = { bed, wake, q, note ->
                                            viewModel.addSleepRecord(bed, wake, q, note)
                                        },
                                        onUpdateSleepRecord = { viewModel.updateSleepRecord(it) },
                                        onDeleteSleepRecord = { viewModel.deleteSleepRecord(it) },
                                        onUpdateSleepConfig = { target, bedtime, wake, reminder ->
                                            viewModel.updateSettings {
                                                it.copy(
                                                    sleepTargetMinutes = target,
                                                    sleepBedtimeGoalMinutes = bedtime,
                                                    sleepWakeGoalMinutes = wake,
                                                    sleepBedtimeReminderEnabled = reminder
                                                )
                                            }
                                        },
                                        onRunSleepAnalysis = {
                                            showAnalysisSheet = true
                                            viewModel.runAgentAnalysis(AnalysisScope.SLEEP)
                                        },
                                        onOpenVault = { switchTab(AppTab.VAULT) }
                                    )

                                    AppTab.TRACKERS -> CustomTrackersScreen(
                                        trackers = snapshot.customTrackers,
                                        entries = snapshot.customTrackerEntries,
                                        analyticsMap = snapshot.trackerAnalyticsMap,
                                        onAddTracker = { viewModel.addCustomTracker(it) },
                                        onUpdateTracker = { viewModel.updateCustomTracker(it) },
                                        onDeleteTracker = { viewModel.deleteCustomTracker(it) },
                                        onAddEntry = { viewModel.addCustomTrackerEntry(it) },
                                        onUpdateEntry = { viewModel.updateCustomTrackerEntry(it) },
                                        onDeleteEntry = { viewModel.deleteCustomTrackerEntry(it) },
                                        onPreviewTrackerPayload = { id ->
                                            viewModel.previewAnalysisPayload(AnalysisScope.CUSTOM_TRACKER, id)
                                        },
                                        onRunTrackerAnalysis = { id ->
                                            showAnalysisSheet = true
                                            viewModel.runAgentAnalysis(AnalysisScope.CUSTOM_TRACKER, id)
                                        },
                                        onRunLifeOverviewAnalysis = {
                                            showAnalysisSheet = true
                                            viewModel.runAgentAnalysis(AnalysisScope.LIFE_OVERVIEW)
                                        },
                                        onOpenVault = { switchTab(AppTab.VAULT) }
                                    )

                                    AppTab.VAULT -> VaultScreen(
                                        entries = snapshot.vaultEntries,
                                        unlocked = vaultUnlocked,
                                        initialSearchQuery = vaultSearchQuery,
                                        searchNonce = vaultSearchNonce,
                                        onRequestUnlock = { authenticateVault() },
                                        onLockVault = {
                                            viewModel.setVaultUnlocked(false)
                                            viewModel.emitNotice("密码本已重新锁定")
                                        },
                                        onAddEntry = { s, u, p, w, n, cat ->
                                            viewModel.addVaultEntry(s, u, p, w, n, cat)
                                        },
                                        onUpdateEntry = { viewModel.updateVaultEntry(it) },
                                        onDeleteEntry = { viewModel.deleteVaultEntry(it) },
                                        onNotice = { viewModel.emitNotice(it) }
                                    )
                                }

                                Column(
                                    modifier = Modifier.align(Alignment.BottomCenter),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    ZineVoiceHoldOverlay(
                                        micState = micState,
                                        holdMic = holdMic,
                                        processing = holdProcessing,
                                        parsing = voiceParsing,
                                        modifier = Modifier.padding(bottom = if (holdProcessing) 8.dp else 72.dp)
                                    )
                                    ZineBottomNavBar(
                                        selectedTab = selectedTab,
                                        onSelectTab = ::switchTab,
                                        onVoiceClick = ::openVoiceEditor,
                                        micState = micState,
                                        holdMic = holdMic,
                                        holdVoiceProcessing = holdProcessing,
                                        onHoldMicStart = ::startHoldMicIfPermitted,
                                        onHoldMicRelease = viewModel::stopHoldMicAndAutoDispatch,
                                        onHoldMicCancel = viewModel::cancelHoldMic,
                                        onCancelZoneChanged = viewModel::armHoldCancellation
                                    )
                                }
                            }
                        }

                        // 16x10 Pixel Grid Wipe Overlay (above entire screen, blocks double clicks)
                        PixelGridTransitionOverlay(controller = transitionController)

                        if (showVoiceSheetState) {
                            VoiceCommandBottomSheet(
                                initialTranscript = lastTranscribedText,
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
                                onConfirmIntent = { viewModel.confirmVoiceIntent(it) },
                                onConfirmActions = { viewModel.confirmVoiceActions(it) }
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

                        if (showAnalysisSheet) {
                            AgentAnalysisSheet(
                                state = analysisState,
                                history = snapshot.analysisHistory,
                                onDismiss = { showAnalysisSheet = false; viewModel.dismissAnalysis() },
                                onRerun = analysisState.scope?.let { scope ->
                                    { viewModel.runAgentAnalysis(scope, analysisState.targetTrackerId) }
                                },
                                onSelectHistory = { viewModel.selectAnalysisRecord(it) },
                                onDeleteHistory = { viewModel.deleteAnalysisRecord(it) }
                            )
                        }

                        if (showImportSheetState) {
                            FinanceImportBottomSheet(
                                initialRawText = importRawTextState,
                                accounts = snapshot.accounts,
                                aiApiEnabled = snapshot.settings.voiceApiConfig.enabled,
                                analyzing = importAnalyzing,
                                analysis = importAnalysis,
                                onDismiss = {
                                    viewModel.clearImportAnalysis()
                                    showImportSheetState = false
                                },
                                onTextChanged = viewModel::clearImportAnalysis,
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
                                onCommitImport = viewModel::commitImportedReport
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
        }
    }

    override fun onResume() {
        super.onResume()
        exactAlarmGrantedState = ExactReminderScheduler.canScheduleExactAlarms(this)
        viewModel.refresh()
    }

    override fun onPause() {
        viewModel.cancelHoldMic()
        if (showVoiceSheetState) viewModel.cancelOfflineMic()
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            viewModel.setVaultUnlocked(false)
        }
    }

    override fun onDestroy() {
        if (::soundEngine.isInitialized) {
            soundEngine.release()
        }
        super.onDestroy()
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
            viewModel.setVaultUnlocked(false)
            viewModel.emitNotice("无法进行系统身份验证，请检查锁屏密码或生物识别设置后重试")
            return
        }

        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
                        viewModel.setVaultUnlocked(true)
                    }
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

    private fun startHoldMicIfPermitted(): Boolean {
        if (showVoiceSheetState || !viewModel.canOpenVoice()) return false
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED) {
            holdAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return false
        }
        return viewModel.startHoldMicRecording()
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

    private fun decodeReportBytes(bytes: ByteArray): String {
        val utf8 = String(bytes, StandardCharsets.UTF_8)
        return if (utf8.contains('\uFFFD')) {
            runCatching { String(bytes, Charset.forName("GB18030")) }.getOrDefault(utf8)
        } else {
            utf8
        }
    }
}
