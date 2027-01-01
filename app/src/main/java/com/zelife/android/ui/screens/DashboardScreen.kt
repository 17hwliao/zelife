package com.zelife.android.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.zelife.android.data.model.*
import com.zelife.android.ui.components.*
import com.zelife.android.ui.theme.ZineMetrics
import com.zelife.android.ui.theme.ZineTheme
import com.zelife.android.ui.theme.tnum
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun DashboardScreen(
    snapshot: LifeDashboardSnapshot,
    financeAnalytics: FinanceAnalyticsReport,
    sleepAnalytics: SleepAnalyticsReport,
    exactAlarmGranted: Boolean,
    onRequestExactAlarm: () -> Unit,
    onNavigateTab: (AppTab) -> Unit,
    onToggleTodo: (TodoItem) -> Unit,
    onQuickLogTracker: (CustomTracker) -> Unit,
    onRunLifeOverviewAnalysis: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenVoice: () -> Unit,
    onToggleHideAmounts: () -> Unit
) {
    val c = ZineTheme.colors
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
    val nowMs = System.currentTimeMillis()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Zine Masthead Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.zelife_icon),
                        contentDescription = "zelife",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .border(ZineMetrics.BorderWidth, c.inkBorder)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "${today.monthValue}月${today.dayOfMonth}日 · $dayOfWeek",
                            style = MaterialTheme.typography.labelMedium.tnum(),
                            color = c.textSecondary
                        )
                        Text(
                            text = "$greeting · zelife",
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black),
                            color = c.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ZineIconButton(
                        icon = Icons.Rounded.Shield,
                        contentDescription = "密码本",
                        onClick = { onNavigateTab(AppTab.VAULT) }
                    )
                    ZineIconButton(
                        icon = if (hide) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = "金额隐私打码",
                        onClick = onToggleHideAmounts,
                        containerColor = if (hide) c.amberSoft else c.surface
                    )
                    ZineIconButton(
                        icon = Icons.Rounded.Tune,
                        contentDescription = "设置",
                        onClick = onOpenSettings
                    )
                }
            }
        }

        // Exact alarm permission banner if missing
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
                        ZineIconBadge(Icons.Rounded.AlarmOn, c.amber, c.surface)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("开启系统精确闹钟权限", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                            Text("确保息屏与省电模式下按分钟准点响铃", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = c.amber)
                    }
                }
            }
        }

        // Focus Card: Next Minute-Exact Reminder
        item {
            ZineFoldedCard(
                variant = 0,
                containerColor = c.surface,
                onClick = { onNavigateTab(AppTab.TODO) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        ZineIconBadge(Icons.Rounded.NotificationsActive, c.primary, c.primarySoft)
                        Column(modifier = Modifier.weight(1f)) {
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
                        ZineRibbonBadge(
                            text = Formatters.formatDateTime(nextReminder.remindAtMillis),
                            containerColor = c.primary,
                            contentColor = c.onPrimary
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "待办剩余 ${pendingTodos.size} 项",
                        style = MaterialTheme.typography.labelMedium.tnum(),
                        color = c.textSecondary
                    )
                    Text(
                        text = "进入日程管理 →",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = c.primary
                    )
                }
            }
        }

        // Two-Column Bento: Finance Analytics + Sleep Score
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ZineFoldedCard(
                    modifier = Modifier.weight(1f),
                    variant = 1,
                    containerColor = c.surface,
                    contentPadding = PaddingValues(14.dp),
                    onClick = { onNavigateTab(AppTab.FINANCE) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ZineIconBadge(Icons.Rounded.AccountBalanceWallet, c.amber, c.amberSoft, 34.dp)
                        Text(
                            text = "${(finance.budgetUsageRatio * 100).toInt()}% 预算",
                            style = MaterialTheme.typography.labelSmall.tnum().copy(fontWeight = FontWeight.Bold),
                            color = if (finance.budgetUsageRatio > 0.9f) c.rose else c.amber
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("本月花销", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                    Text(
                        text = Formatters.formatCurrency(finance.monthExpenseCents, hide),
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Black,
                        style = MaterialTheme.typography.headlineSmall.tnum(),
                        color = c.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(6.dp))
                    ZineProgressBar(
                        progress = finance.budgetUsageRatio,
                        color = if (finance.budgetUsageRatio > 0.9f) c.rose else c.amber,
                        height = 8.dp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "月底预计 ${Formatters.formatCurrency(financeAnalytics.projectedMonthEndExpenseCents, hide)}",
                        style = MaterialTheme.typography.labelSmall.tnum(),
                        color = c.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                ZineFoldedCard(
                    modifier = Modifier.weight(1f),
                    variant = 2,
                    containerColor = c.surface,
                    contentPadding = PaddingValues(14.dp),
                    onClick = { onNavigateTab(AppTab.SLEEP) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ZineIconBadge(Icons.Rounded.Bedtime, c.indigo, c.indigoSoft, 34.dp)
                        Text(
                            text = if (snapshot.settings.activeSleepStartMillis != null) {
                                "计时中"
                            } else {
                                "评分 ${sleepAnalytics.sleepScore}"
                            },
                            style = MaterialTheme.typography.labelSmall.tnum().copy(fontWeight = FontWeight.Bold),
                            color = c.indigo
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("昨晚睡眠", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                    Text(
                        text = sleep.lastRecord?.let { Formatters.formatDurationMinutes(it.durationMinutes) } ?: "--",
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Black,
                        style = MaterialTheme.typography.headlineSmall.tnum(),
                        color = c.textPrimary
                    )
                    Spacer(Modifier.height(6.dp))
                    val ratio = if (sleep.targetMinutes > 0 && sleep.lastRecord != null) {
                        sleep.lastRecord.durationMinutes.toFloat() / sleep.targetMinutes.toFloat()
                    } else 0f
                    ZineProgressBar(progress = ratio, color = c.indigo, height = 8.dp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "均入睡 ${sleepAnalytics.averageBedtimeClock} · 目标 ${Formatters.formatDurationMinutes(sleep.targetMinutes)}",
                        style = MaterialTheme.typography.labelSmall.tnum(),
                        color = c.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Voice Control + Full Life Agent Analysis Strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ZineFoldedCard(
                    modifier = Modifier.weight(1f),
                    variant = 0,
                    containerColor = c.primarySoft,
                    contentPadding = PaddingValues(14.dp),
                    onClick = onOpenVoice
                ) {
                    ZineIconBadge(Icons.Rounded.GraphicEq, c.primary, c.surface, 34.dp)
                    Spacer(Modifier.height(8.dp))
                    Text("全操作语音控制", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                    Text(
                        text = "一句多指令 · 记账/待办/打卡/分析",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                ZineFoldedCard(
                    modifier = Modifier.weight(1f),
                    variant = 1,
                    containerColor = c.accentSoft,
                    contentPadding = PaddingValues(14.dp),
                    onClick = onRunLifeOverviewAnalysis
                ) {
                    ZineIconBadge(Icons.Rounded.AutoAwesome, c.accent, c.surface, 34.dp)
                    Spacer(Modifier.height(8.dp))
                    Text("Agent 生活分析", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                    Text(
                        text = "花销 · 睡眠 · 自定义记录联合洞察",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Custom Trackers Quick-Log Strip
        item {
            ZineSectionHeader(
                title = "自定义记录快捷打卡",
                actionText = "管理记录表",
                onAction = { onNavigateTab(AppTab.TRACKERS) }
            )
            Spacer(Modifier.height(8.dp))
            if (snapshot.customTrackers.isEmpty()) {
                ZineSpeechBubble(
                    direction = BubbleDirection.LEFT,
                    variant = 1,
                    containerColor = c.surface
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("自由定义属于你的个人记录表", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                            Text("零默认隐私预装，建表后支持一键打卡与 Agent 周期分析", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                        }
                        Spacer(Modifier.width(8.dp))
                        ZineButton(
                            text = "去创建",
                            onClick = { onNavigateTab(AppTab.TRACKERS) },
                            variant = ZineButtonVariant.SECONDARY
                        )
                    }
                }
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(snapshot.customTrackers, key = { it.id }) { tracker ->
                        val rep = snapshot.trackerAnalyticsMap[tracker.id]
                        ZineFoldedCard(
                            modifier = Modifier.width(168.dp),
                            variant = (tracker.id % 3L).toInt(),
                            containerColor = c.surface,
                            contentPadding = PaddingValues(12.dp),
                            onClick = { onQuickLogTracker(tracker) }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = tracker.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = c.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "+1",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Black),
                                    color = Color(tracker.accentHex)
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "近7天 ${rep?.recent7DaysCount ?: 0} 次 · 共 ${rep?.totalCount ?: 0} 次",
                                style = MaterialTheme.typography.labelSmall.tnum(),
                                color = c.textSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Encrypted Vault Entry Card
        item {
            ZineFoldedCard(
                variant = 2,
                containerColor = c.raised,
                contentPadding = PaddingValues(14.dp),
                onClick = { onNavigateTab(AppTab.VAULT) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ZineIconBadge(Icons.Rounded.Lock, c.textPrimary, c.surface, 36.dp)
                        Column {
                            Text("加密密码本", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                            Text(
                                text = "已保管 ${snapshot.vaultEntries.size} 条凭证 · 硬件 Keystore AES-256",
                                style = MaterialTheme.typography.labelSmall.tnum(),
                                color = c.textSecondary
                            )
                        }
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = c.textSecondary)
                }
            }
        }

        // Today's Quick Todo List
        item {
            ZineSectionHeader(
                title = "今日待办清单",
                actionText = "查看全部",
                onAction = { onNavigateTab(AppTab.TODO) }
            )
        }

        if (pendingTodos.isEmpty()) {
            item {
                ZineFoldedCard(variant = 0, containerColor = c.surface) {
                    Text(
                        text = "当前所有待办都已完成，保持轻松节奏。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.textSecondary
                    )
                }
            }
        } else {
            items(pendingTodos.take(4), key = { it.id }) { todo ->
                val overdue = todo.remindAtMillis != null && todo.remindAtMillis < nowMs
                ZineFoldedCard(
                    variant = (todo.id % 3L).toInt(),
                    containerColor = if (overdue) c.roseSoft else c.surface,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    onClick = { onToggleTodo(todo) }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (todo.isCompleted) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = "完成状态",
                            tint = if (todo.isCompleted) c.primary else if (overdue) c.rose else c.textSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = todo.title,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    textDecoration = if (todo.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                                ),
                                color = c.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (todo.remindAtMillis != null) {
                                Text(
                                    text = "${if (overdue) "已逾期 · " else ""}${Formatters.formatDateTime(todo.remindAtMillis)} · ${todo.repeatRule.label}",
                                    style = MaterialTheme.typography.labelSmall.tnum(),
                                    color = if (overdue) c.rose else c.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
