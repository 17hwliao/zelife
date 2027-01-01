package com.zelife.android.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zelife.android.data.model.*
import com.zelife.android.ui.components.*
import com.zelife.android.ui.theme.ZineMetrics
import com.zelife.android.ui.theme.ZineTheme
import com.zelife.android.ui.theme.tnum
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun FinanceScreen(
    accounts: List<FinanceAccount>,
    transactions: List<FinanceTransaction>,
    summary: MonthlyFinanceSummary,
    analytics: FinanceAnalyticsReport,
    selectedPeriod: FinancePeriod,
    initialSearchQuery: String = "",
    searchNonce: Int = 0,
    hideAmounts: Boolean,
    onSelectPeriod: (FinancePeriod) -> Unit,
    onToggleHideAmounts: () -> Unit,
    onUpdateMonthlyBudget: (Long) -> Unit,
    onAddTransaction: (TransactionType, Double, String, Long, Long?, String) -> Unit,
    onUpdateTransaction: (FinanceTransaction) -> Unit,
    onDeleteTransaction: (Long) -> Unit,
    onAddAccount: (String, AccountType, Double, Long) -> Unit,
    onUpdateAccount: (FinanceAccount) -> Unit,
    onDeleteAccount: (Long) -> Unit,
    onRunFinanceAnalysis: () -> Unit,
    onOpenImportReport: () -> Unit,
    onOpenExportReport: () -> Unit,
    onOpenVault: () -> Unit
) {
    val c = ZineTheme.colors
    var showTxDialog by remember { mutableStateOf(false) }
    var editingTx by remember { mutableStateOf<FinanceTransaction?>(null) }
    var showAccountDialog by remember { mutableStateOf(false) }
    var accountDialogHint by remember { mutableStateOf<String?>(null) }
    var editingAccount by remember { mutableStateOf<FinanceAccount?>(null) }
    var showBudgetDialog by remember { mutableStateOf(false) }

    LaunchedEffect(accounts.isEmpty()) {
        if (accounts.isEmpty()) {
            showTxDialog = false
            editingTx = null
        }
    }

    var searchQuery by remember(initialSearchQuery, searchNonce) { mutableStateOf(initialSearchQuery) }
    var filterType by remember { mutableStateOf<TransactionType?>(null) }
    var filterAccountId by remember { mutableStateOf<Long?>(null) }

    val accountMap = remember(accounts) { accounts.associateBy { it.id } }

    val filteredTransactions = remember(transactions, searchQuery, filterType, filterAccountId) {
        transactions.filter { tx ->
            val matchType = filterType == null || tx.type == filterType
            val matchAccount = filterAccountId == null ||
                tx.accountId == filterAccountId || tx.toAccountId == filterAccountId
            val matchSearch = searchQuery.isBlank() ||
                tx.category.contains(searchQuery, true) ||
                tx.note.contains(searchQuery, true)
            matchType && matchAccount && matchSearch
        }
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
                    Text("资金管理", style = MaterialTheme.typography.headlineLarge, color = c.textPrimary)
                    Text("花销深度分析 · 多账户资产 · 预算节奏", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ZineIconButton(
                        icon = Icons.Rounded.Shield,
                        contentDescription = "打开密码本",
                        onClick = onOpenVault
                    )
                    ZineIconButton(
                        icon = if (hideAmounts) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = "隐藏金额",
                        onClick = onToggleHideAmounts,
                        containerColor = if (hideAmounts) c.amberSoft else c.surface
                    )
                    ZineButton(
                        text = "记一笔",
                        onClick = {
                            if (accounts.isEmpty()) {
                                accountDialogHint = "当前还没有资金账户，请先新建一个账户再记账"
                                showAccountDialog = true
                            } else {
                                showTxDialog = true
                            }
                        },
                        variant = ZineButtonVariant.PRIMARY,
                        accentColor = c.amber,
                        icon = Icons.Rounded.Add,
                        showArrow = false
                    )
                }
            }
        }

        // Net Assets & Inline Budget Card
        item {
            ZineFoldedCard(variant = 0, containerColor = c.surface, contentPadding = PaddingValues(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column {
                        Text("总净资产", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                        Text(
                            text = Formatters.formatCurrency(summary.totalAssetsCents, hideAmounts),
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Black,
                            style = MaterialTheme.typography.headlineLarge.tnum(),
                            color = c.textPrimary
                        )
                    }
                    ZineButton(
                        text = "调预算",
                        onClick = { showBudgetDialog = true },
                        variant = ZineButtonVariant.SECONDARY,
                        icon = Icons.Rounded.Edit
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .background(c.roseSoft)
                            .border(ZineMetrics.ThinBorderWidth, c.inkBorder)
                            .padding(10.dp)
                    ) {
                        Text("本月支出", style = MaterialTheme.typography.labelSmall, color = c.rose)
                        Text(
                            text = Formatters.formatCurrency(summary.monthExpenseCents, hideAmounts),
                            style = MaterialTheme.typography.titleMedium.tnum(),
                            color = c.textPrimary
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .background(c.positiveSoft)
                            .border(ZineMetrics.ThinBorderWidth, c.inkBorder)
                            .padding(10.dp)
                    ) {
                        Text("本月收入", style = MaterialTheme.typography.labelSmall, color = c.positive)
                        Text(
                            text = Formatters.formatCurrency(summary.monthIncomeCents, hideAmounts),
                            style = MaterialTheme.typography.titleMedium.tnum(),
                            color = c.textPrimary
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "月预算 ${Formatters.formatCurrency(summary.monthlyBudgetCents, hideAmounts)}",
                        style = MaterialTheme.typography.labelMedium.tnum(),
                        color = c.textSecondary
                    )
                    Text(
                        text = if (summary.remainingBudgetCents >= 0) {
                            "剩余 ${Formatters.formatCurrency(summary.remainingBudgetCents, hideAmounts)}"
                        } else {
                            "已超支 ${Formatters.formatCurrency(-summary.remainingBudgetCents, hideAmounts)}"
                        },
                        style = MaterialTheme.typography.labelMedium.tnum().copy(fontWeight = FontWeight.Bold),
                        color = if (summary.remainingBudgetCents >= 0) c.positive else c.rose
                    )
                }
                Spacer(Modifier.height(6.dp))
                ZineProgressBar(
                    progress = summary.budgetUsageRatio,
                    color = if (summary.budgetUsageRatio > 0.9f) c.rose else c.amber
                )
            }
        }

        // Deep Finance Analytics Panel
        item {
            ZineFoldedCard(variant = 1, containerColor = c.surface, contentPadding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("花销深度分析", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Black), color = c.textPrimary)
                    ZineButton(
                        text = "Agent 分析",
                        onClick = onRunFinanceAnalysis,
                        variant = ZineButtonVariant.PRIMARY,
                        accentColor = c.accent,
                        icon = Icons.Rounded.AutoAwesome,
                        showArrow = false
                    )
                }
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(FinancePeriod.entries) { period ->
                        ZineChip(
                            label = period.label,
                            selected = selectedPeriod == period,
                            onClick = { onSelectPeriod(period) },
                            accent = c.amber
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))

                // Key Analytics Metrics Grid
                val momText = analytics.expenseMomDeltaRatio?.let { ratio ->
                    val pct = (ratio * 100f).roundToInt()
                    if (pct >= 0) "+$pct%" else "$pct%"
                } ?: "--"
                val savingsPct = "${(analytics.savingsRate * 100f).roundToInt()}%"

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FinanceMetricTile("周期支出", Formatters.formatCurrency(analytics.totalExpenseCents, hideAmounts), Modifier.weight(1f))
                    FinanceMetricTile("环比变化", momText, Modifier.weight(1f), valueColor = if ((analytics.expenseMomDeltaRatio ?: 0f) > 0.15f) c.rose else c.primary)
                    FinanceMetricTile("结余率", savingsPct, Modifier.weight(1f), valueColor = if (analytics.savingsRate >= 0f) c.positive else c.rose)
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FinanceMetricTile("日均花销", Formatters.formatCurrency(analytics.dailyAverageExpenseCents, hideAmounts), Modifier.weight(1f))
                    FinanceMetricTile("月底预计", Formatters.formatCurrency(analytics.projectedMonthEndExpenseCents, hideAmounts), Modifier.weight(1f))
                    FinanceMetricTile("日均可用", Formatters.formatCurrency(analytics.safeDailyAllowanceCents, hideAmounts), Modifier.weight(1f), valueColor = c.accent)
                }

                // Anomaly alerts
                if (analytics.alerts.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(c.roseSoft)
                            .border(ZineMetrics.ThinBorderWidth, c.rose)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("异常消费提醒", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Black), color = c.rose)
                        analytics.alerts.forEach { alert ->
                            Text("• $alert", style = MaterialTheme.typography.labelSmall, color = c.textPrimary)
                        }
                    }
                }

                // Daily Expense Trend Chart (last 14 days of period)
                val series = analytics.dailySeries.takeLast(14)
                if (series.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    Text("近 ${series.size} 天每日支出曲线", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                    Spacer(Modifier.height(6.dp))
                    val maxVal = (series.maxOfOrNull { it.expenseCents } ?: 1L).coerceAtLeast(1L).toFloat()
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(110.dp)
                    ) {
                        val n = series.size.coerceAtLeast(1)
                        val slotW = size.width / n
                        val barW = (slotW * 0.56f).coerceIn(6f, 28f)
                        val linePath = Path()
                        series.forEachIndexed { idx, pt ->
                            val ratio = (pt.expenseCents / maxVal).coerceIn(0f, 1f)
                            val h = size.height * (0.06f + 0.86f * ratio)
                            val left = idx * slotW + (slotW - barW) / 2f
                            val top = size.height - h
                            drawRect(
                                color = if (pt.expenseCents > 0) c.amberSoft else c.raised,
                                topLeft = Offset(left, top),
                                size = Size(barW, h)
                            )
                            drawRect(
                                color = c.inkBorder,
                                topLeft = Offset(left, top),
                                size = Size(barW, h),
                                style = Stroke(width = 1.2.dp.toPx())
                            )
                            val cx = left + barW / 2f
                            if (idx == 0) linePath.moveTo(cx, top) else linePath.lineTo(cx, top)
                        }
                        if (series.size >= 2) {
                            drawPath(linePath, color = c.amber, style = Stroke(width = 2.2.dp.toPx()))
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${series.first().date.monthValue}/${series.first().date.dayOfMonth}", style = MaterialTheme.typography.labelSmall.tnum(), color = c.textSecondary)
                        Text("${series.last().date.monthValue}/${series.last().date.dayOfMonth}", style = MaterialTheme.typography.labelSmall.tnum(), color = c.textSecondary)
                    }
                }

                // Category breakdown ranking
                if (analytics.categoryBreakdown.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    Text("分类支出排行", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                    Spacer(Modifier.height(6.dp))
                    val palette = listOf(c.amber, c.primary, c.accent, c.indigo, c.rose)
                    analytics.categoryBreakdown.take(5).forEachIndexed { idx, item ->
                        val pct = (item.shareRatio * 100f).roundToInt()
                        val deltaStr = item.momDeltaRatio?.let { d ->
                            val dp = (d * 100f).roundToInt()
                            if (dp >= 0) " ↑$dp%" else " ↓${-dp}%"
                        }.orEmpty()
                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("${item.category}（${item.transactionCount}笔）", style = MaterialTheme.typography.labelMedium, color = c.textPrimary)
                                Text(
                                    text = "${Formatters.formatCurrency(item.amountCents, hideAmounts)} · $pct%$deltaStr",
                                    style = MaterialTheme.typography.labelSmall.tnum(),
                                    color = c.textSecondary
                                )
                            }
                            Spacer(Modifier.height(3.dp))
                            ZineProgressBar(progress = item.shareRatio, color = palette[idx % palette.size], height = 7.dp)
                        }
                    }
                }
            }
        }

        // Report Import & Export Cards
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ZineFoldedCard(
                    modifier = Modifier.weight(1f),
                    variant = 2,
                    containerColor = c.accentSoft,
                    contentPadding = PaddingValues(12.dp),
                    onClick = onOpenImportReport
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ZineIconBadge(Icons.Rounded.FileUpload, c.accent, c.surface, 34.dp)
                        Column {
                            Text("AI 导入财报", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                            Text("缺项即时反馈", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                        }
                    }
                }
                ZineFoldedCard(
                    modifier = Modifier.weight(1f),
                    variant = 0,
                    containerColor = c.amberSoft,
                    contentPadding = PaddingValues(12.dp),
                    onClick = onOpenExportReport
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ZineIconBadge(Icons.Rounded.FileDownload, c.amber, c.surface, 34.dp)
                        Column {
                            Text("导出专有报表", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                            Text(".zelife.json 格式", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                        }
                    }
                }
            }
        }

        // Accounts Carousel (tap to edit/delete)
        item {
            ZineSectionHeader(
                title = "我的账户（点卡片可编辑）",
                actionText = "+ 新增账户",
                onAction = {
                    accountDialogHint = null
                    showAccountDialog = true
                }
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(accounts, key = { it.id }) { acct ->
                    ZineFoldedCard(
                        modifier = Modifier.width(164.dp),
                        variant = (acct.id % 3L).toInt(),
                        containerColor = c.surface,
                        contentPadding = PaddingValues(14.dp),
                        onClick = { editingAccount = acct }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .background(Color(acct.accentHex))
                                    .border(1.dp, c.inkBorder)
                            )
                            Text(acct.type.label, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(acct.name, style = MaterialTheme.typography.titleMedium, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = Formatters.formatCurrency(acct.balanceCents, hideAmounts),
                            style = MaterialTheme.typography.bodyMedium.tnum().copy(fontWeight = FontWeight.Black),
                            color = c.textPrimary
                        )
                    }
                }
            }
        }

        // Transactions Search & Filters
        item {
            ZineSectionHeader(title = "收支明细（共 ${filteredTransactions.size} 条）")
            Spacer(Modifier.height(8.dp))
            ZineInputField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "搜索分类或备注...",
                leadingIcon = Icons.Rounded.Search,
                trailingContent = if (searchQuery.isNotEmpty()) {
                    {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "清空",
                            tint = c.textSecondary,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { searchQuery = "" }
                        )
                    }
                } else null
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    ZineChip("全部类型", filterType == null, { filterType = null })
                }
                items(TransactionType.entries) { t ->
                    ZineChip(
                        label = t.label,
                        selected = filterType == t,
                        onClick = { filterType = if (filterType == t) null else t },
                        accent = when (t) {
                            TransactionType.EXPENSE -> c.rose
                            TransactionType.INCOME -> c.positive
                            TransactionType.TRANSFER -> c.accent
                        }
                    )
                }
                items(accounts) { acct ->
                    ZineChip(
                        label = acct.name,
                        selected = filterAccountId == acct.id,
                        onClick = { filterAccountId = if (filterAccountId == acct.id) null else acct.id },
                        accent = Color(acct.accentHex)
                    )
                }
            }
        }

        if (filteredTransactions.isEmpty()) {
            item {
                ZineFoldedCard(variant = 0, containerColor = c.surface) {
                    Text("没有符合条件的流水记录，点右上角「记一笔」或用语音速记。", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                }
            }
        } else {
            items(filteredTransactions.take(120), key = { it.id }) { tx ->
                val acctName = accountMap[tx.accountId]?.name ?: "账户"
                val toName = tx.toAccountId?.let { accountMap[it]?.name }
                val amountColor = when (tx.type) {
                    TransactionType.EXPENSE -> c.rose
                    TransactionType.INCOME -> c.positive
                    TransactionType.TRANSFER -> c.accent
                }
                val prefix = when (tx.type) {
                    TransactionType.EXPENSE -> "-"
                    TransactionType.INCOME -> "+"
                    TransactionType.TRANSFER -> "⇄ "
                }
                ZineFoldedCard(
                    variant = (tx.id % 3L).toInt(),
                    containerColor = c.surface,
                    contentPadding = PaddingValues(12.dp),
                    onClick = { editingTx = tx }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ZineIconBadge(
                            icon = when (tx.type) {
                                TransactionType.EXPENSE -> Icons.Rounded.ShoppingBag
                                TransactionType.INCOME -> Icons.Rounded.Savings
                                TransactionType.TRANSFER -> Icons.Rounded.SwapHoriz
                            },
                            tint = amountColor,
                            background = when (tx.type) {
                                TransactionType.EXPENSE -> c.roseSoft
                                TransactionType.INCOME -> c.positiveSoft
                                TransactionType.TRANSFER -> c.accentSoft
                            },
                            size = 36.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tx.category, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                            Text(
                                text = buildString {
                                    append(if (toName != null) "$acctName → $toName" else acctName)
                                    if (tx.note.isNotBlank()) append(" · ${tx.note}")
                                    append(" · ${Formatters.formatDateTime(tx.occurredAtMillis)}")
                                },
                                style = MaterialTheme.typography.labelSmall.tnum(),
                                color = c.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "$prefix${Formatters.formatCurrency(tx.amountCents, hideAmounts)}",
                            style = MaterialTheme.typography.titleMedium.tnum().copy(fontWeight = FontWeight.Black),
                            color = amountColor
                        )
                        ZineIconButton(
                            icon = Icons.Rounded.DeleteOutline,
                            contentDescription = "删除流水",
                            onClick = { onDeleteTransaction(tx.id) },
                            iconTint = c.rose
                        )
                    }
                }
            }
        }
    }

    if (showTxDialog && accounts.isNotEmpty()) {
        TransactionFormDialog(
            accounts = accounts,
            initial = null,
            onDismiss = { showTxDialog = false },
            onConfirm = { type, yuan, cat, acctId, toId, note ->
                onAddTransaction(type, yuan, cat, acctId, toId, note)
                showTxDialog = false
            }
        )
    }

    editingTx?.let { current ->
        if (accounts.isNotEmpty()) {
            TransactionFormDialog(
                accounts = accounts,
                initial = current,
                onDismiss = { editingTx = null },
                onConfirm = { type, yuan, cat, acctId, toId, note ->
                    onUpdateTransaction(
                        current.copy(
                            type = type,
                            amountCents = Formatters.yuanToCents(yuan),
                            category = cat,
                            accountId = acctId,
                            toAccountId = toId,
                            note = note
                        )
                    )
                    editingTx = null
                }
            )
        }
    }

    if (showAccountDialog) {
        AccountFormDialog(
            initial = null,
            subtitleHint = accountDialogHint,
            onDismiss = {
                showAccountDialog = false
                accountDialogHint = null
            },
            onSave = { name, type, initYuan, hex ->
                onAddAccount(name, type, initYuan, hex)
                showAccountDialog = false
                accountDialogHint = null
            },
            onDelete = null
        )
    }

    editingAccount?.let { acct ->
        AccountFormDialog(
            initial = acct,
            subtitleHint = null,
            onDismiss = { editingAccount = null },
            onSave = { name, type, balanceYuan, hex ->
                onUpdateAccount(
                    acct.copy(
                        name = name,
                        type = type,
                        balanceCents = Formatters.yuanToCents(balanceYuan),
                        accentHex = hex
                    )
                )
                editingAccount = null
            },
            onDelete = {
                onDeleteAccount(acct.id)
                editingAccount = null
            }
        )
    }

    if (showBudgetDialog) {
        var budgetText by remember { mutableStateOf((summary.monthlyBudgetCents / 100L).toString()) }
        ZineDialog(
            title = "调整月度预算",
            subtitle = "将实时重算本月剩余日均可用预算与超支预警",
            onDismiss = { showBudgetDialog = false },
            confirmContent = {
                val yuan = budgetText.toDoubleOrNull() ?: 0.0
                ZineButton(
                    text = "保存预算",
                    onClick = {
                        onUpdateMonthlyBudget(Formatters.yuanToCents(yuan))
                        showBudgetDialog = false
                    },
                    enabled = yuan > 0.0,
                    variant = ZineButtonVariant.PRIMARY
                )
            }
        ) {
            ZineInputField(
                value = budgetText,
                onValueChange = { budgetText = it },
                label = "每月预算（元）",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            )
        }
    }
}

@Composable
private fun FinanceMetricTile(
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
            .padding(horizontal = 8.dp, vertical = 7.dp)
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
private fun TransactionFormDialog(
    accounts: List<FinanceAccount>,
    initial: FinanceTransaction?,
    onDismiss: () -> Unit,
    onConfirm: (TransactionType, Double, String, Long, Long?, String) -> Unit
) {
    val c = ZineTheme.colors
    var txType by remember { mutableStateOf(initial?.type ?: TransactionType.EXPENSE) }
    var amountText by remember {
        mutableStateOf(initial?.let { String.format(Locale.US, "%.2f", it.amountCents / 100.0) }.orEmpty())
    }
    var selectedCategory by remember { mutableStateOf(initial?.category ?: "餐饮") }
    var selectedAccountId by remember { mutableStateOf(initial?.accountId ?: accounts.first().id) }
    var selectedToAccountId by remember {
        mutableStateOf(initial?.toAccountId ?: accounts.last().id)
    }
    var note by remember { mutableStateOf(initial?.note.orEmpty()) }

    val categories = when (txType) {
        TransactionType.EXPENSE -> listOf("餐饮", "交通", "购物", "居住", "娱乐", "医疗", "学习", "日常")
        TransactionType.INCOME -> listOf("工资", "报销", "理财", "兼职", "其他收入")
        TransactionType.TRANSFER -> listOf("内部转账")
    }

    LaunchedEffect(txType) {
        if (selectedCategory !in categories) selectedCategory = categories.first()
    }

    ZineDialog(
        title = if (initial == null) "记一笔收支" else "编辑流水记录",
        onDismiss = onDismiss,
        confirmContent = {
            val parsed = amountText.toDoubleOrNull() ?: 0.0
            val transferValid = txType != TransactionType.TRANSFER ||
                (accounts.size > 1 && selectedToAccountId != selectedAccountId)
            ZineButton(
                text = if (initial == null) "入账" else "保存修改",
                onClick = {
                    onConfirm(
                        txType,
                        parsed,
                        selectedCategory,
                        selectedAccountId,
                        if (txType == TransactionType.TRANSFER) selectedToAccountId else null,
                        note
                    )
                },
                enabled = parsed > 0.0 && transferValid,
                variant = ZineButtonVariant.PRIMARY
            )
        }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TransactionType.entries.forEach { t ->
                ZineChip(
                    label = t.label,
                    selected = txType == t,
                    onClick = { txType = t },
                    accent = when (t) {
                        TransactionType.EXPENSE -> c.rose
                        TransactionType.INCOME -> c.positive
                        TransactionType.TRANSFER -> c.accent
                    }
                )
            }
        }
        ZineInputField(
            value = amountText,
            onValueChange = { amountText = it },
            label = "金额（元）",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
        )
        Text("分类", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(categories) { cat ->
                ZineChip(label = cat, selected = selectedCategory == cat, onClick = { selectedCategory = cat }, accent = c.amber)
            }
        }
        Text(if (txType == TransactionType.TRANSFER) "转出账户" else "选择账户", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(accounts) { acct ->
                ZineChip(
                    label = acct.name,
                    selected = selectedAccountId == acct.id,
                    onClick = {
                        selectedAccountId = acct.id
                        if (txType == TransactionType.TRANSFER && selectedToAccountId == acct.id) {
                            accounts.firstOrNull { it.id != acct.id }?.let { other ->
                                selectedToAccountId = other.id
                            }
                        }
                    }
                )
            }
        }
        if (txType == TransactionType.TRANSFER) {
            if (accounts.size > 1) {
                Text("转入账户", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(accounts.filter { it.id != selectedAccountId }) { acct ->
                        ZineChip(
                            label = acct.name,
                            selected = selectedToAccountId == acct.id,
                            onClick = { selectedToAccountId = acct.id },
                            accent = c.accent
                        )
                    }
                }
            } else {
                Text("至少需要 2 个账户才能转账", style = MaterialTheme.typography.labelSmall, color = c.rose)
            }
        }
        ZineInputField(value = note, onValueChange = { note = it }, label = "备注（可选）")
    }
}

@Composable
private fun AccountFormDialog(
    initial: FinanceAccount?,
    subtitleHint: String? = null,
    onDismiss: () -> Unit,
    onSave: (String, AccountType, Double, Long) -> Unit,
    onDelete: (() -> Unit)?
) {
    val c = ZineTheme.colors
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var type by remember { mutableStateOf(initial?.type ?: AccountType.BANK) }
    var balanceText by remember {
        mutableStateOf(initial?.let { String.format(Locale.US, "%.2f", it.balanceCents / 100.0) } ?: "0")
    }

    ZineDialog(
        title = if (initial == null) "新增资金账户" else "编辑账户 · ${initial.name}",
        subtitle = subtitleHint,
        onDismiss = onDismiss,
        confirmContent = {
            if (onDelete != null) {
                ZineButton(
                    text = "删除",
                    onClick = onDelete,
                    variant = ZineButtonVariant.DANGER,
                    icon = Icons.Rounded.DeleteOutline
                )
                Spacer(Modifier.width(6.dp))
            }
            ZineButton(
                text = "保存",
                onClick = {
                    val accent = when (type) {
                        AccountType.WECHAT -> 0xFF15803DL
                        AccountType.ALIPAY -> 0xFF1D4ED8L
                        AccountType.BANK -> 0xFF4F46E5L
                        AccountType.CREDIT -> 0xFFDC2626L
                        AccountType.CASH -> 0xFFD97706L
                    }
                    onSave(name.trim(), type, balanceText.toDoubleOrNull() ?: 0.0, accent)
                },
                enabled = name.isNotBlank(),
                variant = ZineButtonVariant.PRIMARY
            )
        }
    ) {
        ZineInputField(value = name, onValueChange = { name = it }, label = "账户名称", placeholder = "如 招行信用卡")
        Text("账户类型", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(AccountType.entries) { t ->
                ZineChip(label = t.label, selected = type == t, onClick = { type = t })
            }
        }
        ZineInputField(
            value = balanceText,
            onValueChange = { balanceText = it },
            label = if (initial == null) "初始余额（元）" else "当前余额（元）",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
        )
    }
}
