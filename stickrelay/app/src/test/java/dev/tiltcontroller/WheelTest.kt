package dev.tiltcontroller

import org.junit.Assert.*
import org.junit.Test

class WheelTest {
    @Test fun travelWrapAndHub() {
        for (travel in listOf(180, 270, 360)) {
            val wheel = WheelGesture(travel)
            assertEquals(Neutral, wheel.move(0f, -.5f))
            assertEquals(180f / travel, wheel.move(.5f, 0f).x, .0001f)
            assertEquals(1f, wheel.move(0f, .5f).x, .0001f)
            assertEquals(1f, wheel.move(0f, 0f).x)
            assertEquals(1f, wheel.move(-.5f, .01f).x)
            assertEquals(1f, wheel.move(-.5f, -.01f).x)
            assertTrue(wheel.move(-.5f, .01f).x < 1f)
        }
    }

    @Test fun wheelOverridesTiltUntilReleased() {
        val state = ControllerState(calibrated = true)
            .withInput(Control.TILT, GamepadInput(.5f))
            .withInput(Control.WHEEL, Neutral, true)
        assertEquals(Neutral, state[Control.LS])
        assertEquals(.5f, state.withInput(Control.WHEEL, Neutral)[Control.LS].x)
        val turned = state.withInput(Control.WHEEL, GamepadInput(-1f), true)
        assertEquals(-1f, turned[Control.LS].x)
        assertEquals(Neutral, turned[Control.RS])
        assertEquals(Neutral, turned.releaseAll()[Control.LS])
    }

    @Test fun wheelSettingsRoundTripAndDefaults() {
        assertEquals(270, ControlSettings().wheelDegrees)
        assertEquals(Control.LS, decodeSettings("wheelTarget=A").wheelTarget)
        assertEquals(270, decodeSettings("wheel=900").wheelDegrees)
        assertEquals(180, decodeSettings("wheel=180").wheelDegrees)
        val settings = ControlSettings(wheelDegrees = 360, wheelTarget = Control.RS)
        assertEquals(settings, decodeSettings(encodeSettings(settings)))
    }

    @Test fun wheelOnlyDrivesSelectedStick() {
        for (target in listOf(Control.LS, Control.RS)) {
            val other = if (target == Control.LS) Control.RS else Control.LS
            val camera = GamepadInput(.3f, -.6f)
            val state = ControllerState(wheelTarget = target).withInput(other, camera, true)
                .withInput(Control.WHEEL, GamepadInput(.8f), true)
            assertEquals(GamepadInput(.8f), state[target])
            assertEquals(camera, state[other])
        }
    }

    @Test fun settingsAndTiltMinimumSurviveLoading() {
        val settings = ControlSettings(wheelDegrees = 270)
        assertEquals(settings, decodeSettings(encodeSettings(settings)))
        val layout = decodeLayout("WHEEL|TILT:0.5:0.5:0.4")
        assertEquals(1f, layout[Control.TILT]!!.scale)
        assertTrue(Control.WHEEL in layout)
    }

    @Test fun minimumAppliesToSlidersAndHandles() {
        fun size(control: Control) = controlSize(control, 820f, 360f, 1f)
        val control = Control.TILT
        val initial = ControlPosition(.5f, .5f, 1.5f)
        val layout: ControlLayout = mapOf(control to initial)
        assertEquals(1f, layout.resize(control, .4f, ::size)!![control]!!.scale)
        val result = layout.resizeFromHandle(control, initial, ResizeHandle.BOTTOM_RIGHT,
            -300f, -300f, false, ::size)!!
        assertEquals(1f, result.position.widthScale)
        assertEquals(1f, result.position.heightScale)
    }

    @Test fun sliderKeepsItsOwnTargetAndReleasesToTilt() {
        assertEquals(Control.LS, decodeSettings("wheelTarget=RS").sliderTarget)
        val settings = ControlSettings(sliderTarget = Control.RS)
        assertEquals(settings, decodeSettings(encodeSettings(settings)))
        val state = ControllerState(calibrated = true, tiltTarget = Control.RS, sliderTarget = Control.RS)
            .withInput(Control.TILT, GamepadInput(.5f))
            .withInput(Control.WHEEL, GamepadInput(.8f), true)
            .withInput(Control.STEERING, GamepadInput(-.3f), true)
        assertEquals(.8f, state[Control.LS].x)
        assertEquals(-.3f, state[Control.RS].x)
        assertEquals(Neutral, state.withInput(Control.STEERING, Neutral, true)[Control.RS])
        assertEquals(.5f, state.withInput(Control.STEERING, Neutral)[Control.RS].x)
    }
}
