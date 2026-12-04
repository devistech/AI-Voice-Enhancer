package com.example

import com.example.audio.AudioCodecHelper
import com.example.audio.FlacWriter
import com.example.audio.RecordingUiState
import com.example.audio.WavReader
import com.example.audio.WavWriter
import com.example.data.preferences.UserPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

class AudioEnhancementTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun wavWriterAndReaderRoundTrip() {
        val sampleRate = 16000
        val samples = ShortArray(sampleRate) { i ->
            (sin(2.0 * PI * 440.0 * i / sampleRate) * 16000).toInt().toShort()
        }
        val outFile = File(tempFolder.root, "test_tone.wav")
        WavWriter.writePcm16(outFile, samples, sampleRate, channels = 1)

        assertTrue(outFile.exists())
        val decoded = WavReader.tryReadWav(outFile)
        assertNotNull(decoded)
        assertEquals(sampleRate, decoded!!.sampleRate)
        assertEquals(1, decoded.channels)
        assertEquals(samples.size, decoded.samples.size)
        assertEquals(samples[100], decoded.samples[100])
    }

    @Test
    fun flacWriterProducesValidHeader() {
        val sampleRate = 44100
        val samples = ShortArray(5000) { i ->
            (sin(2.0 * PI * 880.0 * i / sampleRate) * 12000).toInt().toShort()
        }
        val flacFile = File(tempFolder.root, "test_tone.flac")
        FlacWriter.writePcm16(flacFile, samples, sampleRate, channels = 1)

        assertTrue(flacFile.exists())
        val bytes = flacFile.readBytes()
        assertTrue(bytes.size > 42)
        assertEquals('f'.code.toByte(), bytes[0])
        assertEquals('L'.code.toByte(), bytes[1])
        assertEquals('a'.code.toByte(), bytes[2])
        assertEquals('C'.code.toByte(), bytes[3])
    }

    @Test
    fun waveformPeaksNormalizedWithinBounds() {
        val samples = ShortArray(2048) { i ->
            (sin(2.0 * PI * 220.0 * i / 16000.0) * 20000).toInt().toShort()
        }
        val peaks = AudioCodecHelper.extractWaveformPeaks(samples, channels = 1, barCount = 64)
        assertEquals(64, peaks.size)
        assertTrue(peaks.all { it in 0.08f..1.0f })
    }

    @Test
    fun adsSuppressedOnFirstLaunch() {
        val firstLaunch = UserPreferences(launchCount = 1, hasCompletedFirstEnhancement = false)
        assertFalse(firstLaunch.canShowAds)

        val afterFirstEnhancement = firstLaunch.copy(hasCompletedFirstEnhancement = true)
        assertTrue(afterFirstEnhancement.canShowAds)

        val secondLaunch = UserPreferences(launchCount = 2, hasCompletedFirstEnhancement = false)
        assertTrue(secondLaunch.canShowAds)
    }

    @Test
    fun recordingUiStateHasValidDefaultWaveform() {
        val state = RecordingUiState()
        assertFalse(state.isRecording)
        assertEquals(RecordingUiState.WAVEFORM_BAR_COUNT, state.waveformSamples.size)
        assertTrue(state.waveformSamples.all { it in 0.08f..1.0f })
    }

    @Test
    fun dspMathHighPassAttenuatesSub80HzAndPassesVoice() {
        val sampleRate = 16000
        val lowRumble = FloatArray(4000) { i ->
            (sin(2.0 * PI * 35.0 * i / sampleRate) * 0.5).toFloat()
        }
        val filteredLow = com.example.audio.DSPMath.applyHighPass(lowRumble, sampleRate, 80f)
        val inRms = com.example.audio.DSPMath.calculateRms(lowRumble)
        val outRms = com.example.audio.DSPMath.calculateRms(filteredLow.copyOfRange(1000, 4000))
        assertTrue("Expected 35Hz rumble attenuated (in=$inRms, out=$outRms)", outRms < inRms * 0.45f)

        val voiceTone = FloatArray(4000) { i ->
            (sin(2.0 * PI * 1000.0 * i / sampleRate) * 0.5).toFloat()
        }
        val filteredVoice = com.example.audio.DSPMath.applyHighPass(voiceTone, sampleRate, 80f)
        val voiceOutRms = com.example.audio.DSPMath.calculateRms(filteredVoice.copyOfRange(1000, 4000))
        assertTrue("Expected 1kHz speech preserved", voiceOutRms > inRms * 0.9f)
    }

    @Test
    fun dspMathCompressorPresenceEqAndNormalizeToMinusOneDb() {
        val sampleRate = 16000
        val speech3k = FloatArray(4000) { i ->
            (sin(2.0 * PI * 3000.0 * i / sampleRate) * 0.25).toFloat()
        }
        val eqed = com.example.audio.DSPMath.applyPeakingEQ(speech3k, sampleRate, 3000f, 3.0f, 1.0f)
        val inRms = com.example.audio.DSPMath.calculateRms(speech3k.copyOfRange(1000, 4000))
        val eqRms = com.example.audio.DSPMath.calculateRms(eqed.copyOfRange(1000, 4000))
        assertTrue("Expected +3dB presence boost @ 3kHz ($eqRms > $inRms)", eqRms > inRms * 1.25f)

        val compressed = com.example.audio.DSPMath.applyCompressor(eqed, thresholdDb = -18f, ratio = 3.0f)
        val normalized = com.example.audio.DSPMath.normalizeAudio(compressed, targetPeak = 0.891f)
        val peak = normalized.maxOf { kotlin.math.abs(it) }
        assertEquals(0.891f, peak, 0.01f)
    }
}
