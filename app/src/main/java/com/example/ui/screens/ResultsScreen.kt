package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.PlaybackUiState
import com.example.data.local.EnhancementEntity
import com.example.ui.components.AdMobBannerContainer
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientButton
import com.example.ui.components.InteractiveWaveform
import com.example.ui.components.NativeAdCard
import com.example.ui.components.formatDurationMs
import com.example.ui.components.formatFileSize
import com.example.ui.theme.LocalBrandPalette
import java.util.Locale
import androidx.compose.foundation.layout.navigationBarsPadding

@Composable
fun ResultsScreen(
    enhancement: EnhancementEntity?,
    playbackState: PlaybackUiState,
    canShowAds: Boolean,
    snackbarMessage: String?,
    onConsumeSnackbar: () -> Unit,
    onLoadPlayback: (EnhancementEntity) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSetEnhancedMode: (Boolean) -> Unit,
    onSeekFraction: (Float) -> Unit,
    onPausePlayback: () -> Unit,
    onShare: (EnhancementEntity) -> Unit,
    onSaveToUri: (EnhancementEntity, Uri) -> Unit,
    onDelete: (EnhancementEntity) -> Unit,
    onEnhanceAnother: () -> Unit,
    onBack: () -> Unit
) {
    val brand = LocalBrandPalette.current
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(snackbarMessage) {
        if (snackbarMessage != null) {
            snackbarHostState.showSnackbar(snackbarMessage)
            onConsumeSnackbar()
        }
    }

    LaunchedEffect(enhancement?.id) {
        if (enhancement != null) {
            onLoadPlayback(enhancement)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            onPausePlayback()
        }
    }

    val saveDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        if (uri != null && enhancement != null) {
            onSaveToUri(enhancement, uri)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            AdMobBannerContainer(
                modifier = Modifier.navigationBarsPadding()
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                // Top Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("results_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = enhancement?.originalFileName ?: "Enhanced Audio",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (enhancement != null) {
                            Text(
                                text = "${enhancement.outputFormat} • ${enhancement.qualityPreset} • ${formatFileSize(enhancement.fileSizeBytes)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                if (enhancement == null) {
                    Text(
                        text = "Loading enhanced audio...",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    // Before / After Audio Player Card
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        elevation = 16.dp,
                        contentPadding = PaddingValues(20.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            // Before / After Toggle Row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = if (playbackState.isEnhancedMode) "Enhanced Audio" else "Original Audio",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (playbackState.isEnhancedMode) "DeepFilter AI restored" else "Unprocessed source",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (playbackState.isEnhancedMode) brand.accentBlue else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Before",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (!playbackState.isEnhancedMode) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Switch(
                                        checked = playbackState.isEnhancedMode,
                                        onCheckedChange = onSetEnhancedMode,
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = brand.accentBlue
                                        ),
                                        modifier = Modifier.testTag("before_after_switch")
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "After",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (playbackState.isEnhancedMode) brand.accentBlue else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(20.dp))

                            val totalDur = playbackState.durationMs.coerceAtLeast(enhancement.durationMs).coerceAtLeast(1L)
                            val fraction = (playbackState.currentPositionMs.toFloat() / totalDur.toFloat()).coerceIn(0f, 1f)
                            val peaks = if (playbackState.isEnhancedMode) enhancement.enhancedPeaks() else enhancement.originalPeaks()

                            // Shared Waveform Visualization
                            InteractiveWaveform(
                                peaks = peaks,
                                playbackFraction = fraction,
                                isEnhanced = playbackState.isEnhancedMode,
                                onSeekFraction = onSeekFraction
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            // Seek Bar
                            Slider(
                                value = fraction,
                                onValueChange = onSeekFraction,
                                colors = SliderDefaults.colors(
                                    thumbColor = brand.accentBlue,
                                    activeTrackColor = brand.accentBlue,
                                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("audio_seek_slider")
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = formatDurationMs(playbackState.currentPositionMs),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = formatDurationMs(totalDur),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            // Play / Pause Button
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .shadow(
                                        elevation = 16.dp,
                                        shape = CircleShape,
                                        ambientColor = brand.accentBlue.copy(alpha = 0.5f)
                                    )
                                    .clip(CircleShape)
                                    .background(brand.accentGradient)
                                    .clickable(onClick = onTogglePlayPause)
                                    .testTag("play_pause_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
                                    tint = Color.White,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Quality Metrics Card
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(18.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            MetricColumn(
                                value = "-${enhancement.noiseReductionPercent}%",
                                label = "Noise Reduced",
                                accent = brand.success
                            )
                            MetricColumn(
                                value = "+${enhancement.clarityImprovementPercent}%",
                                label = "Voice Clarity",
                                accent = brand.accentBlue
                            )
                            MetricColumn(
                                value = String.format(Locale.US, "%.1fs", enhancement.processingTimeMs / 1000f),
                                label = "Process Time",
                                accent = brand.accentViolet
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Action Buttons (Share, Save, Delete)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ActionTileButton(
                            icon = Icons.Rounded.Share,
                            label = stringResource(R.string.share),
                            tint = MaterialTheme.colorScheme.onSurface,
                            onClick = { onShare(enhancement) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("share_button")
                        )
                        ActionTileButton(
                            icon = Icons.Rounded.Download,
                            label = stringResource(R.string.save),
                            tint = brand.accentBlue,
                            onClick = { saveDocumentLauncher.launch(enhancement.outputFileName) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("save_button")
                        )
                        ActionTileButton(
                            icon = Icons.Rounded.Delete,
                            label = stringResource(R.string.delete),
                            tint = brand.error,
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("delete_button")
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    // Enhance Another Primary Gradient CTA
                    GradientButton(
                        text = stringResource(R.string.enhance_another),
                        onClick = onEnhanceAnother,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("enhance_another_button"),
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    // Subtle Native Ad at Bottom
                    NativeAdCard(canShowAds = canShowAds)

                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }

    if (showDeleteConfirm && enhancement != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete enhanced file?") },
            text = { Text("This removes ${enhancement.outputFileName} from your local library.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete(enhancement)
                        onBack()
                    }
                ) {
                    Text("Delete", color = brand.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun MetricColumn(
    value: String,
    label: String,
    accent: Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium,
            color = accent
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ActionTileButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        onClick = onClick,
        contentPadding = PaddingValues(vertical = 14.dp, horizontal = 8.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = tint
            )
        }
    }
}
