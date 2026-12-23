package com.example.ai

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

enum class AiDawActionType {
    SET_TEMPO,
    SET_SCALE,
    CREATE_DRUM_PATTERN,
    ADD_CHORD_PROGRESSION,
    ADD_BASSLINE,
    ADD_MELODY,
    APPLY_MIXER_PRESET,
    ARRANGE_SONG,
    SUGGEST_TRACK_INSTRUMENT
}

data class AiNoteSpec(
    val pitch: Int,
    val startBeat: Float,
    val durationBeats: Float,
    val velocity: Float
)

data class AiDawAction(
    val type: AiDawActionType,
    val label: String,
    val bpm: Float? = null,
    val rootNoteName: String? = null,
    val scaleName: String? = null,
    val genreStyle: String? = null,
    val presetName: String? = null,
    val instrumentName: String? = null,
    val targetTrackName: String? = null,
    val barCount: Int = 4,
    val notes: List<AiNoteSpec> = emptyList()
)

data class AiProducerResponse(
    val reply: String,
    val actions: List<AiDawAction>
)

data class AiAudioIntelResult(
    val summary: String,
    val estimatedBpm: Float,
    val musicalKey: String,
    val scaleName: String,
    val chordProgression: String,
    val detectedInstruments: List<String>,
    val diagnostics: String,
    val midiNotes: List<AiNoteSpec>
)

/**
 * Firebase AI Logic (Gemini) service for PulseRack DAW:
 * - Natural-language AI Producer Assistant returning executable DAW actions
 * - Multimodal Audio Intelligence (BPM, key, chords, instrumentation, diagnostics, audio-to-MIDI)
 *
 * Uses lazy initialization, ThinkingLevel.LOW on gemini-4-hydrogen with split-timeout failover
 * to gemini-3.5-flash-lite (ThinkingLevel.MINIMAL), and transparent error propagation.
 */
object DawAiService {

    private const val TAG = "DawAiService"
    private const val PRIMARY_TIMEOUT_MS = 25_000L
    private const val FALLBACK_TIMEOUT_MS = 35_000L
    private const val MAX_INLINE_AUDIO_BYTES = 16 * 1024 * 1024

    private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
    private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
    private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
        "unavailable",
        "overloaded",
        "high demand",
        "resource exhausted",
        "resource_exhausted",
        "quota",
        "rate limit",
        "too many requests",
        "deadline exceeded"
    )

    private val noteSchema = Schema.obj(
        properties = mapOf(
            "pitch" to Schema.integer("MIDI note number 24..96 (60 = C4, 36 = C2)"),
            "startBeat" to Schema.double("Start position in beats >= 0"),
            "durationBeats" to Schema.double("Note duration in beats >= 0.125"),
            "velocity" to Schema.double("Velocity 0.1..1.0")
        )
    )

    private val actionSchema = Schema.obj(
        properties = mapOf(
            "type" to Schema.enumeration(
                values = AiDawActionType.entries.map { it.name },
                description = "Exact DAW action type to execute"
            ),
            "label" to Schema.string("Short human-readable badge description of this action"),
            "bpm" to Schema.double("Tempo BPM 40..220 when type is SET_TEMPO"),
            "rootNoteName" to Schema.string("Musical root note like C, D#, F#, A"),
            "scaleName" to Schema.string("Scale name: MAJOR, NATURAL_MINOR, HARMONIC_MINOR, PENTATONIC_MINOR, PENTATONIC_MAJOR, DORIAN, BLUES"),
            "genreStyle" to Schema.string("Drum/arrangement style such as TRAP_808, HOUSE_CLUB, LOFI_BOOM, ELECTRO_909, STUDIO_ACOUSTIC"),
            "presetName" to Schema.string("Mixer preset: CLEAN_BALANCE, PUNCHY_MASTER, VOCAL_PRESENCE, WARM_ANALOG"),
            "instrumentName" to Schema.string("Instrument name e.g. GRAND_PIANO, ELECTRIC_PIANO, SYNTH_BASS, STRINGS, SYNTHESIZER, PADS, BRASS, ACOUSTIC_GUITAR"),
            "targetTrackName" to Schema.string("Optional target track name in project"),
            "barCount" to Schema.integer("Number of bars 1..16"),
            "notes" to Schema.array(noteSchema, "Optional explicit MIDI notes for chords/bassline/melody")
        ),
        optionalProperties = listOf(
            "bpm", "rootNoteName", "scaleName", "genreStyle",
            "presetName", "instrumentName", "targetTrackName", "barCount", "notes"
        )
    )

    private val producerResponseSchema = Schema.obj(
        properties = mapOf(
            "reply" to Schema.string("Concise helpful producer explanation or DAW guidance"),
            "actions" to Schema.array(
                items = actionSchema,
                description = "Executable DAW actions to perform immediately (empty array for pure Q&A)"
            )
        )
    )

    private val audioIntelSchema = Schema.obj(
        properties = mapOf(
            "summary" to Schema.string("Concise musical description of the audio clip"),
            "estimatedBpm" to Schema.double("Estimated tempo in BPM (55..200)"),
            "musicalKey" to Schema.string("Detected root and tonality e.g. A Minor, C Major"),
            "scaleName" to Schema.string("Scale enum name: MAJOR, NATURAL_MINOR, DORIAN, PENTATONIC_MINOR, HARMONIC_MINOR, BLUES"),
            "chordProgression" to Schema.string("Detected chord progression e.g. Am - F - C - G"),
            "detectedInstruments" to Schema.array(Schema.string(), "Detected instruments/vocals"),
            "diagnostics" to Schema.string("Mix/recording diagnostics (clipping, background noise, EQ balance, dynamics)"),
            "midiNotes" to Schema.array(noteSchema, "Up to 32 transcribed MIDI notes representing main melody/chords")
        )
    )

    private val producerSystemInstruction = content {
        text(
            "You are the embedded AI Music Producer inside PulseRack DAW (FL Studio-style Android workstation). " +
                "Always inspect the provided project context JSON (BPM, tracks, instruments, active pattern, mixer FX). " +
                "When the user asks to create beats, chords, basslines, melodies, change tempo, select instruments, " +
                "apply mixing/mastering presets, or build an arrangement, return concrete executable entries in 'actions' " +
                "using valid MIDI pitches (e.g. 36..55 for bass, 48..76 for chords/melody) quantized neatly to beats 0..16. " +
                "When the user asks a pure DAW/music-theory question, answer clearly in 'reply' and leave 'actions' empty."
        )
    }

    private fun buildProducerConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = producerResponseSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun buildAudioIntelConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = audioIntelSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryProducerModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildProducerConfig(ThinkingLevel.LOW),
            systemInstruction = producerSystemInstruction
        )
    }

    private val fallbackProducerModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildProducerConfig(ThinkingLevel.MINIMAL),
            systemInstruction = producerSystemInstruction
        )
    }

    private val primaryAudioModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildAudioIntelConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackAudioModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildAudioIntelConfig(ThinkingLevel.MINIMAL)
        )
    }

    internal fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model transient failure; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun askMusicProducer(
        userPrompt: String,
        projectContextJson: String,
        onPartialUpdate: (String) -> Unit = {}
    ): Result<AiProducerResponse> {
        return try {
            val fullPrompt = "PROJECT CONTEXT:\n$projectContextJson\n\nUSER REQUEST:\n$userPrompt"
            val jsonString = runWithFallback(primaryProducerModel, fallbackProducerModel) { model ->
                val sb = StringBuilder()
                model.generateContentStream(fullPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        sb.append(delta)
                        onPartialUpdate(sb.toString())
                    }
                }
                sb.toString()
            }
            if (jsonString.isBlank()) {
                Result.failure(IllegalStateException("Gemini returned an empty response."))
            } else {
                Result.success(parseProducerJson(jsonString))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Producer AI request timed out", e)
            Result.failure(IllegalStateException("AI request timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Producer AI request failed", e)
            Result.failure(e)
        }
    }

    suspend fun analyzeAudioMultimodal(
        wavBytes: ByteArray,
        fileName: String,
        durationSec: Float
    ): Result<AiAudioIntelResult> {
        if (wavBytes.isEmpty()) {
            return Result.failure(IllegalArgumentException("Audio payload is empty."))
        }
        if (wavBytes.size > MAX_INLINE_AUDIO_BYTES) {
            return Result.failure(IllegalArgumentException("Audio clip exceeds 16 MB inline analysis limit."))
        }
        return try {
            val prompt = content {
                inlineData(bytes = wavBytes, mimeType = "audio/wav")
                text(
                    "Analyze this audio clip ('$fileName', ~${"%.1f".format(durationSec)}s). " +
                        "Estimate BPM, musical key/scale, chord progression, active instruments/vocals, " +
                        "audio mix quality diagnostics, and transcribe up to 32 representative MIDI notes (pitched 24..96)."
                )
            }
            val jsonString = runWithFallback(primaryAudioModel, fallbackAudioModel) { model ->
                val sb = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) sb.append(delta)
                }
                sb.toString()
            }
            if (jsonString.isBlank()) {
                Result.failure(IllegalStateException("Audio analysis returned empty JSON."))
            } else {
                Result.success(parseAudioIntelJson(jsonString))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Multimodal audio analysis timed out", e)
            Result.failure(IllegalStateException("Audio intelligence timed out. Try a shorter clip."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Multimodal audio analysis failed", e)
            Result.failure(e)
        }
    }

    internal fun parseProducerJson(rawJson: String): AiProducerResponse {
        val obj = JSONObject(rawJson)
        val reply = obj.optString("reply", "Done.")
        val arr = obj.optJSONArray("actions") ?: JSONArray()
        val actions = ArrayList<AiDawAction>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val typeStr = item.optString("type", "")
            val actionType = AiDawActionType.entries.find { it.name == typeStr } ?: continue
            val notes = parseNotesArray(item.optJSONArray("notes"))
            actions.add(
                AiDawAction(
                    type = actionType,
                    label = item.optString("label", actionType.name),
                    bpm = if (item.has("bpm") && !item.isNull("bpm")) item.optDouble("bpm", 120.0).toFloat() else null,
                    rootNoteName = item.optString("rootNoteName").takeIf { it.isNotBlank() },
                    scaleName = item.optString("scaleName").takeIf { it.isNotBlank() },
                    genreStyle = item.optString("genreStyle").takeIf { it.isNotBlank() },
                    presetName = item.optString("presetName").takeIf { it.isNotBlank() },
                    instrumentName = item.optString("instrumentName").takeIf { it.isNotBlank() },
                    targetTrackName = item.optString("targetTrackName").takeIf { it.isNotBlank() },
                    barCount = item.optInt("barCount", 4).coerceIn(1, 16),
                    notes = notes
                )
            )
        }
        return AiProducerResponse(reply = reply, actions = actions)
    }

    internal fun parseAudioIntelJson(rawJson: String): AiAudioIntelResult {
        val obj = JSONObject(rawJson)
        val instArr = obj.optJSONArray("detectedInstruments") ?: JSONArray()
        val instruments = List(instArr.length()) { instArr.optString(it) }.filter { it.isNotBlank() }
        return AiAudioIntelResult(
            summary = obj.optString("summary", "Audio analysis complete."),
            estimatedBpm = obj.optDouble("estimatedBpm", 120.0).toFloat().coerceIn(50f, 220f),
            musicalKey = obj.optString("musicalKey", "C Minor"),
            scaleName = obj.optString("scaleName", "NATURAL_MINOR"),
            chordProgression = obj.optString("chordProgression", "N/A"),
            detectedInstruments = instruments,
            diagnostics = obj.optString("diagnostics", "Levels look balanced."),
            midiNotes = parseNotesArray(obj.optJSONArray("midiNotes"))
        )
    }

    private fun parseNotesArray(arr: JSONArray?): List<AiNoteSpec> {
        if (arr == null) return emptyList()
        val list = ArrayList<AiNoteSpec>(arr.length())
        for (i in 0 until arr.length()) {
            val n = arr.optJSONObject(i) ?: continue
            list.add(
                AiNoteSpec(
                    pitch = n.optInt("pitch", 60).coerceIn(21, 108),
                    startBeat = n.optDouble("startBeat", 0.0).toFloat().coerceAtLeast(0f),
                    durationBeats = n.optDouble("durationBeats", 0.5).toFloat().coerceIn(0.125f, 16f),
                    velocity = n.optDouble("velocity", 0.85).toFloat().coerceIn(0.1f, 1f)
                )
            )
        }
        return list
    }
}
