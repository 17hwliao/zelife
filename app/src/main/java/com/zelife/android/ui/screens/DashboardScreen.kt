package com.zelife.android.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zelife.android.R
import com.zelife.android.data.db.LifeDashboardSnapshot
import com.zelife.android.data.model.Formatters
import com.zelife.android.data.model.TodoItem
import com.zelife.android.ui.components.*
import com.zelife.android.ui.theme.AppleTheme
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun DashboardScreen(
    snapshot: LifeDashboardSnapshot,
    exactAlarmGranted: Boolean,
    onRequestExactAlarm: () -> Unit,
    onNavigateTab: (AppTab) -> Unit,
    onToggleTodo: (TodoItem) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenVoice: () -> Unit,
    onToggleHideAmounts: () -> Unit
) {
    val c = AppleTheme.colors
    val today = LocalDate.now()
    val greeting = when (LocalTime.now().hour) {
        in 5..11 -> "早安"
        in 12..17 -> "下午好"
        else -> "晚上好"
    }
    val dayOfWeek = today.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.CHINA)
    val nextReminder = snapshot.todos.firstOrNull { it.hasFutureReminder() }
    val pendingTodos = snapshot.todos.filter { !it.isCompleted }
    val finance = snapshot.financeSummary
    val sleep = snapshot.sleepSummary
    val hide = snapshot.settings.hideAmounts

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Apple-style Greeting Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 6.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.zelife_icon),
                        contentDescription = "zelife",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "${today.monthValue}月${today.dayOfMonth}日 · $dayOfWeek",
                            style = MaterialTheme.typography.labelMedium,
                            color = c.textSecondary
                        )
                        Text(
                            text = "$greeting · zelife",
                            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold),
                            color = c.textPrimary
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onToggleHideAmounts),
                        shape = CircleShape,
                        color = c.card
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (hide) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "隐私显示",
                                tint = c.textSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenSettings),
                        shape = CircleShape,
                        color = c.card
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "设置",
                                tint = c.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        // Brand Cover Banner Card
        item {
            AppleBentoCard(
                cornerRadius = 24.dp,
                contentPadding = PaddingValues(0.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.zelife_cover),
                    contentDescription = "zelife cover",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                )
            }
        }

        // Exact alarm permission soft banner if needed
        if (!exactAlarmGranted) {
            item {
                AppleBentoCard(
                    containerColor = c.amberSoft,
                    contentPadding = PaddingValues(14.dp),
                    onClick = onRequestExactAlarm
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AppleIconBadge(Icons.Rounded.AlarmOn, c.amber, c.card)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "开启精确到分钟的原生闹钟权限",
                                style = MaterialTheme.typography.titleMedium,
                                color = c.textPrimary
                            )
                            Text(
                                text = "确保息屏与省电模式下按分秒准时提醒",
                                style = MaterialTheme.typography.labelMedium,
                                color = c.textSecondary
                            )
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = c.amber)
                    }
                }
            }
        }

        // Focus Card: Next Minute-Exact Reminder
        item {
            AppleBentoCard(
                onClick = { onNavigateTab(AppTab.TODO) },
                contentPadding = PaddingValues(18.dp)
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
                        AppleIconBadge(Icons.Rounded.NotificationsActive, c.sage, c.sageSoft)
                        Column {
                            Text("下一条精准提醒", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                            Text(
                                text = nextReminder?.title ?: "当前暂无未来提醒",
                                style = MaterialTheme.typography.titleMedium,
                                color = c.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (nextReminder?.remindAtMillis != null) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = c.sageSoft
                        ) {
                            Text(
                                text = Formatters.formatDateTime(nextReminder.remindAtMillis),
                                style = MaterialTheme.typography.labelMedium,
                                color = c.sage,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "待完成 ${pendingTodos.size} 项 · 支持精确到分钟原生提醒",
                        style = MaterialTheme.typography.labelMedium,
                        color = c.textSecondary
                    )
                    Text(
                        text = "管理全部 ›",
                        style = MaterialTheme.typography.labelMedium,
                        color = c.sage
                    )
                }
            }
        }

        // Two-Column Bento Row: Finance + Sleep
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Finance Bento Card
                AppleBentoCard(
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigateTab(AppTab.FINANCE) },
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppleIconBadge(Icons.Rounded.AccountBalanceWallet, c.amber, c.amberSoft, 34.dp)
                        Text(
                            text = "${(finance.budgetUsageRatio * 100).toInt()}% 预算",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (finance.budgetUsageRatio > 0.9f) c.rose else c.amber
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("本月花销", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = Formatters.formatCurrency(finance.monthExpenseCents, hide),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = c.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(8.dp))
                    AppleSoftProgressBar(
                        progress = finance.budgetUsageRatio,
                        color = if (finance.budgetUsageRatio > 0.9f) c.rose else c.amber,
                        height = 6.dp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "净资产 ${Formatters.formatCurrency(finance.totalAssetsCents, hide)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Sleep Bento Card
                AppleBentoCard(
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigateTab(AppTab.SLEEP) },
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppleIconBadge(Icons.Rounded.Bedtime, c.indigo, c.indigoSoft, 34.dp)
                        Text(
                            text = if (snapshot.settings.activeSleepStartMillis != null) "计时中" else "近7天",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.indigo
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("昨晚睡眠", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = sleep.lastRecord?.let { Formatters.formatDurationMinutes(it.durationMinutes) } ?: "--",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = c.textPrimary
                    )
                    Spacer(Modifier.height(8.dp))
                    val ratio = if (sleep.targetMinutes > 0 && sleep.lastRecord != null) {
                        sleep.lastRecord.durationMinutes.toFloat() / sleep.targetMinutes.toFloat()
                    } else 0f
                    AppleSoftProgressBar(progress = ratio, color = c.indigo, height = 6.dp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "均长 ${Formatters.formatDurationMinutes(sleep.averageMinutes)} · 目标 ${Formatters.formatDurationMinutes(sleep.targetMinutes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Two-Column Bento Row: Vault Security + Voice AI Quick Trigger
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AppleBentoCard(
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigateTab(AppTab.VAULT) },
                    contentPadding = PaddingValues(16.dp)
                ) {
                    AppleIconBadge(Icons.Rounded.Lock, c.slate, c.slateSoft, 34.dp)
                    Spacer(Modifier.height(10.dp))
                    Text("加密密码本", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${snapshot.vaultEntries.size} 条 · 硬件 AES-256",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textSecondary
                    )
                }

                AppleBentoCard(
                    modifier = Modifier.weight(1f),
                    containerColor = c.sageSoft,
                    onClick = onOpenVoice,
                    contentPadding = PaddingValues(16.dp)
                ) {
                    AppleIconBadge(Icons.Rounded.GraphicEq, c.sage, c.card, 34.dp)
                    Spacer(Modifier.height(10.dp))
                    Text("一句话速记", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (snapshot.settings.voiceApiConfig.enabled) "云端 AI + 本地双引擎" else "离线语音路由已就绪",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.sage
                    )
                }
            }
        }

        // Today's Quick Todo List
        item {
            AppleSectionHeader(
                title = "今日待办清单",
                actionText = "查看全部",
                onAction = { onNavigateTab(AppTab.TODO) }
            )
        }

        if (pendingTodos.isEmpty()) {
            item {
                AppleBentoCard(contentPadding = PaddingValues(20.dp)) {
                    Text(
                        text = "今天的所有待办都已完成，享受轻松的一天。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.textSecondary
                    )
                }
            }
        } else {
            items(pendingTodos.take(4), key = { it.id }) { todo ->
                AppleBentoCard(
                    cornerRadius = 18.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    onClick = { onToggleTodo(todo) }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = if (todo.isCompleted) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = "完成状态",
                            tint = if (todo.isCompleted) c.sage else c.textSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = todo.title,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Medium,
                                    textDecoration = if (todo.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                                ),
                                color = if (todo.isCompleted) c.textSecondary else c.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (todo.remindAtMillis != null) {
                                Text(
                                    text = "⏰ ${Formatters.formatDateTime(todo.remindAtMillis)} · ${todo.repeatRule.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.sage
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
