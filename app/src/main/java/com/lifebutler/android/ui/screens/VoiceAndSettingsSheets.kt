package com.lifebutler.android.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.lifebutler.android.data.model.AppSettings
import com.lifebutler.android.data.model.ThemePreference
import com.lifebutler.android.ui.components.AppleBentoCard
import com.lifebutler.android.ui.components.AppleIconBadge
import com.lifebutler.android.ui.components.ApplePillChip
import com.lifebutler.android.ui.theme.AppleTheme
import com.lifebutler.android.voice.ParsedVoiceIntent
import com.lifebutler.android.voice.VoiceRouteResult

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceCommandBottomSheet(
    initialTranscript: String,
    parsing: Boolean,
    result: VoiceRouteResult?,
    cloudEnabled: Boolean,
    onDismiss: () -> Unit,
    onLaunchSystemMic: () -> Unit,
    onParseText: (String) -> Unit,
    onConfirmIntent: (ParsedVoiceIntent) -> Unit
) {
    val c = AppleTheme.colors
    var inputText by remember(initialTranscript) { mutableStateOf(initialTranscript) }

    LaunchedEffect(initialTranscript) {
        if (initialTranscript.isNotBlank() && result?.rawTranscript != initialTranscript) {
            onParseText(initialTranscript)
        }
    }

    val examples = listOf(
        "明天早上8点30分提醒我开产品评审会",
        "午饭花了38.5元用支付宝",
        "保存GitHub账号17hwliao密码Life#2026",
        "昨晚23点20睡到今早7点10分质量4分"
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
                    AppleIconBadge(Icons.Rounded.Mic, c.sage, c.sageSoft, 38.dp)
                    Column {
                        Text("一句话语音管家", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                        Text(
                            text = if (cloudEnabled) "云端 AI API 已启用（离线自动回退）" else "离线智能路由就绪 · 设置中可接入云端语音 API",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textSecondary
                        )
                    }
                }
                FilledTonalIconButton(
                    onClick = onLaunchSystemMic,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = c.sage,
                        contentColor = Color.White
                    )
                ) {
                    Icon(Icons.Rounded.KeyboardVoice, "调用麦克风")
                }
            }

            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("点右侧麦克风说话，或直接输入一句话...") },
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
                            onParseText(sample)
                        }
                    )
                }
            }

            Button(
                onClick = { onParseText(inputText) },
                enabled = inputText.isNotBlank() && !parsing,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.sage, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (parsing) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("正在解析意图...")
                } else {
                    Icon(Icons.Rounded.AutoAwesome, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("解析指令并预览")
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
