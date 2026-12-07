package com.zelife.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zelife.android.data.model.FinanceAccount
import com.zelife.android.data.model.Formatters
import com.zelife.android.data.model.TransactionType
import com.zelife.android.finance.ExportedFinanceReport
import com.zelife.android.finance.FinanceImportAnalysis
import com.zelife.android.finance.ImportMissingField
import com.zelife.android.finance.ImportReadiness
import com.zelife.android.finance.ReportExportScope
import com.zelife.android.ui.components.AppleBentoCard
import com.zelife.android.ui.components.AppleIconBadge
import com.zelife.android.ui.components.ApplePillChip
import com.zelife.android.ui.theme.AppleTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinanceImportBottomSheet(
    initialRawText: String,
    accounts: List<FinanceAccount>,
    aiApiEnabled: Boolean,
    analyzing: Boolean,
    analysis: FinanceImportAnalysis?,
    onDismiss: () -> Unit,
    onPickReportFile: () -> Unit,
    onAnalyze: (String, Boolean) -> Unit,
    onApplyQuickFix: (Long?, Boolean, TransactionType?) -> Unit,
    onToggleDraft: (Int) -> Unit,
    onCommitImport: () -> Unit
) {
    val c = AppleTheme.colors
    var rawText by remember(initialRawText) { mutableStateOf(initialRawText) }
    var preferAi by remember { mutableStateOf(aiApiEnabled) }
    val accountMap = remember(accounts) { accounts.associateBy { it.id } }

    LaunchedEffect(initialRawText) {
        if (initialRawText.isNotBlank()) {
            onAnalyze(initialRawText, preferAi)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = c.card,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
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
                    AppleIconBadge(Icons.Rounded.FileUpload, c.blue, c.blueSoft, 38.dp)
                    Column {
                        Text("AI 智能财报导入", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                        Text(
                            text = if (aiApiEnabled) "支持 .zelife.json / CSV / 自由账单 · AI 引擎就绪" else "支持 .zelife.json / 微信支付宝 CSV / 文本 · 离线引擎就绪",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textSecondary
                        )
                    }
                }
                FilledTonalButton(
                    onClick = onPickReportFile,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = c.blueSoft,
                        contentColor = c.blue
                    )
                ) {
                    Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("选文件")
                }
            }

            OutlinedTextField(
                value = rawText,
                onValueChange = { rawText = it },
                placeholder = { Text("选择财报文件，或直接粘贴 CSV / 微信支付宝账单 / 多行消费记录...") },
                minLines = 3,
                maxLines = 5,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Switch(
                        checked = preferAi,
                        onCheckedChange = { preferAi = it },
                        enabled = aiApiEnabled
                    )
                    Text(
                        text = if (aiApiEnabled) "优先调用云端 AI 智能拆解" else "未启用云端 AI（使用本地智能解析）",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textSecondary
                    )
                }
                TextButton(
                    onClick = {
                        rawText = "2026-12-06 午饭轻食 支出 42.5元 支付宝\n2026-12-06 地铁通勤 12元\n12月7日 报销到账 320元 工资储蓄卡"
                        onAnalyze(rawText, preferAi)
                    }
                ) {
                    Text("填入示例", color = c.blue)
                }
            }

            Button(
                onClick = { onAnalyze(rawText, preferAi) },
                enabled = rawText.isNotBlank() && !analyzing,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.blue, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (analyzing) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("正在智能解析并核对缺失信息...")
                } else {
                    Icon(Icons.Rounded.AutoAwesome, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("开始智能解析与信息核验")
                }
            }

            if (analysis != null) {
                // Status summary + Immediate Missing Info Feedback
                val statusColor = when (analysis.readiness) {
                    ImportReadiness.READY -> c.sage
                    ImportReadiness.NEEDS_CLARIFICATION -> c.amber
                    ImportReadiness.BLOCKED -> c.rose
                }
                val statusSoft = when (analysis.readiness) {
                    ImportReadiness.READY -> c.sageSoft
                    ImportReadiness.NEEDS_CLARIFICATION -> c.amberSoft
                    ImportReadiness.BLOCKED -> c.roseSoft
                }
                val statusTitle = when (analysis.readiness) {
                    ImportReadiness.READY -> "信息完整，可直接批量入账"
                    ImportReadiness.NEEDS_CLARIFICATION -> "检测到部分信息不足，请核对或一键补全"
                    ImportReadiness.BLOCKED -> "关键信息不足，暂时无法导入"
                }

                AppleBentoCard(
                    containerColor = statusSoft,
                    cornerRadius = 20.dp,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(statusTitle, style = MaterialTheme.typography.titleMedium, color = statusColor)
                        Text(
                            text = "${analysis.readyCount}/${analysis.drafts.size} 可入账",
                            style = MaterialTheme.typography.labelMedium,
                            color = statusColor
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = buildString {
                            append("引擎：${analysis.sourceEngine} · 格式：${analysis.detectedFormat}")
                            if (analysis.integrityVerified == true) append(" · SHA-256 校验通过")
                            if (analysis.duplicateCount > 0) append(" · 已自动取消勾选 ${analysis.duplicateCount} 条疑似重复项")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textSecondary
                    )

                    if (analysis.issues.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        analysis.issues.take(5).forEach { issue ->
                            Text(
                                text = "• [${issue.severity}] ${issue.message}",
                                style = MaterialTheme.typography.labelMedium,
                                color = c.textPrimary
                            )
                            Text(
                                text = "  建议：${issue.suggestion}",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.textSecondary
                            )
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                }

                // Quick-Fix Action Bar when account / date / type is missing
                val needsAccount = analysis.drafts.any { it.missingFields.contains(ImportMissingField.ACCOUNT) }
                val needsDate = analysis.drafts.any { it.missingFields.contains(ImportMissingField.DATE) }
                val needsType = analysis.drafts.any { it.missingFields.contains(ImportMissingField.TYPE) }

                if ((needsAccount || needsDate || needsType) && analysis.drafts.isNotEmpty()) {
                    AppleBentoCard(
                        containerColor = c.cardSoft,
                        cornerRadius = 18.dp,
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Text("即时补齐缺失信息", style = MaterialTheme.typography.labelMedium, color = c.textPrimary)
                        Spacer(Modifier.height(8.dp))
                        if (needsAccount && accounts.isNotEmpty()) {
                            Text("为未匹配账户的条目统一指定：", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                            Spacer(Modifier.height(4.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(accounts) { acct ->
                                    ApplePillChip(
                                        label = "归入 ${acct.name}",
                                        selected = false,
                                        onClick = { onApplyQuickFix(acct.id, false, null) },
                                        accent = c.blue
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (needsDate) {
                                ApplePillChip(
                                    label = "补齐为当前时间",
                                    selected = false,
                                    onClick = { onApplyQuickFix(null, true, null) },
                                    accent = c.sage
                                )
                            }
                            if (needsType) {
                                ApplePillChip(
                                    label = "缺方向项标为支出",
                                    selected = false,
                                    onClick = { onApplyQuickFix(null, false, TransactionType.EXPENSE) },
                                    accent = c.amber
                                )
                            }
                        }
                    }
                }

                // Parsed Drafts Preview List
                if (analysis.drafts.isNotEmpty()) {
                    Text(
                        text = "解析明细预览（点击可勾选/取消）",
                        style = MaterialTheme.typography.labelMedium,
                        color = c.textSecondary
                    )
                    analysis.drafts.take(20).forEach { draft ->
                        val acctName = draft.matchedAccountId?.let { accountMap[it]?.name } ?: (draft.accountHint ?: "未匹配账户")
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onToggleDraft(draft.draftId) },
                            shape = RoundedCornerShape(16.dp),
                            color = if (draft.isBlocking) c.roseSoft else c.cardSoft
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (draft.selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = "选择",
                                    tint = if (draft.isBlocking) c.rose else if (draft.selected) c.sage else c.textSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "${draft.type?.label ?: "方向待定"} · ${draft.category ?: "待分类"}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = c.textPrimary
                                        )
                                        Text(
                                            text = draft.amountCents?.let { Formatters.formatCurrency(it) } ?: "金额缺失",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = if (draft.amountCents == null) c.rose else c.textPrimary
                                        )
                                    }
                                    Text(
                                        text = "$acctName · ${draft.occurredAtMillis?.let { Formatters.formatDateTime(it) } ?: "时间缺失"} · ${draft.note}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = c.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (draft.missingFields.isNotEmpty() || draft.isDuplicateSuspect) {
                                        val tags = buildList {
                                            if (draft.isDuplicateSuspect) add("疑似重复")
                                            draft.missingFields.forEach { add(it.label) }
                                        }
                                        Text(
                                            text = "反馈：${tags.joinToString(" / ")}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (draft.isBlocking) c.rose else c.amber
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Button(
                        onClick = {
                            onCommitImport()
                            onDismiss()
                        },
                        enabled = analysis.readyCount > 0,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.sage, contentColor = Color.White),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.DoneAll, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("确认批量导入 ${analysis.readyCount} 条完整记录")
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
fun FinanceExportDialog(
    buildReport: (ReportExportScope) -> ExportedFinanceReport,
    onDismiss: () -> Unit,
    onExportFile: (ExportedFinanceReport) -> Unit
) {
    val c = AppleTheme.colors
    var scope by remember { mutableStateOf(ReportExportScope.CURRENT_MONTH) }
    val preview = remember(scope) { buildReport(scope) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.card,
        shape = RoundedCornerShape(26.dp),
        title = { Text("导出 zelife 专有固定化财报", color = c.textPrimary, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("选择导出账期", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReportExportScope.entries.forEach { s ->
                        ApplePillChip(
                            label = s.label,
                            selected = scope == s,
                            onClick = { scope = s },
                            accent = c.amber
                        )
                    }
                }

                AppleBentoCard(
                    containerColor = c.cardSoft,
                    cornerRadius = 18.dp,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Text("专有协议：${preview.formatVersion}", style = MaterialTheme.typography.labelSmall, color = c.blue)
                    Spacer(Modifier.height(6.dp))
                    Text("文件名称：${preview.fileName}", style = MaterialTheme.typography.labelSmall, color = c.textPrimary)
                    Text("账期范围：${preview.periodLabel} · 共 ${preview.recordCount} 条记录", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "支出 ${Formatters.formatCurrency(preview.totalExpenseCents)} · 收入 ${Formatters.formatCurrency(preview.totalIncomeCents)} · 净流 ${Formatters.formatCurrency(preview.netCashflowCents, showSign = true)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = c.textPrimary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "SHA-256：${preview.sha256Digest.take(24)}...",
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textSecondary
                    )
                }

                Text(
                    text = "导出的 .zelife.json 专有报表含固定汇总头、分类占比、账户快照与 SHA-256 防篡改指纹，可直接重新无损导入。",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textSecondary
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onExportFile(preview)
                    onDismiss()
                },
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.amber, contentColor = Color.White)
            ) {
                Icon(Icons.Rounded.FileDownload, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("保存专有报表")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
