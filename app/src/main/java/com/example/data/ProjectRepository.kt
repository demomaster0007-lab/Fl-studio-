package com.example.data

import android.content.Context
import android.net.Uri
import com.example.audio.AudioCodecUtil
import com.example.model.AutomationLane
import com.example.model.AutomationPoint
import com.example.model.AutomationTarget
import com.example.model.BusRoute
import com.example.model.DawProject
import com.example.model.DrumKitType
import com.example.model.DrumLane
import com.example.model.DrumStep
import com.example.model.DrumVoiceType
import com.example.model.EffectSlot
import com.example.model.EffectType
import com.example.model.InstrumentType
import com.example.model.LfoTarget
import com.example.model.MixerChannel
import com.example.model.Pattern
import com.example.model.PianoNote
import com.example.model.PlaylistClip
import com.example.model.ProjectSummary
import com.example.model.ProjectTemplateType
import com.example.model.SampleLibraryItem
import com.example.model.SongMarker
import com.example.model.StudioTrack
import com.example.model.SynthConfig
import com.example.model.SynthFilterType
import com.example.model.SynthWaveform
import com.example.model.TrackType
import com.example.model.defaultDrumLanes
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

class ProjectRepository(private val context: Context) {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val projectAdapter = moshi.adapter(DawProject::class.java)
    private val synthPresetsAdapter = moshi.adapter<List<SynthConfig>>(
        Types.newParameterizedType(List::class.java, SynthConfig::class.java)
    )
    private val sampleListAdapter = moshi.adapter<List<SampleLibraryItem>>(
        Types.newParameterizedType(List::class.java, SampleLibraryItem::class.java)
    )

    private val projectsDir = File(context.filesDir, "pulserack_projects").apply { mkdirs() }
    private val versionsDir = File(context.filesDir, "pulserack_versions").apply { mkdirs() }
    private val recoveryFile = File(context.filesDir, "pulserack_recovery.json")
    private val synthPresetsFile = File(context.filesDir, "custom_synth_presets.json")
    private val customSamplesFile = File(context.filesDir, "custom_samples.json")
    private val favoriteSamplesFile = File(context.filesDir, "favorite_samples.txt")
    private val audioAssetsDir = File(context.filesDir, "pulserack_audio").apply { mkdirs() }

    fun getAudioStorageDir(projectId: String): File =
        File(audioAssetsDir, projectId).apply { mkdirs() }

    suspend fun saveProject(project: DawProject) = withContext(Dispatchers.IO) {
        val updated = project.copy(updatedAtMillis = System.currentTimeMillis())
        val file = File(projectsDir, "${updated.id}.json")
        file.writeText(projectAdapter.toJson(updated))
    }

    suspend fun saveProjectVersion(project: DawProject, label: String): com.example.model.ProjectVersionSnapshot = withContext(Dispatchers.IO) {
        val snapId = UUID.randomUUID().toString()
        val dir = File(versionsDir, project.id).apply { mkdirs() }
        val now = System.currentTimeMillis()
        val file = File(dir, "${now}_${snapId}.json")
        file.writeText(projectAdapter.toJson(project.copy(updatedAtMillis = now)))
        com.example.model.ProjectVersionSnapshot(id = "${now}_${snapId}", label = label, savedAtMillis = now)
    }

    suspend fun listProjectVersions(projectId: String): List<com.example.model.ProjectVersionSnapshot> = withContext(Dispatchers.IO) {
        val dir = File(versionsDir, projectId)
        if (!dir.exists()) return@withContext emptyList()
        dir.listFiles { f -> f.extension == "json" }
            ?.mapNotNull { f ->
                val ts = f.nameWithoutExtension.substringBefore("_").toLongOrNull() ?: f.lastModified()
                com.example.model.ProjectVersionSnapshot(
                    id = f.nameWithoutExtension,
                    label = "Backup ${java.text.SimpleDateFormat("MMM d HH:mm:ss", java.util.Locale.US).format(java.util.Date(ts))}",
                    savedAtMillis = ts
                )
            }
            ?.sortedByDescending { it.savedAtMillis }
            ?: emptyList()
    }

    suspend fun restoreProjectVersion(projectId: String, versionId: String): DawProject? = withContext(Dispatchers.IO) {
        val file = File(File(versionsDir, projectId), "$versionId.json")
        if (!file.exists()) return@withContext null
        runCatching { projectAdapter.fromJson(file.readText()) }.getOrNull()
    }

    suspend fun saveRecoverySnapshot(project: DawProject) = withContext(Dispatchers.IO) {
        recoveryFile.writeText(projectAdapter.toJson(project))
    }

    suspend fun loadRecoverySnapshot(): DawProject? = withContext(Dispatchers.IO) {
        if (!recoveryFile.exists()) return@withContext null
        runCatching { projectAdapter.fromJson(recoveryFile.readText()) }.getOrNull()
    }

    suspend fun listProjects(): List<ProjectSummary> = withContext(Dispatchers.IO) {
        projectsDir.listFiles { f -> f.extension == "json" }
            ?.mapNotNull { file ->
                runCatching {
                    val p = projectAdapter.fromJson(file.readText()) ?: return@mapNotNull null
                    ProjectSummary(
                        id = p.id,
                        name = p.name,
                        bpm = p.bpm,
                        trackCount = p.tracks.size,
                        updatedAtMillis = p.updatedAtMillis
                    )
                }.getOrNull()
            }
            ?.sortedByDescending { it.updatedAtMillis }
            ?: emptyList()
    }

    suspend fun loadProject(id: String): DawProject? = withContext(Dispatchers.IO) {
        val file = File(projectsDir, "$id.json")
        if (!file.exists()) return@withContext null
        runCatching { projectAdapter.fromJson(file.readText()) }.getOrNull()
    }

    suspend fun deleteProject(id: String) = withContext(Dispatchers.IO) {
        File(projectsDir, "$id.json").delete()
        File(audioAssetsDir, id).deleteRecursively()
        File(versionsDir, id).deleteRecursively()
    }

    suspend fun duplicateProject(id: String): DawProject? = withContext(Dispatchers.IO) {
        val original = loadProject(id) ?: return@withContext null
        val copy = original.copy(
            id = UUID.randomUUID().toString(),
            name = "${original.name} Copy",
            updatedAtMillis = System.currentTimeMillis()
        )
        saveProject(copy)
        copy
    }

    suspend fun exportProjectBundle(project: DawProject, destUri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(destUri)?.use { out ->
                ZipOutputStream(out).use { zip ->
                    zip.putNextEntry(ZipEntry("project.json"))
                    zip.write(projectAdapter.toJson(project).toByteArray())
                    zip.closeEntry()

                    val audioDir = getAudioStorageDir(project.id)
                    audioDir.listFiles()?.forEach { f ->
                        if (f.isFile) {
                            zip.putNextEntry(ZipEntry("audio/${f.name}"))
                            f.inputStream().use { it.copyTo(zip) }
                            zip.closeEntry()
                        }
                    }
                }
            } ?: error("Unable to write project archive")
            "Project exported successfully"
        }
    }

    suspend fun importProjectBundle(srcUri: Uri): Result<DawProject> = withContext(Dispatchers.IO) {
        runCatching {
            var loaded: DawProject? = null
            val newId = UUID.randomUUID().toString()
            val targetAudioDir = getAudioStorageDir(newId)
            context.contentResolver.openInputStream(srcUri)?.use { input ->
                ZipInputStream(input).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        if (entry.name == "project.json") {
                            val json = zip.readBytes().decodeToString()
                            loaded = projectAdapter.fromJson(json)
                        } else if (entry.name.startsWith("audio/") && !entry.isDirectory) {
                            val fname = File(entry.name).name
                            val dest = File(targetAudioDir, fname)
                            dest.outputStream().use { zip.copyTo(it) }
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
            }
            val proj = (loaded ?: error("Invalid project archive")).copy(
                id = newId,
                updatedAtMillis = System.currentTimeMillis()
            )
            saveProject(proj)
            proj
        }
    }

    fun getBuiltInSynthPresets(): List<SynthConfig> = listOf(
        SynthConfig(
            presetName = "Init Studio Lead",
            engineMode = com.example.model.SynthEngineMode.SUBTRACTIVE,
            osc1Waveform = SynthWaveform.SAW,
            osc2Waveform = SynthWaveform.SQUARE,
            osc2Mix = 0.35f,
            unisonVoices = 3,
            detuneCents = 14f,
            cutoffHz = 4200f,
            resonance = 0.25f
        ),
        SynthConfig(
            presetName = "3xOsc Classic Sub",
            engineMode = com.example.model.SynthEngineMode.THREE_X_OSC,
            osc1Waveform = SynthWaveform.SAW,
            osc2Waveform = SynthWaveform.SQUARE,
            osc2Mix = 0.5f,
            osc3Waveform = SynthWaveform.SINE,
            osc3Mix = 0.65f,
            osc3Semitones = -12,
            cutoffHz = 1800f,
            resonance = 0.3f
        ),
        SynthConfig(
            presetName = "Sytrus FM Bell",
            engineMode = com.example.model.SynthEngineMode.FM_SYNTH,
            fmRatio = 3.5f,
            fmIndex = 3.2f,
            attackSec = 0.004f,
            decaySec = 0.9f,
            sustainLevel = 0.25f,
            releaseSec = 0.65f,
            cutoffHz = 9500f
        ),
        SynthConfig(
            presetName = "Serum Morph Wavetable",
            engineMode = com.example.model.SynthEngineMode.WAVETABLE,
            wavetablePos = 0.55f,
            lfoRateHz = 1.6f,
            lfoDepth = 0.45f,
            lfoTarget = LfoTarget.WAVETABLE_POS,
            cutoffHz = 5400f,
            resonance = 0.32f
        ),
        SynthConfig(
            presetName = "Harmor Additive Keys",
            engineMode = com.example.model.SynthEngineMode.ADDITIVE,
            additiveTilt = 0.68f,
            attackSec = 0.01f,
            decaySec = 0.55f,
            sustainLevel = 0.6f,
            cutoffHz = 7200f
        ),
        SynthConfig(
            presetName = "SuperSaw Anthem",
            engineMode = com.example.model.SynthEngineMode.SUBTRACTIVE,
            osc1Waveform = SynthWaveform.SUPERSAW,
            osc2Waveform = SynthWaveform.SAW,
            osc2Mix = 0.55f,
            osc2Octave = 1,
            unisonVoices = 7,
            detuneCents = 24f,
            attackSec = 0.02f,
            decaySec = 0.45f,
            sustainLevel = 0.8f,
            releaseSec = 0.45f,
            cutoffHz = 6500f,
            resonance = 0.2f
        ),
        SynthConfig(
            presetName = "808 Reese Glide Bass",
            engineMode = com.example.model.SynthEngineMode.SUBTRACTIVE,
            osc1Waveform = SynthWaveform.SAW,
            osc2Waveform = SynthWaveform.SQUARE,
            osc2Mix = 0.5f,
            osc2Octave = -1,
            unisonVoices = 4,
            detuneCents = 22f,
            cutoffHz = 620f,
            resonance = 0.45f,
            filterEnvAmount = 0.25f,
            portamentoEnabled = true,
            glideSec = 0.08f
        ),
        SynthConfig(
            presetName = "Lush Nebula Pad",
            engineMode = com.example.model.SynthEngineMode.SUBTRACTIVE,
            osc1Waveform = SynthWaveform.TRIANGLE,
            osc2Waveform = SynthWaveform.SUPERSAW,
            osc2Mix = 0.6f,
            unisonVoices = 5,
            detuneCents = 18f,
            attackSec = 0.35f,
            decaySec = 0.8f,
            sustainLevel = 0.85f,
            releaseSec = 0.9f,
            cutoffHz = 1850f,
            lfoRateHz = 0.4f,
            lfoDepth = 0.35f,
            lfoTarget = LfoTarget.FILTER_CUTOFF,
            layerInstrument = InstrumentType.PADS,
            layerMix = 0.4f
        ),
        SynthConfig(
            presetName = "Granular Cloud Texture",
            engineMode = com.example.model.SynthEngineMode.GRANULAR,
            grainSizeMs = 65f,
            grainScatter = 0.45f,
            attackSec = 0.25f,
            releaseSec = 0.85f,
            cutoffHz = 4800f
        )
    )

    fun loadCustomSynthPresets(): List<SynthConfig> {
        if (!synthPresetsFile.exists()) return emptyList()
        return runCatching { synthPresetsAdapter.fromJson(synthPresetsFile.readText()) }.getOrNull() ?: emptyList()
    }

    fun saveCustomSynthPreset(config: SynthConfig) {
        val current = loadCustomSynthPresets().filterNot { it.presetName == config.presetName }
        synthPresetsFile.writeText(synthPresetsAdapter.toJson(listOf(config) + current))
    }

    fun loadFavoriteSampleIds(): Set<String> {
        if (!favoriteSamplesFile.exists()) return emptySet()
        return runCatching { favoriteSamplesFile.readLines().filter { it.isNotBlank() }.toSet() }.getOrElse { emptySet() }
    }

    fun toggleFavoriteSampleId(id: String): Set<String> {
        val set = loadFavoriteSampleIds().toMutableSet()
        if (!set.add(id)) set.remove(id)
        favoriteSamplesFile.writeText(set.joinToString("\n"))
        return set
    }

    fun getBuiltInSampleLibrary(): List<SampleLibraryItem> {
        val favs = loadFavoriteSampleIds()
        return listOf(
            SampleLibraryItem("s_808_boom", "808 Sub Boom C", "808 & Bass", builtInKey = "808_boom", tags = listOf("sub", "trap", "bass"), isFavorite = "s_808_boom" in favs),
            SampleLibraryItem("s_808_punch", "808 Spinz Punch", "808 & Bass", builtInKey = "808_punch", tags = listOf("808", "punch", "hiphop"), isFavorite = "s_808_punch" in favs),
            SampleLibraryItem("s_kick_tight", "Tight Studio Kick", "Kicks", builtInKey = "kick_tight", tags = listOf("kick", "drum", "punch"), isFavorite = "s_kick_tight" in favs),
            SampleLibraryItem("s_kick_club", "Club 909 Kick", "Kicks", builtInKey = "kick_club", tags = listOf("909", "house", "edm"), isFavorite = "s_kick_club" in favs),
            SampleLibraryItem("s_snare_crisp", "Crisp Trap Snare", "Snares", builtInKey = "snare_crisp", tags = listOf("snare", "trap"), isFavorite = "s_snare_crisp" in favs),
            SampleLibraryItem("s_clap_wide", "Wide Studio Clap", "Snares", builtInKey = "clap_wide", tags = listOf("clap", "club"), isFavorite = "s_clap_wide" in favs),
            SampleLibraryItem("s_hat_closed", "Metallic Closed Hat", "Hi-Hats", builtInKey = "hat_closed", tags = listOf("hat", "hihat"), isFavorite = "s_hat_closed" in favs),
            SampleLibraryItem("s_perc_clave", "Wood Perc / Clave", "Percussion", builtInKey = "perc_clave", tags = listOf("perc", "wood"), isFavorite = "s_perc_clave" in favs),
            SampleLibraryItem("s_piano_c4", "Grand Piano C4 Sample", "Piano", builtInKey = "piano_c4", tags = listOf("piano", "keys", "c4"), isFavorite = "s_piano_c4" in favs),
            SampleLibraryItem("s_loop_house", "124 BPM House Groove", "Audio Loops", bpm = 124f, builtInKey = "loop_house", tags = listOf("loop", "house", "124"), isFavorite = "s_loop_house" in favs),
            SampleLibraryItem("s_loop_trap", "140 BPM Trap Hats Loop", "Audio Loops", bpm = 140f, builtInKey = "loop_trap", tags = listOf("loop", "trap", "140"), isFavorite = "s_loop_trap" in favs)
        )
    }

    fun loadCustomSamples(): List<SampleLibraryItem> {
        if (!customSamplesFile.exists()) return emptyList()
        val favs = loadFavoriteSampleIds()
        return (runCatching { sampleListAdapter.fromJson(customSamplesFile.readText()) }.getOrNull() ?: emptyList())
            .map { it.copy(isFavorite = it.id in favs) }
    }

    fun saveCustomSample(item: SampleLibraryItem) {
        val list = loadCustomSamples().filterNot { it.id == item.id } + item
        customSamplesFile.writeText(sampleListAdapter.toJson(list))
    }

    fun generateBuiltInSamplePcm(key: String, sr: Int): FloatArray {
        val rng = Random(key.hashCode())
        return when (key) {
            "808_boom" -> FloatArray((sr * 0.9f).toInt()) { i ->
                val t = i.toFloat() / sr
                val f = 42f + 95f * exp(-t * 36f)
                tanh(sin(2f * PI.toFloat() * f * t) * 1.5f) * exp(-t * 2.5f)
            }
            "808_punch" -> FloatArray((sr * 0.65f).toInt()) { i ->
                val t = i.toFloat() / sr
                val f = 50f + 130f * exp(-t * 42f)
                tanh(sin(2f * PI.toFloat() * f * t) * 1.8f) * exp(-t * 3.8f)
            }
            "kick_tight" -> FloatArray((sr * 0.35f).toInt()) { i ->
                val t = i.toFloat() / sr
                val f = 48f + 140f * exp(-t * 35f)
                sin(2f * PI.toFloat() * f * t) * exp(-t * 8f)
            }
            "kick_club" -> FloatArray((sr * 0.42f).toInt()) { i ->
                val t = i.toFloat() / sr
                val f = 52f + 160f * exp(-t * 30f)
                tanh((sin(2f * PI.toFloat() * f * t) + if (t < 0.01f) 0.4f else 0f) * 1.4f) * exp(-t * 6.5f)
            }
            "snare_crisp" -> FloatArray((sr * 0.25f).toInt()) { i ->
                val t = i.toFloat() / sr
                val tone = sin(2f * PI.toFloat() * 190f * t) * exp(-t * 18f) * 0.6f
                val noise = (rng.nextFloat() * 2f - 1f) * exp(-t * 14f) * 0.7f
                tanh(tone + noise)
            }
            "clap_wide" -> FloatArray((sr * 0.28f).toInt()) { i ->
                val t = i.toFloat() / sr
                val burst = if (t < 0.03f && ((t * 100f).toInt() % 2 == 0)) 0.9f else exp(-t * 14f)
                (rng.nextFloat() * 2f - 1f) * burst * 0.8f
            }
            "hat_closed" -> FloatArray((sr * 0.09f).toInt()) { i ->
                val t = i.toFloat() / sr
                (rng.nextFloat() * 2f - 1f) * exp(-t * 40f) * 0.6f
            }
            "perc_clave" -> FloatArray((sr * 0.14f).toInt()) { i ->
                val t = i.toFloat() / sr
                sin(2f * PI.toFloat() * 880f * t) * exp(-t * 28f) * 0.7f
            }
            "piano_c4" -> FloatArray((sr * 1.2f).toInt()) { i ->
                val t = i.toFloat() / sr
                val f = 261.63f
                (sin(2f * PI.toFloat() * f * t) * 0.6f + sin(2f * PI.toFloat() * f * 2f * t) * 0.25f) * exp(-t * 2.4f)
            }
            else -> {
                // Rhythmic 2-second loop
                val len = sr * 2
                FloatArray(len) { i ->
                    val t = i.toFloat() / sr
                    val beatPos = (t * 2f) % 1f
                    val kick = sin(2f * PI.toFloat() * (50f + 120f * exp(-beatPos * 25f)) * beatPos) * exp(-beatPos * 9f)
                    val hatPos = (t * 8f) % 1f
                    val hat = (rng.nextFloat() * 2f - 1f) * exp(-hatPos * 35f) * 0.35f
                    tanh((kick * 0.75f + hat) * 1.2f)
                }
            }
        }
    }

    fun createFromTemplate(template: ProjectTemplateType, name: String? = null): DawProject {
        val projectId = UUID.randomUUID().toString()
        val drumTrackId = UUID.randomUUID().toString()
        val leadTrackId = UUID.randomUUID().toString()
        val bassTrackId = UUID.randomUUID().toString()
        val keysTrackId = UUID.randomUUID().toString()
        val vocalTrackId = UUID.randomUUID().toString()
        val pat1Id = UUID.randomUUID().toString()
        val pat2Id = UUID.randomUUID().toString()

        val (drumKit, leadInst, bassInst, keysInst) = when (template) {
            ProjectTemplateType.TRAP_808 -> listOf(DrumKitType.TRAP_808, InstrumentType.SYNTHESIZER, InstrumentType.BASS, InstrumentType.GRAND_PIANO)
            ProjectTemplateType.HOUSE_CLUB -> listOf(DrumKitType.ELECTRO_909, InstrumentType.BRASS, InstrumentType.SYNTH_BASS, InstrumentType.PADS)
            ProjectTemplateType.LOFI_CHILL -> listOf(DrumKitType.LOFI_BOOM, InstrumentType.ACOUSTIC_GUITAR, InstrumentType.ELECTRIC_BASS, InstrumentType.ELECTRIC_PIANO)
            ProjectTemplateType.SYNTHWAVE -> listOf(DrumKitType.ELECTRO_909, InstrumentType.SYNTHESIZER, InstrumentType.SYNTH_BASS, InstrumentType.SYNTH_PIANO)
            ProjectTemplateType.VOCAL_ACOUSTIC -> listOf(DrumKitType.STUDIO_ACOUSTIC, InstrumentType.ACOUSTIC_GUITAR, InstrumentType.ELECTRIC_BASS, InstrumentType.GRAND_PIANO)
            ProjectTemplateType.EMPTY_STUDIO -> listOf(DrumKitType.TRAP_808, InstrumentType.GRAND_PIANO, InstrumentType.BASS, InstrumentType.SYNTHESIZER)
        }

        val kickSteps = List(16) { idx ->
            val on = when (template) {
                ProjectTemplateType.HOUSE_CLUB -> idx % 4 == 0
                ProjectTemplateType.TRAP_808 -> idx == 0 || idx == 6 || idx == 10
                ProjectTemplateType.EMPTY_STUDIO -> false
                else -> idx == 0 || idx == 7 || idx == 10
            }
            DrumStep(active = on, velocity = 0.92f)
        }
        val snareSteps = List(16) { idx ->
            val on = template != ProjectTemplateType.EMPTY_STUDIO && (idx == 4 || idx == 12)
            DrumStep(active = on, velocity = 0.85f)
        }
        val hatSteps = List(16) { idx ->
            val on = when (template) {
                ProjectTemplateType.EMPTY_STUDIO -> false
                ProjectTemplateType.TRAP_808 -> idx % 2 == 0 || idx == 13 || idx == 14 || idx == 15
                else -> idx % 2 == 0
            }
            DrumStep(active = on, velocity = if (idx % 4 == 0) 0.85f else 0.55f)
        }

        val drumLanes = listOf(
            DrumLane(voiceType = DrumVoiceType.KICK, steps = kickSteps),
            DrumLane(voiceType = DrumVoiceType.SUB_808, steps = List(16) { DrumStep(active = template == ProjectTemplateType.TRAP_808 && (it == 0 || it == 10)) }),
            DrumLane(voiceType = DrumVoiceType.SNARE, steps = snareSteps),
            DrumLane(voiceType = DrumVoiceType.CLAP, steps = List(16) { DrumStep(active = template == ProjectTemplateType.HOUSE_CLUB && (it == 4 || it == 12)) }),
            DrumLane(voiceType = DrumVoiceType.CLOSED_HAT, steps = hatSteps),
            DrumLane(voiceType = DrumVoiceType.OPEN_HAT, steps = List(16) { DrumStep(active = template != ProjectTemplateType.EMPTY_STUDIO && it == 14) }),
            DrumLane(voiceType = DrumVoiceType.PERC, steps = List(16) { DrumStep() })
        )

        val keysNotes = if (template == ProjectTemplateType.EMPTY_STUDIO) emptyList() else listOf(
            PianoNote(pitch = 60, startBeat = 0f, durationBeats = 1.5f, velocity = 0.8f),
            PianoNote(pitch = 64, startBeat = 0f, durationBeats = 1.5f, velocity = 0.78f),
            PianoNote(pitch = 67, startBeat = 0f, durationBeats = 1.5f, velocity = 0.78f),
            PianoNote(pitch = 62, startBeat = 2f, durationBeats = 1.5f, velocity = 0.82f),
            PianoNote(pitch = 65, startBeat = 2f, durationBeats = 1.5f, velocity = 0.8f),
            PianoNote(pitch = 69, startBeat = 2f, durationBeats = 1.5f, velocity = 0.8f)
        )

        val bassNotes = if (template == ProjectTemplateType.EMPTY_STUDIO) emptyList() else listOf(
            PianoNote(pitch = 36, startBeat = 0f, durationBeats = 1.5f, velocity = 0.9f),
            PianoNote(pitch = 38, startBeat = 2f, durationBeats = 1.0f, velocity = 0.88f),
            PianoNote(pitch = 43, startBeat = 3f, durationBeats = 0.75f, velocity = 0.85f)
        )

        val pat1 = Pattern(
            id = pat1Id,
            name = "Pattern 1 (Main)",
            stepCount = 16,
            kitType = drumKit as DrumKitType,
            drumLanes = drumLanes,
            notesByTrackId = mapOf(
                keysTrackId to keysNotes,
                bassTrackId to bassNotes
            )
        )
        val pat2 = Pattern(
            id = pat2Id,
            name = "Pattern 2 (Break)",
            stepCount = 16,
            kitType = drumKit,
            drumLanes = defaultDrumLanes(16)
        )

        val tracks = listOf(
            StudioTrack(
                id = drumTrackId,
                name = "Drums Rack",
                type = TrackType.DRUMS,
                colorIndex = 0,
                groupName = "Rhythm",
                instrument = InstrumentType.DRUMS,
                playlistClips = listOf(
                    PlaylistClip(patternId = pat1Id, startBeat = 0f, durationBeats = 4f),
                    PlaylistClip(patternId = pat1Id, startBeat = 4f, durationBeats = 4f),
                    PlaylistClip(patternId = pat1Id, startBeat = 8f, durationBeats = 4f)
                )
            ),
            StudioTrack(
                id = keysTrackId,
                name = (keysInst as InstrumentType).displayName,
                type = TrackType.INSTRUMENT,
                colorIndex = 1,
                groupName = "Harmony",
                instrument = keysInst,
                playlistClips = listOf(
                    PlaylistClip(patternId = pat1Id, startBeat = 0f, durationBeats = 8f)
                )
            ),
            StudioTrack(
                id = bassTrackId,
                name = (bassInst as InstrumentType).displayName,
                type = TrackType.INSTRUMENT,
                colorIndex = 2,
                groupName = "Low End",
                instrument = bassInst,
                playlistClips = listOf(
                    PlaylistClip(patternId = pat1Id, startBeat = 4f, durationBeats = 8f)
                )
            ),
            StudioTrack(
                id = leadTrackId,
                name = (leadInst as InstrumentType).displayName,
                type = TrackType.INSTRUMENT,
                colorIndex = 3,
                groupName = "Melody",
                instrument = leadInst,
                synthConfig = getBuiltInSynthPresets().first()
            ),
            StudioTrack(
                id = vocalTrackId,
                name = "Vocal / Audio Rec",
                type = TrackType.AUDIO,
                colorIndex = 4,
                groupName = "Vocals",
                instrument = InstrumentType.GRAND_PIANO
            )
        )

        val mixerMap = mapOf(
            drumTrackId to MixerChannel(id = drumTrackId, name = "Drums", volume = 0.85f, route = BusRoute.BUS_A),
            keysTrackId to MixerChannel(
                id = keysTrackId, name = "Keys", volume = 0.78f, sendA = 0.25f,
                effects = listOf(EffectSlot(type = EffectType.PARAMETRIC_EQ, enabled = true))
            ),
            bassTrackId to MixerChannel(
                id = bassTrackId, name = "Bass", volume = 0.82f,
                effects = listOf(
                    EffectSlot(
                        type = EffectType.COMPRESSOR,
                        enabled = true,
                        sidechainSourceTrackId = drumTrackId,
                        params = mapOf("thresholdDb" to -18f, "ratio" to 4f, "attackMs" to 8f, "releaseMs" to 110f, "makeupDb" to 1f, "sidechainAmount" to 0.55f)
                    )
                )
            ),
            leadTrackId to MixerChannel(id = leadTrackId, name = "Lead", volume = 0.76f, sendA = 0.2f, sendB = 0.2f),
            vocalTrackId to MixerChannel(
                id = vocalTrackId, name = "Vocals", volume = 0.84f, sendA = 0.3f, route = BusRoute.BUS_B,
                effects = listOf(
                    EffectSlot(type = EffectType.NOISE_GATE, enabled = true),
                    EffectSlot(type = EffectType.COMPRESSOR, enabled = true),
                    EffectSlot(type = EffectType.PITCH_CORRECTION, enabled = false)
                )
            )
        )

        val automation = listOf(
            AutomationLane(
                targetTrackId = keysTrackId,
                target = AutomationTarget.VOLUME,
                points = listOf(
                    AutomationPoint(beat = 0f, value = 0.72f),
                    AutomationPoint(beat = 4f, value = 0.90f),
                    AutomationPoint(beat = 8f, value = 0.78f)
                )
            )
        )

        val markers = listOf(
            SongMarker(name = "Intro", beat = 0f, colorIndex = 1),
            SongMarker(name = "Verse", beat = 4f, colorIndex = 2),
            SongMarker(name = "Hook / Drop", beat = 8f, colorIndex = 0)
        )

        return DawProject(
            id = projectId,
            name = name ?: template.title,
            bpm = template.bpm,
            activePatternId = pat1Id,
            tracks = tracks,
            patterns = listOf(pat1, pat2),
            automationLanes = automation,
            markers = markers,
            mixerChannels = mixerMap
        )
    }
}
