package com.zelife.android.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zelife.android.data.model.*
import com.zelife.android.ui.components.*
import com.zelife.android.ui.theme.AppleTheme

@Composable
fun FinanceScreen(
    accounts: List<FinanceAccount>,
    transactions: List<FinanceTransaction>,
    summary: MonthlyFinanceSummary,
    hideAmounts: Boolean,
    onToggleHideAmounts: () -> Unit,
    onAddTransaction: (TransactionType, Double, String, Long, Long?, String) -> Unit,
    onDeleteTransaction: (Long) -> Unit,
    onAddAccount: (String, AccountType, Double, Long) -> Unit,
    onOpenImportReport: () -> Unit,
    onOpenExportReport: () -> Unit
) {
    val c = AppleTheme.colors
    var showTxDialog by remember { mutableStateOf(false) }
    var showAccountDialog by remember { mutableStateOf(false) }
    val accountMap = remember(accounts) { accounts.associateBy { it.id } }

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
                    Text("资金管理", style = MaterialTheme.typography.headlineLarge, color = c.textPrimary)
                    Text("多账户资产 · 收支流水 · 月度预算", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(onClick = onToggleHideAmounts) {
                        Icon(
                            if (hideAmounts) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = "隐藏金额",
                            tint = c.textSecondary
                        )
                    }
                    FilledTonalButton(
                        onClick = { showTxDialog = true },
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = c.amber,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("记一笔")
                    }
                }
            }
        }

        // Net Assets & Monthly Budget Bento Hero Card
        item {
            AppleBentoCard(contentPadding = PaddingValues(20.dp)) {
                Text("总净资产", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = Formatters.formatCurrency(summary.totalAssetsCents, hideAmounts),
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = c.textPrimary
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .background(c.roseSoft, RoundedCornerShape(16.dp))
                            .padding(12.dp)
                    ) {
                        Text("本月支出", style = MaterialTheme.typography.labelSmall, color = c.rose)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = Formatters.formatCurrency(summary.monthExpenseCents, hideAmounts),
                            style = MaterialTheme.typography.titleMedium,
                            color = c.textPrimary
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .background(c.sageSoft, RoundedCornerShape(16.dp))
                            .padding(12.dp)
                    ) {
                        Text("本月收入", style = MaterialTheme.typography.labelSmall, color = c.sage)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = Formatters.formatCurrency(summary.monthIncomeCents, hideAmounts),
                            style = MaterialTheme.typography.titleMedium,
                            color = c.textPrimary
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "月度预算 ${Formatters.formatCurrency(summary.monthlyBudgetCents, hideAmounts)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = c.textSecondary
                    )
                    Text(
                        text = if (summary.remainingBudgetCents >= 0) {
                            "剩余 ${Formatters.formatCurrency(summary.remainingBudgetCents, hideAmounts)}"
                        } else {
                            "已超支 ${Formatters.formatCurrency(-summary.remainingBudgetCents, hideAmounts)}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (summary.remainingBudgetCents >= 0) c.sage else c.rose
                    )
                }
                Spacer(Modifier.height(8.dp))
                AppleSoftProgressBar(
                    progress = summary.budgetUsageRatio,
                    color = if (summary.budgetUsageRatio > 0.9f) c.rose else c.amber,
                    height = 8.dp
                )
            }
        }

        // Intelligent Report Import & Proprietary Fixed Export Bento Actions
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AppleBentoCard(
                    modifier = Modifier.weight(1f),
                    cornerRadius = 20.dp,
                    contentPadding = PaddingValues(14.dp),
                    onClick = onOpenImportReport
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AppleIconBadge(Icons.Rounded.FileUpload, c.blue, c.blueSoft, 36.dp)
                        Column {
                            Text("AI 导入财报", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                            Text("缺项即时反馈", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                        }
                    }
                }
                AppleBentoCard(
                    modifier = Modifier.weight(1f),
                    cornerRadius = 20.dp,
                    contentPadding = PaddingValues(14.dp),
                    onClick = onOpenExportReport
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AppleIconBadge(Icons.Rounded.FileDownload, c.amber, c.amberSoft, 36.dp)
                        Column {
                            Text("导出专有报表", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                            Text(".zelife.json 固定格式", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                        }
                    }
                }
            }
        }

        // Accounts Carousel
        item {
            AppleSectionHeader(
                title = "我的账户",
                actionText = "+ 新增账户",
                onAction = { showAccountDialog = true }
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(accounts, key = { it.id }) { acct ->
                    AppleBentoCard(
                        modifier = Modifier.width(156.dp),
                        cornerRadius = 20.dp,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .background(Color(acct.accentHex), RoundedCornerShape(999.dp))
                            )
                            Text(acct.type.label, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(acct.name, style = MaterialTheme.typography.titleMedium, color = c.textPrimary, maxLines = 1)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = Formatters.formatCurrency(acct.balanceCents, hideAmounts),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = c.textPrimary
                        )
                    }
                }
            }
        }

        // Expense Breakdown Bar Chart
        if (summary.categoryExpenseCents.isNotEmpty()) {
            item {
                val palette = listOf(c.amber, c.sage, c.blue, c.indigo, c.rose, c.slate)
                val totalExp = summary.monthExpenseCents.coerceAtLeast(1L).toFloat()
                AppleBentoCard(contentPadding = PaddingValues(16.dp)) {
                    Text("本月支出分布", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                    Spacer(Modifier.height(12.dp))
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(12.dp)
                    ) {
                        var startX = 0f
                        summary.categoryExpenseCents.take(6).forEachIndexed { idx, (_, cents) ->
                            val segW = (cents / totalExp) * size.width
                            drawRoundRect(
                                color = palette[idx % palette.size],
                                topLeft = Offset(startX, 0f),
                                size = Size((segW - 4f).coerceAtLeast(4f), size.height),
                                cornerRadius = CornerRadius(12f, 12f)
                            )
                            startX += segW
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    summary.categoryExpenseCents.take(5).forEachIndexed { idx, (cat, cents) ->
                        val pct = ((cents / totalExp) * 100).toInt()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .background(palette[idx % palette.size], RoundedCornerShape(999.dp))
                                )
                                Text(cat, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                            }
                            Text(
                                text = "${Formatters.formatCurrency(cents, hideAmounts)} ($pct%)",
                                style = MaterialTheme.typography.labelMedium,
                                color = c.textSecondary
                            )
                        }
                    }
                }
            }
        }

        // Recent Transactions
        item {
            AppleSectionHeader(title = "收支明细")
        }

        if (transactions.isEmpty()) {
            item {
                AppleBentoCard(contentPadding = PaddingValues(20.dp)) {
                    Text("还没有收支记录，点击右上角“记一笔”或用语音速记。", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                }
            }
        } else {
            items(transactions, key = { it.id }) { tx ->
                val acctName = accountMap[tx.accountId]?.name ?: "账户"
                val toName = tx.toAccountId?.let { accountMap[it]?.name }
                val amountColor = when (tx.type) {
                    TransactionType.EXPENSE -> c.rose
                    TransactionType.INCOME -> c.sage
                    TransactionType.TRANSFER -> c.blue
                }
                val prefix = when (tx.type) {
                    TransactionType.EXPENSE -> "-"
                    TransactionType.INCOME -> "+"
                    TransactionType.TRANSFER -> "⇄ "
                }

                AppleBentoCard(cornerRadius = 18.dp, contentPadding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AppleIconBadge(
                            icon = when (tx.type) {
                                TransactionType.EXPENSE -> Icons.Rounded.ShoppingBag
                                TransactionType.INCOME -> Icons.Rounded.Savings
                                TransactionType.TRANSFER -> Icons.Rounded.SwapHoriz
                            },
                            tint = amountColor,
                            background = when (tx.type) {
                                TransactionType.EXPENSE -> c.roseSoft
                                TransactionType.INCOME -> c.sageSoft
                                TransactionType.TRANSFER -> c.blueSoft
                            },
                            size = 38.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tx.category,
                                style = MaterialTheme.typography.titleMedium,
                                color = c.textPrimary
                            )
                            Text(
                                text = buildString {
                                    append(if (toName != null) "$acctName → $toName" else acctName)
                                    if (tx.note.isNotBlank()) append(" · ${tx.note}")
                                    append(" · ${Formatters.formatDateTime(tx.occurredAtMillis)}")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = c.textSecondary,
                                maxLines = 1
                            )
                        }
                        Text(
                            text = "$prefix${Formatters.formatCurrency(tx.amountCents, hideAmounts)}",
                            style = MaterialTheme.typography.titleMedium,
                            color = amountColor
                        )
                        IconButton(
                            onClick = { onDeleteTransaction(tx.id) },
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, "撤销", tint = c.textSecondary, modifier = Modifier.size(17.dp))
                        }
                    }
                }
            }
        }
    }

    if (showTxDialog && accounts.isNotEmpty()) {
        AddTransactionDialog(
            accounts = accounts,
            onDismiss = { showTxDialog = false },
            onConfirm = { type, yuan, cat, acctId, toId, note ->
                onAddTransaction(type, yuan, cat, acctId, toId, note)
                showTxDialog = false
            }
        )
    }

    if (showAccountDialog) {
        AddAccountDialog(
            onDismiss = { showAccountDialog = false },
            onConfirm = { name, type, initYuan, hex ->
                onAddAccount(name, type, initYuan, hex)
                showAccountDialog = false
            }
        )
    }
}

@Composable
private fun AddTransactionDialog(
    accounts: List<FinanceAccount>,
    onDismiss: () -> Unit,
    onConfirm: (TransactionType, Double, String, Long, Long?, String) -> Unit
) {
    val c = AppleTheme.colors
    var txType by remember { mutableStateOf(TransactionType.EXPENSE) }
    var amountText by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("餐饮") }
    var selectedAccountId by remember { mutableStateOf(accounts.first().id) }
    var selectedToAccountId by remember { mutableStateOf(accounts.last().id) }
    var note by remember { mutableStateOf("") }

    val categories = when (txType) {
        TransactionType.EXPENSE -> listOf("餐饮", "交通", "购物", "居住", "娱乐", "医疗", "学习", "日常")
        TransactionType.INCOME -> listOf("工资", "报销", "理财", "兼职", "其他收入")
        TransactionType.TRANSFER -> listOf("内部转账")
    }

    LaunchedEffect(txType) {
        selectedCategory = categories.first()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.card,
        shape = RoundedCornerShape(26.dp),
        title = { Text("记一笔收支", color = c.textPrimary, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TransactionType.entries.forEach { t ->
                        ApplePillChip(
                            label = t.label,
                            selected = txType == t,
                            onClick = { txType = t },
                            accent = when (t) {
                                TransactionType.EXPENSE -> c.rose
                                TransactionType.INCOME -> c.sage
                                TransactionType.TRANSFER -> c.blue
                            }
                        )
                    }
                }
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("金额 (元)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Text("分类", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(categories) { cat ->
                        ApplePillChip(
                            label = cat,
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            accent = c.amber
                        )
                    }
                }
                Text(
                    if (txType == TransactionType.TRANSFER) "转出账户" else "选择账户",
                    style = MaterialTheme.typography.labelMedium,
                    color = c.textSecondary
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(accounts) { acct ->
                        ApplePillChip(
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
                                ApplePillChip(
                                    label = acct.name,
                                    selected = selectedToAccountId == acct.id,
                                    onClick = { selectedToAccountId = acct.id },
                                    accent = c.blue
                                )
                            }
                        }
                    } else {
                        Text(
                            "至少需要 2 个账户才能进行转账",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.rose
                        )
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("备注（可选）") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            val parsed = amountText.toDoubleOrNull() ?: 0.0
            val transferValid = txType != TransactionType.TRANSFER ||
                (accounts.size > 1 && selectedToAccountId != selectedAccountId)
            Button(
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
                shape = RoundedCornerShape(999.dp)
            ) { Text("入账") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun AddAccountDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, AccountType, Double, Long) -> Unit
) {
    val c = AppleTheme.colors
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(AccountType.BANK) }
    var balanceText by remember { mutableStateOf("0") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.card,
        shape = RoundedCornerShape(26.dp),
        title = { Text("新增资金账户", color = c.textPrimary, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("账户名称（如 招行信用卡）") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(AccountType.entries) { t ->
                        ApplePillChip(label = t.label, selected = type == t, onClick = { type = t })
                    }
                }
                OutlinedTextField(
                    value = balanceText,
                    onValueChange = { balanceText = it },
                    label = { Text("初始余额 (元)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val accent = when (type) {
                        AccountType.WECHAT -> 0xFF34A853L
                        AccountType.ALIPAY -> 0xFF007AFFL
                        AccountType.BANK -> 0xFF5856D6L
                        AccountType.CREDIT -> 0xFFD4524EL
                        AccountType.CASH -> 0xFFFF9500L
                    }
                    onConfirm(name, type, balanceText.toDoubleOrNull() ?: 0.0, accent)
                },
                enabled = name.isNotBlank(),
                shape = RoundedCornerShape(999.dp)
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
