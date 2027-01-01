package com.zelife.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zelife.android.data.model.VaultCategory
import com.zelife.android.data.model.VaultEntry
import com.zelife.android.security.ClipboardGuard
import com.zelife.android.security.PasswordGenerator
import com.zelife.android.ui.components.*
import com.zelife.android.ui.theme.ZineMetrics
import com.zelife.android.ui.theme.ZineTheme
import com.zelife.android.ui.theme.tnum

@Composable
fun VaultScreen(
    entries: List<VaultEntry>,
    unlocked: Boolean,
    initialSearchQuery: String = "",
    searchNonce: Int = 0,
    onRequestUnlock: () -> Unit,
    onLockVault: () -> Unit,
    onAddEntry: (String, String, String, String, String, VaultCategory) -> Unit,
    onUpdateEntry: (VaultEntry) -> Unit,
    onDeleteEntry: (Long) -> Unit,
    onNotice: (String) -> Unit
) {
    val c = ZineTheme.colors
    val context = LocalContext.current

    if (!unlocked) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            ZineFoldedCard(
                modifier = Modifier.fillMaxWidth(),
                variant = 1,
                containerColor = c.surface,
                contentPadding = PaddingValues(22.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ZineIconBadge(Icons.Rounded.Fingerprint, c.primary, c.primarySoft, 58.dp)
                    ZineRibbonBadge(
                        text = "Android Keystore AES-256-GCM",
                        containerColor = c.primary,
                        contentColor = c.onPrimary
                    )
                    Text("加密密码本已锁定", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                    Text(
                        text = "共保管 ${entries.size} 条本地加密凭证，绝不参与任何云端或 Agent 分析，切后台自动上锁。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.textSecondary
                    )
                    Spacer(Modifier.height(4.dp))
                    ZineButton(
                        text = "指纹 / 面容 / 锁屏验证解锁",
                        onClick = onRequestUnlock,
                        variant = ZineButtonVariant.PRIMARY,
                        icon = Icons.Rounded.LockOpen,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        return
    }

    var searchQuery by remember(initialSearchQuery, searchNonce) { mutableStateOf(initialSearchQuery) }
    var selectedCategory by remember { mutableStateOf<VaultCategory?>(null) }
    var revealedIds by remember { mutableStateOf(setOf<Long>()) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingEntry by remember { mutableStateOf<VaultEntry?>(null) }
    var confirmDeleteEntry by remember { mutableStateOf<VaultEntry?>(null) }

    // Password health audit
    val weakCount = remember(entries) {
        entries.count { it.passwordPlain.isNotEmpty() && PasswordGenerator.strengthLabel(it.passwordPlain) == "弱" }
    }
    val reusedCount = remember(entries) {
        entries.filter { it.passwordPlain.isNotEmpty() }
            .groupBy { it.passwordPlain }
            .values
            .filter { it.size > 1 }
            .sumOf { it.size }
    }

    val filtered = remember(entries, searchQuery, selectedCategory) {
        entries.filter { e ->
            (selectedCategory == null || e.category == selectedCategory) &&
                (searchQuery.isBlank() ||
                    e.serviceName.contains(searchQuery, true) ||
                    e.username.contains(searchQuery, true))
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
                    Text("加密密码本", style = MaterialTheme.typography.headlineLarge, color = c.textPrimary)
                    Text("硬件 Keystore 加密 · 复制 30 秒自动清空剪贴板", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ZineIconButton(
                        icon = Icons.Rounded.Lock,
                        contentDescription = "立即锁定密码本",
                        onClick = onLockVault,
                        containerColor = c.amberSoft,
                        iconTint = c.amber
                    )
                    ZineButton(
                        text = "新增",
                        onClick = { showCreateDialog = true },
                        variant = ZineButtonVariant.PRIMARY,
                        icon = Icons.Rounded.Add,
                        showArrow = false
                    )
                }
            }
        }

        // Password health indicator
        if (entries.isNotEmpty()) {
            item {
                val hasRisk = weakCount > 0 || reusedCount > 0
                ZineFoldedCard(
                    variant = 2,
                    containerColor = if (hasRisk) c.amberSoft else c.positiveSoft,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ZineIconBadge(
                            icon = if (hasRisk) Icons.Rounded.GppMaybe else Icons.Rounded.VerifiedUser,
                            tint = if (hasRisk) c.amber else c.positive,
                            background = c.surface,
                            size = 36.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (hasRisk) "密码安全体检发现待改进项" else "密码安全体检通过",
                                style = MaterialTheme.typography.titleMedium,
                                color = c.textPrimary
                            )
                            Text(
                                text = if (hasRisk) {
                                    "弱密码 $weakCount 条 · 重复使用密码 $reusedCount 条，建议点击编辑重新生成强密码"
                                } else {
                                    "全部 ${entries.size} 条凭证均具备良好强度且无重复密码"
                                },
                                style = MaterialTheme.typography.labelSmall.tnum(),
                                color = c.textSecondary
                            )
                        }
                    }
                }
            }
        }

        item {
            ZineInputField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "搜索平台或账号...",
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
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    ZineChip(label = "全部", selected = selectedCategory == null, onClick = { selectedCategory = null })
                }
                items(VaultCategory.entries) { cat ->
                    ZineChip(label = cat.label, selected = selectedCategory == cat, onClick = { selectedCategory = cat })
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                ZineFoldedCard(variant = 0, containerColor = c.surface) {
                    Text(
                        text = "暂无匹配凭证。点击右上角「新增」，或通过语音说「保存GitHub账号xxx密码xxx」。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.textSecondary
                    )
                }
            }
        } else {
            items(filtered, key = { it.id }) { entry ->
                val isRevealed = revealedIds.contains(entry.id)
                val strength = if (entry.passwordPlain.isEmpty()) "" else PasswordGenerator.strengthLabel(entry.passwordPlain)
                ZineFoldedCard(
                    variant = (entry.id % 3L).toInt(),
                    containerColor = c.surface,
                    contentPadding = PaddingValues(14.dp)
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
                            ZineIconBadge(Icons.Rounded.Key, c.primary, c.primarySoft, 36.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(entry.serviceName, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                                    if (strength == "弱") {
                                        ZineRibbonBadge("弱密码", containerColor = c.rose, contentColor = Color.White)
                                    }
                                }
                                Text(
                                    text = "${entry.category.label} · ${entry.username}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.textSecondary
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            ZineIconButton(
                                icon = Icons.Rounded.Person,
                                contentDescription = "复制账号",
                                onClick = {
                                    ClipboardGuard.copySecret(context, "${entry.serviceName} 账号", entry.username, 30)
                                    onNotice("已复制账号（30 秒后自动清空剪贴板）")
                                }
                            )
                            ZineIconButton(
                                icon = Icons.Rounded.Edit,
                                contentDescription = "编辑凭证",
                                onClick = { editingEntry = entry }
                            )
                            ZineIconButton(
                                icon = Icons.Rounded.DeleteOutline,
                                contentDescription = "删除凭证",
                                onClick = { confirmDeleteEntry = entry },
                                iconTint = c.rose
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(c.raised)
                            .border(ZineMetrics.ThinBorderWidth, c.rule)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (isRevealed) entry.passwordPlain else "••••••••••••",
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = c.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            ZineIconButton(
                                icon = if (isRevealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "切换明文显示",
                                onClick = {
                                    revealedIds = if (isRevealed) revealedIds - entry.id else revealedIds + entry.id
                                }
                            )
                            ZineIconButton(
                                icon = Icons.Rounded.ContentCopy,
                                contentDescription = "安全复制密码",
                                onClick = {
                                    ClipboardGuard.copySecret(context, entry.serviceName, entry.passwordPlain, 30)
                                    onNotice("已安全复制密码，30 秒后自动清空剪贴板")
                                },
                                containerColor = c.primarySoft,
                                iconTint = c.primary
                            )
                        }
                    }

                    if (entry.notes.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(entry.notes, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        VaultEntryFormDialog(
            initial = null,
            onDismiss = { showCreateDialog = false },
            onConfirm = { service, user, pass, web, notes, cat ->
                onAddEntry(service, user, pass, web, notes, cat)
                showCreateDialog = false
            }
        )
    }

    editingEntry?.let { current ->
        VaultEntryFormDialog(
            initial = current,
            onDismiss = { editingEntry = null },
            onConfirm = { service, user, pass, web, notes, cat ->
                onUpdateEntry(
                    current.copy(
                        serviceName = service,
                        username = user,
                        passwordPlain = pass,
                        website = web,
                        notes = notes,
                        category = cat
                    )
                )
                editingEntry = null
            }
        )
    }

    confirmDeleteEntry?.let { target ->
        ZineDialog(
            title = "删除密码条目",
            subtitle = "确认删除「${target.serviceName}」？",
            onDismiss = { confirmDeleteEntry = null },
            confirmContent = {
                ZineButton(
                    text = "确认删除",
                    onClick = {
                        onDeleteEntry(target.id)
                        confirmDeleteEntry = null
                    },
                    variant = ZineButtonVariant.DANGER,
                    icon = Icons.Rounded.DeleteForever
                )
            }
        ) {
            Text("删除后本地加密凭证将被永久移除，无法恢复。", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        }
    }
}

@Composable
private fun VaultEntryFormDialog(
    initial: VaultEntry?,
    onDismiss: () -> Unit,
    onConfirm: (String, String, String, String, String, VaultCategory) -> Unit
) {
    val c = ZineTheme.colors
    var service by remember { mutableStateOf(initial?.serviceName.orEmpty()) }
    var username by remember { mutableStateOf(initial?.username.orEmpty()) }
    var password by remember { mutableStateOf(initial?.passwordPlain.orEmpty()) }
    var website by remember { mutableStateOf(initial?.website.orEmpty()) }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }
    var category by remember { mutableStateOf(initial?.category ?: VaultCategory.COMMON) }

    ZineDialog(
        title = if (initial == null) "新增加密密码" else "编辑加密凭证",
        onDismiss = onDismiss,
        confirmContent = {
            ZineButton(
                text = "加密保存",
                onClick = {
                    onConfirm(service.trim(), username.trim().ifBlank { "默认账号" }, password, website.trim(), notes.trim(), category)
                },
                enabled = service.isNotBlank() && password.isNotBlank(),
                variant = ZineButtonVariant.PRIMARY
            )
        }
    ) {
        ZineInputField(value = service, onValueChange = { service = it }, label = "平台 / 服务名称", placeholder = "如 GitHub")
        ZineInputField(value = username, onValueChange = { username = it }, label = "账号 / 邮箱 / 手机号")
        ZineInputField(
            value = password,
            onValueChange = { password = it },
            label = "密码（强度：${if (password.isEmpty()) "-" else PasswordGenerator.strengthLabel(password)}）",
            trailingContent = {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = "生成强密码",
                    tint = c.primary,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable { password = PasswordGenerator.generate(16) }
                )
            }
        )
        Text("分类", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(VaultCategory.entries) { cat ->
                ZineChip(label = cat.label, selected = category == cat, onClick = { category = cat })
            }
        }
        ZineInputField(value = website, onValueChange = { website = it }, label = "网址（可选）", placeholder = "https://...")
        ZineInputField(value = notes, onValueChange = { notes = it }, label = "加密备注（可选）")
    }
}
