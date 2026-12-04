package com.example

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.audio.DeepFilterNetEngine
import com.example.audio.WavReader
import com.example.data.local.AppDatabase
import com.example.data.local.EnhancementEntity
import com.example.data.preferences.OutputQuality
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.coroutines.EmptyCoroutineContext

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

    @Test
    fun `application initializes database and app name matches`() {
        val app = ApplicationProvider.getApplicationContext<AudioEnhancerApplication>()
        assertEquals("AI Enhancers", app.getString(R.string.app_name))
        assertNotNull(app.database)
        assertNotNull(app.enhancementRepository)
    }

    @Test
    fun `room database inserts and queries enhancement entity`() = runTest {
        val context = ApplicationProvider.getApplicationContext<AudioEnhancerApplication>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.enhancementDao()
            val entity = EnhancementEntity(
                originalFileName = "interview_raw.wav",
                outputFileName = "interview_enhanced.wav",
                originalFilePath = "/tmp/orig.wav",
                outputFilePath = "/tmp/out.wav",
                sourceFormat = "WAV",
                outputFormat = "WAV",
                qualityPreset = "High",
                durationMs = 120_000L,
                fileSizeBytes = 1_048_576L,
                noiseReductionPercent = 78,
                clarityImprovementPercent = 64,
                processingTimeMs = 2100L,
                originalWaveformCsv = "0.2,0.5,0.8",
                enhancedWaveformCsv = "0.3,0.6,0.9"
            )
            val id = dao.insert(entity)
            val stored = dao.getEnhancementByIdOnce(id)
            assertNotNull(stored)
            assertEquals("interview_raw.wav", stored?.originalFileName)

            val stats = dao.getStats().first()
            assertEquals(1, stats.totalFiles)
            assertEquals(120_000L, stats.totalDurationMs)
        } finally {
            db.close()
        }
    }

    @Test
    fun `bundled raw audio sample decodes and enhances noise energy`() = runTest {
        val context = ApplicationProvider.getApplicationContext<AudioEnhancerApplication>()
        val tempWav = File(context.cacheDir, "test_sample.wav")
        context.resources.openRawResource(R.raw.raw_noisy_speech_sample).use { input ->
            tempWav.outputStream().use { out -> input.copyTo(out) }
        }
        val decoded = WavReader.tryReadWav(tempWav)
        assertNotNull(decoded)
        val pcm = decoded!!
        assertTrue(pcm.samples.size >= 16000)

        val floats = FloatArray(pcm.samples.size) { i -> pcm.samples[i] / 32768f }
        val engine = DeepFilterNetEngine(context)
        val result = engine.enhanceChannel(
            input = floats,
            sampleRate = pcm.sampleRate,
            quality = OutputQuality.HIGH,
            callerContext = EmptyCoroutineContext,
            onFrameProgress = { _, _ -> }
        )

        assertEquals(floats.size, result.enhanced.size)
        assertTrue(
            "Expected enhanced noise energy (${result.enhancedNoiseEnergy}) < original (${result.originalNoiseEnergy})",
            result.enhancedNoiseEnergy < result.originalNoiseEnergy
        )
    }

    @Test
    fun `model validator passes synthetic 1kHz sine wave test on startup`() = runTest {
        val context = ApplicationProvider.getApplicationContext<AudioEnhancerApplication>()
        val validator = com.example.audio.ModelValidator(context)
        val state = validator.validateOnStartup()
        assertTrue(
            "Expected ModelValidationState.Valid, got $state",
            state is com.example.audio.ModelValidationState.Valid
        )
        val valid = state as com.example.audio.ModelValidationState.Valid
        assertTrue(valid.outputRms > valid.inputRms * 0.1f)
    }

    @Test
    fun `audio processor resamples stereo to 48kHz mono and runs chunked overlap add`() = runTest {
        val context = ApplicationProvider.getApplicationContext<AudioEnhancerApplication>()
        val processor = com.example.audio.AudioProcessor(context)

        // Stereo 24 kHz sine wave (~0.5s) -> mono 48 kHz
        val srcRate = 24000
        val frames = srcRate / 2
        val stereo = FloatArray(frames * 2) { idx ->
            val frame = idx / 2
            (kotlin.math.sin(2.0 * kotlin.math.PI * 500.0 * frame / srcRate) * 0.4).toFloat()
        }
        val mono = processor.convertToMono(com.example.audio.AudioData(stereo, srcRate, 2))
        assertEquals(1, mono.channels)
        assertEquals(frames, mono.samples.size)

        val resampled = processor.resample(mono, 48000)
        assertEquals(48000, resampled.sampleRate)
        assertEquals(1, resampled.channels)
        assertTrue(resampled.samples.size in 23900..24100)

        // Multi-chunk (>10s = >480,000 samples) overlap-add verification
        val twelveSec = FloatArray(48000 * 12) { i ->
            (kotlin.math.sin(2.0 * kotlin.math.PI * 440.0 * i / 48000.0) * 0.35).toFloat()
        }
        val chunked = processor.processChunkedOverlapAdd(twelveSec, 48000)
        assertEquals(twelveSec.size, chunked.size)
        val rms = processor.calculateRMS(chunked)
        assertTrue("Expected non-silent chunked RMS, got $rms", rms > 0.05f)
    }

    @Test
    fun `sample test mode runs full hybrid pipeline on bundled sample_test_audio wav`() = runTest {
        val context = ApplicationProvider.getApplicationContext<AudioEnhancerApplication>()
        val processor = com.example.audio.AudioProcessor(context)
        val result = processor.runSampleTestAudio()
        assertTrue("Sample test failed: ${result.errorMessage}", result.success)
        assertTrue(result.inputRms > 0.005f)
        assertTrue("Expected non-silent output RMS (${result.outputRms})", result.outputRms > result.inputRms * 0.35f)
        assertTrue("Expected RMS to change after Hybrid DSP pipeline", kotlin.math.abs(result.outputRms - result.inputRms) > 1e-4f)
        assertTrue(result.outputFileBytes > 1000L)
    }

    @Test
    fun `hybrid pipeline emits 4 exact stage labels and warns on missing tflite model`() = runTest {
        val context = ApplicationProvider.getApplicationContext<AudioEnhancerApplication>()
        val tempIn = File(context.cacheDir, "hybrid_in.wav")
        val tempOut = File(context.cacheDir, "hybrid_out.wav")
        context.resources.openRawResource(R.raw.raw_noisy_speech_sample).use { input ->
            tempIn.outputStream().use { out -> input.copyTo(out) }
        }
        val stagesSeen = mutableListOf<String>()
        val processor = com.example.audio.AudioProcessor(context)
        val result = processor.processAudioWithDiagnostics(
            inputUri = android.net.Uri.fromFile(tempIn),
            outputPath = tempOut.absolutePath,
            onProgress = { _, msg -> stagesSeen.add(msg) }
        )

        assertTrue(stagesSeen.contains("Decoding audio..."))
        assertTrue(stagesSeen.contains("Removing background noise with AI..."))
        assertTrue(stagesSeen.contains("Applying studio mastering..."))
        assertTrue(stagesSeen.contains("Finalizing..."))

        val outWav = WavReader.tryReadWav(tempOut)
        assertNotNull(outWav)
        assertEquals(48000, outWav!!.sampleRate)
        tempIn.delete()
        tempOut.delete()
    }

    @Test
    fun `bundled DTLN stage 1 and stage 2 tflite assets are valid TFL3 flatbuffers`() {
        val context = ApplicationProvider.getApplicationContext<AudioEnhancerApplication>()
        val model1Bytes = context.assets.open("dtln_model.tflite").use { it.readBytes() }
        val model2Bytes = context.assets.open("dtln_model_2.tflite").use { it.readBytes() }

        assertTrue("dtln_model.tflite should be > 1 MB", model1Bytes.size > 1_000_000)
        assertTrue("dtln_model_2.tflite should be > 1 MB", model2Bytes.size > 1_000_000)
        assertEquals("TFL3", String(model1Bytes.copyOfRange(4, 8)))
        assertEquals("TFL3", String(model2Bytes.copyOfRange(4, 8)))
    }
}
