package com.zelife.android.ui.screens

import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.zelife.android.data.model.AppSettings
import com.zelife.android.data.model.ThemePreference
import com.zelife.android.ui.components.*
import com.zelife.android.ui.sound.LocalZineSound
import com.zelife.android.ui.theme.ZineMetrics
import com.zelife.android.ui.theme.ZineTheme
import com.zelife.android.ui.theme.tnum
import com.zelife.android.voice.MicSessionState
import com.zelife.android.voice.OfflineAsrState
import com.zelife.android.voice.ParsedVoiceIntent
import com.zelife.android.voice.VoiceRouteResult
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceCommandBottomSheet(
    initialTranscript: String,
    micState: MicSessionState,
    parsing: Boolean,
    result: VoiceRouteResult?,
    cloudEnabled: Boolean,
    onDismiss: () -> Unit,
    onToggleMicRecording: () -> Unit,
    onParseText: (String, Boolean) -> Unit,
    onConfirmIntent: (ParsedVoiceIntent) -> Unit,
    onConfirmActions: (List<ParsedVoiceIntent>) -> Unit = { list -> list.firstOrNull()?.let(onConfirmIntent) }
) {
    val c = ZineTheme.colors
    var inputText by remember(initialTranscript) { mutableStateOf(initialTranscript) }
    val isRecording = micState.state == OfflineAsrState.RECORDING
    val isTranscribing = micState.state == OfflineAsrState.TRANSCRIBING || micState.state == OfflineAsrState.LOADING_MODEL

    val examples = listOf(
        "午饭花了三十八块五用支付宝，然后明天早上八点半提醒我开会",
        "从微信零钱转五百元到支付宝",
        "新建自定义记录表跑步，描述记录有氧训练，单位公里",
        "分析本月花销",
        "把月预算调成五千元，顺便开启金额打码",
        "把睡眠目标改为七个半小时，入睡目标晚上十一点"
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = c.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ZineIconBadge(
                    icon = if (isRecording) Icons.Rounded.GraphicEq else Icons.Rounded.Mic,
                    tint = if (isRecording) c.rose else c.primary,
                    background = if (isRecording) c.roseSoft else c.primarySoft,
                    size = 40.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text("zelife 全操作语音引擎", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Black), color = c.textPrimary)
                    Text(
                        text = if (cloudEnabled) "端侧离线识别 + 复合多指令直出（复杂句云端兜底）" else "端侧离线识别 + 离线复合指令引擎（无需联网）",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textSecondary
                    )
                }
            }

            // Native Hardware Mic Offline Recording Card with Live Waveform
            ZineFoldedCard(
                variant = if (isRecording) 1 else 0,
                containerColor = if (isRecording) c.roseSoft else c.primarySoft,
                contentPadding = PaddingValues(14.dp),
                onClick = if (!isTranscribing) onToggleMicRecording else null
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .background(if (isRecording) c.rose else c.primary)
                            .border(ZineMetrics.BorderWidth, c.inkBorder),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isTranscribing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.4.dp,
                                color = Color.White
                            )
                        } else {
                            Icon(
                                imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                contentDescription = if (isRecording) "停止录音并识别" else "开始离线录音",
                                tint = if (isRecording) Color.White else c.onPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = when (micState.state) {
                                OfflineAsrState.RECORDING -> "正在收音 ${(micState.elapsedMillis / 1000.0).let { String.format(Locale.US, "%.1fs", it) }} · 点此停止识别"
                                OfflineAsrState.TRANSCRIBING -> "端侧离线模型转写中..."
                                OfflineAsrState.LOADING_MODEL -> "正在初始化端侧中文模型..."
                                OfflineAsrState.ERROR -> micState.statusMessage
                                OfflineAsrState.IDLE -> "点击直接说话（本机麦克风离线转中文）"
                            },
                            style = MaterialTheme.typography.titleMedium.tnum(),
                            color = c.textPrimary
                        )
                        if (isRecording) {
                            val weights = listOf(0.35f, 0.55f, 0.85f, 1.0f, 0.7f, 0.95f, 0.6f, 0.9f, 0.75f, 0.5f, 0.8f, 0.4f)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(22.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                weights.forEachIndexed { idx, w ->
                                    val jitter = if ((micState.elapsedMillis / 120 + idx) % 2L == 0L) 1f else 0.72f
                                    val barHeight = (4f + 18f * micState.amplitude * w * jitter).coerceIn(4f, 22f)
                                    Box(
                                        modifier = Modifier
                                            .width(6.dp)
                                            .height(barHeight.dp)
                                            .background(c.rose)
                                            .border(1.dp, c.inkBorder)
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = micState.statusMessage,
                                style = MaterialTheme.typography.labelSmall,
                                color = c.textSecondary
                            )
                        }
                    }
                }
            }

            ZineInputField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = "支持一句话连续下达多项操作，也可在此手动编辑...",
                singleLine = false,
                minLines = 2,
                maxLines = 4
            )

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(examples) { sample ->
                    ZineChip(
                        label = sample,
                        selected = inputText == sample,
                        onClick = {
                            inputText = sample
                            onParseText(sample, false)
                        }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ZineButton(
                    text = if (parsing) "解析中..." else "极速解析",
                    onClick = { onParseText(inputText, false) },
                    enabled = inputText.isNotBlank() && !parsing && !isRecording,
                    loading = parsing,
                    variant = ZineButtonVariant.PRIMARY,
                    icon = Icons.Rounded.Bolt,
                    modifier = Modifier.weight(1f)
                )
                if (cloudEnabled) {
                    ZineButton(
                        text = "AI 校准",
                        onClick = { onParseText(inputText, true) },
                        enabled = inputText.isNotBlank() && !parsing && !isRecording,
                        variant = ZineButtonVariant.SECONDARY,
                        icon = Icons.Rounded.AutoAwesome
                    )
                }
            }

            if (result != null && result.rawTranscript == inputText && !parsing && !isRecording && !isTranscribing) {
                var selectedIndexes by remember(result) {
                    mutableStateOf(
                        result.actions.mapIndexedNotNull { idx, item ->
                            if (item !is ParsedVoiceIntent.Unrecognized) idx else null
                        }.toSet()
                    )
                }
                val selectedActions = result.actions.filterIndexed { idx, item ->
                    idx in selectedIndexes && item !is ParsedVoiceIntent.Unrecognized
                }
                val hasValid = result.actions.any { it !is ParsedVoiceIntent.Unrecognized }
                val hasDestructive = selectedActions.any { it.isDestructive }

                ZineFoldedCard(
                    variant = 2,
                    containerColor = when {
                        !hasValid -> c.amberSoft
                        hasDestructive -> c.roseSoft
                        else -> c.primarySoft
                    },
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "来源：${result.sourceLabel}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (!hasValid) c.amber else if (hasDestructive) c.rose else c.primary
                        )
                        if (result.actions.size > 1) {
                            ZineRibbonBadge(
                                text = "已拆解 ${result.actions.size} 项",
                                containerColor = c.accent,
                                contentColor = Color.White
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        result.actions.forEachIndexed { idx, action ->
                            val isRecognized = action !is ParsedVoiceIntent.Unrecognized
                            val checked = idx in selectedIndexes
                            ZineFoldedCard(
                                variant = idx % 3,
                                containerColor = c.surface,
                                contentPadding = PaddingValues(10.dp),
                                onClick = if (isRecognized) {
                                    {
                                        selectedIndexes = if (checked) selectedIndexes - idx else selectedIndexes + idx
                                    }
                                } else null
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (isRecognized) {
                                        Icon(
                                            imageVector = if (checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                                            contentDescription = "勾选指令",
                                            tint = if (action.isDestructive) c.rose else c.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                                            contentDescription = null,
                                            tint = c.amber,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = if (result.actions.size > 1) "${idx + 1}. ${action.summaryTitle}" else action.summaryTitle,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = c.textPrimary
                                            )
                                            if (action.isDestructive) {
                                                ZineRibbonBadge("敏感操作", containerColor = c.rose, contentColor = Color.White)
                                            }
                                        }
                                        Text(
                                            text = action.summaryDetail,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = c.textSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (selectedActions.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        ZineButton(
                            text = when {
                                selectedActions.size > 1 && hasDestructive -> "确认执行 ${selectedActions.size} 项（含敏感操作）"
                                selectedActions.size > 1 -> "确认批量执行（${selectedActions.size} 项指令）"
                                hasDestructive -> "确认执行敏感操作"
                                else -> "确认写入并生效"
                            },
                            onClick = {
                                onConfirmActions(selectedActions)
                                onDismiss()
                            },
                            variant = if (hasDestructive) ZineButtonVariant.DANGER else ZineButtonVariant.PRIMARY,
                            icon = if (hasDestructive) Icons.Rounded.WarningAmber else Icons.Rounded.Check,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
fun SettingsDialog(
    settings: AppSettings,
    exactAlarmGranted: Boolean,
    onRequestExactAlarm: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (AppSettings) -> Unit
) {
    val c = ZineTheme.colors
    val context = LocalContext.current
    val sound = LocalZineSound.current

    var theme by remember { mutableStateOf(settings.themePreference) }
    var budgetYuan by remember { mutableStateOf((settings.monthlyBudgetCents / 100L).toString()) }
    var sleepTargetHours by remember { mutableStateOf((settings.sleepTargetMinutes / 60.0).toString()) }
    var bedtimeGoalMinutes by remember { mutableStateOf(settings.sleepBedtimeGoalMinutes) }
    var wakeGoalMinutes by remember { mutableStateOf(settings.sleepWakeGoalMinutes) }
    var bedtimeReminder by remember { mutableStateOf(settings.sleepBedtimeReminderEnabled) }
    var buttonSoundEnabled by remember { mutableStateOf(settings.buttonSoundEnabled) }
    var buttonSoundVolume by remember { mutableStateOf(settings.buttonSoundVolume) }
    var pixelTransitionEnabled by remember { mutableStateOf(settings.pixelTransitionEnabled) }

    var voiceEnabled by remember { mutableStateOf(settings.voiceApiConfig.enabled) }
    var baseUrl by remember { mutableStateOf(settings.voiceApiConfig.baseUrl) }
    var llmModel by remember { mutableStateOf(settings.voiceApiConfig.llmModel) }
    var asrModel by remember { mutableStateOf(settings.voiceApiConfig.asrModel) }
    var apiKey by remember { mutableStateOf(settings.voiceApiConfig.apiKey) }

    fun clockText(mins: Int): String {
        val safe = ((mins % 1440) + 1440) % 1440
        return "${(safe / 60).toString().padStart(2, '0')}:${(safe % 60).toString().padStart(2, '0')}"
    }

    ZineDialog(
        title = "偏好与智能服务设置",
        subtitle = "个性化视觉、按钮轻触声、作息目标与云端接口配置",
        onDismiss = onDismiss,
        confirmContent = {
            ZineButton(
                text = "保存设置",
                onClick = {
                    val budgetCents = (budgetYuan.toLongOrNull() ?: 3500L).coerceAtLeast(100L) * 100L
                    val sleepMins = ((sleepTargetHours.toDoubleOrNull() ?: 7.5) * 60.0).toInt().coerceIn(240, 720)
                    onSave(
                        settings.copy(
                            themePreference = theme,
                            monthlyBudgetCents = budgetCents,
                            sleepTargetMinutes = sleepMins,
                            sleepBedtimeGoalMinutes = bedtimeGoalMinutes,
                            sleepWakeGoalMinutes = wakeGoalMinutes,
                            sleepBedtimeReminderEnabled = bedtimeReminder,
                            buttonSoundEnabled = buttonSoundEnabled,
                            buttonSoundVolume = buttonSoundVolume.coerceIn(0f, 1f),
                            pixelTransitionEnabled = pixelTransitionEnabled,
                            voiceApiConfig = settings.voiceApiConfig.copy(
                                enabled = voiceEnabled,
                                baseUrl = baseUrl.trim(),
                                llmModel = llmModel.trim(),
                                asrModel = asrModel.trim(),
                                apiKey = apiKey.trim()
                            )
                        )
                    )
                },
                variant = ZineButtonVariant.PRIMARY
            )
        }
    ) {
        Text("界面主题", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(ThemePreference.entries) { pref ->
                ZineChip(label = pref.label, selected = theme == pref, onClick = { theme = pref })
            }
        }

        // Tactile sound & pixel transition toggles
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("按钮轻触声", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                Text("点击按钮与导航时播放低延迟轻触音效", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
            }
            Switch(
                checked = buttonSoundEnabled,
                onCheckedChange = {
                    buttonSoundEnabled = it
                    sound?.updatePreferences(it, buttonSoundVolume)
                    if (it) sound?.playTick()
                }
            )
        }

        if (buttonSoundEnabled) {
            Column {
                Text(
                    text = "轻触声音量：${(buttonSoundVolume * 100f).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall.tnum(),
                    color = c.textSecondary
                )
                Slider(
                    value = buttonSoundVolume,
                    onValueChange = { v ->
                        buttonSoundVolume = v
                        sound?.updatePreferences(true, v)
                    },
                    onValueChangeFinished = { sound?.playTick() },
                    valueRange = 0.1f..1.0f
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("像素网格切屏", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                Text("切换主页面时播放 16×10 对角像素过渡", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
            }
            Switch(checked = pixelTransitionEnabled, onCheckedChange = { pixelTransitionEnabled = it })
        }

        HorizontalDivider(color = c.rule)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ZineInputField(
                value = budgetYuan,
                onValueChange = { budgetYuan = it },
                label = "每月预算（元）",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
            ZineInputField(
                value = sleepTargetHours,
                onValueChange = { sleepTargetHours = it },
                label = "睡眠目标（小时）",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f)
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ZineButton(
                text = "目标入睡 ${clockText(bedtimeGoalMinutes)}",
                onClick = {
                    TimePickerDialog(
                        context,
                        { _, h, m -> bedtimeGoalMinutes = h * 60 + m },
                        bedtimeGoalMinutes / 60,
                        bedtimeGoalMinutes % 60,
                        true
                    ).show()
                },
                variant = ZineButtonVariant.SECONDARY,
                modifier = Modifier.weight(1f)
            )
            ZineButton(
                text = "目标起床 ${clockText(wakeGoalMinutes)}",
                onClick = {
                    TimePickerDialog(
                        context,
                        { _, h, m -> wakeGoalMinutes = h * 60 + m },
                        wakeGoalMinutes / 60,
                        wakeGoalMinutes % 60,
                        true
                    ).show()
                },
                variant = ZineButtonVariant.SECONDARY,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("每日睡前提醒", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                Text("到达目标入睡时刻时自动发送提醒通知", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
            }
            Switch(checked = bedtimeReminder, onCheckedChange = { bedtimeReminder = it })
        }

        ZineFoldedCard(
            variant = 0,
            containerColor = if (exactAlarmGranted) c.positiveSoft else c.amberSoft,
            contentPadding = PaddingValues(12.dp),
            onClick = if (!exactAlarmGranted) onRequestExactAlarm else null
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (exactAlarmGranted) "精确闹钟权限：已授权" else "精确闹钟权限：待开启",
                        style = MaterialTheme.typography.labelMedium,
                        color = c.textPrimary
                    )
                    Text("用于按未来具体分钟准点响铃", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                }
                if (!exactAlarmGranted) {
                    Text("去开启 →", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = c.amber)
                }
            }
        }

        HorizontalDivider(color = c.rule)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("云端语音路由与生活分析 Agent 接口", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                Text("兼容 OpenAI / DeepSeek / 豆包及自定义网关", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
            }
            Switch(checked = voiceEnabled, onCheckedChange = { voiceEnabled = it })
        }

        if (voiceEnabled) {
            ZineInputField(value = baseUrl, onValueChange = { baseUrl = it }, label = "接口地址（Base URL）")
            ZineInputField(value = llmModel, onValueChange = { llmModel = it }, label = "推理与分析模型（如 gpt-4o-mini）")
            ZineInputField(value = asrModel, onValueChange = { asrModel = it }, label = "语音转文字模型（如 whisper-1）")
            ZineInputField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = "访问密钥（Keystore 硬件加密存储）",
                visualTransformation = PasswordVisualTransformation()
            )
        }
    }
}
