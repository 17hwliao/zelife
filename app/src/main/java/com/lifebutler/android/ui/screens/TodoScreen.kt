package com.lifebutler.android.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.lifebutler.android.data.model.Formatters
import com.lifebutler.android.data.model.RepeatRule
import com.lifebutler.android.data.model.TodoItem
import com.lifebutler.android.data.model.TodoPriority
import com.lifebutler.android.ui.components.AppleBentoCard
import com.lifebutler.android.ui.components.AppleIconBadge
import com.lifebutler.android.ui.components.ApplePillChip
import com.lifebutler.android.ui.theme.AppleTheme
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodoScreen(
    todos: List<TodoItem>,
    exactAlarmGranted: Boolean,
    onRequestExactAlarm: () -> Unit,
    onAddTodo: (String, String, Long?, RepeatRule, TodoPriority, String) -> Unit,
    onToggleTodo: (TodoItem) -> Unit,
    onDeleteTodo: (Long) -> Unit
) {
    val c = AppleTheme.colors
    var filter by remember { mutableStateOf(TodoFilter.PENDING) }
    var showCreateDialog by remember { mutableStateOf(false) }

    val filtered = remember(todos, filter) {
        when (filter) {
            TodoFilter.PENDING -> todos.filter { !it.isCompleted }
            TodoFilter.REMINDERS -> todos.filter { !it.isCompleted && it.remindAtMillis != null }
            TodoFilter.COMPLETED -> todos.filter { it.isCompleted }
            TodoFilter.ALL -> todos
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 112.dp),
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
                    Column {
                        Text("日程与原生提醒", style = MaterialTheme.typography.headlineLarge, color = c.textPrimary)
                        Text(
                            text = "精确到未来具体分钟，息屏准点触发",
                            style = MaterialTheme.typography.labelMedium,
                            color = c.textSecondary
                        )
                    }
                    FilledTonalButton(
                        onClick = { showCreateDialog = true },
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = c.sage,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("新建")
                    }
                }
            }

            if (!exactAlarmGranted) {
                item {
                    AppleBentoCard(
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
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(TodoFilter.entries) { f ->
                        ApplePillChip(
                            label = f.label,
                            selected = filter == f,
                            onClick = { filter = f }
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    AppleBentoCard(contentPadding = PaddingValues(24.dp)) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AppleIconBadge(Icons.Rounded.EventAvailable, c.sage, c.sageSoft, 44.dp)
                            Text("当前分类暂无待办", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                            Text("点击右上角“新建”或底部语音键快速添加", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                        }
                    }
                }
            } else {
                items(filtered, key = { it.id }) { item ->
                    AppleBentoCard(
                        cornerRadius = 20.dp,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            IconButton(
                                onClick = { onToggleTodo(item) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = if (item.isCompleted) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = "勾选",
                                    tint = if (item.isCompleted) c.sage else c.textSecondary
                                )
                            }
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
                                        color = if (item.isCompleted) c.textSecondary else c.textPrimary
                                    )
                                    if (item.priority == TodoPriority.HIGH && !item.isCompleted) {
                                        Surface(shape = RoundedCornerShape(999.dp), color = c.roseSoft) {
                                            Text(
                                                "重要",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = c.rose,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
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
                                        Surface(shape = RoundedCornerShape(999.dp), color = c.sageSoft) {
                                            Text(
                                                text = "⏰ ${Formatters.formatDateTime(item.remindAtMillis)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = c.sage,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                    if (item.repeatRule != RepeatRule.NONE) {
                                        Surface(shape = RoundedCornerShape(999.dp), color = c.blueSoft) {
                                            Text(
                                                text = item.repeatRule.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = c.blue,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            IconButton(
                                onClick = { onDeleteTodo(item.id) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "删除",
                                    tint = c.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateTodoDialog(
            onDismiss = { showCreateDialog = false },
            onConfirm = { title, notes, remindMs, repeat, priority ->
                onAddTodo(title, notes, remindMs, repeat, priority, "日程")
                showCreateDialog = false
            }
        )
    }
}

@Composable
private fun CreateTodoDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String, Long?, RepeatRule, TodoPriority) -> Unit
) {
    val c = AppleTheme.colors
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()

    var title by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var enableReminder by remember { mutableStateOf(true) }
    var selectedDateTime by remember {
        mutableStateOf(LocalDateTime.now().plusMinutes(30).withSecond(0).withNano(0))
    }
    var repeatRule by remember { mutableStateOf(RepeatRule.NONE) }
    var priority by remember { mutableStateOf(TodoPriority.NORMAL) }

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

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.card,
        shape = RoundedCornerShape(26.dp),
        title = { Text("新建待办与精准提醒", color = c.textPrimary, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("要做什么？") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("备注（可选）") },
                    maxLines = 2,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("开启精确到分钟提醒", style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                    Switch(checked = enableReminder, onCheckedChange = { enableReminder = it })
                }

                if (enableReminder) {
                    val millis = selectedDateTime.atZone(zone).toInstant().toEpochMilli()
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { pickDateThenTime() },
                        shape = RoundedCornerShape(14.dp),
                        color = c.sageSoft
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "提醒时间：${Formatters.formatDateTime(millis)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = c.sage
                            )
                            Text("点此修改", style = MaterialTheme.typography.labelSmall, color = c.sage)
                        }
                    }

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
                            ApplePillChip(
                                label = label,
                                selected = selectedDateTime == dt,
                                onClick = { selectedDateTime = dt }
                            )
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(RepeatRule.entries) { rule ->
                            ApplePillChip(
                                label = rule.label,
                                selected = repeatRule == rule,
                                onClick = { repeatRule = rule },
                                accent = c.blue
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TodoPriority.entries.forEach { p ->
                        ApplePillChip(
                            label = p.label,
                            selected = priority == p,
                            onClick = { priority = p },
                            accent = if (p == TodoPriority.HIGH) c.rose else c.sage
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val remindMillis = if (enableReminder) {
                        selectedDateTime.atZone(zone).toInstant().toEpochMilli()
                    } else null
                    onConfirm(title, notes, remindMillis, repeatRule, priority)
                },
                enabled = title.isNotBlank(),
                shape = RoundedCornerShape(999.dp)
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
