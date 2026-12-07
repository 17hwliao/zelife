package com.zelife.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.zelife.android.data.model.AppSettings
import com.zelife.android.data.model.ThemePreference
import com.zelife.android.ui.components.AppleBentoCard
import com.zelife.android.ui.components.AppleIconBadge
import com.zelife.android.ui.components.ApplePillChip
import com.zelife.android.ui.theme.AppleTheme
import com.zelife.android.voice.MicSessionState
import com.zelife.android.voice.OfflineAsrState
import com.zelife.android.voice.ParsedVoiceIntent
import com.zelife.android.voice.VoiceRouteResult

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
    onConfirmIntent: (ParsedVoiceIntent) -> Unit
) {
    val c = AppleTheme.colors
    var inputText by remember(initialTranscript) { mutableStateOf(initialTranscript) }
    val isRecording = micState.state == OfflineAsrState.RECORDING
    val isTranscribing = micState.state == OfflineAsrState.TRANSCRIBING || micState.state == OfflineAsrState.LOADING_MODEL

    val examples = listOf(
        "明天早上八点半提醒我开产品评审会",
        "午饭花了三十八块五用支付宝",
        "保存GitHub账号17hwliao密码Life#2026",
        "昨晚十一点二十睡到今早七点十分质量四分"
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = c.card,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AppleIconBadge(
                        icon = if (isRecording) Icons.Rounded.GraphicEq else Icons.Rounded.Mic,
                        tint = if (isRecording) c.rose else c.sage,
                        background = if (isRecording) c.roseSoft else c.sageSoft,
                        size = 38.dp
                    )
                    Column {
                        Text("zelife 端侧离线语音", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                        Text(
                            text = if (cloudEnabled) "端侧离线识别 + 本地极速直出（复杂句 AI 兜底）" else "纯本地离线语音 + 本地规则引擎（无需联网）",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textSecondary
                        )
                    }
                }
            }

            // Native Hardware Mic Offline Recording Card with Live Waveform
            AppleBentoCard(
                containerColor = if (isRecording) c.roseSoft else c.sageSoft,
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(16.dp),
                onClick = if (!isTranscribing) onToggleMicRecording else null
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(if (isRecording) c.rose else c.sage),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isTranscribing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.4.dp,
                                color = Color.White
                            )
                        } else {
                            Icon(
                                imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                contentDescription = if (isRecording) "停止录音并识别" else "开始离线录音",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = when (micState.state) {
                                OfflineAsrState.RECORDING -> "正在收音 ${(micState.elapsedMillis / 1000.0).let { String.format("%.1fs", it) }} · 点此结束并识别"
                                OfflineAsrState.TRANSCRIBING -> "端侧离线模型转写中..."
                                OfflineAsrState.LOADING_MODEL -> "正在初始化端侧中文模型..."
                                OfflineAsrState.ERROR -> micState.statusMessage
                                OfflineAsrState.IDLE -> "点击直接说话（本机麦克风离线转中文）"
                            },
                            style = MaterialTheme.typography.titleMedium,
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
                                            .width(5.dp)
                                            .height(barHeight.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(c.rose)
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

            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("语音转写结果将显示在这里，也可以手动编辑或输入...") },
                shape = RoundedCornerShape(18.dp),
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(examples) { sample ->
                    ApplePillChip(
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
                Button(
                    onClick = { onParseText(inputText, false) },
                    enabled = inputText.isNotBlank() && !parsing && !isRecording,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.sage, contentColor = Color.White),
                    modifier = Modifier.weight(1f)
                ) {
                    if (parsing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                        Spacer(Modifier.width(6.dp))
                        Text("解析中...")
                    } else {
                        Icon(Icons.Rounded.Bolt, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("本地极速解析")
                    }
                }
                if (cloudEnabled) {
                    FilledTonalButton(
                        onClick = { onParseText(inputText, true) },
                        enabled = inputText.isNotBlank() && !parsing && !isRecording,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = c.blueSoft,
                            contentColor = c.blue
                        )
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("AI 校准")
                    }
                }
            }

            if (result != null) {
                val isValid = result.intent !is ParsedVoiceIntent.Unrecognized
                AppleBentoCard(
                    containerColor = if (isValid) c.sageSoft else c.amberSoft,
                    cornerRadius = 20.dp,
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Text(
                        text = "解析来源：${result.sourceLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isValid) c.sage else c.amber
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = result.intent.summaryTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = c.textPrimary
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = result.intent.summaryDetail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.textSecondary
                    )
                    if (isValid) {
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = {
                                onConfirmIntent(result.intent)
                                onDismiss()
                            },
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = c.sage, contentColor = Color.White),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Check, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("确认写入并生效")
                        }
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
    val c = AppleTheme.colors
    var theme by remember { mutableStateOf(settings.themePreference) }
    var budgetYuan by remember { mutableStateOf((settings.monthlyBudgetCents / 100L).toString()) }
    var sleepTargetHours by remember { mutableStateOf((settings.sleepTargetMinutes / 60.0).toString()) }
    var voiceEnabled by remember { mutableStateOf(settings.voiceApiConfig.enabled) }
    var baseUrl by remember { mutableStateOf(settings.voiceApiConfig.baseUrl) }
    var llmModel by remember { mutableStateOf(settings.voiceApiConfig.llmModel) }
    var asrModel by remember { mutableStateOf(settings.voiceApiConfig.asrModel) }
    var apiKey by remember { mutableStateOf(settings.voiceApiConfig.apiKey) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.card,
        shape = RoundedCornerShape(26.dp),
        title = { Text("个性化与语音 API 配置", color = c.textPrimary, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("外观主题（Apple 柔和风格）", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ThemePreference.entries.forEach { pref ->
                        ApplePillChip(label = pref.label, selected = theme == pref, onClick = { theme = pref })
                    }
                }

                OutlinedTextField(
                    value = budgetYuan,
                    onValueChange = { budgetYuan = it },
                    label = { Text("每月预算 (元)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = sleepTargetHours,
                    onValueChange = { sleepTargetHours = it },
                    label = { Text("每日睡眠目标 (小时，如 7.5)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (exactAlarmGranted) c.sageSoft else c.amberSoft,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (exactAlarmGranted) "精确闹钟权限：已授权" else "精确闹钟权限：待开启",
                                style = MaterialTheme.typography.labelMedium,
                                color = c.textPrimary
                            )
                            Text("支持精确到未来具体分钟触发", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                        }
                        if (!exactAlarmGranted) {
                            TextButton(onClick = onRequestExactAlarm) { Text("去开启") }
                        }
                    }
                }

                HorizontalDivider(color = c.hairline)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("云端语音 / AI 意图路由 API", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                        Text("兼容 OpenAI / 豆包 / DeepSeek / 本地网关", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                    }
                    Switch(checked = voiceEnabled, onCheckedChange = { voiceEnabled = it })
                }

                if (voiceEnabled) {
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text("API Base URL") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = llmModel,
                        onValueChange = { llmModel = it },
                        label = { Text("意图路由模型 (如 gpt-4o-mini)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = asrModel,
                        onValueChange = { asrModel = it },
                        label = { Text("语音转文字模型 (如 whisper-1)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("API Key（Keystore 硬件加密存储）") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val budgetCents = (budgetYuan.toLongOrNull() ?: 3500L).coerceAtLeast(100L) * 100L
                    val sleepMins = ((sleepTargetHours.toDoubleOrNull() ?: 7.5) * 60.0).toInt().coerceIn(240, 720)
                    onSave(
                        settings.copy(
                            themePreference = theme,
                            monthlyBudgetCents = budgetCents,
                            sleepTargetMinutes = sleepMins,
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
                shape = RoundedCornerShape(999.dp)
            ) { Text("保存设置") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
