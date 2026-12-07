package com.lifebutler.android.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lifebutler.android.data.model.VaultCategory
import com.lifebutler.android.data.model.VaultEntry
import com.lifebutler.android.security.ClipboardGuard
import com.lifebutler.android.security.PasswordGenerator
import com.lifebutler.android.ui.components.AppleBentoCard
import com.lifebutler.android.ui.components.AppleIconBadge
import com.lifebutler.android.ui.components.ApplePillChip
import com.lifebutler.android.ui.theme.AppleTheme

@Composable
fun VaultScreen(
    entries: List<VaultEntry>,
    unlocked: Boolean,
    onRequestUnlock: () -> Unit,
    onLockVault: () -> Unit,
    onAddEntry: (String, String, String, String, String, VaultCategory) -> Unit,
    onDeleteEntry: (Long) -> Unit,
    onNotice: (String) -> Unit
) {
    val c = AppleTheme.colors
    val context = LocalContext.current

    if (!unlocked) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(c.background)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            AppleBentoCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(26.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AppleIconBadge(Icons.Rounded.Fingerprint, c.slate, c.slateSoft, 60.dp)
                    Text("加密密码本已锁定", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                    Text(
                        text = "共保管 ${entries.size} 条凭证 · Android Keystore AES-256-GCM 硬件加密存储，切后台自动上锁。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.textSecondary
                    )
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = onRequestUnlock,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.slate, contentColor = Color.White),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.LockOpen, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("指纹 / 面容 / 锁屏验证解锁")
                    }
                }
            }
        }
        return
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<VaultCategory?>(null) }
    var revealedIds by remember { mutableStateOf(setOf<Long>()) }
    var showCreateDialog by remember { mutableStateOf(false) }

    val filtered = remember(entries, searchQuery, selectedCategory) {
        entries.filter { e ->
            (selectedCategory == null || e.category == selectedCategory) &&
                (searchQuery.isBlank() ||
                    e.serviceName.contains(searchQuery, true) ||
                    e.username.contains(searchQuery, true))
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background),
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
                    Text("加密密码本", style = MaterialTheme.typography.headlineLarge, color = c.textPrimary)
                    Text("硬件 Keystore 加密 · 复制30秒自动清空", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(onClick = onLockVault) {
                        Icon(Icons.Rounded.Lock, "立即锁定", tint = c.slate)
                    }
                    FilledTonalButton(
                        onClick = { showCreateDialog = true },
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = c.slate,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("新增")
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("搜索平台或账号...") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    ApplePillChip(
                        label = "全部",
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                        accent = c.slate
                    )
                }
                items(VaultCategory.entries) { cat ->
                    ApplePillChip(
                        label = cat.label,
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        accent = c.slate
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                AppleBentoCard(contentPadding = PaddingValues(22.dp)) {
                    Text(
                        text = "暂无已保存的账号密码。你可以点击右上角“新增”，或通过底部语音说“保存GitHub账号xxx密码xxx”。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.textSecondary
                    )
                }
            }
        } else {
            items(filtered, key = { it.id }) { entry ->
                val isRevealed = revealedIds.contains(entry.id)
                AppleBentoCard(cornerRadius = 20.dp, contentPadding = PaddingValues(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AppleIconBadge(Icons.Rounded.Key, c.slate, c.slateSoft, 36.dp)
                            Column {
                                Text(entry.serviceName, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                                Text(
                                    text = "${entry.category.label} · ${entry.username}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.textSecondary
                                )
                            }
                        }
                        IconButton(onClick = { onDeleteEntry(entry.id) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.DeleteOutline, "删除", tint = c.textSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = c.cardSoft,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isRevealed) entry.passwordPlain else "••••••••••••",
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Row {
                                IconButton(
                                    onClick = {
                                        revealedIds = if (isRevealed) revealedIds - entry.id else revealedIds + entry.id
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        if (isRevealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        "切换明文",
                                        tint = c.textSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        ClipboardGuard.copySecret(context, entry.serviceName, entry.passwordPlain, 30)
                                        onNotice("已安全复制密码，30 秒后自动清空剪贴板")
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, "复制密码", tint = c.slate, modifier = Modifier.size(18.dp))
                                }
                            }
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
        AddVaultDialog(
            onDismiss = { showCreateDialog = false },
            onConfirm = { service, user, pass, web, notes, cat ->
                onAddEntry(service, user, pass, web, notes, cat)
                showCreateDialog = false
            }
        )
    }
}

@Composable
private fun AddVaultDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String, String, String, String, VaultCategory) -> Unit
) {
    val c = AppleTheme.colors
    var service by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(VaultCategory.COMMON) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.card,
        shape = RoundedCornerShape(26.dp),
        title = { Text("新增加密密码", color = c.textPrimary, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = service,
                    onValueChange = { service = it },
                    label = { Text("平台 / 服务名称（如 GitHub）") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("账号 / 邮箱 / 手机号") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("密码（强度：${if (password.isEmpty()) "-" else PasswordGenerator.strengthLabel(password)}）") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    trailingIcon = {
                        IconButton(onClick = { password = PasswordGenerator.generate(16) }) {
                            Icon(Icons.Rounded.AutoAwesome, "生成强密码", tint = c.sage)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(VaultCategory.entries) { cat ->
                        ApplePillChip(
                            label = cat.label,
                            selected = category == cat,
                            onClick = { category = cat },
                            accent = c.slate
                        )
                    }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("加密备注（可选）") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(service, username.ifBlank { "默认账号" }, password, "", notes, category) },
                enabled = service.isNotBlank() && password.isNotBlank(),
                shape = RoundedCornerShape(999.dp)
            ) { Text("加密保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
