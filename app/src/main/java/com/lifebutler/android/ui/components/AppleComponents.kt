package com.lifebutler.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifebutler.android.ui.theme.AppleTheme

enum class AppTab(val label: String, val icon: ImageVector) {
    TODAY("今日", Icons.Rounded.GridView),
    TODO("待办", Icons.Rounded.CheckCircleOutline),
    FINANCE("资金", Icons.Rounded.AccountBalanceWallet),
    VAULT("密码本", Icons.Rounded.Shield),
    SLEEP("睡眠", Icons.Rounded.Bedtime)
}

@Composable
fun AppleBentoCard(
    modifier: Modifier = Modifier,
    containerColor: Color = AppleTheme.colors.card,
    cornerRadius: Dp = 24.dp,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val c = AppleTheme.colors
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        modifier = modifier
            .shadow(
                elevation = if (c.isDark) 0.dp else 6.dp,
                shape = shape,
                ambientColor = Color(0x12000000),
                spotColor = Color(0x14000000)
            )
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = containerColor,
        border = BorderStroke(0.75.dp, c.hairline)
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun AppleIconBadge(
    icon: ImageVector,
    tint: Color,
    background: Color,
    size: Dp = 36.dp
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(background),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size * 0.54f)
        )
    }
}

@Composable
fun AppleSectionHeader(
    title: String,
    actionText: String? = null,
    onAction: (() -> Unit)? = null
) {
    val c = AppleTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = c.textPrimary
        )
        if (actionText != null && onAction != null) {
            Text(
                text = actionText,
                style = MaterialTheme.typography.labelMedium,
                color = c.blue,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
fun ApplePillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    accent: Color = AppleTheme.colors.sage
) {
    val c = AppleTheme.colors
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = if (selected) accent else c.card,
        border = BorderStroke(0.75.dp, if (selected) Color.Transparent else c.hairline)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) Color.White else c.textSecondary,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun AppleSoftProgressBar(
    progress: Float,
    color: Color,
    trackColor: Color = AppleTheme.colors.cardSoft,
    height: Dp = 8.dp,
    modifier: Modifier = Modifier
) {
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(999.dp))
            .background(trackColor)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(clamped)
                .fillMaxHeight()
                .clip(RoundedCornerShape(999.dp))
                .background(color)
        )
    }
}

@Composable
fun AppleFloatingNavBar(
    selectedTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    onVoiceClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = AppleTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = if (c.isDark) 4.dp else 14.dp,
                    shape = RoundedCornerShape(28.dp),
                    ambientColor = Color(0x18000000),
                    spotColor = Color(0x20000000)
                ),
            shape = RoundedCornerShape(28.dp),
            color = c.card.copy(alpha = 0.96f),
            border = BorderStroke(0.75.dp, c.hairline)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                NavTabItem(AppTab.TODAY, selectedTab == AppTab.TODAY, { onSelectTab(AppTab.TODAY) }, Modifier.weight(1f))
                NavTabItem(AppTab.TODO, selectedTab == AppTab.TODO, { onSelectTab(AppTab.TODO) }, Modifier.weight(1f))
                NavTabItem(AppTab.FINANCE, selectedTab == AppTab.FINANCE, { onSelectTab(AppTab.FINANCE) }, Modifier.weight(1f))

                // Central Apple-soft Voice Capsule
                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .size(46.dp)
                        .shadow(8.dp, CircleShape, spotColor = c.sage.copy(alpha = 0.35f))
                        .clip(CircleShape)
                        .background(c.sage)
                        .clickable(onClick = onVoiceClick),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = "语音速记",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }

                NavTabItem(AppTab.VAULT, selectedTab == AppTab.VAULT, { onSelectTab(AppTab.VAULT) }, Modifier.weight(1f))
                NavTabItem(AppTab.SLEEP, selectedTab == AppTab.SLEEP, { onSelectTab(AppTab.SLEEP) }, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun NavTabItem(
    tab: AppTab,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = AppleTheme.colors
    val tint = if (selected) c.sage else c.textSecondary
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = tab.icon,
            contentDescription = tab.label,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = tab.label,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = tint,
            maxLines = 1
        )
    }
}
