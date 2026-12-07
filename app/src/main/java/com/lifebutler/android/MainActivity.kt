package com.lifebutler.android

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
import com.lifebutler.android.reminder.ExactReminderScheduler
import com.lifebutler.android.ui.LifeButlerViewModel
import com.lifebutler.android.ui.components.AppTab
import com.lifebutler.android.ui.components.AppleFloatingNavBar
import com.lifebutler.android.ui.screens.*
import com.lifebutler.android.ui.theme.AppleTheme
import com.lifebutler.android.ui.theme.LifeButlerTheme
import java.util.Locale

class MainActivity : FragmentActivity() {

    private val viewModel: LifeButlerViewModel by viewModels()

    private var exactAlarmGrantedState by mutableStateOf(true)
    private var voiceTranscriptState by mutableStateOf("")
    private var showVoiceSheetState by mutableStateOf(false)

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
                                    viewModel.clearVoiceResult()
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
                                viewModel.clearVoiceResult()
                                showVoiceSheetState = true
                            },
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }
                }

                if (showVoiceSheetState) {
                    VoiceCommandBottomSheet(
                        initialTranscript = voiceTranscriptState,
                        parsing = voiceParsing,
                        result = voiceResult,
                        cloudEnabled = snapshot.settings.voiceApiConfig.enabled,
                        onDismiss = { showVoiceSheetState = false },
                        onLaunchSystemMic = { launchSystemVoiceInput() },
                        onParseText = { viewModel.parseVoiceInput(it) },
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
            viewModel.emitNotice("请在系统设置中为「人生管家」开启闹钟与提醒权限")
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
            .setTitle("解锁人生管家密码本")
            .setSubtitle("通过指纹、面容或系统锁屏凭据验证身份")
            .setAllowedAuthenticators(authenticators)
            .build()

        prompt.authenticate(promptInfo)
    }

    private fun launchSystemVoiceInput() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.CHINA.toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "说一句话：设提醒、记花销、存密码或记睡眠")
        }
        try {
            speechRecognizerLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            viewModel.emitNotice("当前系统未安装语音输入服务，可直接打字测试或接入云端语音 API")
        }
    }
}
