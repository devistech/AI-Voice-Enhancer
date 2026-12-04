package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.EnhancementEntity
import com.example.ui.components.EmptyAcousticIllustration
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientButton
import com.example.ui.components.MiniWaveformThumbnail
import com.example.ui.components.NativeAdCard
import com.example.ui.components.RecentListRowSkeleton
import com.example.ui.components.formatDurationMs
import com.example.ui.components.formatFileSize
import com.example.ui.components.formatShortDate
import com.example.ui.theme.LocalBrandPalette

private sealed interface RecentListSlot {
    data class AudioItem(val entity: EnhancementEntity) : RecentListSlot
    data class AdSlot(val slotKey: String) : RecentListSlot
}

@Composable
fun RecentEnhancementsScreen(
    enhancements: List<EnhancementEntity>?,
    canShowAds: Boolean,
    onOpenDetail: (Long) -> Unit,
    onShare: (EnhancementEntity) -> Unit,
    onDelete: (EnhancementEntity) -> Unit,
    onBackToEnhance: () -> Unit,
    modifier: Modifier = Modifier
) {
    val brand = LocalBrandPalette.current
    var pendingDelete by remember { mutableStateOf<EnhancementEntity?>(null) }

    val listSlots = remember(enhancements, canShowAds) {
        val list = enhancements ?: return@remember emptyList()
        val slots = mutableListOf<RecentListSlot>()
        var adCount = 0
        list.forEachIndexed { index, entity ->
            slots.add(RecentListSlot.AudioItem(entity))
            if (canShowAds && adCount < 2 && (index + 1) % 6 == 0) {
                slots.add(RecentListSlot.AdSlot("ad_slot_$adCount"))
                adCount++
            }
        }
        slots
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.recent_enhancements),
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Your local on-device audio library",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (!enhancements.isNullOrEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = brand.accentBlue.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, brand.accentBlue.copy(alpha = 0.20f))
                    ) {
                        Text(
                            text = "${enhancements.size} files",
                            style = MaterialTheme.typography.labelMedium,
                            color = brand.accentBlue,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            when {
                enhancements == null -> {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        repeat(5) {
                            RecentListRowSkeleton()
                        }
                    }
                }

                enhancements.isEmpty() -> {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        elevation = 3.dp,
                        contentPadding = PaddingValues(28.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            EmptyAcousticIllustration(modifier = Modifier.size(128.dp))
                            Spacer(modifier = Modifier.height(18.dp))
                            Text(
                                text = stringResource(R.string.no_enhancements_yet),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Enhanced audio files will appear here for instant Before/After playback and export.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            GradientButton(
                                text = stringResource(R.string.start_first_file),
                                onClick = onBackToEnhance
                            )
                        }
                    }
                }

                else -> {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val columns = if (maxWidth >= 600.dp) 2 else 1
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(columns),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(bottom = 24.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            listSlots.forEach { slot ->
                                when (slot) {
                                    is RecentListSlot.AudioItem -> {
                                        item(key = "item_${slot.entity.id}") {
                                            SwipeableEnhancementRow(
                                                entity = slot.entity,
                                                onPlay = { onOpenDetail(slot.entity.id) },
                                                onShare = { onShare(slot.entity) },
                                                onRequestDelete = { pendingDelete = slot.entity }
                                            )
                                        }
                                    }
                                    is RecentListSlot.AdSlot -> {
                                        item(
                                            key = slot.slotKey,
                                            span = { GridItemSpan(columns) }
                                        ) {
                                            NativeAdCard(canShowAds = canShowAds)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete enhancement?") },
            text = { Text("Remove ${target.originalFileName} permanently from this device?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(target)
                        pendingDelete = null
                    }
                ) {
                    Text("Delete", color = brand.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableEnhancementRow(
    entity: EnhancementEntity,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val brand = LocalBrandPalette.current
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.EndToStart -> {
                    onRequestDelete()
                    false
                }
                SwipeToDismissBoxValue.StartToEnd -> {
                    onShare()
                    false
                }
                SwipeToDismissBoxValue.Settled -> false
            }
        }
    )

    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {
            val isStart = dismissState.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        if (isStart) brand.accentBlue.copy(alpha = 0.16f)
                        else brand.error.copy(alpha = 0.16f)
                    )
                    .padding(horizontal = 20.dp),
                contentAlignment = if (isStart) Alignment.CenterStart else Alignment.CenterEnd
            ) {
                Icon(
                    imageVector = if (isStart) Icons.Rounded.Share else Icons.Rounded.Delete,
                    contentDescription = if (isStart) "Share" else "Delete",
                    tint = if (isStart) brand.accentBlue else brand.error
                )
            }
        }
    ) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            elevation = 3.dp,
            onClick = onPlay,
            contentPadding = PaddingValues(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 62.dp, height = 52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    MiniWaveformThumbnail(
                        peaks = entity.enhancedPeaks(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(28.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entity.originalFileName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${formatShortDate(entity.createdAtMillis)} • ${formatDurationMs(entity.durationMs)} • ${formatFileSize(entity.fileSizeBytes)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onPlay,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Play ${entity.originalFileName}",
                        tint = brand.accentBlue
                    )
                }
                IconButton(
                    onClick = onShare,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = "Share ${entity.originalFileName}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onRequestDelete,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Delete ${entity.originalFileName}",
                        tint = brand.error
                    )
                }
            }
        }
    }
}
