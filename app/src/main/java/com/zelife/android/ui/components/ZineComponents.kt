package com.zelife.android.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.zelife.android.ui.HoldMicState
import com.zelife.android.voice.MicSessionState
import com.zelife.android.voice.OfflineAsrState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zelife.android.data.model.AgentAnalysisRecord
import com.zelife.android.data.model.Formatters
import com.zelife.android.ui.AgentAnalysisUiState
import com.zelife.android.ui.sound.LocalZineSound
import com.zelife.android.ui.theme.ZineMetrics
import com.zelife.android.ui.theme.ZineTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class AppTab(val label: String, val icon: ImageVector) {
    TODAY("今日", Icons.Rounded.GridView),
    TODO("待办", Icons.Rounded.CheckCircleOutline),
    FINANCE("资金", Icons.Rounded.AccountBalanceWallet),
    SLEEP("睡眠", Icons.Rounded.Bedtime),
    TRACKERS("记录", Icons.Rounded.AutoGraph),
    VAULT("密码本", Icons.Rounded.Shield)
}

enum class ZineFoldShape {
    PANEL,
    RIBBON,
    BUBBLE_LEFT,
    BUBBLE_RIGHT
}

enum class BubbleDirection {
    LEFT,
    RIGHT
}

enum class ZineButtonVariant {
    PRIMARY,
    SECONDARY,
    GHOST,
    DANGER
}

/**
 * Faithful Compose port of `folded-frame.js`:
 * Computes measured-pixel border-box polygon paths so folded edges and 24dp bubble tips
 * never stretch or clip inner text regardless of card aspect ratio.
 */
private fun DrawScope.buildFoldedPath(
    shape: ZineFoldShape,
    variant: Int
): Path {
    val w = size.width
    val h = size.height
    val v = ((variant % 3) + 3) % 3
    val ridge = w * when (v) {
        1 -> 0.62f
        2 -> 0.51f
        else -> 0.44f
    }
    fun px(dpVal: Float) = dpVal.dp.toPx()

    val pts: List<Offset> = when (shape) {
        ZineFoldShape.RIBBON -> listOf(
            Offset(px(2f), px(3f)),
            Offset(ridge, px(1f)),
            Offset(w - px(2f), px(2.5f)),
            Offset(w - px(8f), h * 0.5f),
            Offset(w - px(2.5f), h - px(2f)),
            Offset(ridge, h - px(3.5f)),
            Offset(ridge - px(5f), h - px(1.5f)),
            Offset(px(2f), h - px(3f)),
            Offset(px(7f), h * 0.5f)
        )
        ZineFoldShape.PANEL -> listOf(
            Offset(px(2f), px(5f)),
            Offset(ridge, px(1.5f)),
            Offset(w - px(2.5f), px(4.5f)),
            Offset(w - px(4.5f), h * 0.42f),
            Offset(w - px(2f), h - px(4f)),
            Offset(ridge, h - px(1.5f)),
            Offset(px(5.5f), h - px(5f)),
            Offset(px(2f), h * 0.64f),
            Offset(px(4.5f), h * 0.39f)
        )
        ZineFoldShape.BUBBLE_LEFT, ZineFoldShape.BUBBLE_RIGHT -> {
            val tailRootX = px(20f)
            val y = minOf(px(18f), maxOf(px(8f), h * 0.22f))
            val span = maxOf(px(12f), minOf(px(28f), h - y - px(10f)))
            val tail = when (v) {
                1 -> listOf(
                    Offset(tailRootX, y + span * 0.94f),
                    Offset(px(2f), y + span * 0.50f),
                    Offset(tailRootX, y + span * 0.10f)
                )
                2 -> listOf(
                    Offset(tailRootX, y + span),
                    Offset(px(6f), y + span * 0.84f),
                    Offset(px(12f), y + span * 0.56f),
                    Offset(px(2f), y + span * 0.31f),
                    Offset(tailRootX, y)
                )
                else -> listOf(
                    Offset(tailRootX, y + span),
                    Offset(px(2f), y + span * 0.75f),
                    Offset(px(11f), y + span * 0.50f),
                    Offset(px(4f), y + span * 0.25f),
                    Offset(tailRootX, y)
                )
            }
            val base = listOf(
                Offset(tailRootX, if (v == 1) px(3f) else px(6f)),
                Offset(ridge, if (v == 1) px(5f) else px(1.5f)),
                Offset(w - px(2f), if (v == 1) px(2f) else px(4f)),
                Offset(w - px(5f), h * 0.52f),
                Offset(w - px(2f), h - px(3f)),
                Offset(w - ridge, h - px(1.5f)),
                Offset(tailRootX + px(1f), h - px(6f))
            ) + tail
            if (shape == ZineFoldShape.BUBBLE_RIGHT) {
                base.map { Offset(w - it.x, it.y) }
            } else {
                base
            }
        }
    }

    return Path().apply {
        if (pts.isNotEmpty()) {
            moveTo(pts.first().x, pts.first().y)
            for (i in 1 until pts.size) {
                lineTo(pts[i].x, pts[i].y)
            }
            close()
        }
    }
}

private fun DrawScope.buildChamferPath(cutDp: Dp = 6.dp, skewDp: Dp = 0.dp): Path {
    val w = size.width
    val h = size.height
    val cut = minOf(cutDp.toPx(), minOf(w, h) * 0.25f)
    val skew = minOf(skewDp.toPx(), w * 0.12f)
    return Path().apply {
        moveTo(cut + skew, 0f)
        lineTo(w, 0f)
        lineTo(w - skew, h - cut)
        lineTo(w - cut - skew, h)
        lineTo(0f, h)
        lineTo(skew, cut)
        close()
    }
}

@Composable
fun ZineFoldedCard(
    modifier: Modifier = Modifier,
    variant: Int = 0,
    containerColor: Color = ZineTheme.colors.surface,
    borderColor: Color = ZineTheme.colors.inkBorder,
    shadowColor: Color = ZineTheme.colors.inkBorder,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val sound = LocalZineSound.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val shift = if (pressed && onClick != null) 2.5.dp else 0.dp
    val shadowOff = if (pressed && onClick != null) 1.5.dp else ZineMetrics.ShadowOffset

    Box(
        modifier = modifier
            .padding(end = ZineMetrics.ShadowOffset, bottom = ZineMetrics.ShadowOffset)
            .offset(x = shift, y = shift)
            .drawBehind {
                val path = buildFoldedPath(ZineFoldShape.PANEL, variant)
                val sx = shadowOff.toPx()
                val sy = shadowOff.toPx()
                translate(left = sx, top = sy) {
                    drawPath(path = path, color = shadowColor)
                }
                drawPath(path = path, color = containerColor)
                drawPath(
                    path = path,
                    color = borderColor,
                    style = Stroke(width = ZineMetrics.BorderWidth.toPx(), join = StrokeJoin.Round)
                )
            }
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = {
                            sound?.playTick()
                            onClick()
                        }
                    )
                } else Modifier
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            content = content
        )
    }
}

@Composable
fun ZineSpeechBubble(
    modifier: Modifier = Modifier,
    direction: BubbleDirection = BubbleDirection.LEFT,
    variant: Int = 0,
    containerColor: Color = ZineTheme.colors.surface,
    borderColor: Color = ZineTheme.colors.inkBorder,
    contentPadding: PaddingValues? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = if (direction == BubbleDirection.LEFT) ZineFoldShape.BUBBLE_LEFT else ZineFoldShape.BUBBLE_RIGHT
    val safePadding = contentPadding ?: if (direction == BubbleDirection.LEFT) {
        PaddingValues(start = 30.dp, end = 16.dp, top = 14.dp, bottom = 14.dp)
    } else {
        PaddingValues(start = 16.dp, end = 30.dp, top = 14.dp, bottom = 14.dp)
    }
    val shadowDx = if (direction == BubbleDirection.RIGHT) -ZineMetrics.ShadowOffset else ZineMetrics.ShadowOffset

    Box(
        modifier = modifier
            .padding(
                start = if (direction == BubbleDirection.RIGHT) ZineMetrics.ShadowOffset else 0.dp,
                end = if (direction == BubbleDirection.LEFT) ZineMetrics.ShadowOffset else 0.dp,
                bottom = ZineMetrics.ShadowOffset
            )
            .drawBehind {
                val path = buildFoldedPath(shape, variant)
                translate(left = shadowDx.toPx(), top = ZineMetrics.ShadowOffset.toPx()) {
                    drawPath(path = path, color = borderColor)
                }
                drawPath(path = path, color = containerColor)
                drawPath(
                    path = path,
                    color = borderColor,
                    style = Stroke(width = ZineMetrics.BorderWidth.toPx(), join = StrokeJoin.Round)
                )
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(safePadding),
            content = content
        )
    }
}

@Composable
fun ZineRibbonBadge(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = ZineTheme.colors.primary,
    contentColor: Color = ZineTheme.colors.onPrimary,
    variant: Int = 0
) {
    val borderColor = ZineTheme.colors.inkBorder
    Box(
        modifier = modifier
            .padding(end = 2.dp, bottom = 2.dp)
            .drawBehind {
                val path = buildFoldedPath(ZineFoldShape.RIBBON, variant)
                translate(left = 2.dp.toPx(), top = 2.dp.toPx()) {
                    drawPath(path = path, color = borderColor)
                }
                drawPath(path = path, color = containerColor)
                drawPath(
                    path = path,
                    color = borderColor,
                    style = Stroke(width = ZineMetrics.ThinBorderWidth.toPx(), join = StrokeJoin.Round)
                )
            }
            .padding(horizontal = 14.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Pure decorative manga halftone dot grid + diagonal geometric zine backdrop shards.
 * Does not intercept pointer input.
 */
@Composable
fun ZineMangaBackdrop(modifier: Modifier = Modifier) {
    val c = ZineTheme.colors
    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(color = c.ground)

        // Large angular diagonal zine shard top-right
        val shardTop = Path().apply {
            moveTo(size.width * 0.56f, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width, size.height * 0.24f)
            lineTo(size.width * 0.42f, size.height * 0.14f)
            close()
        }
        drawPath(shardTop, color = c.backdropShardA)

        // Lower-left counter-diagonal geometric band
        val shardBottom = Path().apply {
            moveTo(0f, size.height * 0.62f)
            lineTo(size.width * 0.52f, size.height * 0.72f)
            lineTo(size.width * 0.34f, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(shardBottom, color = c.backdropShardB)

        // Subtle manga halftone dot matrix (bounded step so GPU cost is negligible)
        val step = 18.dp.toPx()
        val radius = 1.15.dp.toPx()
        var y = step * 0.5f
        var row = 0
        while (y < size.height) {
            var x = if (row % 2 == 0) step * 0.5f else step
            while (x < size.width) {
                drawCircle(color = c.halftoneDot, radius = radius, center = Offset(x, y))
                x += step
            }
            y += step
            row++
        }
    }
}

/**
 * Semantic Zine Button supporting all required visual roles:
 * PRIMARY (angled cut + arrow cue), SECONDARY (ink bordered surface),
 * GHOST (clean toolbar action), DANGER (semantic red + icon isolation).
 * For ICON role, use [ZineIconButton].
 */
@Composable
fun ZineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ZineButtonVariant = ZineButtonVariant.PRIMARY,
    icon: ImageVector? = null,
    showArrow: Boolean = variant == ZineButtonVariant.PRIMARY,
    accentColor: Color? = null,
    enabled: Boolean = true,
    loading: Boolean = false
) {
    val c = ZineTheme.colors
    val sound = LocalZineSound.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val interactive = enabled && !loading

    val bg = when (variant) {
        ZineButtonVariant.PRIMARY -> accentColor ?: c.primary
        ZineButtonVariant.SECONDARY -> c.surface
        ZineButtonVariant.GHOST -> if (pressed) c.active else Color.Transparent
        ZineButtonVariant.DANGER -> c.rose
    }.let { if (enabled) it else it.copy(alpha = 0.45f) }

    val fg = when (variant) {
        ZineButtonVariant.PRIMARY -> if (accentColor != null) Color.White else c.onPrimary
        ZineButtonVariant.SECONDARY -> c.textPrimary
        ZineButtonVariant.GHOST -> accentColor ?: c.textPrimary
        ZineButtonVariant.DANGER -> Color.White
    }.let { if (enabled) it else it.copy(alpha = 0.6f) }

    val border = when (variant) {
        ZineButtonVariant.GHOST -> if (pressed) c.inkBorder else c.rule
        else -> if (enabled) c.inkBorder else c.inkBorder.copy(alpha = 0.45f)
    }

    val hasShadow = variant != ZineButtonVariant.GHOST && enabled
    val shadowOff = if (!hasShadow) 0.dp else if (pressed) 1.dp else ZineMetrics.SmallShadowOffset
    val pressShift = if (hasShadow && pressed) 2.dp else 0.dp
    val skew = if (variant == ZineButtonVariant.PRIMARY) 5.dp else 0.dp
    val cut = if (variant == ZineButtonVariant.GHOST) 4.dp else 7.dp

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .padding(
                end = if (variant == ZineButtonVariant.GHOST) 0.dp else ZineMetrics.SmallShadowOffset,
                bottom = if (variant == ZineButtonVariant.GHOST) 0.dp else ZineMetrics.SmallShadowOffset
            )
            .offset(x = pressShift, y = pressShift)
            .drawBehind {
                val path = buildChamferPath(cutDp = cut, skewDp = skew)
                if (hasShadow) {
                    translate(left = shadowOff.toPx(), top = shadowOff.toPx()) {
                        drawPath(path = path, color = c.inkBorder)
                    }
                }
                drawPath(path = path, color = bg)
                if (variant != ZineButtonVariant.GHOST || pressed) {
                    drawPath(
                        path = path,
                        color = border,
                        style = Stroke(
                            width = if (variant == ZineButtonVariant.GHOST) 1.5.dp.toPx() else ZineMetrics.BorderWidth.toPx(),
                            join = StrokeJoin.Round
                        )
                    )
                }
            }
            .clickable(
                enabled = interactive,
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    sound?.playTick(forceEnabled = interactive)
                    onClick()
                }
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = fg
                )
            } else {
                val leadingIcon = icon ?: if (variant == ZineButtonVariant.DANGER) Icons.Rounded.WarningAmber else null
                if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp),
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (showArrow && !loading && variant == ZineButtonVariant.PRIMARY) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

/**
 * ICON button variant with guaranteed >= 44dp touch target, chamfered ink frame & tactile tick.
 */
@Composable
fun ZineIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = ZineTheme.colors.surface,
    iconTint: Color = ZineTheme.colors.textPrimary,
    enabled: Boolean = true,
    size: Dp = 44.dp
) {
    val c = ZineTheme.colors
    val sound = LocalZineSound.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val shadowOff = if (!enabled) 0.dp else if (pressed) 1.dp else 2.5.dp
    val shift = if (enabled && pressed) 1.5.dp else 0.dp

    Box(
        modifier = modifier
            .size(maxOf(size, 44.dp))
            .padding(end = 2.5.dp, bottom = 2.5.dp)
            .offset(x = shift, y = shift)
            .drawBehind {
                val path = buildChamferPath(cutDp = 5.dp)
                if (enabled) {
                    translate(left = shadowOff.toPx(), top = shadowOff.toPx()) {
                        drawPath(path = path, color = c.inkBorder)
                    }
                }
                drawPath(path = path, color = if (enabled) containerColor else containerColor.copy(alpha = 0.5f))
                drawPath(
                    path = path,
                    color = if (enabled) c.inkBorder else c.inkBorder.copy(alpha = 0.4f),
                    style = Stroke(width = ZineMetrics.ThinBorderWidth.toPx(), join = StrokeJoin.Round)
                )
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    sound?.playTick(forceEnabled = enabled)
                    onClick()
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) iconTint else iconTint.copy(alpha = 0.45f),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun ZineIconBadge(
    icon: ImageVector,
    tint: Color,
    background: Color,
    size: Dp = 36.dp
) {
    val border = ZineTheme.colors.inkBorder
    Box(
        modifier = Modifier
            .size(size)
            .drawBehind {
                val path = buildChamferPath(cutDp = 5.dp)
                drawPath(path = path, color = background)
                drawPath(
                    path = path,
                    color = border,
                    style = Stroke(width = ZineMetrics.ThinBorderWidth.toPx(), join = StrokeJoin.Round)
                )
            },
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
fun ZineChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = ZineTheme.colors.primary
) {
    val c = ZineTheme.colors
    val sound = LocalZineSound.current
    val bg = if (selected) accent else c.surface
    val fg = if (selected) {
        if (accent == c.primary) c.onPrimary else Color.White
    } else c.textPrimary

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 36.dp)
            .padding(end = 2.dp, bottom = 2.dp)
            .drawBehind {
                val path = buildChamferPath(cutDp = 5.dp)
                if (selected) {
                    translate(left = 2.dp.toPx(), top = 2.dp.toPx()) {
                        drawPath(path = path, color = c.inkBorder)
                    }
                }
                drawPath(path = path, color = bg)
                drawPath(
                    path = path,
                    color = if (selected) c.inkBorder else c.rule,
                    style = Stroke(width = 1.5.dp.toPx(), join = StrokeJoin.Round)
                )
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    sound?.playTick()
                    onClick()
                }
            )
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold
            ),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun ZineProgressBar(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
    trackColor: Color = ZineTheme.colors.raised,
    height: Dp = 10.dp
) {
    val c = ZineTheme.colors
    val clamped = progress.coerceIn(0f, 1f)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        drawRect(color = trackColor, size = size)
        if (clamped > 0f) {
            drawRect(color = color, size = Size(size.width * clamped, size.height))
        }
        drawRect(
            color = c.inkBorder,
            size = size,
            style = Stroke(width = 1.5.dp.toPx())
        )
    }
}

@Composable
fun ZineSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionText: String? = null,
    onAction: (() -> Unit)? = null
) {
    val c = ZineTheme.colors
    val sound = LocalZineSound.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .height(18.dp)
                    .background(c.primary)
            )
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Black),
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        if (actionText != null && onAction != null) {
            Text(
                text = actionText,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = c.accent,
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            sound?.playTick()
                            onAction()
                        }
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
        }
    }
}

/**
 * Single-focus-ring zine text input: one crisp ink outer frame that switches to primary
 * when focused, with zero inner double-bordered TextField chrome.
 */
@Composable
fun ZineInputField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "",
    leadingIcon: ImageVector? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 4,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None
) {
    val c = ZineTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (focused) c.primary else c.textSecondary
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 46.dp)
                .drawBehind {
                    val path = buildChamferPath(cutDp = 5.dp)
                    drawPath(path = path, color = c.raised)
                    drawPath(
                        path = path,
                        color = if (focused) c.primary else c.inkBorder,
                        style = Stroke(
                            width = if (focused) 2.2.dp.toPx() else 1.5.dp.toPx(),
                            join = StrokeJoin.Round
                        )
                    )
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = if (focused) c.primary else c.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.textSecondary.copy(alpha = 0.72f),
                        maxLines = maxLines,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = singleLine,
                    minLines = minLines,
                    maxLines = maxLines,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.textPrimary),
                    cursorBrush = SolidColor(c.primary),
                    keyboardOptions = keyboardOptions,
                    visualTransformation = visualTransformation,
                    interactionSource = interactionSource
                )
            }
            if (trailingContent != null) {
                trailingContent()
            }
        }
    }
}

@Composable
fun ZineDialog(
    title: String,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    confirmContent: @Composable RowScope.() -> Unit,
    dismissText: String = "取消",
    body: @Composable ColumnScope.() -> Unit
) {
    val c = ZineTheme.colors
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .imePadding()
        ) {
            ZineFoldedCard(
                modifier = Modifier.fillMaxWidth(),
                variant = 1,
                containerColor = c.surface,
                contentPadding = PaddingValues(18.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = c.textPrimary
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textSecondary
                    )
                }
                Spacer(Modifier.height(12.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    content = body
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ZineButton(
                        text = dismissText,
                        onClick = onDismiss,
                        variant = ZineButtonVariant.GHOST
                    )
                    Spacer(Modifier.width(8.dp))
                    confirmContent()
                }
            }
        }
    }
}

// region 16x10 Pixel Grid Transition Overlay (ported from route-transition.js)
internal enum class PixelPhase { IDLE, COVER, HOLD, REVEAL }

@Stable
class PixelGridTransitionController(
    private val scope: CoroutineScope
) {
    internal var phase by mutableStateOf(PixelPhase.IDLE)
        private set
    internal val progress = Animatable(0f)

    val isRunning: Boolean get() = phase != PixelPhase.IDLE

    fun transition(
        enabled: Boolean,
        reduceMotion: Boolean,
        onSwap: () -> Unit
    ) {
        if (!enabled || reduceMotion) {
            onSwap()
            return
        }
        if (isRunning) return
        scope.launch {
            try {
                phase = PixelPhase.COVER
                progress.snapTo(0f)
                progress.animateTo(1f, animationSpec = tween(durationMillis = 200, easing = LinearEasing))
                onSwap()
                phase = PixelPhase.HOLD
                delay(30L)
                phase = PixelPhase.REVEAL
                progress.snapTo(0f)
                progress.animateTo(1f, animationSpec = tween(durationMillis = 200, easing = LinearEasing))
            } finally {
                phase = PixelPhase.IDLE
                progress.snapTo(0f)
            }
        }
    }
}

@Composable
fun rememberPixelGridTransitionController(): PixelGridTransitionController {
    val scope = rememberCoroutineScope()
    return remember(scope) { PixelGridTransitionController(scope) }
}

@Composable
fun isSystemReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
            scale <= 0.01f
        }.getOrDefault(false)
    }
}

@Composable
fun PixelGridTransitionOverlay(
    controller: PixelGridTransitionController,
    modifier: Modifier = Modifier
) {
    val phase = controller.phase
    if (phase == PixelPhase.IDLE) return

    val c = ZineTheme.colors
    val p = controller.progress.value
    val cols = 16
    val rows = 10
    val maxDist = (cols - 1) + (rows - 1) * 1.35f

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(phase) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    }
                }
            }
    ) {
        val cellW = size.width / cols
        val cellH = size.height / rows
        val seamColor = c.inkBorder.copy(alpha = 0.22f)

        for (y in 0 until rows) {
            for (x in 0 until cols) {
                val dist = when (phase) {
                    PixelPhase.COVER -> x + y * 1.35f
                    PixelPhase.HOLD -> 0f
                    PixelPhase.REVEAL -> (cols - 1 - x) + (rows - 1 - y) * 1.35f
                    PixelPhase.IDLE -> 0f
                }
                val startFrac = (dist / maxDist) * 0.52f
                val cellAlpha = when (phase) {
                    PixelPhase.COVER -> ((p - startFrac) / 0.48f).coerceIn(0f, 1f)
                    PixelPhase.HOLD -> 1f
                    PixelPhase.REVEAL -> (1f - ((p - startFrac) / 0.48f)).coerceIn(0f, 1f)
                    PixelPhase.IDLE -> 0f
                }
                if (cellAlpha > 0.02f) {
                    val left = x * cellW
                    val top = y * cellH
                    drawRect(
                        color = c.ground.copy(alpha = cellAlpha),
                        topLeft = Offset(left, top),
                        size = Size(cellW + 1f, cellH + 1f)
                    )
                    drawRect(
                        color = seamColor.copy(alpha = seamColor.alpha * cellAlpha),
                        topLeft = Offset(left, top),
                        size = Size(cellW, cellH),
                        style = Stroke(width = 1f)
                    )
                }
            }
        }
    }
}
// endregion

// region 320-430dp Narrow-Screen Safe Bottom Nav Bar + Angled Voice Button
private const val MIC_HOLD_MS = 220L

@Composable
fun ZineBottomNavBar(
    selectedTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    onVoiceClick: () -> Unit,
    micState: MicSessionState,
    holdMic: HoldMicState,
    holdVoiceProcessing: Boolean,
    onHoldMicStart: () -> Boolean,
    onHoldMicRelease: () -> Unit,
    onHoldMicCancel: () -> Unit,
    onCancelZoneChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = ZineTheme.colors
    val sound = LocalZineSound.current
    val haptics = LocalHapticFeedback.current
    val busy = holdVoiceProcessing || micState.state == OfflineAsrState.TRANSCRIBING
    val recording = holdMic != HoldMicState.IDLE
    val cancelling = holdMic == HoldMicState.CANCEL_ARMED
    var pressed by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }

    val tap by rememberUpdatedState {
        if (!busy && !recording) {
            sound?.playTick()
            onVoiceClick()
        }
    }
    val start by rememberUpdatedState {
        if (!busy && !recording && onHoldMicStart()) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            sound?.playTick()
            true
        } else false
    }
    val release by rememberUpdatedState(onHoldMicRelease)
    val cancel by rememberUpdatedState(onHoldMicCancel)
    val armCancel by rememberUpdatedState(onCancelZoneChanged)
    val blocked by rememberUpdatedState(busy || recording)

    Box(
        modifier = modifier.fillMaxWidth().navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .drawBehind {
                    val path = buildChamferPath(cutDp = 7.dp)
                    translate(left = 3.dp.toPx(), top = 3.dp.toPx()) { drawPath(path, c.inkBorder) }
                    drawPath(path, c.surface)
                    drawPath(path, c.inkBorder, style = Stroke(ZineMetrics.BorderWidth.toPx(), join = StrokeJoin.Round))
                }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Keep the mic independent of rounding when distributing the six weighted slots.
            AppTab.entries.forEach { tab ->
                if (tab == AppTab.SLEEP) Spacer(Modifier.width(64.dp))
                val active = tab == selectedTab
                val tint = if (active) c.primary else c.textSecondary
                val interaction = remember { MutableInteractionSource() }
                val hasFocus by interaction.collectIsFocusedAsState()
                Column(
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                        .semantics { selected = active }
                        .clickable(interactionSource = interaction, indication = null, role = Role.Tab) {
                            sound?.playTick()
                            onSelectTab(tab)
                        }
                        .drawBehind {
                            val path = buildChamferPath(5.dp)
                            if (active) drawPath(path, c.active)
                            if (hasFocus) drawPath(path, c.inkBorder, style = Stroke(2.dp.toPx()))
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                ) {
                    Icon(tab.icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                    Text(
                        text = if (tab == AppTab.VAULT) "密码" else tab.label,
                        fontSize = with(LocalDensity.current) { minOf(9.5.sp.toDp(), 16.dp).toSp() },
                        lineHeight = with(LocalDensity.current) { minOf(12.sp.toDp(), 20.dp).toSp() },
                        fontWeight = if (active) FontWeight.Black else FontWeight.SemiBold,
                        color = tint,
                        maxLines = 1
                    )
                }
            }
        }

        val depressed = recording || pressed
        Box(
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp)
                .size(60.dp)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = "语音，点按编辑，长按说话，上滑取消"
                    if (busy) disabled()
                    onClick("打开语音面板") { tap(); !blocked }
                }
                .onFocusChanged { focused = it.isFocused }
                .onKeyEvent { event ->
                    if (event.key == Key.Enter || event.key == Key.Spacebar || event.key == Key.DirectionCenter) {
                        if (event.type == KeyEventType.KeyUp) tap()
                        true
                    } else false
                }
                .focusable(enabled = !busy)
                .pointerInput(Unit) {
                    val cancelDistance = 72.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        if (blocked) return@awaitEachGesture
                        pressed = true
                        var holding = false
                        try {
                            var current = down
                            val earlyEnd = withTimeoutOrNull(MIC_HOLD_MS) {
                                do {
                                    val changes = awaitPointerEvent().changes
                                    if (changes.size != 1 || changes.first().id != down.id) {
                                        return@withTimeoutOrNull true
                                    }
                                    current = changes.first()
                                } while (current.pressed && !current.isConsumed &&
                                    current.uptimeMillis - down.uptimeMillis < MIC_HOLD_MS)
                                current.isConsumed || current.uptimeMillis - down.uptimeMillis < MIC_HOLD_MS
                            }
                            if (earlyEnd == true) {
                                if (current.changedToUp() &&
                                    (current.position - down.position).getDistance() <= viewConfiguration.touchSlop) {
                                    current.consume()
                                    tap()
                                }
                                return@awaitEachGesture
                            }
                            holding = start()
                            if (!holding) return@awaitEachGesture
                            while (true) {
                                if (current !== down && current.isConsumed) break
                                val armed = down.position.y - current.position.y > cancelDistance
                                armCancel(armed)
                                val up = current.changedToUp()
                                current.consume()
                                if (up) {
                                    if (armed) cancel() else release()
                                    holding = false
                                    break
                                }
                                val changes = awaitPointerEvent().changes
                                current = changes.singleOrNull { it.id == down.id && changes.size == 1 } ?: break
                            }
                        } finally {
                            pressed = false
                            if (holding) cancel()
                        }
                    }
                }
                .drawBehind {
                    val path = buildChamferPath(cutDp = 9.dp, skewDp = 3.dp)
                    val shadow = if (depressed) 1.dp.toPx() else 3.dp.toPx()
                    translate(shadow, shadow) { drawPath(path, c.inkBorder) }
                    drawPath(path, when {
                        recording -> c.rose
                        busy -> c.active
                        else -> c.primary
                    })
                    val stroke = if (focused) 4.dp else ZineMetrics.BorderWidth
                    drawPath(path, c.inkBorder, style = Stroke(stroke.toPx(), join = StrokeJoin.Round))
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = when {
                    cancelling -> Icons.Rounded.Close
                    busy -> Icons.Rounded.HourglassTop
                    else -> Icons.Rounded.Mic
                },
                contentDescription = null,
                tint = if (busy) c.textPrimary else c.onPrimary,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
fun ZineVoiceHoldOverlay(
    micState: MicSessionState,
    holdMic: HoldMicState,
    processing: Boolean,
    parsing: Boolean,
    modifier: Modifier = Modifier
) {
    if (holdMic == HoldMicState.IDLE && !processing) return
    val c = ZineTheme.colors
    val cancelling = holdMic == HoldMicState.CANCEL_ARMED
    val status = when {
        cancelling -> "松开手指 · 取消录音"
        parsing -> "正在解析指令…"
        processing && micState.state == OfflineAsrState.IDLE -> "正在处理指令…"
        processing -> "正在离线转写…"
        else -> "松开发送 · 上滑取消"
    }
    ZineSpeechBubble(
        modifier = modifier.padding(horizontal = 12.dp).widthIn(max = 284.dp),
        containerColor = if (cancelling) c.rose else c.surface
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val ink = if (cancelling) c.onPrimary else c.textPrimary
            if (!processing) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val wave = if (cancelling) ink else c.rose
                    Canvas(Modifier.size(60.dp, 22.dp)) {
                        val weights = floatArrayOf(.35f, .55f, .85f, 1f, .7f, .95f, .6f, .9f, .75f, .5f, .8f, .4f)
                        weights.forEachIndexed { index, weight ->
                            val phase = if ((micState.elapsedMillis / 120 + index) % 2L == 0L) 1f else .72f
                            val height = (4f + 18f * micState.amplitude * weight * phase).dp.toPx()
                            drawRect(wave, Offset(index * 5.dp.toPx(), (size.height - height) / 2),
                                Size(3.dp.toPx(), height))
                        }
                    }
                    Text("${micState.elapsedMillis / 1000} 秒", color = ink, fontSize = 11.sp)
                }
            } else {
                Icon(Icons.Rounded.HourglassTop, null, tint = c.primary, modifier = Modifier.size(22.dp))
            }
            Text(status, color = ink, fontSize = 14.sp, fontWeight = FontWeight.Black,
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
}
// endregion

// region Global Agent Analysis Sheet (Transparent Payload Preview + Report + History)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentAnalysisSheet(
    state: AgentAnalysisUiState,
    history: List<AgentAnalysisRecord>,
    onDismiss: () -> Unit,
    onRerun: (() -> Unit)? = null,
    onSelectHistory: (AgentAnalysisRecord) -> Unit,
    onDeleteHistory: (Long) -> Unit
) {
    val c = ZineTheme.colors
    var showPayload by remember { mutableStateOf(false) }
    val activeRecord = state.latestRecord

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = c.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeRecord?.title ?: state.scope?.label ?: "Agent 生活分析",
                        style = MaterialTheme.typography.headlineSmall,
                        color = c.textPrimary
                    )
                    Text(
                        text = "数据严格白名单打包，绝不包含密码本与密钥",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textSecondary
                    )
                }
                if (activeRecord != null) {
                    ZineRibbonBadge(
                        text = activeRecord.sourceEngine,
                        containerColor = if (activeRecord.sourceEngine.contains("云端")) c.accent else c.primary,
                        contentColor = Color.White
                    )
                }
            }

            if (state.running) {
                ZineFoldedCard(containerColor = c.accentSoft, variant = 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.5.dp,
                            color = c.accent
                        )
                        Text(
                            text = "正在生成结构化分析报告...",
                            style = MaterialTheme.typography.titleMedium,
                            color = c.textPrimary
                        )
                    }
                }
            }

            val payloadToShow = activeRecord?.payloadJson?.ifBlank { state.payloadPreviewJson }
                ?: state.payloadPreviewJson
            if (payloadToShow.isNotBlank()) {
                ZineFoldedCard(
                    containerColor = c.raised,
                    variant = 2,
                    contentPadding = PaddingValues(14.dp),
                    onClick = { showPayload = !showPayload }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.VerifiedUser, null, tint = c.primary, modifier = Modifier.size(18.dp))
                            Text(
                                text = "透明数据包预览（点此${if (showPayload) "收起" else "展开核对"}）",
                                style = MaterialTheme.typography.labelMedium,
                                color = c.textPrimary
                            )
                        }
                        Icon(
                            if (showPayload) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = c.textSecondary
                        )
                    }
                    if (showPayload) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = payloadToShow,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textSecondary
                        )
                    }
                }
            }

            if (activeRecord != null) {
                ZineSpeechBubble(
                    direction = BubbleDirection.LEFT,
                    variant = 0,
                    containerColor = c.surface
                ) {
                    activeRecord.reportMarkdown
                        .split("\n")
                        .filter { it.isNotBlank() }
                        .forEach { line ->
                            val isHeading = line.startsWith("#")
                            Text(
                                text = line.trimStart('#', ' '),
                                style = if (isHeading) {
                                    MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Black)
                                } else {
                                    MaterialTheme.typography.bodyMedium
                                },
                                color = if (isHeading) c.primary else c.textPrimary
                            )
                            Spacer(Modifier.height(if (isHeading) 4.dp else 6.dp))
                        }
                }
            } else if (!state.running && state.errorMessage != null) {
                ZineFoldedCard(containerColor = c.roseSoft) {
                    Text(state.errorMessage, style = MaterialTheme.typography.bodyMedium, color = c.rose)
                }
            }

            if (onRerun != null) {
                ZineButton(
                    text = "重新发起分析",
                    onClick = onRerun,
                    variant = ZineButtonVariant.PRIMARY,
                    icon = Icons.Rounded.AutoAwesome,
                    loading = state.running,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (history.isNotEmpty()) {
                ZineSectionHeader(title = "历史分析记录 (${history.size})")
                history.forEach { rec ->
                    ZineFoldedCard(
                        containerColor = if (activeRecord?.id == rec.id) c.active else c.raised,
                        variant = (rec.id % 3L).toInt(),
                        contentPadding = PaddingValues(12.dp),
                        onClick = {
                            onSelectHistory(rec)
                        }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${rec.title} · ${rec.sourceEngine}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = c.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = Formatters.formatDateTime(rec.createdAtMillis),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.textSecondary
                                )
                            }
                            ZineIconButton(
                                icon = Icons.Rounded.DeleteOutline,
                                contentDescription = "删除历史分析",
                                onClick = { onDeleteHistory(rec.id) },
                                iconTint = c.rose
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}
// endregion
