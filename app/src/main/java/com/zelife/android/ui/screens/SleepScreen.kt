package com.zelife.android.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zelife.android.data.model.AppSettings
import com.zelife.android.data.model.Formatters
import com.zelife.android.data.model.SleepAnalyticsReport
import com.zelife.android.data.model.SleepRecord
import com.zelife.android.ui.components.*
import com.zelife.android.ui.theme.ZineTheme
import com.zelife.android.ui.theme.tnum
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

@Composable
fun SleepScreen(
    records: List<SleepRecord>,
    analytics: SleepAnalyticsReport,
    selectedWindowDays: Int,
    settings: AppSettings,
    onSelectWindowDays: (Int) -> Unit,
    onToggleSleepClock: () -> Unit,
    onAddSleepRecord: (Long, Long, Int, String) -> Unit,
    onUpdateSleepRecord: (SleepRecord) -> Unit,
    onDeleteSleepRecord: (Long) -> Unit,
    onUpdateSleepConfig: (Int, Int, Int, Boolean) -> Unit,
    onRunSleepAnalysis: () -> Unit,
    onOpenVault: () -> Unit
) {
    val c = ZineTheme.colors
    val context = LocalContext.current
    var showManualDialog by remember { mutableStateOf(false) }
    var editingRecord by remember { mutableStateOf<SleepRecord?>(null) }

    fun formatMinutesClock(mins: Int): String {
        val safe = ((mins % 1440) + 1440) % 1440
        val h = safe / 60
        val m = safe % 60
        return "${h.toString().padStart(2, '0')}:${m.toString().padStart(2, '0')}"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("睡眠节律", style = MaterialTheme.typography.headlineLarge, color = c.textPrimary)
                    Text("综合睡眠评分 · 睡眠债追踪 · 作息规律度", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ZineIconButton(
                        icon = Icons.Rounded.Shield,
                        contentDescription = "打开密码本",
                        onClick = onOpenVault
                    )
                    ZineButton(
                        text = "补录",
                        onClick = { showManualDialog = true },
                        variant = ZineButtonVariant.PRIMARY,
                        accentColor = c.indigo,
                        icon = Icons.Rounded.Add,
                        showArrow = false
                    )
                }
            }
        }

        // One-tap Bedtime / Wake-up Clock Card
        item {
            val isSleeping = settings.activeSleepStartMillis != null
            ZineFoldedCard(
                variant = 0,
                containerColor = if (isSleeping) c.indigoSoft else c.surface,
                contentPadding = PaddingValues(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        ZineIconBadge(
                            icon = if (isSleeping) Icons.Rounded.WbSunny else Icons.Rounded.Bedtime,
                            tint = c.indigo,
                            background = if (isSleeping) c.surface else c.indigoSoft,
                            size = 40.dp
                        )
                        Column {
                            Text(
                                text = if (isSleeping) "正在记录睡眠..." else "一键作息打卡",
                                style = MaterialTheme.typography.titleMedium,
                                color = c.textPrimary
                            )
                            Text(
                                text = if (isSleeping) {
                                    "入睡：${Formatters.formatDateTime(settings.activeSleepStartMillis!!)}"
                                } else {
                                    "睡前点一下开始计时，醒来一键落库"
                                },
                                style = MaterialTheme.typography.labelSmall.tnum(),
                                color = c.textSecondary
                            )
                        }
                    }
                    ZineButton(
                        text = if (isSleeping) "我起床了" else "准备入睡",
                        onClick = onToggleSleepClock,
                        variant = ZineButtonVariant.PRIMARY,
                        accentColor = c.indigo,
                        showArrow = false
                    )
                }
            }
        }

        // Deep Sleep Analytics Card
        item {
            ZineFoldedCard(variant = 1, containerColor = c.surface, contentPadding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(7, 14, 30).forEach { days ->
                            ZineChip(
                                label = "近${days}天",
                                selected = selectedWindowDays == days,
                                onClick = { onSelectWindowDays(days) },
                                accent = c.indigo
                            )
                        }
                    }
                    ZineButton(
                        text = "Agent 分析",
                        onClick = onRunSleepAnalysis,
                        variant = ZineButtonVariant.PRIMARY,
                        accentColor = c.accent,
                        icon = Icons.Rounded.AutoAwesome,
                        showArrow = false
                    )
                }

                Spacer(Modifier.height(14.dp))

                // Score + Avg Duration Banner
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("综合睡眠评分", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "${analytics.sleepScore}",
                                fontSize = 34.sp,
                                fontWeight = FontWeight.Black,
                                style = MaterialTheme.typography.headlineLarge.tnum(),
                                color = when {
                                    analytics.sleepScore >= 80 -> c.positive
                                    analytics.sleepScore >= 60 -> c.indigo
                                    else -> c.rose
                                }
                            )
                            Text("/ 100 分", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = if (analytics.averageDurationMinutes > 0) {
                                "均长 ${Formatters.formatDurationMinutes(analytics.averageDurationMinutes)}"
                            } else "暂无记录",
                            style = MaterialTheme.typography.titleMedium.tnum(),
                            color = c.textPrimary
                        )
                        val debtLabel = when {
                            analytics.sleepDebtMinutes > 0 -> "睡眠债 -${Formatters.formatDurationMinutes(analytics.sleepDebtMinutes)}"
                            analytics.sleepDebtMinutes < 0 -> "睡眠盈余 +${Formatters.formatDurationMinutes(-analytics.sleepDebtMinutes)}"
                            else -> "作息平衡 0m"
                        }
                        Text(
                            text = debtLabel,
                            style = MaterialTheme.typography.labelSmall.tnum().copy(fontWeight = FontWeight.Bold),
                            color = if (analytics.sleepDebtMinutes > 0) c.rose else c.positive
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Circular Bedtime / Wake / Regularity / Late Night Tiles
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SleepMetricTile("平均入睡", analytics.averageBedtimeClock, Modifier.weight(1f))
                    SleepMetricTile("平均起床", analytics.averageWakeClock, Modifier.weight(1f))
                    SleepMetricTile("入睡波动", "±${analytics.bedtimeStdDevMinutes}m", Modifier.weight(1f))
                    SleepMetricTile("晚睡次数", "${analytics.lateNightCount}次", Modifier.weight(1f), valueColor = if (analytics.lateNightCount > 2) c.rose else c.indigo)
                }

                Spacer(Modifier.height(14.dp))

                // Duration & Goal Bar Chart
                val chartRecords = analytics.recentRecords.take(14).reversed()
                if (chartRecords.isEmpty()) {
                    Text("记录睡眠后，这里将展示每日睡眠时长与目标达标分布。", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                } else {
                    val maxMin = maxOf(600, analytics.targetDurationMinutes + 90, chartRecords.maxOf { it.durationMinutes })
                    val targetRatio = (analytics.targetDurationMinutes.toFloat() / maxMin.toFloat()).coerceIn(0.1f, 0.95f)
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                    ) {
                        val goalY = size.height * (1f - targetRatio)
                        drawLine(
                            color = c.amber,
                            start = Offset(0f, goalY),
                            end = Offset(size.width, goalY),
                            strokeWidth = 2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                        )
                        val count = chartRecords.size.coerceAtLeast(1)
                        val slotW = size.width / count
                        val barW = (slotW * 0.52f).coerceIn(8f, 36f)
                        chartRecords.forEachIndexed { idx, rec ->
                            val ratio = (rec.durationMinutes.toFloat() / maxMin.toFloat()).coerceIn(0.08f, 1f)
                            val barH = size.height * ratio
                            val left = idx * slotW + (slotW - barW) / 2f
                            val top = size.height - barH
                            drawRect(
                                color = if (rec.durationMinutes >= analytics.targetDurationMinutes) c.indigo else c.indigoSoft,
                                topLeft = Offset(left, top),
                                size = Size(barW, barH)
                            )
                            drawRect(
                                color = c.inkBorder,
                                topLeft = Offset(left, top),
                                size = Size(barW, barH),
                                style = Stroke(width = 1.5.dp.toPx())
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "${chartRecords.first().wakeLocalDate.monthValue}/${chartRecords.first().wakeLocalDate.dayOfMonth}",
                            style = MaterialTheme.typography.labelSmall.tnum(),
                            color = c.textSecondary
                        )
                        Text(
                            text = "虚线为目标 ${Formatters.formatDurationMinutes(analytics.targetDurationMinutes)}",
                            style = MaterialTheme.typography.labelSmall.tnum(),
                            color = c.amber
                        )
                        Text(
                            text = "${chartRecords.last().wakeLocalDate.monthValue}/${chartRecords.last().wakeLocalDate.dayOfMonth}",
                            style = MaterialTheme.typography.labelSmall.tnum(),
                            color = c.textSecondary
                        )
                    }
                }

                if (analytics.insights.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        analytics.insights.forEach { line ->
                            Text("• $line", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                        }
                    }
                }
            }
        }

        // Inline Sleep Target & Bedtime Reminder Config Card
        item {
            ZineFoldedCard(variant = 2, containerColor = c.surface, contentPadding = PaddingValues(16.dp)) {
                Text("目标作息与睡前提醒配置", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Black), color = c.textPrimary)
                Spacer(Modifier.height(10.dp))
                Text("每日目标时长", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                Spacer(Modifier.height(4.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf(390, 420, 450, 480, 510)) { mins ->
                        ZineChip(
                            label = Formatters.formatDurationMinutes(mins),
                            selected = settings.sleepTargetMinutes == mins,
                            onClick = {
                                onUpdateSleepConfig(
                                    mins,
                                    settings.sleepBedtimeGoalMinutes,
                                    settings.sleepWakeGoalMinutes,
                                    settings.sleepBedtimeReminderEnabled
                                )
                            },
                            accent = c.indigo
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ZineButton(
                        text = "入睡 ${formatMinutesClock(settings.sleepBedtimeGoalMinutes)}",
                        onClick = {
                            val h = settings.sleepBedtimeGoalMinutes / 60
                            val m = settings.sleepBedtimeGoalMinutes % 60
                            TimePickerDialog(context, { _, nh, nm ->
                                onUpdateSleepConfig(
                                    settings.sleepTargetMinutes,
                                    nh * 60 + nm,
                                    settings.sleepWakeGoalMinutes,
                                    settings.sleepBedtimeReminderEnabled
                                )
                            }, h, m, true).show()
                        },
                        variant = ZineButtonVariant.SECONDARY,
                        icon = Icons.Rounded.NightsStay,
                        modifier = Modifier.weight(1f)
                    )
                    ZineButton(
                        text = "起床 ${formatMinutesClock(settings.sleepWakeGoalMinutes)}",
                        onClick = {
                            val h = settings.sleepWakeGoalMinutes / 60
                            val m = settings.sleepWakeGoalMinutes % 60
                            TimePickerDialog(context, { _, nh, nm ->
                                onUpdateSleepConfig(
                                    settings.sleepTargetMinutes,
                                    settings.sleepBedtimeGoalMinutes,
                                    nh * 60 + nm,
                                    settings.sleepBedtimeReminderEnabled
                                )
                            }, h, m, true).show()
                        },
                        variant = ZineButtonVariant.SECONDARY,
                        icon = Icons.Rounded.WbSunny,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("每日目标入睡时刻提醒", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                        Text(
                            text = "每天 ${formatMinutesClock(settings.sleepBedtimeGoalMinutes)} 推送原生准备入睡提醒",
                            style = MaterialTheme.typography.labelSmall.tnum(),
                            color = c.textSecondary
                        )
                    }
                    Switch(
                        checked = settings.sleepBedtimeReminderEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateSleepConfig(
                                settings.sleepTargetMinutes,
                                settings.sleepBedtimeGoalMinutes,
                                settings.sleepWakeGoalMinutes,
                                enabled
                            )
                        }
                    )
                }
            }
        }

        item { ZineSectionHeader(title = "睡眠历史（共 ${records.size} 条）") }

        items(records, key = { it.id }) { rec ->
            ZineFoldedCard(
                variant = (rec.id % 3L).toInt(),
                containerColor = c.surface,
                contentPadding = PaddingValues(14.dp),
                onClick = { editingRecord = rec }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        ZineIconBadge(Icons.Rounded.NightsStay, c.indigo, c.indigoSoft, 36.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = Formatters.formatDurationMinutes(rec.durationMinutes),
                                    style = MaterialTheme.typography.titleMedium.tnum(),
                                    color = c.textPrimary
                                )
                                Text(
                                    text = "★".repeat(rec.qualityScore) + "☆".repeat(5 - rec.qualityScore),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.amber
                                )
                            }
                            Text(
                                text = "${Formatters.formatTimeOnly(rec.bedTimeMillis)} → ${Formatters.formatTimeOnly(rec.wakeTimeMillis)} · ${rec.wakeLocalDate}",
                                style = MaterialTheme.typography.labelSmall.tnum(),
                                color = c.textSecondary
                            )
                            if (rec.note.isNotBlank()) {
                                Text(
                                    text = rec.note,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        ZineIconButton(
                            icon = Icons.Rounded.Edit,
                            contentDescription = "编辑睡眠记录",
                            onClick = { editingRecord = rec }
                        )
                        ZineIconButton(
                            icon = Icons.Rounded.DeleteOutline,
                            contentDescription = "删除睡眠记录",
                            onClick = { onDeleteSleepRecord(rec.id) },
                            iconTint = c.rose
                        )
                    }
                }
            }
        }
    }

    if (showManualDialog) {
        SleepRecordFormDialog(
            initial = null,
            onDismiss = { showManualDialog = false },
            onConfirm = { bed, wake, quality, note ->
                onAddSleepRecord(bed, wake, quality, note)
                showManualDialog = false
            }
        )
    }

    editingRecord?.let { current ->
        SleepRecordFormDialog(
            initial = current,
            onDismiss = { editingRecord = null },
            onConfirm = { bed, wake, quality, note ->
                onUpdateSleepRecord(
                    current.copy(
                        bedTimeMillis = bed,
                        wakeTimeMillis = wake,
                        qualityScore = quality,
                        note = note
                    )
                )
                editingRecord = null
            }
        )
    }
}

@Composable
private fun SleepMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = ZineTheme.colors.textPrimary
) {
    val c = ZineTheme.colors
    Column(
        modifier = modifier
            .background(c.raised)
            .border(1.dp, c.rule)
            .padding(horizontal = 6.dp, vertical = 7.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = c.textSecondary, maxLines = 1)
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.tnum().copy(fontSize = 14.sp, fontWeight = FontWeight.Black),
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SleepRecordFormDialog(
    initial: SleepRecord?,
    onDismiss: () -> Unit,
    onConfirm: (Long, Long, Int, String) -> Unit
) {
    val c = ZineTheme.colors
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)

    var wakeDate by remember {
        mutableStateOf(initial?.wakeLocalDate ?: today)
    }
    var bedTime by remember {
        mutableStateOf(
            initial?.let { Instant.ofEpochMilli(it.bedTimeMillis).atZone(zone).toLocalTime() }
                ?: LocalTime.of(23, 15)
        )
    }
    var wakeTime by remember {
        mutableStateOf(
            initial?.let { Instant.ofEpochMilli(it.wakeTimeMillis).atZone(zone).toLocalTime() }
                ?: LocalTime.of(7, 10)
        )
    }
    var quality by remember { mutableStateOf(initial?.qualityScore ?: 4) }
    var note by remember { mutableStateOf(initial?.note.orEmpty()) }
    val quickTags = listOf("早睡规律", "深度好眠", "熬夜加班", "晚间喝咖啡", "夜间易醒")
    val validTimeRange = bedTime != wakeTime

    ZineDialog(
        title = if (initial == null) "补录睡眠记录" else "编辑睡眠记录",
        subtitle = "支持任意历史日期补录与快捷状态标签",
        onDismiss = onDismiss,
        confirmContent = {
            ZineButton(
                text = "保存",
                onClick = {
                    val bedDate = if (bedTime.isAfter(wakeTime)) wakeDate.minusDays(1) else wakeDate
                    val bedMs = bedDate.atTime(bedTime).atZone(zone).toInstant().toEpochMilli()
                    val wakeMs = wakeDate.atTime(wakeTime).atZone(zone).toInstant().toEpochMilli()
                    onConfirm(bedMs, wakeMs, quality, note.trim())
                },
                enabled = validTimeRange,
                variant = ZineButtonVariant.PRIMARY,
                accentColor = c.indigo
            )
        }
    ) {
        Text("起床日期：$wakeDate", style = MaterialTheme.typography.titleMedium.tnum(), color = c.indigo)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item { ZineChip("今天", wakeDate == today, { wakeDate = today }, accent = c.indigo) }
            item { ZineChip("昨天", wakeDate == today.minusDays(1), { wakeDate = today.minusDays(1) }, accent = c.indigo) }
            item { ZineChip("前天", wakeDate == today.minusDays(2), { wakeDate = today.minusDays(2) }, accent = c.indigo) }
            item {
                ZineChip("选日期...", false, {
                    DatePickerDialog(
                        context,
                        { _, y, m, d -> wakeDate = LocalDate.of(y, m + 1, d) },
                        wakeDate.year,
                        wakeDate.monthValue - 1,
                        wakeDate.dayOfMonth
                    ).show()
                }, accent = c.accent)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ZineButton(
                text = "入睡 ${bedTime.hour.toString().padStart(2, '0')}:${bedTime.minute.toString().padStart(2, '0')}",
                onClick = {
                    TimePickerDialog(context, { _, h, m -> bedTime = LocalTime.of(h, m) }, bedTime.hour, bedTime.minute, true).show()
                },
                variant = ZineButtonVariant.SECONDARY,
                modifier = Modifier.weight(1f)
            )
            ZineButton(
                text = "起床 ${wakeTime.hour.toString().padStart(2, '0')}:${wakeTime.minute.toString().padStart(2, '0')}",
                onClick = {
                    TimePickerDialog(context, { _, h, m -> wakeTime = LocalTime.of(h, m) }, wakeTime.hour, wakeTime.minute, true).show()
                },
                variant = ZineButtonVariant.SECONDARY,
                modifier = Modifier.weight(1f)
            )
        }

        if (!validTimeRange) {
            Text("入睡与起床时刻不能相同，请调整时间", style = MaterialTheme.typography.labelSmall, color = c.rose)
        }
        Text("睡眠质量 ($quality / 5)", style = MaterialTheme.typography.labelMedium.tnum(), color = c.textSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (1..5).forEach { score ->
                ZineChip(label = "${score}分", selected = quality == score, onClick = { quality = score }, accent = c.indigo)
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(quickTags) { tag ->
                ZineChip(
                    label = tag,
                    selected = note.contains(tag),
                    onClick = {
                        note = if (note.isBlank()) tag else if (note.contains(tag)) note else "$note $tag"
                    },
                    accent = c.primary
                )
            }
        }
        ZineInputField(value = note, onValueChange = { note = it }, label = "睡眠备注（可选）")
    }
}
