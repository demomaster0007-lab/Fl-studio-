package com.example

import com.example.audio.AudioCodecUtil
import com.example.audio.AudioIntelligence
import com.example.audio.ChannelDspChain
import com.example.audio.PolySynthPool
import com.example.audio.SpectrumAnalyzer
import com.example.audio.StemSeparationMode
import com.example.audio.StemSeparator
import com.example.midi.MidiFileCodec
import com.example.model.ArpMode
import com.example.model.ChordType
import com.example.model.DrumKitType
import com.example.model.DrumVoiceType
import com.example.model.EffectSlot
import com.example.model.EffectType
import com.example.model.InstrumentType
import com.example.model.ModDestination
import com.example.model.ModMatrixSlot
import com.example.model.ModSource
import com.example.model.MusicalScale
import com.example.model.PianoNote
import com.example.model.SynthConfig
import com.example.model.SynthEngineMode
import com.example.viewmodel.DawEditHelpers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

class PulseRackDspTest {

    @Test
    fun all21InstrumentsSynthesizeValidAudio() {
        val sr = 44100f
        val pool = PolySynthPool(sr)
        val outL = FloatArray(1024)
        val outR = FloatArray(1024)

        for (inst in InstrumentType.entries) {
            outL.fill(0f)
            outR.fill(0f)
            pool.noteOn("t1", 60, 0.85f, inst, SynthConfig())
            repeat(3) {
                pool.renderTrack("t1", outL, outR, 1024)
            }
            val energy = outL.sumOf { abs(it).toDouble() } + outR.sumOf { abs(it).toDouble() }
            assertTrue("Instrument ${inst.displayName} produced zero energy", energy > 0.05)
            assertTrue("Instrument ${inst.displayName} produced NaN", outL.all { it.isFinite() } && outR.all { it.isFinite() })
            pool.killAll()
        }
    }

    @Test
    fun all6SynthEnginesWithGlideAndModMatrixRenderCleanly() {
        val pool = PolySynthPool(44100f)
        val outL = FloatArray(1024)
        val outR = FloatArray(1024)

        for (engine in SynthEngineMode.entries) {
            outL.fill(0f)
            outR.fill(0f)
            val cfg = SynthConfig(
                engineMode = engine,
                portamentoEnabled = true,
                glideSec = 0.08f,
                modMatrix = listOf(
                    ModMatrixSlot(ModSource.LFO, ModDestination.CUTOFF, 0.35f),
                    ModMatrixSlot(ModSource.AMP_ENV, ModDestination.FM_INDEX, 0.4f),
                    ModMatrixSlot(ModSource.VELOCITY, ModDestination.WT_POS, 0.5f)
                )
            )
            pool.noteOn("synth", 57, 0.9f, InstrumentType.SYNTHESIZER, cfg)
            pool.noteOn("synth", 64, 0.9f, InstrumentType.SYNTHESIZER, cfg, pan = 0.25f)
            repeat(3) {
                pool.renderTrack("synth", outL, outR, 1024)
            }
            val energy = outL.sumOf { abs(it).toDouble() } + outR.sumOf { abs(it).toDouble() }
            assertTrue("Engine ${engine.label} produced zero energy", energy > 0.05)
            assertTrue("Engine ${engine.label} produced NaN", outL.all { it.isFinite() } && outR.all { it.isFinite() })
            pool.killAll()
        }
    }

    @Test
    fun allDrumVoicesAndKitsSynthesizeAudio() {
        val pool = PolySynthPool(44100f)
        val outL = FloatArray(1024)
        val outR = FloatArray(1024)

        for (kit in DrumKitType.entries) {
            for (voice in DrumVoiceType.entries) {
                outL.fill(0f)
                outR.fill(0f)
                pool.triggerDrum("drums", voice, kit, 0.9f)
                pool.renderTrack("drums", outL, outR, 1024)
                val energy = outL.sumOf { abs(it).toDouble() }
                assertTrue("Drum $kit/$voice produced zero energy", energy > 0.02)
                pool.killAll()
            }
        }
    }

    @Test
    fun all22DspEffectsProcessStereoAudioCleanly() {
        val chain = ChannelDspChain(44100f)
        assertEquals(22, EffectType.entries.size)
        for (fx in EffectType.entries) {
            val l = FloatArray(1024) { i -> 0.5f * sin(2f * PI.toFloat() * 440f * i / 44100f) }
            val r = l.copyOf()
            val slot = EffectSlot(type = fx, enabled = true, mix = 1.0f, sidechainSourceTrackId = "kick")
            chain.processSlots(listOf(slot), l, r, 1024, sidechainEnvelopeProvider = { 0.4f })
            assertTrue("Effect $fx produced NaN", l.all { it.isFinite() } && r.all { it.isFinite() })
            val energy = l.sumOf { abs(it).toDouble() }
            assertTrue("Effect $fx silenced audio unexpectedly", energy > 0.1)
        }
    }

    @Test
    fun edisonPcmEditingAndAnalysisOperationsWorkCorrectly() {
        val sr = 44100
        val src = FloatArray(4410) { i ->
            val amp = if (i in 1000..2000) 0.25f else 0.01f
            amp * sin(2f * PI.toFloat() * 220f * i / sr)
        }

        val analysis = AudioCodecUtil.analyzeAudioRegion(src, sr)
        assertTrue(analysis.peakDb > -20f)
        assertTrue(analysis.estimatedPitchHz in 180f..260f)

        val norm = AudioCodecUtil.normalizePcm(src)
        var peak = 0f
        for (s in norm) peak = max(peak, abs(s))
        assertEquals(0.96f, peak, 0.03f)

        val rev = AudioCodecUtil.reversePcm(floatArrayOf(1f, 2f, 3f, 4f))
        assertEquals(listOf(4f, 3f, 2f, 1f), rev.toList())

        val faded = AudioCodecUtil.fadePcm(FloatArray(100) { 1f }, 0, 100, fadeIn = true)
        assertTrue(faded.first() < 0.05f && faded.last() > 0.9f)

        val cut = AudioCodecUtil.cutRegionPcm(FloatArray(1000) { 1f }, 200, 400)
        assertEquals(800, cut.size)

        val trimmed = AudioCodecUtil.trimToRegionPcm(FloatArray(1000) { it.toFloat() }, 100, 350)
        assertEquals(250, trimmed.size)

        val markers = AudioCodecUtil.detectSilenceMarkers(src, sr, thresholdDb = -25f)
        assertTrue("Expected transient hit marker", markers.isNotEmpty())

        val stretched = AudioCodecUtil.timeStretchAndPitchPcm(src, pitchSemitones = 3f, timeStretchRatio = 1.5f)
        assertEquals((src.size * 1.5f).toInt(), stretched.size)
    }

    @Test
    fun fftSpectrumAnalyzerDetectsToneEnergy() {
        val samples = FloatArray(512) { i -> 0.8f * sin(2f * PI.toFloat() * 1000f * i / 44100f) }
        val bars = FloatArray(48)
        SpectrumAnalyzer.computeBands(samples, bars)
        assertTrue("FFT bars should show peak > 0.4", bars.maxOrNull()!! > 0.4f)
    }

    @Test
    fun midiCodecRoundTripPreservesNotes() {
        val notes = listOf(
            PianoNote(pitch = 60, startBeat = 0f, durationBeats = 1f, velocity = 0.8f),
            PianoNote(pitch = 64, startBeat = 1f, durationBeats = 0.5f, velocity = 0.75f),
            PianoNote(pitch = 67, startBeat = 2f, durationBeats = 1.5f, velocity = 0.9f)
        )
        val baos = ByteArrayOutputStream()
        MidiFileCodec.exportMidi(notes, 128f, baos)
        val imported = MidiFileCodec.importMidi(ByteArrayInputStream(baos.toByteArray()))
        assertEquals(3, imported.size)
        assertEquals(listOf(60, 64, 67), imported.map { it.pitch })
    }

    @Test
    fun wavWriteReadAndNoiseReductionRoundTrip() {
        val tmp = File.createTempFile("pulserack_test", ".wav")
        try {
            val sr = 44100
            val src = FloatArray(2048) { i -> 0.6f * sin(2f * PI.toFloat() * 220f * i / sr) }
            AudioCodecUtil.writeMonoWav(tmp, src, sr)
            val loaded = AudioCodecUtil.loadWavFileMono(tmp, sr)!!
            assertEquals(2048, loaded.samplesMono.size)
            val denoised = AudioCodecUtil.applyNoiseReduction(loaded.samplesMono, 0.4f)
            assertEquals(2048, denoised.size)
            assertTrue(denoised.all { it.isFinite() })
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun dawEditHelpersQuantizeChordsArpAndTransforms() {
        val raw = listOf(PianoNote(pitch = 60, startBeat = 0.13f, durationBeats = 0.4f))
        val q = DawEditHelpers.quantizeNotes(raw, 0.25f)
        assertEquals(0.25f, q.first().startBeat, 0.01f)

        val chord = DawEditHelpers.generateChordNotes(60, ChordType.MAJ7, 0f, 1f)
        assertEquals(listOf(60, 64, 67, 71), chord.map { it.pitch })

        val strummed = DawEditHelpers.strumNotes(chord, 0.05f)
        assertTrue(strummed[1].startBeat > strummed[0].startBeat)

        val chopped = DawEditHelpers.chopNoteRepeat(PianoNote(pitch = 60, startBeat = 0f, durationBeats = 2f), 4)
        assertEquals(4, chopped.size)

        val humanized = DawEditHelpers.humanizeNotes(chord, 0.5f)
        assertEquals(4, humanized.size)

        val arp = DawEditHelpers.generateArpeggioFromNotes(chord, ArpMode.UP, stepBeats = 0.5f, octaves = 1, totalBeats = 2f)
        assertEquals(4, arp.size)
        assertEquals(listOf(60, 64, 67, 71), arp.map { it.pitch })

        val euclid = DawEditHelpers.generateEuclideanSteps(hits = 5, totalSteps = 16, rotation = 0)
        assertEquals(16, euclid.size)
        assertEquals(5, euclid.count { it })

        val melody = DawEditHelpers.generateRandomMelody(60, MusicalScale.NATURAL_MINOR, bars = 2, seed = 42L)
        assertTrue("Expected generated melody notes", melody.isNotEmpty())
        assertTrue(melody.all { it.pitch in 36..96 })

        val lfo = DawEditHelpers.generateAutomationLfoPoints(totalBeats = 8f, cyclesPerBar = 1f, shape = "Sine")
        assertTrue(lfo.size >= 16)
        assertTrue(lfo.all { it.value in 0f..1f })
    }

    @Test
    fun stemSeparatorProducesFiniteEnergyForAllModes() = runBlocking {
        val sr = 22050
        val len = 8192
        val left = FloatArray(len)
        val right = FloatArray(len)
        for (i in 0 until len) {
            val t = i.toFloat() / sr
            val bass = 0.35f * sin(2f * PI.toFloat() * 85f * t)
            val vocalCenter = 0.35f * sin(2f * PI.toFloat() * 440f * t)
            val guitarSide = 0.25f * sin(2f * PI.toFloat() * 1400f * t)
            val drumClick = if (i % 2048 in 0..24) 0.4f else 0f
            left[i] = bass + vocalCenter + guitarSide + drumClick
            right[i] = bass + vocalCenter - guitarSide + drumClick
        }

        for (mode in listOf(
            StemSeparationMode.TWO_STEM,
            StemSeparationMode.FOUR_STEM,
            StemSeparationMode.FIVE_STEM,
            StemSeparationMode.VOCAL_REMOVER
        )) {
            val report = StemSeparator.separatePcm(left, right, sr, mode)
            assertEquals(mode.stems.size, report.stems.size)
            for (stem in report.stems) {
                assertEquals(len, stem.samplesMono.size)
                assertTrue("Stem ${stem.stemName} had NaN", stem.samplesMono.all { it.isFinite() })
                val energy = stem.samplesMono.sumOf { abs(it).toDouble() }
                assertTrue("Stem ${stem.stemName} had zero energy", energy > 0.1)
            }
        }
    }

    @Test
    fun audioIntelligenceTunerChordAndAnalysisWorkAccurately() {
        val sr = 44100
        val a4 = FloatArray(2048) { i -> 0.6f * sin(2f * PI.toFloat() * 440f * i / sr) }
        val tunerA4 = AudioIntelligence.detectLiveTuner(a4, sr)
        assertEquals("A4", tunerA4.noteName)
        assertTrue("Expected ~440Hz, got ${tunerA4.hz}", tunerA4.hz in 434f..446f)
        assertTrue(abs(tunerA4.centsOffset) < 25f)

        val c4 = FloatArray(2048) { i -> 0.6f * sin(2f * PI.toFloat() * 261.63f * i / sr) }
        val tunerC4 = AudioIntelligence.detectLiveTuner(c4, sr)
        assertEquals("C4", tunerC4.noteName)

        assertEquals("C", AudioIntelligence.detectChordName(listOf(60, 64, 67)))
        assertEquals("Am7", AudioIntelligence.detectChordName(listOf(57, 60, 64, 67)))
        assertEquals("Ddim", AudioIntelligence.detectChordName(listOf(62, 65, 68)))

        val pulseAudio = FloatArray(sr * 2) { i ->
            val env = if (i % (sr / 2) < 900) 0.7f else 0.02f
            env * sin(2f * PI.toFloat() * 160f * i / sr)
        }
        val report = AudioIntelligence.analyzeLocalAudio(pulseAudio, sr)
        assertTrue(report.estimatedBpm in 55f..210f)
        assertTrue(report.peakDb > -10f)
        assertTrue(!report.hasClipping)
    }
}
