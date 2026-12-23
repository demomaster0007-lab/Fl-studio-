package com.example

import com.example.audio.AudioCodecUtil
import com.example.audio.ChannelDspChain
import com.example.audio.PolySynthPool
import com.example.audio.SpectrumAnalyzer
import com.example.midi.MidiFileCodec
import com.example.model.ArpMode
import com.example.model.ChordType
import com.example.model.DrumKitType
import com.example.model.DrumVoiceType
import com.example.model.EffectSlot
import com.example.model.EffectType
import com.example.model.InstrumentType
import com.example.model.PianoNote
import com.example.model.SynthConfig
import com.example.viewmodel.DawEditHelpers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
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
            // Render 3 blocks so slow-attack instruments (Strings/Pads/Choir) build energy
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
    fun all15DspEffectsProcessStereoAudioCleanly() {
        val chain = ChannelDspChain(44100f)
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
    fun dawEditHelpersQuantizeChordsAndArp() {
        val raw = listOf(PianoNote(pitch = 60, startBeat = 0.13f, durationBeats = 0.4f))
        val q = DawEditHelpers.quantizeNotes(raw, 0.25f)
        assertEquals(0.25f, q.first().startBeat, 0.01f)

        val chord = DawEditHelpers.generateChordNotes(60, ChordType.MAJ7, 0f, 1f)
        assertEquals(listOf(60, 64, 67, 71), chord.map { it.pitch })

        val arp = DawEditHelpers.generateArpeggioFromNotes(chord, ArpMode.UP, stepBeats = 0.5f, octaves = 1, totalBeats = 2f)
        assertEquals(4, arp.size)
        assertEquals(listOf(60, 64, 67, 71), arp.map { it.pitch })
    }
}
