package com.lifebutler.android.ui.screens

import android.app.TimePickerDialog
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifebutler.android.data.model.Formatters
import com.lifebutler.android.data.model.SleepRecord
import com.lifebutler.android.data.model.SleepSummary
import com.lifebutler.android.ui.components.AppleBentoCard
import com.lifebutler.android.ui.components.AppleIconBadge
import com.lifebutler.android.ui.components.ApplePillChip
import com.lifebutler.android.ui.components.AppleSectionHeader
import com.lifebutler.android.ui.theme.AppleTheme
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

@Composable
fun SleepScreen(
    records: List<SleepRecord>,
    summary: SleepSummary,
    activeSleepStartMillis: Long?,
    onToggleSleepClock: () -> Unit,
    onAddSleepRecord: (Long, Long, Int, String) -> Unit,
    onDeleteSleepRecord: (Long) -> Unit
) {
    val c = AppleTheme.colors
    var showManualDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("睡眠节律", style = MaterialTheme.typography.headlineLarge, color = c.textPrimary)
                    Text("记录作息规律 · 守护每日精力", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                }
                FilledTonalButton(
                    onClick = { showManualDialog = true },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = c.indigo,
                        contentColor = Color.White
                    )
                ) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("补录")
                }
            }
        }

        // One-tap Bedtime / Wake-up Clock Card
        item {
            val isSleeping = activeSleepStartMillis != null
            AppleBentoCard(
                containerColor = if (isSleeping) c.indigoSoft else c.card,
                contentPadding = PaddingValues(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        AppleIconBadge(
                            icon = if (isSleeping) Icons.Rounded.WbSunny else Icons.Rounded.Bedtime,
                            tint = c.indigo,
                            background = if (isSleeping) c.card else c.indigoSoft,
                            size = 42.dp
                        )
                        Column {
                            Text(
                                text = if (isSleeping) "正在记录睡眠..." else "一键作息打卡",
                                style = MaterialTheme.typography.titleMedium,
                                color = c.textPrimary
                            )
                            Text(
                                text = if (isSleeping) {
                                    "入睡时间：${Formatters.formatDateTime(activeSleepStartMillis!!)}"
                                } else {
                                    "睡前点一下开始计时，醒来一键落库"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = c.textSecondary
                            )
                        }
                    }
                    Button(
                        onClick = onToggleSleepClock,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = c.indigo,
                            contentColor = Color.White
                        )
                    ) {
                        Text(if (isSleeping) "我起床了" else "准备入睡")
                    }
                }
            }
        }

        // Apple Health Style 7-Day Sleep Bar Chart
        item {
            AppleBentoCard(contentPadding = PaddingValues(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column {
                        Text("近7次平均睡眠", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                        Text(
                            text = if (summary.averageMinutes > 0) Formatters.formatDurationMinutes(summary.averageMinutes) else "--",
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            color = c.textPrimary
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "达标 ${summary.goalReachedCount}/${summary.recentSevenDays.size} 次",
                            style = MaterialTheme.typography.labelMedium,
                            color = c.indigo
                        )
                        Text(
                            text = "目标 ${Formatters.formatDurationMinutes(summary.targetMinutes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textSecondary
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                if (summary.recentSevenDays.isEmpty()) {
                    Text("记录睡眠后，这里将展示 Apple Health 风格的柱状趋势图。", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                } else {
                    val bars = summary.recentSevenDays
                    val maxMin = maxOf(600, summary.targetMinutes + 90, bars.maxOf { it.durationMinutes })
                    val targetRatio = (summary.targetMinutes.toFloat() / maxMin.toFloat()).coerceIn(0.1f, 0.95f)
                    val barColor = c.indigo
                    val softBarColor = c.indigoSoft
                    val lineColor = c.textSecondary.copy(alpha = 0.35f)

                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(130.dp)
                    ) {
                        val goalY = size.height * (1f - targetRatio)
                        drawLine(
                            color = lineColor,
                            start = Offset(0f, goalY),
                            end = Offset(size.width, goalY),
                            strokeWidth = 2f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                        )

                        val count = bars.size.coerceAtLeast(1)
                        val slotW = size.width / count
                        val barW = (slotW * 0.46f).coerceAtMost(42f)

                        bars.forEachIndexed { idx, rec ->
                            val ratio = (rec.durationMinutes.toFloat() / maxMin.toFloat()).coerceIn(0.08f, 1f)
                            val barH = size.height * ratio
                            val left = idx * slotW + (slotW - barW) / 2f
                            drawRoundRect(
                                color = if (rec.durationMinutes >= summary.targetMinutes) barColor else softBarColor,
                                topLeft = Offset(left, size.height - barH),
                                size = Size(barW, barH),
                                cornerRadius = CornerRadius(14f, 14f)
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceAround
                    ) {
                        bars.forEach { rec ->
                            val d = rec.wakeLocalDate
                            Text(
                                text = "${d.monthValue}/${d.dayOfMonth}",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.textSecondary
                            )
                        }
                    }
                }
            }
        }

        item { AppleSectionHeader(title = "睡眠历史") }

        items(records, key = { it.id }) { rec ->
            AppleBentoCard(cornerRadius = 18.dp, contentPadding = PaddingValues(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        AppleIconBadge(Icons.Rounded.NightsStay, c.indigo, c.indigoSoft, 38.dp)
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = Formatters.formatDurationMinutes(rec.durationMinutes),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = c.textPrimary
                                )
                                Text(
                                    text = "★".repeat(rec.qualityScore) + "☆".repeat(5 - rec.qualityScore),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.amber
                                )
                            }
                            Text(
                                text = "${Formatters.formatTimeOnly(rec.bedTimeMillis)} 入睡 → ${Formatters.formatTimeOnly(rec.wakeTimeMillis)} 起床 · ${rec.wakeLocalDate}",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.textSecondary
                            )
                            if (rec.note.isNotBlank()) {
                                Text(rec.note, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                            }
                        }
                    }
                    IconButton(onClick = { onDeleteSleepRecord(rec.id) }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.DeleteOutline, "删除", tint = c.textSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }

    if (showManualDialog) {
        AddSleepDialog(
            onDismiss = { showManualDialog = false },
            onConfirm = { bed, wake, quality, note ->
                onAddSleepRecord(bed, wake, quality, note)
                showManualDialog = false
            }
        )
    }
}

@Composable
private fun AddSleepDialog(
    onDismiss: () -> Unit,
    onConfirm: (Long, Long, Int, String) -> Unit
) {
    val c = AppleTheme.colors
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()

    var bedTime by remember { mutableStateOf(LocalTime.of(23, 15)) }
    var wakeTime by remember { mutableStateOf(LocalTime.of(7, 10)) }
    var quality by remember { mutableStateOf(4) }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.card,
        shape = RoundedCornerShape(26.dp),
        title = { Text("补录睡眠记录", color = c.textPrimary, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                TimePickerDialog(
                                    context,
                                    { _, h, m -> bedTime = LocalTime.of(h, m) },
                                    bedTime.hour,
                                    bedTime.minute,
                                    true
                                ).show()
                            },
                        shape = RoundedCornerShape(14.dp),
                        color = c.indigoSoft
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("入睡时间", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                            Text(
                                "${bedTime.hour.toString().padStart(2, '0')}:${bedTime.minute.toString().padStart(2, '0')}",
                                style = MaterialTheme.typography.titleMedium,
                                color = c.indigo
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                TimePickerDialog(
                                    context,
                                    { _, h, m -> wakeTime = LocalTime.of(h, m) },
                                    wakeTime.hour,
                                    wakeTime.minute,
                                    true
                                ).show()
                            },
                        shape = RoundedCornerShape(14.dp),
                        color = c.sageSoft
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("起床时间", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                            Text(
                                "${wakeTime.hour.toString().padStart(2, '0')}:${wakeTime.minute.toString().padStart(2, '0')}",
                                style = MaterialTheme.typography.titleMedium,
                                color = c.sage
                            )
                        }
                    }
                }
                Text("睡眠质量 ($quality / 5)", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..5).forEach { score ->
                        ApplePillChip(
                            label = "${score}分",
                            selected = quality == score,
                            onClick = { quality = score },
                            accent = c.indigo
                        )
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("睡眠备注（如：早睡/喝咖啡/深度好眠）") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val today = LocalDate.now(zone)
                    val bedDate = if (bedTime.isAfter(wakeTime)) today.minusDays(1) else today
                    val bedMs = bedDate.atTime(bedTime).atZone(zone).toInstant().toEpochMilli()
                    val wakeMs = today.atTime(wakeTime).atZone(zone).toInstant().toEpochMilli()
                    onConfirm(bedMs, wakeMs, quality, note)
                },
                shape = RoundedCornerShape(999.dp)
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
