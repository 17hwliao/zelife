package com.zelife.android.ui.screens

import android.app.DatePickerDialog
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zelife.android.data.model.*
import com.zelife.android.ui.components.*
import com.zelife.android.ui.theme.ZineTheme
import com.zelife.android.ui.theme.tnum
import java.time.LocalDate
import java.util.Locale

@Composable
fun CustomTrackersScreen(
    trackers: List<CustomTracker>,
    entries: List<CustomTrackerEntry>,
    analyticsMap: Map<Long, CustomTrackerAnalyticsReport>,
    onAddTracker: (CustomTracker) -> Unit,
    onUpdateTracker: (CustomTracker) -> Unit,
    onDeleteTracker: (Long) -> Unit,
    onAddEntry: (CustomTrackerEntry) -> Unit,
    onUpdateEntry: (CustomTrackerEntry) -> Unit,
    onDeleteEntry: (Long) -> Unit,
    onPreviewTrackerPayload: (Long) -> String,
    onRunTrackerAnalysis: (Long) -> Unit,
    onRunLifeOverviewAnalysis: () -> Unit,
    onOpenVault: () -> Unit
) {
    val c = ZineTheme.colors
    var showGuide by remember(trackers.isEmpty()) { mutableStateOf(trackers.isEmpty()) }
    var editingTracker by remember { mutableStateOf<CustomTracker?>(null) }
    var showCreateTracker by remember { mutableStateOf(false) }
    var entryTargetTracker by remember { mutableStateOf<CustomTracker?>(null) }
    var editingEntry by remember { mutableStateOf<Pair<CustomTracker, CustomTrackerEntry>?>(null) }
    var previewPayloadState by remember { mutableStateOf<Pair<CustomTracker, String>?>(null) }
    var expandedTrackerIds by remember { mutableStateOf(setOf<Long>()) }
    var confirmDeleteTracker by remember { mutableStateOf<CustomTracker?>(null) }

    val entriesByTracker = remember(entries) { entries.groupBy { it.trackerId } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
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
                Column(modifier = Modifier.weight(1f)) {
                    Text("自定义记录", style = MaterialTheme.typography.headlineLarge, color = c.textPrimary)
                    Text(
                        text = "私人数据由你自主建表，按需交给 Agent 解读规律",
                        style = MaterialTheme.typography.labelMedium,
                        color = c.textSecondary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ZineIconButton(
                        icon = Icons.AutoMirrored.Rounded.HelpOutline,
                        contentDescription = "查看示例说明",
                        onClick = { showGuide = !showGuide },
                        containerColor = if (showGuide) c.active else c.surface
                    )
                    ZineIconButton(
                        icon = Icons.Rounded.Shield,
                        contentDescription = "打开密码本",
                        onClick = onOpenVault
                    )
                }
            }
        }

        // Top action strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ZineButton(
                    text = "新建记录表",
                    onClick = { showCreateTracker = true },
                    variant = ZineButtonVariant.PRIMARY,
                    icon = Icons.Rounded.Add,
                    modifier = Modifier.weight(1f)
                )
                ZineButton(
                    text = "全生活分析",
                    onClick = onRunLifeOverviewAnalysis,
                    variant = ZineButtonVariant.SECONDARY,
                    icon = Icons.Rounded.AutoAwesome
                )
            }
        }

        // Neutral, privacy-respecting example speech bubble
        if (showGuide) {
            item {
                ZineSpeechBubble(
                    direction = BubbleDirection.LEFT,
                    variant = 0,
                    containerColor = c.accentSoft
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ZineRibbonBadge(
                            text = "自主隐私建表说明",
                            containerColor = c.accent,
                            contentColor = Color.White
                        )
                        if (trackers.isNotEmpty()) {
                            ZineButton(
                                text = "收起",
                                onClick = { showGuide = false },
                                variant = ZineButtonVariant.GHOST
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "你可以自由创建任何属于自己的生活记录表，所有数据仅保存在你的本机。",
                        style = MaterialTheme.typography.titleMedium,
                        color = c.textPrimary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "• 例如：女性用户可新建「生理周期」表，在表描述中写明关注周期长度与经期天数，按日期打卡后可由你的专属 Agent 分析周期规律。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.textPrimary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "• 例如：男性或任意用户可新建「自律打卡」或「运动训练」表，在表描述中写明目标频率，记录日期与次数后由 Agent 复盘坚持曲线。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.textPrimary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "软件默认只内置所有人都需要的基础记录，私人记录完全由你自己创建、命名并决定是否授权 Agent 分析。",
                        style = MaterialTheme.typography.labelMedium,
                        color = c.textSecondary
                    )
                }
            }
        }

        if (trackers.isEmpty()) {
            item {
                ZineFoldedCard(variant = 1, containerColor = c.surface) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ZineIconBadge(Icons.Rounded.AutoGraph, c.primary, c.primarySoft, 46.dp)
                        Text("还没有自定义记录表", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                        Text(
                            text = "点上方「新建记录表」，或对语音说「新建自定义记录表跑步，描述记录有氧训练，单位公里」",
                            style = MaterialTheme.typography.labelMedium,
                            color = c.textSecondary
                        )
                    }
                }
            }
        } else {
            items(trackers, key = { it.id }) { tracker ->
                val report = analyticsMap[tracker.id]
                val trackerEntries = entriesByTracker[tracker.id].orEmpty()
                val isExpanded = expandedTrackerIds.contains(tracker.id)
                val accentColor = Color(tracker.accentHex)

                ZineFoldedCard(
                    variant = (tracker.id % 3L).toInt(),
                    containerColor = c.surface,
                    contentPadding = PaddingValues(16.dp)
                ) {
                    // Header Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = tracker.name,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = c.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                ZineRibbonBadge(
                                    text = "${tracker.mode.label} · ${tracker.unit}",
                                    containerColor = accentColor,
                                    contentColor = Color.White,
                                    variant = (tracker.id % 3L).toInt()
                                )
                            }
                            if (tracker.description.isNotBlank()) {
                                Text(
                                    text = tracker.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = c.textSecondary
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (tracker.allowAgentAnalysis) "已授权 Agent 分析" else "仅本地离线（未授权云端）",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (tracker.allowAgentAnalysis) c.primary else c.amber
                                )
                                if (tracker.voiceKeywords.isNotBlank()) {
                                    Text(
                                        text = "语音词：${tracker.voiceKeywords}",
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
                                contentDescription = "编辑表",
                                onClick = { editingTracker = tracker }
                            )
                            ZineIconButton(
                                icon = Icons.Rounded.DeleteOutline,
                                contentDescription = "删除表",
                                onClick = { confirmDeleteTracker = tracker },
                                iconTint = c.rose
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    // Offline metrics strip
                    if (report != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TrackerMetricPill(
                                label = "总次数",
                                value = "${report.totalCount} 次",
                                modifier = Modifier.weight(1f)
                            )
                            TrackerMetricPill(
                                label = "活跃天数",
                                value = "${report.activeDays} 天",
                                modifier = Modifier.weight(1f)
                            )
                            TrackerMetricPill(
                                label = "近7天",
                                value = "${report.recent7DaysCount} 次",
                                modifier = Modifier.weight(1f)
                            )
                            TrackerMetricPill(
                                label = if (report.averageIntervalDays != null) "均间隔" else "最长连击",
                                value = report.averageIntervalDays?.let {
                                    "${String.format(Locale.US, "%.1f", it)}天"
                                } ?: "${report.longestStreakDays}天",
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Spacer(Modifier.height(10.dp))

                        // 30-day frequency heatmap strip
                        Text(
                            text = "近 30 天记录热力条（右端为今日）",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textSecondary
                        )
                        Spacer(Modifier.height(4.dp))
                        val timeline = report.dailyTimeline
                        val maxCount = (timeline.maxOfOrNull { it.totalCount } ?: 1).coerceAtLeast(1)
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(22.dp)
                        ) {
                            val n = timeline.size.coerceAtLeast(1)
                            val gap = 2.dp.toPx()
                            val cellW = ((size.width - gap * (n - 1)) / n).coerceAtLeast(2f)
                            timeline.forEachIndexed { idx, pt ->
                                val left = idx * (cellW + gap)
                                val intensity = if (pt.totalCount == 0) 0f else (0.3f + 0.7f * (pt.totalCount.toFloat() / maxCount))
                                val fill = if (pt.totalCount == 0) c.raised else accentColor.copy(alpha = intensity)
                                drawRect(color = fill, topLeft = Offset(left, 0f), size = Size(cellW, size.height))
                                drawRect(
                                    color = c.inkBorder.copy(alpha = if (pt.totalCount > 0) 0.75f else 0.25f),
                                    topLeft = Offset(left, 0f),
                                    size = Size(cellW, size.height),
                                    style = Stroke(width = 1.dp.toPx())
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    // Action Buttons Row 1: +1 Quick Log & Backdate Entry
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ZineButton(
                            text = "+1 今日打卡",
                            onClick = {
                                onAddEntry(
                                    CustomTrackerEntry(
                                        trackerId = tracker.id,
                                        occurredDate = LocalDate.now().toString(),
                                        count = 1
                                    )
                                )
                            },
                            variant = ZineButtonVariant.PRIMARY,
                            accentColor = accentColor,
                            icon = Icons.Rounded.AddTask,
                            showArrow = false,
                            modifier = Modifier.weight(1f)
                        )
                        ZineButton(
                            text = "补录日期",
                            onClick = { entryTargetTracker = tracker },
                            variant = ZineButtonVariant.SECONDARY,
                            icon = Icons.Rounded.EditCalendar,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    // Action Buttons Row 2: Transparent Preview & Agent Analysis
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ZineButton(
                            text = "预览数据包",
                            onClick = {
                                val json = onPreviewTrackerPayload(tracker.id)
                                previewPayloadState = tracker to json
                            },
                            variant = ZineButtonVariant.SECONDARY,
                            icon = Icons.Rounded.Visibility,
                            modifier = Modifier.weight(1f)
                        )
                        ZineButton(
                            text = "Agent 分析",
                            onClick = { onRunTrackerAnalysis(tracker.id) },
                            variant = ZineButtonVariant.PRIMARY,
                            accentColor = c.accent,
                            icon = Icons.Rounded.AutoAwesome,
                            showArrow = false,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Expandable Entry History
                    if (trackerEntries.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    expandedTrackerIds = if (isExpanded) {
                                        expandedTrackerIds - tracker.id
                                    } else {
                                        expandedTrackerIds + tracker.id
                                    }
                                }
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "历史打卡记录（共 ${trackerEntries.size} 条）",
                                style = MaterialTheme.typography.labelMedium,
                                color = c.accent
                            )
                            Icon(
                                if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = c.accent
                            )
                        }

                        if (isExpanded) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                trackerEntries.take(15).forEach { entry ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = buildString {
                                                    append(entry.occurredDate)
                                                    append(" · ${entry.count} 次")
                                                    entry.numericValue?.let { append(" · $it ${tracker.unit}") }
                                                },
                                                style = MaterialTheme.typography.labelMedium.tnum(),
                                                color = c.textPrimary
                                            )
                                            if (entry.note.isNotBlank()) {
                                                Text(
                                                    text = entry.note,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = c.textSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            ZineIconButton(
                                                icon = Icons.Rounded.Edit,
                                                contentDescription = "编辑打卡",
                                                onClick = { editingEntry = tracker to entry }
                                            )
                                            ZineIconButton(
                                                icon = Icons.Rounded.DeleteOutline,
                                                contentDescription = "删除打卡",
                                                onClick = { onDeleteEntry(entry.id) },
                                                iconTint = c.rose
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateTracker) {
        CustomTrackerFormDialog(
            initial = null,
            onDismiss = { showCreateTracker = false },
            onConfirm = { created ->
                onAddTracker(created)
                showCreateTracker = false
            }
        )
    }

    editingTracker?.let { current ->
        CustomTrackerFormDialog(
            initial = current,
            onDismiss = { editingTracker = null },
            onConfirm = { updated ->
                onUpdateTracker(updated)
                editingTracker = null
            }
        )
    }

    entryTargetTracker?.let { tracker ->
        CustomTrackerEntryDialog(
            tracker = tracker,
            initial = null,
            onDismiss = { entryTargetTracker = null },
            onConfirm = { entry ->
                onAddEntry(entry)
                entryTargetTracker = null
            }
        )
    }

    editingEntry?.let { (tracker, entry) ->
        CustomTrackerEntryDialog(
            tracker = tracker,
            initial = entry,
            onDismiss = { editingEntry = null },
            onConfirm = { updated ->
                onUpdateEntry(updated)
                editingEntry = null
            }
        )
    }

    previewPayloadState?.let { (tracker, json) ->
        ZineDialog(
            title = "Agent 透明数据包预览",
            subtitle = "发送给 Agent 的全部内容如下（不含密码本与密钥）",
            onDismiss = { previewPayloadState = null },
            confirmContent = {
                ZineButton(
                    text = "立即发起分析",
                    onClick = {
                        previewPayloadState = null
                        onRunTrackerAnalysis(tracker.id)
                    },
                    variant = ZineButtonVariant.PRIMARY,
                    icon = Icons.Rounded.AutoAwesome
                )
            }
        ) {
            Text(
                text = json,
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.labelSmall,
                color = c.textPrimary
            )
        }
    }

    confirmDeleteTracker?.let { target ->
        ZineDialog(
            title = "删除自定义记录表",
            subtitle = "此操作将同步删除「${target.name}」下的所有历史打卡记录",
            onDismiss = { confirmDeleteTracker = null },
            confirmContent = {
                ZineButton(
                    text = "确认删除",
                    onClick = {
                        onDeleteTracker(target.id)
                        confirmDeleteTracker = null
                    },
                    variant = ZineButtonVariant.DANGER,
                    icon = Icons.Rounded.DeleteForever
                )
            }
        ) {
            Text(
                text = "删除后无法恢复。如仍需保留数据，请点击取消。",
                style = MaterialTheme.typography.bodyMedium,
                color = c.textSecondary
            )
        }
    }
}

@Composable
private fun TrackerMetricPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val c = ZineTheme.colors
    Column(
        modifier = modifier.padding(vertical = 2.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = c.textSecondary, maxLines = 1)
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.tnum(),
            color = c.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CustomTrackerFormDialog(
    initial: CustomTracker?,
    onDismiss: () -> Unit,
    onConfirm: (CustomTracker) -> Unit
) {
    val c = ZineTheme.colors
    val accentChoices = listOf(0xFF0F766EL, 0xFF1D4ED8L, 0xFFD97706L, 0xFF4F46E5L, 0xFF15803DL, 0xFFDC2626L)

    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var description by remember { mutableStateOf(initial?.description.orEmpty()) }
    var mode by remember { mutableStateOf(initial?.mode ?: TrackerMode.COUNT) }
    var unit by remember { mutableStateOf(initial?.unit ?: mode.defaultUnit) }
    var targetPerWeekText by remember { mutableStateOf(initial?.targetPerWeek?.toString().orEmpty()) }
    var voiceKeywords by remember { mutableStateOf(initial?.voiceKeywords.orEmpty()) }
    var allowAgent by remember { mutableStateOf(initial?.allowAgentAnalysis ?: true) }
    var accentHex by remember { mutableStateOf(initial?.accentHex ?: accentChoices.first()) }

    ZineDialog(
        title = if (initial == null) "新建自定义记录表" else "编辑自定义记录表",
        subtitle = "填写清晰的表描述，Agent 就能理解你的记录含义并给出针对性复盘",
        onDismiss = onDismiss,
        confirmContent = {
            ZineButton(
                text = "保存",
                onClick = {
                    val weekly = targetPerWeekText.toIntOrNull()?.takeIf { it > 0 }
                    val item = (initial ?: CustomTracker(name = name.trim())).copy(
                        name = name.trim(),
                        description = description.trim(),
                        mode = mode,
                        unit = unit.trim().ifBlank { mode.defaultUnit },
                        accentHex = accentHex,
                        targetPerWeek = weekly,
                        voiceKeywords = voiceKeywords.trim(),
                        allowAgentAnalysis = allowAgent
                    )
                    onConfirm(item)
                },
                enabled = name.isNotBlank(),
                variant = ZineButtonVariant.PRIMARY
            )
        }
    ) {
        ZineInputField(
            value = name,
            onValueChange = { name = it },
            label = "表名",
            placeholder = "如：跑步 / 阅读 / 喝水 / 任意你关心的习惯"
        )
        ZineInputField(
            value = description,
            onValueChange = { description = it },
            label = "表描述（供 Agent 理解分析重点）",
            placeholder = "说明你想追踪什么、希望 Agent 重点分析哪些规律",
            singleLine = false,
            minLines = 2,
            maxLines = 4
        )
        Text("计量模式", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(TrackerMode.entries) { m ->
                ZineChip(
                    label = m.label,
                    selected = mode == m,
                    onClick = {
                        mode = m
                        if (unit.isBlank() || TrackerMode.entries.any { it.defaultUnit == unit }) {
                            unit = m.defaultUnit
                        }
                    }
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ZineInputField(
                value = unit,
                onValueChange = { unit = it },
                label = "单位",
                placeholder = "次/公里/分钟",
                modifier = Modifier.weight(1f)
            )
            ZineInputField(
                value = targetPerWeekText,
                onValueChange = { targetPerWeekText = it },
                label = "每周目标次数（可选）",
                placeholder = "如 4",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
        }
        ZineInputField(
            value = voiceKeywords,
            onValueChange = { voiceKeywords = it },
            label = "语音触发别名（逗号分隔，可选）",
            placeholder = "如：晨跑,慢跑"
        )
        Text("标识色", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(accentChoices) { hex ->
                ZineChip(
                    label = if (accentHex == hex) "已选" else "色块",
                    selected = accentHex == hex,
                    onClick = { accentHex = hex },
                    accent = Color(hex)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("允许发送给 Agent 分析", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                Text("关闭后绝不向云端接口发送此表数据，仅本机统计", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
            }
            Switch(checked = allowAgent, onCheckedChange = { allowAgent = it })
        }
    }
}

@Composable
private fun CustomTrackerEntryDialog(
    tracker: CustomTracker,
    initial: CustomTrackerEntry?,
    onDismiss: () -> Unit,
    onConfirm: (CustomTrackerEntry) -> Unit
) {
    val c = ZineTheme.colors
    val context = LocalContext.current
    val today = LocalDate.now()

    var selectedDate by remember {
        mutableStateOf(
            initial?.occurredDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today
        )
    }
    var countText by remember { mutableStateOf((initial?.count ?: 1).toString()) }
    var valueText by remember { mutableStateOf(initial?.numericValue?.toString().orEmpty()) }
    var note by remember { mutableStateOf(initial?.note.orEmpty()) }

    ZineDialog(
        title = if (initial == null) "记录 · ${tracker.name}" else "编辑打卡 · ${tracker.name}",
        subtitle = "支持任意历史日期补录与备注",
        onDismiss = onDismiss,
        confirmContent = {
            val countVal = countText.toIntOrNull() ?: 0
            ZineButton(
                text = "保存记录",
                onClick = {
                    val numVal = valueText.toDoubleOrNull()?.takeIf { it.isFinite() }
                    val item = (initial ?: CustomTrackerEntry(trackerId = tracker.id, occurredDate = selectedDate.toString())).copy(
                        occurredDate = selectedDate.toString(),
                        count = countVal.coerceAtLeast(1),
                        numericValue = numVal,
                        note = note.trim()
                    )
                    onConfirm(item)
                },
                enabled = countVal > 0,
                variant = ZineButtonVariant.PRIMARY
            )
        }
    ) {
        Text("发生日期：$selectedDate", style = MaterialTheme.typography.titleMedium.tnum(), color = c.primary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                ZineChip("今天", selectedDate == today, { selectedDate = today })
            }
            item {
                ZineChip("昨天", selectedDate == today.minusDays(1), { selectedDate = today.minusDays(1) })
            }
            item {
                ZineChip("前天", selectedDate == today.minusDays(2), { selectedDate = today.minusDays(2) })
            }
            item {
                ZineChip("选日期...", false, {
                    DatePickerDialog(
                        context,
                        { _, y, m, d -> selectedDate = LocalDate.of(y, m + 1, d) },
                        selectedDate.year,
                        selectedDate.monthValue - 1,
                        selectedDate.dayOfMonth
                    ).show()
                }, accent = c.accent)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ZineInputField(
                value = countText,
                onValueChange = { countText = it },
                label = "次数",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
            if (tracker.mode == TrackerMode.VALUE || tracker.mode == TrackerMode.DURATION || tracker.unit != "次") {
                ZineInputField(
                    value = valueText,
                    onValueChange = { valueText = it },
                    label = "数值 (${tracker.unit}，可选)",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
            }
        }
        ZineInputField(
            value = note,
            onValueChange = { note = it },
            label = "备注（可选）",
            placeholder = "记录状态、感受或地点..."
        )
    }
}
