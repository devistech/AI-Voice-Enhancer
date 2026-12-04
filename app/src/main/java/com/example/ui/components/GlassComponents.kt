package com.example.ui.components

import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalBrandPalette
import com.example.ui.theme.LocalReduceMotion
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.sin

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    elevation: Dp = 4.dp,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val brand = LocalBrandPalette.current
    val reduceMotion = LocalReduceMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (onClick != null && isPressed && !reduceMotion) 0.985f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "m3CardScale"
    )

    val cardModifier = modifier
        .graphicsLayer {
            scaleX = pressScale
            scaleY = pressScale
        }
        .shadow(
            elevation = elevation,
            shape = shape,
            ambientColor = brand.shadowColor,
            spotColor = brand.shadowColor
        )

    Surface(
        modifier = cardModifier,
        shape = shape,
        color = brand.glassSurface,
        border = BorderStroke(1.dp, brand.glassBorder)
    ) {
        val innerMod = if (onClick != null) {
            Modifier
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(),
                    role = Role.Button,
                    onClick = onClick
                )
                .padding(contentPadding)
        } else {
            Modifier.padding(contentPadding)
        }
        Box(modifier = innerMod, content = content)
    }
}

@Composable
fun GradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null
) {
    val brand = LocalBrandPalette.current
    val reduceMotion = LocalReduceMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled && !reduceMotion) 0.96f else 1f,
        animationSpec = spring(stiffness = 400f),
        label = "gradientBtnScale"
    )

    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.5f
            }
            .defaultMinSize(minHeight = 52.dp)
            .shadow(
                elevation = if (enabled) 10.dp else 0.dp,
                shape = shape,
                ambientColor = brand.accentBlue.copy(alpha = 0.35f),
                spotColor = brand.accentViolet.copy(alpha = 0.35f)
            )
            .clip(shape)
            .background(brand.accentGradient)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = ripple(color = Color.White),
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 24.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (leadingIcon != null) {
                leadingIcon()
                Spacer(modifier = Modifier.width(10.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White
            )
        }
    }
}

@Composable
fun EmptyAcousticIllustration(
    modifier: Modifier = Modifier
) {
    val brand = LocalBrandPalette.current
    val reduceMotion = LocalReduceMotion.current
    val phase = if (reduceMotion) {
        0f
    } else {
        val infinite = rememberInfiniteTransition(label = "emptyWave")
        val p by infinite.animateFloat(
            initialValue = 0f,
            targetValue = (Math.PI * 2).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2600, easing = EaseInOut),
                repeatMode = RepeatMode.Restart
            ),
            label = "emptyPhase"
        )
        p
    }

    val ringColor = brand.accentBlue.copy(alpha = 0.14f)
    val fillBg = brand.accentBlue.copy(alpha = 0.08f)

    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val maxR = size.minDimension / 2f

        drawCircle(color = fillBg, radius = maxR * 0.92f, center = center)
        drawCircle(
            color = ringColor,
            radius = maxR * 0.92f,
            center = center,
            style = Stroke(width = 1.5.dp.toPx())
        )
        drawCircle(
            color = brand.accentViolet.copy(alpha = 0.16f),
            radius = maxR * 0.68f,
            center = center,
            style = Stroke(width = 1.5.dp.toPx())
        )

        val baseHeights = listOf(0.28f, 0.48f, 0.72f, 0.56f, 0.80f, 0.46f, 0.30f)
        val barAreaW = size.minDimension * 0.85f
        val startX = center.x - barAreaW / 2f
        val slotW = barAreaW / baseHeights.size
        val barW = slotW * 0.52f
        val gradient = Brush.verticalGradient(listOf(brand.accentBlue, brand.accentViolet))

        baseHeights.forEachIndexed { idx, base ->
            val animOffset = if (reduceMotion) 0f else sin(phase + idx * 0.7f) * 0.10f
            val hFrac = (base + animOffset).coerceIn(0.2f, 0.9f)
            val barH = size.minDimension * 0.62f * hFrac
            val x = startX + idx * slotW + (slotW - barW) / 2f
            drawRoundRect(
                brush = gradient,
                topLeft = Offset(x, center.y - barH / 2f),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }
    }
}

fun Modifier.shimmerBackground(shape: Shape = RoundedCornerShape(12.dp)): Modifier = composed {
    val reduceMotion = LocalReduceMotion.current
    val baseColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
    val highlightColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)

    if (reduceMotion) {
        this.clip(shape).background(baseColor)
    } else {
        val transition = rememberInfiniteTransition(label = "shimmer")
        val shift by transition.animateFloat(
            initialValue = -300f,
            targetValue = 900f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2000, easing = EaseInOut),
                repeatMode = RepeatMode.Restart
            ),
            label = "shimmerShift"
        )
        val brush = Brush.linearGradient(
            colors = listOf(baseColor, highlightColor, baseColor),
            start = Offset(shift, 0f),
            end = Offset(shift + 300f, 120f)
        )
        this.clip(shape).background(brush)
    }
}

@Composable
fun StatsSkeletonCard(modifier: Modifier = Modifier) {
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .width(180.dp)
                        .height(18.dp)
                        .shimmerBackground()
                )
                Box(
                    modifier = Modifier
                        .width(130.dp)
                        .height(14.dp)
                        .shimmerBackground()
                )
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .shimmerBackground(CircleShape)
            )
        }
    }
}

@Composable
fun RecentCardSkeleton(modifier: Modifier = Modifier) {
    GlassCard(
        modifier = modifier.width(210.dp),
        contentPadding = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .shimmerBackground(RoundedCornerShape(10.dp))
            )
            Box(
                modifier = Modifier
                    .width(140.dp)
                    .height(16.dp)
                    .shimmerBackground()
            )
            Box(
                modifier = Modifier
                    .width(100.dp)
                    .height(12.dp)
                    .shimmerBackground()
            )
        }
    }
}

@Composable
fun RecentListRowSkeleton(modifier: Modifier = Modifier) {
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .shimmerBackground(RoundedCornerShape(12.dp))
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.7f)
                        .height(16.dp)
                        .shimmerBackground()
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.45f)
                        .height(13.dp)
                        .shimmerBackground()
                )
            }
        }
    }
}

fun formatDurationMs(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val mins = totalSeconds / 60L
    val secs = totalSeconds % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return if (mb >= 1.0) {
        String.format(Locale.US, "%.1f MB", mb)
    } else {
        String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
    }
}

fun formatShortDate(millis: Long): String {
    val sdf = SimpleDateFormat("MMM d", Locale.getDefault())
    return sdf.format(Date(millis))
}
