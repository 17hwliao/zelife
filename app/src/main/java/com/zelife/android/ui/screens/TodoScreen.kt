package com.zelife.android.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.zelife.android.data.model.Formatters
import com.zelife.android.data.model.RepeatRule
import com.zelife.android.data.model.TodoItem
import com.zelife.android.data.model.TodoPriority
import com.zelife.android.ui.components.*
import com.zelife.android.ui.theme.ZineTheme
import com.zelife.android.ui.theme.tnum
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

private enum class TodoFilter(val label: String) {
    PENDING("待完成"),
    REMINDERS("精准提醒"),
    COMPLETED("已完成"),
    ALL("全部")
}

@Composable
fun TodoScreen(
    todos: List<TodoItem>,
    initialSearchQuery: String = "",
    searchNonce: Int = 0,
    exactAlarmGranted: Boolean,
    onRequestExactAlarm: () -> Unit,
    onAddTodo: (String, String, Long?, RepeatRule, TodoPriority, String) -> Unit,
    onUpdateTodo: (TodoItem) -> Unit,
    onRescheduleTodo: (Long, Long) -> Unit,
    onToggleTodo: (TodoItem) -> Unit,
    onDeleteTodo: (Long) -> Unit,
    onOpenVault: () -> Unit
) {
    val c = ZineTheme.colors
    var filter by remember { mutableStateOf(TodoFilter.PENDING) }
    var searchQuery by remember(initialSearchQuery, searchNonce) { mutableStateOf(initialSearchQuery) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingTodo by remember { mutableStateOf<TodoItem?>(null) }
    val nowMs = System.currentTimeMillis()
    val zone = ZoneId.systemDefault()

    val filtered = remember(todos, filter, searchQuery) {
        todos.filter { item ->
            val matchFilter = when (filter) {
                TodoFilter.PENDING -> !item.isCompleted
                TodoFilter.REMINDERS -> !item.isCompleted && item.remindAtMillis != null
                TodoFilter.COMPLETED -> item.isCompleted
                TodoFilter.ALL -> true
            }
            val matchSearch = searchQuery.isBlank() ||
                item.title.contains(searchQuery, true) ||
                item.notes.contains(searchQuery, true)
            matchFilter && matchSearch
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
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
                    Text("日程待办", style = MaterialTheme.typography.headlineLarge, color = c.textPrimary)
                    Text("精确到分钟的原生提醒 · 支持快捷推迟与编辑", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ZineIconButton(
                        icon = Icons.Rounded.Shield,
                        contentDescription = "打开密码本",
                        onClick = onOpenVault
                    )
                    ZineButton(
                        text = "新建",
                        onClick = { showCreateDialog = true },
                        variant = ZineButtonVariant.PRIMARY,
                        icon = Icons.Rounded.Add,
                        showArrow = false
                    )
                }
            }
        }

        if (!exactAlarmGranted) {
            item {
                ZineFoldedCard(
                    variant = 2,
                    containerColor = c.amberSoft,
                    contentPadding = PaddingValues(14.dp),
                    onClick = onRequestExactAlarm
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.Alarm, null, tint = c.amber)
                        Text(
                            text = "未授予系统「精确闹钟」权限，点击前往开启",
                            style = MaterialTheme.typography.labelMedium,
                            color = c.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(Icons.Rounded.ChevronRight, null, tint = c.amber)
                    }
                }
            }
        }

        item {
            ZineInputField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "搜索待办标题或备注...",
                leadingIcon = Icons.Rounded.Search,
                trailingContent = if (searchQuery.isNotEmpty()) {
                    {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "清空搜索",
                            tint = c.textSecondary,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { searchQuery = "" }
                        )
                    }
                } else null
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(TodoFilter.entries) { f ->
                    ZineChip(
                        label = f.label,
                        selected = filter == f,
                        onClick = { filter = f }
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                ZineFoldedCard(variant = 0, containerColor = c.surface) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ZineIconBadge(Icons.Rounded.EventAvailable, c.primary, c.primarySoft, 44.dp)
                        Text("当前筛选暂无待办", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                        Text("点击右上角「新建」或底部语音按钮快速创建", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { item ->
                val isOverdue = !item.isCompleted && item.remindAtMillis != null && item.remindAtMillis < nowMs
                ZineFoldedCard(
                    variant = (item.id % 3L).toInt(),
                    containerColor = if (isOverdue) c.roseSoft else c.surface,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ZineIconButton(
                            icon = if (item.isCompleted) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = "切换完成状态",
                            onClick = { onToggleTodo(item) },
                            iconTint = if (item.isCompleted) c.primary else if (isOverdue) c.rose else c.textSecondary,
                            containerColor = c.raised
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        textDecoration = if (item.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                                    ),
                                    color = if (item.isCompleted) c.textSecondary else c.textPrimary,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (item.priority == TodoPriority.HIGH && !item.isCompleted) {
                                    ZineRibbonBadge("重要", containerColor = c.rose, contentColor = Color.White)
                                }
                                if (isOverdue) {
                                    ZineRibbonBadge("已逾期", containerColor = c.rose, contentColor = Color.White, variant = 1)
                                }
                            }
                            if (item.notes.isNotBlank()) {
                                Text(
                                    text = item.notes,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = c.textSecondary
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (item.remindAtMillis != null) {
                                    Text(
                                        text = "提醒：${Formatters.formatDateTime(item.remindAtMillis)}",
                                        style = MaterialTheme.typography.labelSmall.tnum().copy(fontWeight = FontWeight.Bold),
                                        color = if (isOverdue) c.rose else c.primary
                                    )
                                }
                                if (item.repeatRule != RepeatRule.NONE) {
                                    Text(
                                        text = "· ${item.repeatRule.label}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = c.accent
                                    )
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            ZineIconButton(
                                icon = Icons.Rounded.Edit,
                                contentDescription = "编辑待办",
                                onClick = { editingTodo = item }
                            )
                            ZineIconButton(
                                icon = Icons.Rounded.DeleteOutline,
                                contentDescription = "删除待办",
                                onClick = { onDeleteTodo(item.id) },
                                iconTint = c.rose
                            )
                        }
                    }

                    // Quick snooze/reschedule row for active todos
                    if (!item.isCompleted) {
                        Spacer(Modifier.height(10.dp))
                        val baseMillis = maxOf(System.currentTimeMillis(), item.remindAtMillis ?: System.currentTimeMillis())
                        val tomorrowMorning = LocalDate.now(zone).plusDays(1).atTime(9, 0)
                            .atZone(zone).toInstant().toEpochMilli()
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                ZineChip(
                                    label = "+10分钟",
                                    selected = false,
                                    onClick = { onRescheduleTodo(item.id, baseMillis + 10 * 60_000L) },
                                    accent = c.accent
                                )
                            }
                            item {
                                ZineChip(
                                    label = "+1小时",
                                    selected = false,
                                    onClick = { onRescheduleTodo(item.id, baseMillis + 60 * 60_000L) },
                                    accent = c.accent
                                )
                            }
                            item {
                                ZineChip(
                                    label = "推迟到明早9点",
                                    selected = false,
                                    onClick = { onRescheduleTodo(item.id, tomorrowMorning) },
                                    accent = c.amber
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        TodoFormDialog(
            initial = null,
            onDismiss = { showCreateDialog = false },
            onConfirm = { title, notes, remindMs, repeat, priority ->
                onAddTodo(title, notes, remindMs, repeat, priority, "日程")
                showCreateDialog = false
            }
        )
    }

    editingTodo?.let { target ->
        TodoFormDialog(
            initial = target,
            onDismiss = { editingTodo = null },
            onConfirm = { title, notes, remindMs, repeat, priority ->
                onUpdateTodo(
                    target.copy(
                        title = title,
                        notes = notes,
                        dueAtMillis = remindMs,
                        remindAtMillis = remindMs,
                        repeatRule = repeat,
                        priority = priority
                    )
                )
                editingTodo = null
            }
        )
    }
}

@Composable
private fun TodoFormDialog(
    initial: TodoItem?,
    onDismiss: () -> Unit,
    onConfirm: (String, String, Long?, RepeatRule, TodoPriority) -> Unit
) {
    val c = ZineTheme.colors
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()

    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }
    var enableReminder by remember { mutableStateOf(initial?.remindAtMillis != null || initial == null) }
    var selectedDateTime by remember {
        mutableStateOf(
            initial?.remindAtMillis?.let {
                LocalDateTime.ofInstant(Instant.ofEpochMilli(it), zone).withSecond(0).withNano(0)
            } ?: LocalDateTime.now().plusMinutes(30).withSecond(0).withNano(0)
        )
    }
    var repeatRule by remember { mutableStateOf(initial?.repeatRule ?: RepeatRule.NONE) }
    var priority by remember { mutableStateOf(initial?.priority ?: TodoPriority.NORMAL) }

    fun pickDateThenTime() {
        DatePickerDialog(
            context,
            { _, year, month, day ->
                val date = LocalDate.of(year, month + 1, day)
                TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        selectedDateTime = LocalDateTime.of(date, LocalTime.of(hour, minute))
                        enableReminder = true
                    },
                    selectedDateTime.hour,
                    selectedDateTime.minute,
                    true
                ).show()
            },
            selectedDateTime.year,
            selectedDateTime.monthValue - 1,
            selectedDateTime.dayOfMonth
        ).show()
    }

    ZineDialog(
        title = if (initial == null) "新建待办与精准提醒" else "编辑待办",
        onDismiss = onDismiss,
        confirmContent = {
            ZineButton(
                text = "保存",
                onClick = {
                    val remindMillis = if (enableReminder) {
                        selectedDateTime.atZone(zone).toInstant().toEpochMilli()
                    } else null
                    onConfirm(title.trim(), notes.trim(), remindMillis, repeatRule, priority)
                },
                enabled = title.isNotBlank(),
                variant = ZineButtonVariant.PRIMARY
            )
        }
    ) {
        ZineInputField(
            value = title,
            onValueChange = { title = it },
            label = "待办标题",
            placeholder = "要做什么？"
        )
        ZineInputField(
            value = notes,
            onValueChange = { notes = it },
            label = "备注（可选）",
            placeholder = "补充细节",
            singleLine = false,
            maxLines = 3
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("开启精确到分钟提醒", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
            Switch(checked = enableReminder, onCheckedChange = { enableReminder = it })
        }

        if (enableReminder) {
            val millis = selectedDateTime.atZone(zone).toInstant().toEpochMilli()
            ZineButton(
                text = "提醒时间：${Formatters.formatDateTime(millis)}（点此修改）",
                onClick = { pickDateThenTime() },
                variant = ZineButtonVariant.SECONDARY,
                icon = Icons.Rounded.Schedule,
                modifier = Modifier.fillMaxWidth()
            )

            val presets = remember {
                val now = LocalDateTime.now().withSecond(0).withNano(0)
                val tonight20 = now.toLocalDate().atTime(20, 0)
                val eveningPreset = if (tonight20.isAfter(now)) {
                    "今晚20:00" to tonight20
                } else {
                    "明晚20:00" to tonight20.plusDays(1)
                }
                listOf(
                    "10分钟后" to now.plusMinutes(10),
                    "1小时后" to now.plusHours(1),
                    eveningPreset,
                    "明早09:00" to now.toLocalDate().plusDays(1).atTime(9, 0)
                )
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(presets) { (label, dt) ->
                    ZineChip(label = label, selected = selectedDateTime == dt, onClick = { selectedDateTime = dt })
                }
            }

            Text("重复周期", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(RepeatRule.entries) { rule ->
                    ZineChip(label = rule.label, selected = repeatRule == rule, onClick = { repeatRule = rule }, accent = c.accent)
                }
            }
        }

        Text("优先级", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TodoPriority.entries.forEach { p ->
                ZineChip(
                    label = p.label,
                    selected = priority == p,
                    onClick = { priority = p },
                    accent = if (p == TodoPriority.HIGH) c.rose else c.primary
                )
            }
        }
    }
}
