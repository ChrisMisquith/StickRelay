package dev.tiltcontroller

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlSettingsTest {
    @Test
    fun `steering targets decode independently and unknown values default to LS`() {
        val settings = decodeSettings("wheelTarget=RS;sliderTarget=invalid")
        assertEquals(Control.RS, settings.wheelTarget)
        assertEquals(Control.LS, settings.sliderTarget)
        assertEquals(Control.LS, decodeStickTarget(null))
        assertEquals(Control.LS, decodeStickTarget("LS"))
    }

    @Test
    fun `default pedal outputs follow travel from the bottom`() {
        for ((travel, expected) in listOf(0 to 0f, 5 to 0f, 25 to .25f, 45 to .5f, 65 to .75f, 85 to 1f, 100 to 1f)) {
            assertEquals(expected, pedalAt((100 - travel) / 100f), .00001f)
        }
        assertEquals(1f, pedalAt(.15f), 0f)
        assertEquals(0f, pedalAt(.95f), 0f)
    }

    @Test
    fun `saturation preserves direction and independent axes`() {
        val settings = ControlSettings()
            .withResponse(Control.LS, Response(10, 70))
            .withResponse(Control.LT_ANALOG, Response(0, 60))
        assertEquals(Neutral, stickInput(.06f, .08f, settings.ls))
        assertEquals(Neutral, stickInput(0f, 0f, Response(0, 100)))
        val diagonal = stickInput(.48f, -.64f, settings.ls)
        assertEquals(.6f, diagonal.x, .0001f)
        assertEquals(-.8f, diagonal.y, .0001f)
        assertEquals(StickResponse, settings.rs)
        assertEquals(1f, pedalAt(.4f, settings.lt), 0f)
        assertTrue(pedalAt(.4f, settings.rt) < 1f)
    }

    @Test
    fun `independent pulses ignore jitter and rearm after release`() {
        val lt = FullPressurePulse()
        val rt = FullPressurePulse()
        assertTrue(lt.update(1f))
        assertFalse(lt.update(.99f))
        assertFalse(lt.update(1f))
        assertTrue(rt.update(1f))
        assertFalse(lt.update(0f))
        assertTrue(lt.update(1f))
    }

    @Test
    fun `settings round trip and malformed values fall back individually`() {
        val settings = ControlSettings(
            Response(0, 50), Response(40, 100), Response(17, 87), Response(0, 100), Response(10, 90),
            tapToCenter = false, highlightFull = false, ltPulse = false, rtPulse = false,
            tiltPulse = false, gameRumble = false, pulseMs = 60, pulseStrength = 5,
        )
        assertEquals(settings, decodeSettings(encodeSettings(settings)))
        assertEquals(ControlSettings(), decodeSettings(null))
        assertEquals(ControlSettings(rtPulse = false), decodeSettings("lt=99,2;tilt=x;ms=-1;rtPulse=false"))
    }

    @Test
    fun `resized touch surfaces preserve response and direction`() {
        val settings = ControlSettings(rt = Response(10, 70))
        assertEquals(1f, Control.RT_ANALOG.inputAt(20f, 60f, 40, 200, settings).x, 0f)
        assertEquals(.5f, Control.RT_ANALOG.inputAt(5f, 60f, 20, 100, settings).x, .001f)
        assertEquals(Neutral, Control.LS.inputAt(100f, 50f, 200, 100, settings))
        assertEquals(GamepadInput(1f), Control.LS.inputAt(180f, 50f, 200, 100, settings))
        assertEquals(GamepadInput(1f, 1f), Control.DPAD.inputAt(99f, 1f, 100, 100, settings))
    }
}
