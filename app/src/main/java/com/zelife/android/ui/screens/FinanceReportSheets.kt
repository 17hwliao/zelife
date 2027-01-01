package com.zelife.android.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.zelife.android.ui.components.*
import com.zelife.android.ui.theme.ZineTheme
import com.zelife.android.ui.theme.tnum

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
    onTextChanged: () -> Unit,
    onCommitImport: () -> Unit
) {
    val c = ZineTheme.colors
    var rawText by remember(initialRawText) { mutableStateOf(initialRawText) }
    var preferAi by remember { mutableStateOf(false) }
    val accountMap = remember(accounts) { accounts.associateBy { it.id } }

    LaunchedEffect(initialRawText) {
        if (initialRawText.isNotBlank()) {
            onAnalyze(initialRawText, preferAi)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = c.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                    ZineIconBadge(Icons.Rounded.FileUpload, c.accent, c.accentSoft, 38.dp)
                    Column {
                        Text("AI 智能财报导入", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                        Text(
                            text = if (aiApiEnabled) "支持 .zelife.json / CSV / 自由账单 · 云端 AI 就绪" else "支持 .zelife.json / 微信支付宝 CSV / 文本 · 本地引擎",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textSecondary
                        )
                    }
                }
                ZineButton(
                    text = "选文件",
                    onClick = onPickReportFile,
                    variant = ZineButtonVariant.SECONDARY,
                    icon = Icons.Rounded.FolderOpen
                )
            }

            ZineInputField(
                value = rawText,
                onValueChange = { rawText = it; onTextChanged() },
                placeholder = "选择财报文件，或直接粘贴 CSV / 微信支付宝账单 / 多行消费记录...",
                singleLine = false,
                minLines = 3,
                maxLines = 5
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Switch(
                        checked = preferAi,
                        onCheckedChange = { preferAi = it },
                        enabled = aiApiEnabled
                    )
                    Text(
                        text = if (aiApiEnabled) "优先调用云端 AI 拆解" else "未启用云端 AI（使用本地解析）",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textSecondary
                    )
                }
                ZineButton(
                    text = "填入示例",
                    onClick = {
                        rawText = "2026-12-06 午饭轻食 支出 42.5元 支付宝\n2026-12-06 地铁通勤 12元\n12月7日 报销到账 320元 工资储蓄卡"
                        onAnalyze(rawText, preferAi)
                    },
                    variant = ZineButtonVariant.GHOST,
                    accentColor = c.accent
                )
            }

            ZineButton(
                text = if (analyzing) "正在解析并核对缺失信息..." else "开始智能解析与信息核验",
                onClick = { onAnalyze(rawText, preferAi) },
                enabled = rawText.isNotBlank() && !analyzing,
                loading = analyzing,
                variant = ZineButtonVariant.PRIMARY,
                accentColor = c.accent,
                icon = Icons.Rounded.AutoAwesome,
                modifier = Modifier.fillMaxWidth()
            )

            if (analysis != null) {
                val statusColor = when (analysis.readiness) {
                    ImportReadiness.READY -> c.positive
                    ImportReadiness.NEEDS_CLARIFICATION -> c.amber
                    ImportReadiness.BLOCKED -> c.rose
                }
                val statusSoft = when (analysis.readiness) {
                    ImportReadiness.READY -> c.positiveSoft
                    ImportReadiness.NEEDS_CLARIFICATION -> c.amberSoft
                    ImportReadiness.BLOCKED -> c.roseSoft
                }
                val statusTitle = when (analysis.readiness) {
                    ImportReadiness.READY -> "信息完整，可直接批量入账"
                    ImportReadiness.NEEDS_CLARIFICATION -> "检测到部分信息不足，请核对或一键补全"
                    ImportReadiness.BLOCKED -> "关键信息不足，暂时无法导入"
                }

                ZineFoldedCard(
                    variant = 0,
                    containerColor = statusSoft,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(statusTitle, style = MaterialTheme.typography.titleMedium, color = statusColor, modifier = Modifier.weight(1f))
                        Text(
                            text = "${analysis.readyCount}/${analysis.drafts.size} 可入账",
                            style = MaterialTheme.typography.labelMedium.tnum(),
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
                            Text("• [${issue.severity}] ${issue.message}", style = MaterialTheme.typography.labelMedium, color = c.textPrimary)
                            Text("  建议：${issue.suggestion}", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                }

                val needsAccount = analysis.drafts.any { it.missingFields.contains(ImportMissingField.ACCOUNT) }
                val needsDate = analysis.drafts.any { it.missingFields.contains(ImportMissingField.DATE) }
                val needsType = analysis.drafts.any { it.missingFields.contains(ImportMissingField.TYPE) }

                if ((needsAccount || needsDate || needsType) && analysis.drafts.isNotEmpty()) {
                    ZineFoldedCard(variant = 2, containerColor = c.raised, contentPadding = PaddingValues(12.dp)) {
                        Text("即时补齐缺失信息", style = MaterialTheme.typography.labelMedium, color = c.textPrimary)
                        Spacer(Modifier.height(8.dp))
                        if (needsAccount && accounts.isNotEmpty()) {
                            Text("为未匹配账户的条目统一指定：", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                            Spacer(Modifier.height(4.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(accounts) { acct ->
                                    ZineChip(
                                        label = "归入 ${acct.name}",
                                        selected = false,
                                        onClick = { onApplyQuickFix(acct.id, false, null) },
                                        accent = c.accent
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (needsDate) {
                                ZineChip("补齐当前时间", false, { onApplyQuickFix(null, true, null) }, accent = c.primary)
                            }
                            if (needsType) {
                                ZineChip("缺方向标为支出", false, { onApplyQuickFix(null, false, TransactionType.EXPENSE) }, accent = c.amber)
                            }
                        }
                    }
                }

                if (analysis.drafts.isNotEmpty()) {
                    Text("解析明细预览（点条目可勾选/取消）", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                    analysis.drafts.take(20).forEach { draft ->
                        val acctName = draft.matchedAccountId?.let { accountMap[it]?.name } ?: (draft.accountHint ?: "未匹配账户")
                        ZineFoldedCard(
                            variant = draft.draftId % 3,
                            containerColor = if (draft.isBlocking) c.roseSoft else c.raised,
                            contentPadding = PaddingValues(12.dp),
                            onClick = { onToggleDraft(draft.draftId) }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (draft.selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = "选择",
                                    tint = if (draft.isBlocking) c.rose else if (draft.selected) c.primary else c.textSecondary,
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
                                            style = MaterialTheme.typography.labelMedium.tnum().copy(fontWeight = FontWeight.Black),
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

                    ZineButton(
                        text = "确认批量导入 ${analysis.readyCount} 条完整记录",
                        onClick = onCommitImport,
                        enabled = !analyzing && analysis.readyCount > 0,
                        variant = ZineButtonVariant.PRIMARY,
                        icon = Icons.Rounded.DoneAll,
                        modifier = Modifier.fillMaxWidth()
                    )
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
    val c = ZineTheme.colors
    var scope by remember { mutableStateOf(ReportExportScope.CURRENT_MONTH) }
    val preview = remember(scope) { buildReport(scope) }

    ZineDialog(
        title = "导出 zelife 专有固定化财报",
        subtitle = "含 SHA-256 防篡改指纹，可直接重新无损导入",
        onDismiss = onDismiss,
        confirmContent = {
            ZineButton(
                text = "保存专有报表",
                onClick = {
                    onExportFile(preview)
                    onDismiss()
                },
                variant = ZineButtonVariant.PRIMARY,
                accentColor = c.amber,
                icon = Icons.Rounded.FileDownload
            )
        }
    ) {
        Text("选择导出账期", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ReportExportScope.entries) { s ->
                ZineChip(label = s.label, selected = scope == s, onClick = { scope = s }, accent = c.amber)
            }
        }
        ZineFoldedCard(variant = 0, containerColor = c.raised, contentPadding = PaddingValues(14.dp)) {
            Text("专有协议：${preview.formatVersion}", style = MaterialTheme.typography.labelSmall, color = c.accent)
            Spacer(Modifier.height(4.dp))
            Text("文件名称：${preview.fileName}", style = MaterialTheme.typography.labelSmall, color = c.textPrimary)
            Text("账期范围：${preview.periodLabel} · 共 ${preview.recordCount} 条记录", style = MaterialTheme.typography.labelSmall.tnum(), color = c.textSecondary)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "支出 ${Formatters.formatCurrency(preview.totalExpenseCents)} · 收入 ${Formatters.formatCurrency(preview.totalIncomeCents)} · 净流 ${Formatters.formatCurrency(preview.netCashflowCents, showSign = true)}",
                style = MaterialTheme.typography.labelMedium.tnum(),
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
    }
}
