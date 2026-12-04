package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalBrandPalette
import com.example.ui.theme.LocalReduceMotion
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun LiveProcessingWaveform(
    progress: Float,
    liveAmplitude: Float,
    modifier: Modifier = Modifier
) {
    val brand = LocalBrandPalette.current
    val reduceMotion = LocalReduceMotion.current

    val phase = if (reduceMotion) {
        0f
    } else {
        val infinite = rememberInfiniteTransition(label = "liveWave")
        val p by infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wavePhase"
        )
        p
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(96.dp)
    ) {
        val w = size.width
        val h = size.height
        val midY = h / 2f
        val activeAmp = (0.35f + liveAmplitude * 0.65f) * (h * 0.36f)
        val gradient = Brush.horizontalGradient(listOf(brand.accentBlue, brand.accentViolet))

        // Draw layered smooth sine waves reacting to progress & amplitude
        for (layer in 0..2) {
            val path = Path()
            val freq = 2.4f + layer * 0.9f
            val layerPhase = phase * (1f + layer * 0.35f)
            val layerAlpha = when (layer) {
                0 -> 0.95f
                1 -> 0.45f
                else -> 0.22f
            }
            val layerAmp = activeAmp * (1f - layer * 0.24f)

            val steps = 80
            for (i in 0..steps) {
                val nx = i.toFloat() / steps
                val x = nx * w
                // Envelope tapers smoothly at edges
                val envelope = sin(nx * PI).toFloat()
                // Noise overlay softens as progress approaches 100%
                val noiseFactor = (1f - progress * 0.75f) * 0.22f * sin(nx * 29f + layerPhase * 2f)
                val y = midY + (sin(nx * freq * 2f * PI.toFloat() + layerPhase) + noiseFactor) * layerAmp * envelope
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }

            drawPath(
                path = path,
                brush = gradient,
                alpha = layerAlpha,
                style = Stroke(width = (3.2f - layer * 0.8f).dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
fun LiveRecordingWaveform(
    amplitudes: List<Float>,
    isRecording: Boolean,
    currentAmplitude: Float,
    modifier: Modifier = Modifier
) {
    val brand = LocalBrandPalette.current
    val idleBarColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
    val bars = if (amplitudes.isEmpty()) List(44) { 0.08f } else amplitudes

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(84.dp)
    ) {
        val w = size.width
        val h = size.height
        val midY = h / 2f
        val count = bars.size
        val slotW = w / count
        val barW = (slotW * 0.56f).coerceAtLeast(2.dp.toPx())

        // Subtle center baseline
        drawLine(
            color = idleBarColor.copy(alpha = 0.45f),
            start = Offset(0f, midY),
            end = Offset(w, midY),
            strokeWidth = 1.dp.toPx()
        )

        val activeBrush = Brush.verticalGradient(
            listOf(
                brand.accentBlue,
                brand.accentViolet
            )
        )

        bars.forEachIndexed { index, amp ->
            val clamped = amp.coerceIn(0.08f, 1.0f)
            val barH = (clamped * h * 0.86f).coerceAtLeast(5.dp.toPx())
            val x = index * slotW + (slotW - barW) / 2f
            val y = midY - barH / 2f

            val recencyAlpha = if (isRecording) {
                0.38f + (index.toFloat() / (count - 1).coerceAtLeast(1)) * 0.62f
            } else {
                0.35f
            }

            if (isRecording) {
                val isHead = index >= count - 2
                drawRoundRect(
                    brush = activeBrush,
                    topLeft = Offset(x, y),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                    alpha = if (isHead) (0.75f + currentAmplitude * 0.25f).coerceIn(0.75f, 1f) else recencyAlpha
                )
            } else {
                drawRoundRect(
                    color = idleBarColor,
                    topLeft = Offset(x, y),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                )
            }
        }
    }
}

@Composable
fun InteractiveWaveform(
    peaks: List<Float>,
    playbackFraction: Float,
    isEnhanced: Boolean,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val brand = LocalBrandPalette.current
    val mutedBarColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
    val bars = if (peaks.isEmpty()) List(48) { 0.25f + (it % 5) * 0.12f } else peaks

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(84.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    if (size.width > 0) {
                        onSeekFraction((offset.x / size.width).coerceIn(0f, 1f))
                    }
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    if (size.width > 0) {
                        onSeekFraction((change.position.x / size.width).coerceIn(0f, 1f))
                    }
                }
            }
    ) {
        val count = bars.size
        val slotW = size.width / count
        val barW = (slotW * 0.58f).coerceAtLeast(2.dp.toPx())
        val midY = size.height / 2f
        val activeBrush = if (isEnhanced) {
            Brush.verticalGradient(listOf(brand.accentBlue, brand.accentViolet))
        } else {
            Brush.verticalGradient(
                listOf(
                    brand.accentBlue.copy(alpha = 0.55f),
                    mutedBarColor
                )
            )
        }

        bars.forEachIndexed { index, peak ->
            val frac = index.toFloat() / count
            val barH = (peak * size.height * 0.86f).coerceAtLeast(6.dp.toPx())
            val x = index * slotW + (slotW - barW) / 2f
            val y = midY - barH / 2f
            val isPlayed = frac <= playbackFraction

            if (isPlayed) {
                drawRoundRect(
                    brush = activeBrush,
                    topLeft = Offset(x, y),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                )
            } else {
                drawRoundRect(
                    color = mutedBarColor,
                    topLeft = Offset(x, y),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                )
            }
        }
    }
}

@Composable
fun MiniWaveformThumbnail(
    peaks: List<Float>,
    modifier: Modifier = Modifier
) {
    val brand = LocalBrandPalette.current
    val bars = if (peaks.isEmpty()) {
        listOf(0.3f, 0.7f, 0.5f, 0.9f, 0.6f, 0.8f, 0.4f, 0.95f, 0.55f, 0.75f, 0.45f, 0.6f)
    } else {
        // Downsample to 16 crisp bars for thumbnail
        val step = (peaks.size / 16).coerceAtLeast(1)
        (0 until 16).map { i -> peaks[(i * step).coerceAtMost(peaks.lastIndex)] }
    }

    Canvas(modifier = modifier) {
        val count = bars.size
        val slotW = size.width / count
        val barW = (slotW * 0.56f).coerceAtLeast(2.dp.toPx())
        val midY = size.height / 2f
        val brush = Brush.horizontalGradient(listOf(brand.accentBlue, brand.accentViolet))

        bars.forEachIndexed { i, peak ->
            val barH = (peak * size.height * 0.85f).coerceAtLeast(4.dp.toPx())
            val x = i * slotW + (slotW - barW) / 2f
            drawRoundRect(
                brush = brush,
                topLeft = Offset(x, midY - barH / 2f),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }
    }
}

@Composable
fun FloatingParticlesBackground(modifier: Modifier = Modifier) {
    val brand = LocalBrandPalette.current
    val reduceMotion = LocalReduceMotion.current

    val t = if (reduceMotion) {
        0.5f
    } else {
        val infinite = rememberInfiniteTransition(label = "particles")
        val anim by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 12000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "particleTick"
        )
        anim
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val particles = 18
        for (i in 0 until particles) {
            val seedX = ((i * 73 + 19) % 100) / 100f
            val seedY = ((i * 41 + 7) % 100) / 100f
            val depth = 0.35f + (i % 4) * 0.2f
            val yProgress = (seedY - t * depth + 1f) % 1f
            val xDrift = sin((t * 2f * PI + i).toDouble()).toFloat() * 14.dp.toPx() * depth
            val cx = seedX * size.width + xDrift
            val cy = yProgress * size.height
            val radius = (1.8f + (i % 3) * 1.4f).dp.toPx()
            val color: Color = if (i % 2 == 0) brand.accentBlue else brand.accentViolet
            drawCircle(
                color = color.copy(alpha = 0.14f * depth),
                radius = radius,
                center = Offset(cx, cy)
            )
        }
    }
}
