package com.example.viewmodel

import com.example.ai.AiAudioIntelResult
import com.example.ai.AiDawAction
import com.example.ai.AiDawActionType
import com.example.ai.AiNoteSpec
import com.example.audio.LocalAudioIntelReport
import com.example.audio.SeparatedStemResult
import com.example.audio.StemSeparationMode
import com.example.audio.StemSeparationReport
import com.example.model.DawProject
import com.example.model.DrumKitType
import com.example.model.DrumStep
import com.example.model.DrumVoiceType
import com.example.model.InstrumentType
import com.example.model.MusicalScale
import com.example.model.PianoNote
import com.example.model.PlaylistClip
import com.example.model.StudioTrack
import com.example.model.TrackType
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class AiChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val executedBadges: List<String> = emptyList(),
    val isError: Boolean = false
)

object DawAiProducerDelegate {

    fun buildProjectContextJson(
        project: DawProject,
        selectedTrackId: String,
        scale: MusicalScale,
        rootMidi: Int
    ): String {
        val rootNames = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
        val tracksArr = JSONArray()
        project.tracks.forEach { t ->
            tracksArr.put(
                JSONObject().apply {
                    put("name", t.name)
                    put("type", t.type.name)
                    put("instrument", t.instrument.name)
                    put("selected", t.id == selectedTrackId)
                    put("playlistClipsCount", t.playlistClips.size)
                    put("audioClipsCount", t.audioClips.size)
                }
            )
        }
        val activePat = project.patterns.find { it.id == project.activePatternId }
        return JSONObject().apply {
            put("projectName", project.name)
            put("bpm", project.bpm)
            put("timeSignature", "${project.timeSigNumerator}/${project.timeSigDenominator}")
            put("songMode", project.songMode)
            put("activeScale", "${rootNames[((rootMidi % 12) + 12) % 12]} ${scale.displayName}")
            put("activePatternName", activePat?.name ?: "None")
            put("activePatternSteps", activePat?.stepCount ?: 16)
            put("tracks", tracksArr)
            put("targetLufs", project.targetLufs)
        }.toString()
    }

    data class ExecutionResult(
        val project: DawProject,
        val badges: List<String>,
        val updatedScale: MusicalScale? = null,
        val updatedRootMidi: Int? = null
    )

    fun executeActions(
        project: DawProject,
        selectedTrackId: String,
        actions: List<AiDawAction>
    ): ExecutionResult {
        var proj = project
        val badges = ArrayList<String>()
        var nextScale: MusicalScale? = null
        var nextRoot: Int? = null

        for (action in actions) {
            when (action.type) {
                AiDawActionType.SET_TEMPO -> {
                    val bpm = (action.bpm ?: 124f).coerceIn(40f, 220f)
                    proj = proj.copy(bpm = bpm)
                    badges.add("Tempo -> ${bpm.toInt()} BPM")
                }

                AiDawActionType.SET_SCALE -> {
                    parseScale(action.scaleName)?.let { nextScale = it }
                    parseRootPc(action.rootNoteName)?.let { nextRoot = it }
                    badges.add("Scale -> ${action.rootNoteName ?: "C"} ${action.scaleName ?: "Scale"}")
                }

                AiDawActionType.CREATE_DRUM_PATTERN -> {
                    val patId = proj.activePatternId.ifBlank { proj.patterns.firstOrNull()?.id.orEmpty() }
                    val style = action.genreStyle.orEmpty().uppercase()
                    val kit = when {
                        "909" in style || "HOUSE" in style || "ELECTRO" in style -> DrumKitType.ELECTRO_909
                        "LOFI" in style || "BOOM" in style -> DrumKitType.LOFI_BOOM
                        "ACOUSTIC" in style -> DrumKitType.STUDIO_ACOUSTIC
                        else -> DrumKitType.TRAP_808
                    }
                    proj = proj.copy(patterns = proj.patterns.map { p ->
                        if (p.id != patId) p else p.copy(
                            kitType = kit,
                            drumLanes = p.drumLanes.map { lane ->
                                val steps = List(p.stepCount) { i ->
                                    val hit = when {
                                        "HOUSE" in style || "TECHNO" in style -> when (lane.voiceType) {
                                            DrumVoiceType.KICK -> i % 4 == 0
                                            DrumVoiceType.CLAP -> i % 8 == 4
                                            DrumVoiceType.CLOSED_HAT -> i % 4 == 2
                                            DrumVoiceType.OPEN_HAT -> i % 16 == 14
                                            else -> false
                                        }
                                        "LOFI" in style || "BOOM" in style -> when (lane.voiceType) {
                                            DrumVoiceType.KICK -> i == 0 || i == 7 || i == 10
                                            DrumVoiceType.SNARE -> i == 4 || i == 12
                                            DrumVoiceType.CLOSED_HAT -> i % 2 == 0
                                            else -> false
                                        }
                                        else -> when (lane.voiceType) {
                                            DrumVoiceType.KICK -> i == 0 || i == 6 || i == 10
                                            DrumVoiceType.SUB_808 -> i == 0 || i == 10 || i == 14
                                            DrumVoiceType.SNARE -> i == 4 || i == 12
                                            DrumVoiceType.CLOSED_HAT -> i % 2 == 0 || i in 12..15
                                            else -> false
                                        }
                                    }
                                    DrumStep(active = hit, velocity = if (i % 4 == 0) 0.92f else 0.74f)
                                }
                                lane.copy(steps = steps)
                            }
                        )
                    })
                    badges.add("Drums: ${action.label}")
                }

                AiDawActionType.ADD_CHORD_PROGRESSION -> {
                    val rootPc = parseRootPc(action.rootNoteName) ?: nextRoot ?: 0
                    val scale = parseScale(action.scaleName) ?: nextScale ?: MusicalScale.NATURAL_MINOR
                    val notes = if (action.notes.isNotEmpty()) {
                        action.notes.toPianoNotes()
                    } else {
                        DawEditHelpers.generateProgressionNotes(48 + rootPc, scale, action.barCount.coerceIn(2, 8))
                    }
                    val target = findOrCreateTrack(
                        proj, action.targetTrackName, selectedTrackId,
                        preferredInstrument = parseInstrument(action.instrumentName) ?: InstrumentType.GRAND_PIANO
                    )
                    proj = target.first
                    proj = appendNotesToActivePattern(proj, target.second, notes)
                    badges.add("Chords (${notes.size} notes)")
                }

                AiDawActionType.ADD_BASSLINE -> {
                    val rootPc = parseRootPc(action.rootNoteName) ?: nextRoot ?: 0
                    val notes = if (action.notes.isNotEmpty()) {
                        action.notes.toPianoNotes()
                    } else {
                        listOf(0f, 1.5f, 2f, 3.5f).mapIndexed { idx, beat ->
                            val offset = when (idx % 4) { 1 -> 0; 2 -> 3; 3 -> 7; else -> 0 }
                            PianoNote(
                                pitch = (36 + rootPc + offset).coerceIn(28, 52),
                                startBeat = beat,
                                durationBeats = 0.75f,
                                velocity = 0.9f
                            )
                        }
                    }
                    val target = findOrCreateTrack(
                        proj, action.targetTrackName ?: "AI Bass", null,
                        preferredInstrument = parseInstrument(action.instrumentName) ?: InstrumentType.SYNTH_BASS
                    )
                    proj = target.first
                    proj = appendNotesToActivePattern(proj, target.second, notes)
                    badges.add("Bassline (${notes.size} notes)")
                }

                AiDawActionType.ADD_MELODY -> {
                    val rootPc = parseRootPc(action.rootNoteName) ?: nextRoot ?: 0
                    val scale = parseScale(action.scaleName) ?: nextScale ?: MusicalScale.NATURAL_MINOR
                    val notes = if (action.notes.isNotEmpty()) {
                        action.notes.toPianoNotes()
                    } else {
                        DawEditHelpers.generateRandomMelody(60 + rootPc, scale, bars = 2)
                    }
                    val target = findOrCreateTrack(
                        proj, action.targetTrackName, selectedTrackId,
                        preferredInstrument = parseInstrument(action.instrumentName) ?: InstrumentType.SYNTHESIZER
                    )
                    proj = target.first
                    proj = appendNotesToActivePattern(proj, target.second, notes)
                    badges.add("Melody (${notes.size} notes)")
                }

                AiDawActionType.APPLY_MIXER_PRESET -> {
                    val preset = MixerPreset.entries.find {
                        it.name.equals(action.presetName, ignoreCase = true) ||
                            it.title.contains(action.presetName.orEmpty(), ignoreCase = true)
                    } ?: MixerPreset.PUNCHY_MASTER
                    val chId = if (preset == MixerPreset.PUNCHY_MASTER || preset == MixerPreset.WARM_ANALOG) "master" else selectedTrackId
                    val effects = DawEditHelpers.effectsForMixerPreset(preset)
                    proj = if (chId == "master" || chId.isBlank()) {
                        proj.copy(masterChannel = proj.masterChannel.copy(effects = effects))
                    } else {
                        val existing = proj.mixerChannels[chId]
                        if (existing != null) {
                            proj.copy(mixerChannels = proj.mixerChannels + (chId to existing.copy(effects = effects)))
                        } else proj
                    }
                    badges.add("Preset: ${preset.title}")
                }

                AiDawActionType.ARRANGE_SONG -> {
                    val activePat = proj.patterns.find { it.id == proj.activePatternId } ?: proj.patterns.firstOrNull()
                    if (activePat != null) {
                        val bars = action.barCount.coerceIn(4, 16)
                        val patLen = activePat.lengthBeats
                        val tracks = proj.tracks.mapIndexed { idx, t ->
                            val startOffset = if (idx == 0) 0f else 4f
                            val clip = PlaylistClip(
                                patternId = activePat.id,
                                startBeat = startOffset,
                                durationBeats = maxOf(patLen, bars * 2f)
                            )
                            t.copy(playlistClips = (t.playlistClips + clip).distinctBy { "${it.startBeat}_${it.patternId}" })
                        }
                        proj = proj.copy(tracks = tracks, songMode = true)
                        badges.add("Arranged ${bars}-bar Song")
                    }
                }

                AiDawActionType.SUGGEST_TRACK_INSTRUMENT -> {
                    val inst = parseInstrument(action.instrumentName) ?: InstrumentType.ELECTRIC_PIANO
                    val tracks = proj.tracks.map { t ->
                        if (t.id == selectedTrackId) t.copy(instrument = inst, name = inst.displayName) else t
                    }
                    proj = proj.copy(tracks = tracks)
                    badges.add("Instrument: ${inst.displayName}")
                }
            }
        }
        return ExecutionResult(proj, badges, nextScale, nextRoot)
    }

    private fun List<AiNoteSpec>.toPianoNotes(): List<PianoNote> = map {
        PianoNote(
            pitch = it.pitch.coerceIn(21, 108),
            startBeat = it.startBeat.coerceAtLeast(0f),
            durationBeats = it.durationBeats.coerceIn(0.125f, 16f),
            velocity = it.velocity.coerceIn(0.1f, 1f)
        )
    }

    private fun appendNotesToActivePattern(proj: DawProject, trackId: String, notes: List<PianoNote>): DawProject {
        val patId = proj.activePatternId.ifBlank { proj.patterns.firstOrNull()?.id.orEmpty() }
        return proj.copy(patterns = proj.patterns.map { p ->
            if (p.id != patId) p else {
                val cur = p.notesByTrackId[trackId].orEmpty()
                p.copy(notesByTrackId = p.notesByTrackId + (trackId to (cur + notes)))
            }
        })
    }

    private fun findOrCreateTrack(
        proj: DawProject,
        nameHint: String?,
        fallbackTrackId: String?,
        preferredInstrument: InstrumentType
    ): Pair<DawProject, String> {
        if (!nameHint.isNullOrBlank()) {
            val match = proj.tracks.find { it.name.contains(nameHint, ignoreCase = true) }
            if (match != null) return proj to match.id
        }
        if (!fallbackTrackId.isNullOrBlank()) {
            val sel = proj.tracks.find { it.id == fallbackTrackId && it.type == TrackType.INSTRUMENT }
            if (sel != null) return proj to sel.id
        }
        val existingInst = proj.tracks.find { it.instrument == preferredInstrument }
            ?: proj.tracks.find { it.type == TrackType.INSTRUMENT }
        if (existingInst != null) return proj to existingInst.id

        val newId = UUID.randomUUID().toString()
        val newTrack = StudioTrack(
            id = newId,
            name = nameHint ?: preferredInstrument.displayName,
            type = TrackType.INSTRUMENT,
            colorIndex = proj.tracks.size % 8,
            instrument = preferredInstrument
        )
        val newMixer = com.example.model.MixerChannel(id = newId, name = newTrack.name, insertNumber = proj.tracks.size + 1)
        return proj.copy(
            tracks = proj.tracks + newTrack,
            mixerChannels = proj.mixerChannels + (newId to newMixer)
        ) to newId
    }

    private fun parseScale(name: String?): MusicalScale? {
        if (name.isNullOrBlank()) return null
        val norm = name.trim().uppercase()
        return MusicalScale.entries.find { it.name == norm || it.displayName.uppercase().contains(norm) }
    }

    private fun parseRootPc(root: String?): Int? {
        if (root.isNullOrBlank()) return null
        return when (root.trim().uppercase().take(2)) {
            "C#" -> 1; "DB" -> 1
            "D#" -> 3; "EB" -> 3
            "F#" -> 6; "GB" -> 6
            "G#" -> 8; "AB" -> 8
            "A#" -> 10; "BB" -> 10
            else -> when (root.trim().uppercase().firstOrNull()) {
                'C' -> 0; 'D' -> 2; 'E' -> 4; 'F' -> 5; 'G' -> 7; 'A' -> 9; 'B' -> 11
                else -> null
            }
        }
    }

    private fun parseInstrument(name: String?): InstrumentType? {
        if (name.isNullOrBlank()) return null
        val norm = name.trim().uppercase()
        return InstrumentType.entries.find {
            it.name == norm || it.displayName.uppercase().contains(norm) || norm.contains(it.name)
        }
    }
}
