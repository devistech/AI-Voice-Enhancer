package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.RecordingUiState
import com.example.audio.SelectedAudioInfo
import com.example.data.local.EnhancementEntity
import com.example.data.local.EnhancementStats
import com.example.data.preferences.OutputQuality
import com.example.ui.components.EmptyAcousticIllustration
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientButton
import com.example.ui.components.LiveRecordingWaveform
import com.example.ui.components.MiniWaveformThumbnail
import com.example.ui.components.RecentCardSkeleton
import com.example.ui.components.StatsSkeletonCard
import com.example.ui.components.formatDurationMs
import com.example.ui.components.formatFileSize
import com.example.ui.components.formatShortDate
import com.example.ui.theme.LocalBrandPalette
import com.example.ui.theme.LocalReduceMotion
import java.util.Locale

@Composable
fun HomeScreen(
    stats: EnhancementStats?,
    recentEnhancements: List<EnhancementEntity>?,
    selectedAudio: SelectedAudioInfo?,
    selectedQuality: OutputQuality,
    recordingState: RecordingUiState,
    dspFallbackNotice: String? = null,
    onDismissDspNotice: () -> Unit = {},
    onAudioPicked: (Uri) -> Unit,
    onClearSelectedAudio: () -> Unit,
    onQualitySelected: (OutputQuality) -> Unit,
    onStartEnhancement: () -> Unit,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onCancelRecording: () -> Unit,
    onMicPermissionDenied: () -> Unit,
    onOpenRecentDetail: (Long) -> Unit,
    onOpenAllRecent: () -> Unit,
    modifier: Modifier = Modifier
) {
    val brand = LocalBrandPalette.current
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let(onAudioPicked)
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onStartRecording()
        } else {
            onMicPermissionDenied()
        }
    }

    fun launchAudioPicker() {
        filePickerLauncher.launch(
            arrayOf(
                "audio/*",
                "audio/mp4",
                "audio/m4a",
                "audio/x-m4a",
                "audio/aac",
                "audio/flac",
                "audio/wav",
                "audio/mpeg"
            )
        )
    }

    fun handleRecordToggle() {
        if (recordingState.isRecording) {
            onStopRecording()
        } else {
            val hasPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasPermission) {
                onStartRecording()
            } else {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        // Subtle atmospheric parallax wash
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .graphicsLayer {
                    translationY = -scrollState.value * 0.3f
                }
                .background(brand.subtleGlowGradient)
        )

        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Material 3 Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = brand.accentBlue.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, brand.accentBlue.copy(alpha = 0.20f)),
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            SoundwaveLogo(modifier = Modifier.size(24.dp))
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.display_app_name),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.tagline),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            AnimatedVisibility(visible = !dspFallbackNotice.isNullOrBlank()) {
                dspFallbackNotice?.let { warning ->
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp)
                            .testTag("dsp_fallback_warning_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = "DSP fallback notice",
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = warning,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onDismissDspNotice,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss notice",
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Featured Material 3 Hero Studio Card with Recording Interface
            HeroStudioCard(
                recordingState = recordingState,
                onToggleRecording = { handleRecordToggle() },
                onCancelRecording = onCancelRecording,
                onSelectAudio = { launchAudioPicker() }
            )

            // Selected Audio Inspection & Quality Card
            AnimatedVisibility(
                visible = selectedAudio != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                selectedAudio?.let { info ->
                    Column {
                        Spacer(modifier = Modifier.height(16.dp))
                        SelectedAudioCard(
                            info = info,
                            selectedQuality = selectedQuality,
                            onQualitySelected = onQualitySelected,
                            onClear = onClearSelectedAudio,
                            onStartEnhancement = onStartEnhancement
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Stats Bento Grid
            if (stats == null) {
                StatsSkeletonCard()
            } else {
                val minutesProcessed = stats.totalDurationMs / 60000.0
                val formattedMinutes = if (minutesProcessed > 0 && minutesProcessed < 1.0) {
                    String.format(Locale.US, "%.1f", minutesProcessed)
                } else {
                    "${minutesProcessed.toInt()}"
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StatBentoCard(
                        value = "${stats.totalFiles}",
                        label = "Files Enhanced",
                        icon = Icons.Rounded.GraphicEq,
                        accent = brand.accentBlue,
                        modifier = Modifier.weight(1f)
                    )
                    StatBentoCard(
                        value = formattedMinutes,
                        label = "Minutes Processed",
                        icon = Icons.Rounded.Schedule,
                        accent = brand.accentViolet,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Recent Enhancements Section
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.recent_enhancements),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (!recentEnhancements.isNullOrEmpty()) {
                    TextButton(
                        onClick = onOpenAllRecent,
                        modifier = Modifier.testTag("view_all_recent_button")
                    ) {
                        Text(
                            text = stringResource(R.string.view_all),
                            style = MaterialTheme.typography.labelMedium,
                            color = brand.accentBlue
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            tint = brand.accentBlue,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            when {
                recentEnhancements == null -> {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(3) {
                            RecentCardSkeleton()
                        }
                    }
                }
                recentEnhancements.isEmpty() -> {
                    EmptyEnhancementsCard(onStartClick = { launchAudioPicker() })
                }
                else -> {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(recentEnhancements, key = { it.id }) { item ->
                            RecentHorizontalCard(
                                entity = item,
                                onClick = { onOpenRecentDetail(item.id) }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun HeroStudioCard(
    recordingState: RecordingUiState,
    onToggleRecording: () -> Unit,
    onCancelRecording: () -> Unit,
    onSelectAudio: () -> Unit
) {
    val brand = LocalBrandPalette.current
    val reduceMotion = LocalReduceMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isRecording = recordingState.isRecording

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && !reduceMotion) 0.96f else 1f,
        animationSpec = spring(stiffness = 400f),
        label = "heroMicScale"
    )

    val pulseScale = if (reduceMotion) {
        1.05f
    } else {
        val infinite = rememberInfiniteTransition(label = "heroPulse")
        val p by infinite.animateFloat(
            initialValue = 1.0f,
            targetValue = if (isRecording) 1.20f else 1.14f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = if (isRecording) 1000 else 2200,
                    easing = EaseInOut
                ),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulseScale"
        )
        p
    }

    val supportedFormats = remember { listOf("MP3", "WAV", "M4A", "FLAC", "OGG", "MP4", "MKV", "AAC") }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 8.dp,
                shape = RoundedCornerShape(28.dp),
                ambientColor = brand.shadowColor,
                spotColor = brand.shadowColor
            ),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isRecording) brand.error.copy(alpha = 0.45f) else brand.glassBorder
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(brand.heroCardGradient)
                .padding(horizontal = 22.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(124.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(110.dp)
                        .graphicsLayer {
                            scaleX = pulseScale
                            scaleY = pulseScale
                        }
                        .clip(CircleShape)
                        .background(
                            if (isRecording) brand.error.copy(alpha = 0.16f)
                            else brand.accentBlue.copy(alpha = 0.14f)
                        )
                )

                val circleModifier = Modifier
                    .size(88.dp)
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    }
                    .shadow(
                        elevation = 14.dp,
                        shape = CircleShape,
                        ambientColor = if (isRecording) brand.error.copy(alpha = 0.45f) else brand.accentBlue.copy(alpha = 0.45f),
                        spotColor = if (isRecording) brand.error.copy(alpha = 0.45f) else brand.accentViolet.copy(alpha = 0.45f)
                    )
                    .clip(CircleShape)

                Box(
                    modifier = (if (isRecording) {
                        circleModifier.background(brand.error)
                    } else {
                        circleModifier.background(brand.accentGradient)
                    })
                        .clickable(
                            interactionSource = interactionSource,
                            indication = ripple(color = Color.White),
                            role = Role.Button,
                            onClick = onToggleRecording
                        )
                        .testTag("enhance_audio_hero_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = if (isRecording) {
                            stringResource(R.string.stop_recording)
                        } else {
                            stringResource(R.string.start_recording)
                        },
                        tint = Color.White,
                        modifier = Modifier.size(38.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = if (isRecording) "Recording Audio" else stringResource(R.string.enhance_audio),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = if (isRecording) {
                    "Speak clearly into the microphone, then tap Stop to enhance your recording."
                } else {
                    "Record live voice or select an audio file to remove noise and restore studio clarity."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Real-time Canvas Waveform Recording Monitor
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("recording_waveform_panel"),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isRecording) brand.error.copy(alpha = 0.35f) else brand.glassBorder
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isRecording) brand.error
                                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                    )
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isRecording) "LIVE INPUT" else "MIC MONITOR",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isRecording) brand.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = formatDurationMs(recordingState.elapsedMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isRecording) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (isRecording) {
                                Spacer(modifier = Modifier.width(6.dp))
                                TextButton(
                                    onClick = onCancelRecording,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    modifier = Modifier.testTag("cancel_recording_button")
                                ) {
                                    Text(
                                        text = stringResource(R.string.cancel),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    LiveRecordingWaveform(
                        amplitudes = recordingState.waveformSamples,
                        isRecording = isRecording,
                        currentAmplitude = recordingState.currentAmplitude,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("live_recording_waveform")
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                supportedFormats.chunked(4).forEach { rowFormats ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        rowFormats.forEach { fmt ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                border = BorderStroke(1.dp, brand.glassBorder)
                            ) {
                                Text(
                                    text = fmt,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            if (isRecording) {
                Button(
                    onClick = onToggleRecording,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = brand.error,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("record_toggle_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.stop_recording),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            } else {
                GradientButton(
                    text = stringResource(R.string.start_recording),
                    onClick = onToggleRecording,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("record_toggle_button"),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedButton(
                onClick = onSelectAudio,
                enabled = !isRecording,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, brand.glassBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("select_audio_file_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.UploadFile,
                    contentDescription = null,
                    tint = brand.accentBlue,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.select_audio_file),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun StatBentoCard(
    value: String,
    label: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier.animateContentSize(),
        shape = RoundedCornerShape(20.dp),
        elevation = 3.dp,
        contentPadding = PaddingValues(16.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectedAudioCard(
    info: SelectedAudioInfo,
    selectedQuality: OutputQuality,
    onQualitySelected: (OutputQuality) -> Unit,
    onClear: () -> Unit,
    onStartEnhancement: () -> Unit
) {
    val brand = LocalBrandPalette.current
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        elevation = 8.dp,
        contentPadding = PaddingValues(18.dp)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = brand.accentBlue.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, brand.accentBlue.copy(alpha = 0.24f))
                    ) {
                        Text(
                            text = info.formatBadge,
                            style = MaterialTheme.typography.labelMedium,
                            color = brand.accentBlue,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = info.fileName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${formatDurationMs(info.durationMs)} • ${formatFileSize(info.fileSizeBytes)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onClear,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("clear_selected_file_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear selected file",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Enhancement Quality",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                OutputQuality.entries.forEachIndexed { index, quality ->
                    SegmentedButton(
                        selected = quality == selectedQuality,
                        onClick = { onQualitySelected(quality) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = OutputQuality.entries.size
                        ),
                        label = {
                            Text(
                                text = quality.label,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            GradientButton(
                text = stringResource(R.string.start_enhancement),
                onClick = onStartEnhancement,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("start_enhancement_button"),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            )
        }
    }
}

@Composable
private fun RecentHorizontalCard(
    entity: EnhancementEntity,
    onClick: () -> Unit
) {
    val brand = LocalBrandPalette.current
    GlassCard(
        modifier = Modifier
            .width(214.dp)
            .testTag("recent_card_${entity.id}"),
        shape = RoundedCornerShape(20.dp),
        elevation = 4.dp,
        onClick = onClick,
        contentPadding = PaddingValues(14.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                MiniWaveformThumbnail(
                    peaks = entity.enhancedPeaks(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = entity.originalFileName,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${formatDurationMs(entity.durationMs)} • ${formatShortDate(entity.createdAtMillis)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = brand.accentBlue.copy(alpha = 0.12f)
                ) {
                    Text(
                        text = entity.outputFormat,
                        style = MaterialTheme.typography.labelSmall,
                        color = brand.accentBlue,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyEnhancementsCard(onStartClick: () -> Unit) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        elevation = 3.dp,
        contentPadding = PaddingValues(22.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            EmptyAcousticIllustration(modifier = Modifier.size(110.dp))
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.no_enhancements_yet),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Your enhanced recordings and Before/After comparisons will appear here.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(16.dp))
            GradientButton(
                text = stringResource(R.string.start_first_file),
                onClick = onStartClick,
                modifier = Modifier.testTag("empty_state_cta_button")
            )
        }
    }
}
