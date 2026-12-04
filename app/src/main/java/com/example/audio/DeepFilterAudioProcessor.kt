package com.example.audio

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.example.data.local.EnhancementEntity
import com.example.data.preferences.OutputFormat
import com.example.data.preferences.OutputQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import kotlin.math.abs

data class EnhancementProcessingOutcome(
    val entity: EnhancementEntity,
    val slowProcessingWarning: Boolean,
    val usedTfliteModel: Boolean,
    val dspFallbackWarning: String?
)

/**
 * Coordinates repository persistence, SAF auto-save, and dual-file storage around [AudioProcessor].
 */
class DeepFilterAudioProcessor(private val context: Context) {

    private val audioProcessor = AudioProcessor(context)

    suspend fun processAudio(
        selectedAudio: SelectedAudioInfo,
        outputFormat: OutputFormat,
        outputQuality: OutputQuality,
        autoSaveTreeUri: String?,
        onProgress: (Float, ProcessingStage, Int, Float) -> Unit
    ): EnhancementProcessingOutcome = withContext(Dispatchers.Default) {
        val startTime = System.currentTimeMillis()
        val originalsDir = File(context.filesDir, "originals").apply { mkdirs() }
        val enhancedDir = File(context.filesDir, "enhanced").apply { mkdirs() }

        val timestamp = System.currentTimeMillis()
        val safeBase = selectedAudio.fileName.substringBeforeLast('.')
            .replace(Regex("[^A-Za-z0-9_\\-]"), "_")
            .ifBlank { "audio" }
        val origExt = selectedAudio.fileName.substringAfterLast('.', "audio").lowercase()
        val originalLocalFile = File(originalsDir, "${safeBase}_${timestamp}_orig.$origExt")
        val outputFileName = "${safeBase}_enhanced_${timestamp}.${outputFormat.extension}"
        val outputLocalFile = File(enhancedDir, outputFileName)

        try {
            val totalEstSeconds = ((selectedAudio.durationMs / 1000f) * 0.25f).coerceIn(2.0f, 18f)

            fun emit(progress: Float, stage: ProcessingStage, amp: Float) {
                val remaining = ((1f - progress) * totalEstSeconds).toInt().coerceAtLeast(1)
                onProgress(progress.coerceIn(0f, 1f), stage, remaining, amp)
            }

            emit(0.10f, ProcessingStage.DECODING, 0.25f)
            withContext(Dispatchers.IO) {
                AudioCodecHelper.copyUriToLocalFile(
                    context,
                    Uri.parse(selectedAudio.uriString),
                    originalLocalFile
                )
            }
            currentCoroutineContext().ensureActive()

            val inspection = audioProcessor.processAudioWithDiagnostics(
                inputUri = Uri.fromFile(originalLocalFile),
                outputPath = outputLocalFile.absolutePath,
                outputFormat = outputFormat,
                quality = outputQuality,
                onProgress = { progress, _ ->
                    val stage = when {
                        progress < 0.35f -> ProcessingStage.DECODING
                        progress < 0.68f -> ProcessingStage.AI_NOISE_SUPPRESSION
                        progress < 0.88f -> ProcessingStage.DSP_MASTERING
                        else -> ProcessingStage.FINALIZING
                    }
                    val amp = (0.35f + abs((progress * 13f) % 0.6f)).coerceIn(0.15f, 0.95f)
                    emit(progress, stage, amp)
                }
            )

            if (!autoSaveTreeUri.isNullOrBlank()) {
                withContext(Dispatchers.IO) {
                    copyToSafDirectory(outputLocalFile, autoSaveTreeUri, outputFileName, outputFormat.mimeType)
                }
            }

            val elapsedMs = System.currentTimeMillis() - startTime
            if (elapsedMs < 900L) {
                delay(900L - elapsedMs)
            }

            emit(1.0f, ProcessingStage.FINALIZING, 0.12f)

            val entity = EnhancementEntity(
                originalFileName = selectedAudio.fileName,
                outputFileName = outputFileName,
                originalFilePath = originalLocalFile.absolutePath,
                outputFilePath = outputLocalFile.absolutePath,
                sourceFormat = selectedAudio.formatBadge,
                outputFormat = outputFormat.label,
                qualityPreset = outputQuality.label,
                durationMs = inspection.audioDurationMs.coerceAtLeast(1000L),
                fileSizeBytes = outputLocalFile.length(),
                noiseReductionPercent = inspection.noiseReductionPercent,
                clarityImprovementPercent = inspection.clarityPercent,
                processingTimeMs = System.currentTimeMillis() - startTime,
                originalWaveformCsv = inspection.originalPeaks.joinToString(",") { "%.3f".format(it) },
                enhancedWaveformCsv = inspection.enhancedPeaks.joinToString(",") { "%.3f".format(it) }
            )

            EnhancementProcessingOutcome(
                entity = entity,
                slowProcessingWarning = inspection.slowProcessingWarning,
                usedTfliteModel = inspection.usedTfliteModel,
                dspFallbackWarning = inspection.dspFallbackWarning
            )
        } catch (t: Throwable) {
            runCatching { originalLocalFile.delete() }
            runCatching { outputLocalFile.delete() }
            throw t
        }
    }

    private fun copyToSafDirectory(
        sourceFile: File,
        treeUriString: String,
        fileName: String,
        mimeType: String
    ) {
        runCatching {
            val treeUri = Uri.parse(treeUriString)
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            val createdUri = DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                mimeType,
                fileName
            ) ?: return
            context.contentResolver.openOutputStream(createdUri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out)
                }
            }
        }
    }
}
