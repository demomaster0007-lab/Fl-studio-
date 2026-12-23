package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AiDawActionType
import com.example.ai.DawAiService
import com.example.data.ProjectRepository
import com.example.model.MusicalScale
import com.example.model.ProjectTemplateType
import com.example.viewmodel.DawAiProducerDelegate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertTrue("Expected non-blank app_name", appName.isNotBlank())
  }

  @Test
  fun `ai producer json parsing and action execution update project`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = ProjectRepository(context)
    val baseProject = repo.createFromTemplate(ProjectTemplateType.TRAP_808, "Test Beat")

    val json = """
      {
        "reply": "Set 142 BPM trap groove with minor chords.",
        "actions": [
          {"type": "SET_TEMPO", "label": "142 BPM", "bpm": 142.0},
          {"type": "SET_SCALE", "label": "D Minor", "rootNoteName": "D", "scaleName": "NATURAL_MINOR"},
          {"type": "CREATE_DRUM_PATTERN", "label": "Trap 808 Beat", "genreStyle": "Trap Bounce"},
          {"type": "ADD_CHORD_PROGRESSION", "label": "D Minor Chords", "rootNoteName": "D", "scaleName": "NATURAL_MINOR", "barCount": 4},
          {"type": "APPLY_MIXER_PRESET", "label": "Punchy Master", "presetName": "PUNCHY_MASTER"},
          {"type": "ARRANGE_SONG", "label": "Arrange 4 Bars", "barCount": 4}
        ]
      }
    """.trimIndent()

    val parsed = DawAiService.parseProducerJson(json)
    assertEquals(6, parsed.actions.size)
    assertEquals(AiDawActionType.SET_TEMPO, parsed.actions.first().type)

    val result = DawAiProducerDelegate.executeActions(
      project = baseProject,
      selectedTrackId = baseProject.tracks.first().id,
      actions = parsed.actions
    )
    assertEquals(142f, result.project.bpm, 0.1f)
    assertEquals(MusicalScale.NATURAL_MINOR, result.updatedScale)
    assertEquals(2, result.updatedRootMidi)
    assertTrue(result.project.songMode)
    assertTrue(result.project.masterChannel.effects.isNotEmpty())
    assertTrue(result.badges.size >= 5)
  }

  @Test
  fun `audio intel json parsing extracts bpm key and midi notes`() {
    val json = """
      {
        "summary": "Energetic 128 BPM synth loop in A minor.",
        "estimatedBpm": 128.0,
        "musicalKey": "A Minor",
        "scaleName": "NATURAL_MINOR",
        "chordProgression": "Am - F - C - G",
        "detectedInstruments": ["Synth Lead", "Bass", "Drums"],
        "diagnostics": "Clean headroom around -1.2 dBFS.",
        "midiNotes": [
          {"pitch": 57, "startBeat": 0.0, "durationBeats": 1.0, "velocity": 0.85},
          {"pitch": 60, "startBeat": 1.0, "durationBeats": 0.5, "velocity": 0.80}
        ]
      }
    """.trimIndent()

    val parsed = DawAiService.parseAudioIntelJson(json)
    assertEquals(128f, parsed.estimatedBpm, 0.1f)
    assertEquals("A Minor", parsed.musicalKey)
    assertEquals(3, parsed.detectedInstruments.size)
    assertEquals(2, parsed.midiNotes.size)
    assertEquals(57, parsed.midiNotes.first().pitch)
  }
}
