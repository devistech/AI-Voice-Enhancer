package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "enhancements",
    indices = [Index(value = ["createdAtMillis"])]
)
data class EnhancementEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val originalFileName: String,
    val outputFileName: String,
    val originalFilePath: String,
    val outputFilePath: String,
    val sourceFormat: String,
    val outputFormat: String,
    val qualityPreset: String,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val noiseReductionPercent: Int,
    val clarityImprovementPercent: Int,
    val processingTimeMs: Long,
    val originalWaveformCsv: String,
    val enhancedWaveformCsv: String,
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    fun originalPeaks(): List<Float> = parsePeaks(originalWaveformCsv)
    fun enhancedPeaks(): List<Float> = parsePeaks(enhancedWaveformCsv)

    private fun parsePeaks(csv: String): List<Float> {
        if (csv.isBlank()) return emptyList()
        return csv.split(",").mapNotNull { it.toFloatOrNull()?.coerceIn(0.05f, 1f) }
    }
}

data class EnhancementStats(
    val totalFiles: Int = 0,
    val totalDurationMs: Long = 0L
)
