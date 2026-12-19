package dev.tiltcontroller

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GamePresetTest {
    private val racing = GamePreset(
        "BeamNG.drive",
        ControllerProfile(
            mapOf(Control.TILT to null, Control.RT_ANALOG to ControlPosition(.7f, .8f, .6f, 1.7f)),
            Control.RS,
            ControlSettings(rt = Response(3, 72), gameRumble = false, tiltPulse = false),
        ),
    )
    private val fighting = GamePreset("Brawlhalla", ControllerProfile())

    @Test
    fun roundTripPreservesTuningAndNonUniformSizes() {
        assertEquals(racing, decodePreset(racing.encode()))
        assertEquals(fighting, decodePreset(fighting.encode()))
    }

    @Test
    fun namesAreTrimmedUniqueAndCaseInsensitive() {
        val presets = listOf(racing)
        assertFalse(presets.canName(" beamng.DRIVE "))
        assertTrue(presets.canName("beamng.drive", racing))
        assertFalse(presets.canName("  "))
        assertFalse(presets.canName("a\nb"))
        assertFalse(presets.canName("X".repeat(33)))
        assertEquals("PvP", presets.changePreset(null, fighting.copy(name = " PvP ")).last().name)
    }

    @Test
    fun independentCopiesSurviveRenameUpdateAndDelete() {
        val initial = listOf(racing, fighting)
        val renamed = racing.copy(name = "Driving")
        val presets = initial.changePreset(racing, renamed)
        assertEquals(listOf(fighting, renamed), presets)
        val updated = renamed.copy(profile = fighting.profile)
        assertEquals(listOf(fighting, updated), presets.changePreset(renamed, updated))
        assertEquals(listOf(fighting), presets.changePreset(renamed, null))
        assertEquals(racing, initial.first())
    }

    @Test
    fun malformedRecordsDoNotPreventRestoringOthers() {
        assertNull(decodePreset("unknown"))
        assertNull(decodePreset(racing.encode().replace("\nRS\n", "\nA\n")))
        assertEquals(listOf(racing), listOf("", racing.encode()).mapNotNull(::decodePreset))
    }
}
