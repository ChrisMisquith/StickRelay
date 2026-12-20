package dev.tiltcontroller

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ControllerTest {
    @Test
    fun `players can place and resize across either camera edge but not another button`() {
        for (side in listOf(0f, 1f)) {
            val camera = ControlBounds(850f * side, 175f, 50f, 50f)
            val size = ControlSize(100f, 100f, 900f, 400f)
            val center = ControlPosition(side, .5f)
            val layout = mapOf(Control.A to center)
            assertTrue(layout.canPlace(Control.A, center) { size })
            assertEquals(ControlBounds(800f * side, 150f, 100f, 100f), size.bounds(center))
            val resized = requireNotNull(layout.resize(Control.A, 1.2f) { size })
            val position = requireNotNull(resized[Control.A])
            assertTrue(size.scaled(position).bounds(position).overlaps(camera))
            assertFalse(resized.canPlace(Control.B, center) { size })
        }
    }

    @Test
    fun `toolbar avoids a centered top notch`() {
        val notch = ControlBounds(425f, 0f, 50f, 35f)
        val toolbar = ControlSize(166f, 48f, 900f, 400f)
        val bounds = requireNotNull(editButtonBounds(emptyMap(), toolbar, listOf(notch)) { toolbar })
        assertFalse(bounds.overlaps(notch))
        assertEquals(0f, bounds.y, 0f)
    }

    @Test
    fun `older saved sizes and the new phone and tablet extremes load intact`() {
        fun size(control: Control) = controlSize(control, 1000f, 650f, 1f)
        val initial = mapOf(Control.A to size(Control.A).atCenter(500f, 325f))
        val small = requireNotNull(initial.resize(Control.A, MIN_CONTROL_SCALE, ::size))
        val large = requireNotNull(small.resize(Control.A, MAX_CONTROL_SCALE, ::size))

        assertEquals(.4f, requireNotNull(small[Control.A]).scale, 0f)
        assertEquals(2.6f, requireNotNull(large[Control.A]).scale, 0f)
        assertEquals(small, decodeLayout(encodeLayout(small)))
        assertEquals(large, decodeLayout(encodeLayout(large)))
        assertEquals(ControlPosition(.2f, .3f, .7f), decodeLayout("A:0.2:0.3:0.7")[Control.A])
    }

    @Test
    fun `a neighboring button can occupy the D-pad's former margin`() {
        fun size(control: Control) = controlSize(control, 820f, 360f, 1f)
        val pad = size(Control.DPAD)
        val stick = size(Control.LS)
        val center = pad.atCenter(410f, 180f)
        val layout = mapOf(Control.DPAD to center)
        val button = size(Control.A).atCenter(479f, 180f)

        assertEquals(stick.width * .76f, pad.width, .01f)
        assertTrue(layout.canPlace(Control.A, button, ::size))
        assertTrue(stick.bounds(stick.atCenter(410f, 180f)).overlaps(size(Control.A).bounds(button)))
    }

    @Test
    fun `both stick axes work and releasing one input leaves the others active`() {
        val state = ControllerState().withInput(Control.LS, stickInput(.54f, .72f))
            .withInput(Control.RS, stickInput(-.6f, -.8f))
            .withInput(Control.RT_ANALOG, GamepadInput(.5f))
            .withInput(Control.A, GamepadInput(1f))

        assertTrue(state[Control.LS].let { it.x > 0 && it.y > 0 })
        assertTrue(state[Control.RS].let { it.x < 0 && it.y < 0 })
        assertEquals(Neutral, state.withInput(Control.LS, Neutral)[Control.LS])
        assertEquals(GamepadInput(.5f), state.withInput(Control.LS, Neutral)[Control.RT_ANALOG])
        assertEquals(ControllerState(), state.releaseAll())
    }

    @Test
    fun `sticks center, dpad supports diagonals, and triggers clamp`() {
        assertEquals(Neutral, stickInput(.02f, .02f))
        assertEquals(GamepadInput(.6f, .8f), stickInput(3f, 4f))
        assertEquals(GamepadInput(-1f, 1f), dpadInput(-.5f, .5f))
        assertEquals(Neutral, dpadInput(.2f, .2f))
        assertEquals(1f, pedalAt(-.4f), 0f)
        assertEquals(.5f, pedalAt(.5f, Response(0, 100)), 0f)
        assertEquals(.5625f, pedalAt(.5f), 0f)
        assertEquals(0f, pedalAt(1.4f), 0f)
    }

    @Test
    fun `replacing a trigger preserves the other controls and layout round trips`() {
        val position = ControlPosition(.3f, .2f)
        val layout = (XboxLayout - Control.B).place(Control.LT_BUTTON, position)
        assertFalse(Control.LT_ANALOG in layout)
        assertFalse(Control.B in layout)
        assertTrue(Control.RT_ANALOG in layout)
        assertEquals(position, layout[Control.LT_BUTTON])
        assertEquals(layout, decodeLayout(encodeLayout(layout)))
        assertTrue(decodeLayout(encodeLayout(emptyMap())).isEmpty())
    }

    @Test
    fun `the full default layout fits different device shapes without collisions`() {
        for ((width, height) in listOf(820f to 300f, 900f to 510f, 326f to 572f)) {
            fun size(control: Control) = controlSize(control, width, height, 1f)
            for (control in XboxLayout.keys) {
                assertTrue("$control overlaps at ${width}x$height", XboxLayout.canPlace(control, size(control).default(control), ::size))
            }
        }
    }

    @Test
    fun `a saved control can use the top center and the edit label moves around it`() {
        fun size(control: Control) = controlSize(control, 820f, 360f, 1f)
        val anchor = size(Control.GUIDE).atCenter(410f, 8f)
        assertEquals(0f, anchor.y, 0f)
        assertTrue(XboxLayout.canPlace(Control.GUIDE, anchor, ::size))
        val layout = decodeLayout(encodeLayout(XboxLayout.place(Control.GUIDE, anchor)))
        val controlBounds = size(Control.GUIDE).bounds(requireNotNull(layout[Control.GUIDE]))
        val edit = requireNotNull(editButtonBounds(layout, ControlSize(112f, 48f, 820f, 360f), sizeOf = ::size))
        assertFalse(edit == ControlBounds(354f, 0f, 112f, 48f))
        assertFalse(edit.overlaps(controlBounds))
        assertEquals(anchor, layout[Control.GUIDE])
    }

    @Test
    fun `the edit label prefers top center and can yield to a full canvas`() {
        fun size(control: Control) = controlSize(control, 820f, 360f, 1f)
        val button = ControlSize(112f, 48f, 820f, 360f)
        val edit = requireNotNull(editButtonBounds(XboxLayout, button, sizeOf = ::size))
        assertEquals(ControlBounds(354f, 0f, 112f, 48f), edit)
        for (control in XboxLayout.keys) {
            assertFalse(edit.overlaps(size(control).bounds(size(control).default(control))))
        }
        val full = ControlSize(820f, 360f, 820f, 360f)
        assertEquals(null, editButtonBounds(mapOf(Control.A to null), button) { full })
    }

    @Test
    fun `drops clamp to canvas and cannot land on other controls`() {
        val size = controlSize(Control.A, 800f, 320f, 1f)
        assertEquals(ControlPosition(0f, 1f), size.atCenter(-300f, 999f))
        fun controlViewport(control: Control) = controlSize(control, 800f, 320f, 1f)
        val occupied = ControlPosition(0f, 0f)
        assertFalse(mapOf(Control.B to occupied).canPlace(Control.A, occupied, ::controlViewport))
        assertTrue(mapOf(Control.LT_ANALOG to occupied).canPlace(Control.LT_BUTTON, occupied, ::controlViewport))
    }

    @Test
    fun `resize keeps the control centered, rejects collisions, and persists the new scale`() {
        fun size(control: Control) = controlSize(control, 800f, 300f, 1f)
        val original = size(Control.A).atCenter(250f, 150f)
        val layout = mapOf(Control.A to original)
        val resized = requireNotNull(layout.resize(Control.A, 1.4f, ::size))
        val position = requireNotNull(resized[Control.A])
        val bounds = size(Control.A).scaled(position.scale).bounds(position)
        assertEquals(250f, bounds.x + bounds.width / 2, .01f)
        assertEquals(150f, bounds.y + bounds.height / 2, .01f)
        assertEquals(1.4f, position.scale, 0f)
        assertEquals(resized, decodeLayout(encodeLayout(resized)))
        assertEquals(1f, decodeLayout("A:0.1:0.5")[Control.A]?.scale)

        val occupied = layout + (Control.B to size(Control.B).atCenter(302f, 150f))
        assertEquals(null, occupied.resize(Control.A, 1.6f, ::size))
    }

    @Test
    fun `tilt drives the target analog stick while manual touch overrides it cleanly`() {
        val tilted = ControllerState(calibrated = true, tiltTarget = Control.LS)
            .withInput(Control.TILT, GamepadInput(.6f))
        assertEquals(GamepadInput(.6f, 0f), tilted[Control.LS])
        assertTrue(tilted.isTiltControlling(Control.LS))
        assertEquals(Neutral, tilted[Control.RS])

        val heldCenter = tilted.withInput(Control.LS, Neutral, touching = true)
        assertEquals(Neutral, heldCenter[Control.LS])
        assertFalse(heldCenter.isTiltControlling(Control.LS))

        val manual = heldCenter.withInput(Control.LS, stickInput(-.6f, .8f), touching = true)
        assertEquals(stickInput(-.6f, .8f), manual[Control.LS])
        assertFalse(manual.isTiltControlling(Control.LS))

        val released = manual.withInput(Control.LS, Neutral, touching = false)
        assertEquals(GamepadInput(.6f, 0f), released[Control.LS])
        assertTrue(released.isTiltControlling(Control.LS))

        val rightTarget = released.copy(tiltTarget = Control.RS)
        assertEquals(Neutral, rightTarget[Control.LS])
        assertEquals(GamepadInput(.6f, 0f), rightTarget[Control.RS])
        assertTrue(rightTarget.isTiltControlling(Control.RS))

        assertEquals(ControllerState(tiltTarget = Control.RS), rightTarget.copy(calibrated = false).releaseAll())
    }

    @Test
    fun `compact tilt control fits the xbox layout without colliding with controls or edit label`() {
        for ((width, height) in listOf(820f to 300f, 900f to 510f, 326f to 572f)) {
            fun size(control: Control) = controlSize(control, width, height, 1f)
            val tiltSize = size(Control.TILT)
            assertTrue(tiltSize.width == 112f && tiltSize.height == 48f)
            assertTrue("TILT overlaps XboxLayout at ${width}x$height", XboxLayout.canPlace(Control.TILT, tiltSize.default(Control.TILT), ::size))

            val withTilt = XboxLayout + (Control.TILT to null)
            val edit = requireNotNull(editButtonBounds(withTilt, ControlSize(112f, 48f, width, height), sizeOf = ::size))
            assertFalse(edit.overlaps(tiltSize.bounds(tiltSize.default(Control.TILT))))
        }
    }

    @Test
    fun `independent width and height resize persists and preserves older saved formats`() {
        fun size(control: Control) = controlSize(control, 900f, 500f, 1f)
        val initial = mapOf(Control.LB to size(Control.LB).atCenter(450f, 250f))
        val stretched = requireNotNull(initial.resize(Control.LB, 1.8f, .7f, ::size))
        val position = requireNotNull(stretched[Control.LB])
        assertEquals(1.8f, position.widthScale, 0f)
        assertEquals(.7f, position.heightScale, 0f)
        assertFalse(position.isUniform)

        val bounds = size(Control.LB).scaled(position).bounds(position)
        assertEquals(450f, bounds.x + bounds.width / 2f, .01f)
        assertEquals(250f, bounds.y + bounds.height / 2f, .01f)
        assertEquals(stretched, decodeLayout(encodeLayout(stretched)))

        assertEquals(ControlPosition(.2f, .3f, 1.4f, 1.4f), decodeLayout("LB:0.2:0.3:1.4:9.9")[Control.LB])
        assertEquals(ControlPosition(.2f, .3f, .7f, .7f), decodeLayout("LB:0.2:0.3:0.7")[Control.LB])
        assertEquals(ControlPosition(.2f, .3f, 1f, 1f), decodeLayout("LB:0.2:0.3")[Control.LB])
        assertEquals("LB:0.2:0.3:0.7", encodeLayout(mapOf(Control.LB to ControlPosition(.2f, .3f, .7f))))
    }

    @Test
    fun `handle resizing pins the opposite edge, honors aspect lock, and detects collisions`() {
        fun size(control: Control) = controlSize(control, 800f, 400f, 1f)
        val base = size(Control.LB)
        val start = base.atCenter(200f, 200f)
        val startBounds = base.scaled(start).bounds(start)
        val layout = mapOf(Control.LB to start)

        val wider = requireNotNull(layout.resizeFromHandle(Control.LB, start, ResizeHandle.RIGHT, 54f, 0f, lockAspect = false, sizeOf = ::size))
        assertTrue(wider.valid)
        val widerBounds = base.scaled(wider.position).bounds(wider.position)
        assertEquals(startBounds.x, widerBounds.x, .01f)
        assertEquals(startBounds.height, widerBounds.height, .01f)
        assertEquals(2f, wider.position.widthScale, .01f)
        assertEquals(1f, wider.position.heightScale, 0f)

        val taller = requireNotNull(layout.resizeFromHandle(Control.LB, start, ResizeHandle.TOP, 0f, -27f, lockAspect = false, sizeOf = ::size))
        assertTrue(taller.valid)
        val tallerBounds = base.scaled(taller.position).bounds(taller.position)
        assertEquals(startBounds.y + startBounds.height, tallerBounds.y + tallerBounds.height, .01f)
        assertEquals(startBounds.width, tallerBounds.width, .01f)
        assertEquals(1.5f, taller.position.heightScale, .01f)

        val locked = requireNotNull(layout.resizeFromHandle(Control.LB, start, ResizeHandle.BOTTOM_RIGHT, 27f, 5f, lockAspect = true, sizeOf = ::size))
        assertTrue(locked.valid)
        assertEquals(locked.position.widthScale, locked.position.heightScale, .01f)
        val lockedBounds = base.scaled(locked.position).bounds(locked.position)
        assertEquals(startBounds.x, lockedBounds.x, .01f)
        assertEquals(startBounds.y, lockedBounds.y, .01f)

        val blockedLayout = layout + (Control.B to size(Control.B).atCenter(275f, 200f))
        val blocked = requireNotNull(blockedLayout.resizeFromHandle(Control.LB, start, ResizeHandle.RIGHT, 40f, 0f, lockAspect = false, sizeOf = ::size))
        assertFalse(blocked.valid)

        val (pw, ph) = proportionalSize(ControlPosition(.5f, .5f, 1.2f, .8f), requestedWidthScale = 2.6f)
        assertEquals(2.6f, pw, .01f)
        assertEquals(1.733f, ph, .01f)
    }

    @Test
    fun `shrinking one axis resolves overlap without rejecting the resize`() {
        fun size(control: Control) = controlSize(control, 800f, 400f, 1f)
        val start = ControlPosition(.5f, .5f, 1.6f, 1.6f)
        val neighbor = size(Control.B).atCenter(460f, 200f)
        val layout = mapOf(Control.LB to start, Control.B to neighbor)
        val shrunk = requireNotNull(layout.resize(Control.LB, 1f, 1.6f, ::size))
        assertEquals(1f, requireNotNull(shrunk[Control.LB]).widthScale, 0f)
        assertEquals(1.6f, requireNotNull(shrunk[Control.LB]).heightScale, 0f)
    }

    @Test
    fun squareControlsStayUniformAcrossLoadingSlidersAndHandles() {
        fun size(control: Control) = controlSize(control, 800f, 360f, 1f)
        for (control in listOf(Control.LS, Control.RS, Control.WHEEL, Control.DPAD, Control.A, Control.B, Control.X, Control.Y)) {
            val layout = decodeLayout("${control.name}:0.5:0.5:1.4:0.8")
            val start = requireNotNull(layout[control])
            assertEquals(ControlPosition(.5f, .5f, .8f), start)
            val resized = layout.resize(control, 1.2f, .8f, ::size)!!
            assertEquals(1.2f, resized[control]!!.heightScale)
            for (handle in ResizeHandle.entries) {
                val result = layout.resizeFromHandle(control, start, handle, 20f, 10f, false, ::size)!!
                assertTrue(result.position.isUniform)
            }
            val large = size(control).scaled(MAX_CONTROL_SCALE)
            assertEquals(large.width, large.height)
        }
    }
}
