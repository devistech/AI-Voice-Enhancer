package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.audio.LogLevel
import com.example.audio.ModelStatusInfo
import com.example.audio.ModelValidationState
import com.example.audio.PipelineLogEntry
import com.example.ui.SampleTestUiState
import com.example.ui.components.GlassCard
import com.example.ui.theme.LocalBrandPalette
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebugScreen(
    modelStatus: ModelStatusInfo,
    validationState: ModelValidationState,
    sampleTestState: SampleTestUiState,
    pipelineLogs: List<PipelineLogEntry>,
    onRunDiagnosticTest: () -> Unit,
    onExportLogs: (Uri) -> Unit,
    onResetModelCache: () -> Unit,
    onClearLogs: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val brand = LocalBrandPalette.current
    val recentLogs = pipelineLogs.takeLast(10).reversed()

    val exportLogsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            onExportLogs(uri)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.BugReport,
                            contentDescription = "Pipeline debug console",
                            tint = brand.accentBlue,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Pipeline Debug Console",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("debug_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Model Loading & Validation Status
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    elevation = 3.dp,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Model Status",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val statusOk = modelStatus.isLoaded && validationState !is ModelValidationState.Failed
                            Surface(
                                color = if (statusOk) brand.success.copy(alpha = 0.14f) else brand.error.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (statusOk) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                        contentDescription = if (statusOk) "Model loaded" else "Model issue",
                                        tint = if (statusOk) brand.success else brand.error,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = when (validationState) {
                                            is ModelValidationState.Validating -> "Validating..."
                                            is ModelValidationState.Failed -> "Validation Failed"
                                            is ModelValidationState.Valid -> "Validated"
                                            ModelValidationState.Idle -> if (modelStatus.isLoaded) "Loaded" else "Not Loaded"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (statusOk) brand.success else brand.error
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = brand.glassBorder)
                        DebugMetricRow("Backend", modelStatus.backendLabel)
                        DebugMetricRow("Model Path", modelStatus.modelPath)
                        DebugMetricRow("Model Size", "${modelStatus.modelFileSizeBytes} bytes")
                        DebugMetricRow("Accelerator", if (modelStatus.usingGpuDelegate) "GPU Delegate" else "CPU (4 threads)")
                        DebugMetricRow("Input Tensor", modelStatus.inputTensorShape)
                        DebugMetricRow("Output Tensor", modelStatus.outputTensorShape)

                        when (validationState) {
                            is ModelValidationState.Valid -> {
                                DebugMetricRow(
                                    "1kHz Startup Test",
                                    String.format(
                                        Locale.US,
                                        "inRMS=%.4f -> outRMS=%.4f (%dms)",
                                        validationState.inputRms,
                                        validationState.outputRms,
                                        validationState.validationTimeMs
                                    )
                                )
                            }
                            is ModelValidationState.Failed -> {
                                Text(
                                    text = "Error: ${validationState.technicalReason}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = brand.error
                                )
                            }
                            else -> Unit
                        }
                    }
                }

                // Diagnostic Actions
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    elevation = 3.dp,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Diagnostic Actions",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Button(
                            onClick = onRunDiagnosticTest,
                            enabled = sampleTestState !is SampleTestUiState.Running,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("debug_run_diagnostic_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = brand.accentBlue),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (sampleTestState is SampleTestUiState.Running) "Running Diagnostic Test..."
                                else "Run Diagnostic Test"
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    exportLogsLauncher.launch("audio_pipeline_logs_${System.currentTimeMillis()}.txt")
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("debug_export_logs_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Export Logs")
                            }

                            OutlinedButton(
                                onClick = onResetModelCache,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("debug_reset_cache_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Rounded.Cached, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Reset Cache")
                            }
                        }

                        if (sampleTestState is SampleTestUiState.Running) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        } else if (sampleTestState is SampleTestUiState.Completed) {
                            val r = sampleTestState.result
                            Surface(
                                color = if (r.success) brand.success.copy(alpha = 0.1f) else brand.error.copy(alpha = 0.1f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = if (r.success) "Sample Audio Test PASSED" else "Sample Audio Test FAILED",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = if (r.success) brand.success else brand.error
                                    )
                                    if (r.success) {
                                        Text(
                                            text = String.format(
                                                Locale.US,
                                                "inputRMS=%.4f | outputRMS=%.4f | time=%dms | NR=%d%% | size=%dB",
                                                r.inputRms,
                                                r.outputRms,
                                                r.processingTimeMs,
                                                r.noiseReductionPercent,
                                                r.outputFileBytes
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    } else {
                                        Text(
                                            text = r.errorMessage ?: "Unknown failure",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = brand.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Last 10 Processing Logs
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    elevation = 3.dp,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Last 10 Processing Logs",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            TextButton(onClick = onClearLogs) {
                                Text("Clear")
                            }
                        }

                        if (recentLogs.isEmpty()) {
                            Text(
                                text = "No pipeline events logged yet. Run a diagnostic test or enhance a file.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            recentLogs.forEachIndexed { idx, entry ->
                                val levelColor = when (entry.level) {
                                    LogLevel.ERROR -> brand.error
                                    LogLevel.WARN -> MaterialTheme.colorScheme.tertiary
                                    LogLevel.DEBUG -> brand.accentBlue
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = entry.formattedTime,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "[${entry.level.name}]",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = FontFamily.Monospace
                                            ),
                                            color = levelColor
                                        )
                                        Text(
                                            text = entry.tag,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Text(
                                        text = entry.message,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                if (idx < recentLogs.lastIndex) {
                                    HorizontalDivider(color = brand.glassBorder)
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun DebugMetricRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
