package dev.tiltcontroller.protocol

import dev.tiltcontroller.Control
import dev.tiltcontroller.ControllerState
import dev.tiltcontroller.GamepadInput
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GamepadWireTest {
    @Test
    fun `state matches the Rust wire fixture with an up left diagonal`() {
        val digital = listOf(
            Control.MENU, Control.VIEW, Control.LS_CLICK, Control.RS_CLICK,
            Control.LB, Control.RB, Control.GUIDE, Control.SHARE,
            Control.A, Control.B, Control.X, Control.Y, Control.RT_BUTTON,
        ).associateWith { GamepadInput(1f) }
        val state = ControllerState(
            inputs = digital + mapOf(
                Control.DPAD to GamepadInput(-1f, 1f),
                Control.LS to GamepadInput(-1f, 1f),
                Control.RS to GamepadInput(-.5f, .5f),
                Control.LT_ANALOG to GamepadInput(.5f),
            ),
        )
        val bytes = ByteArray(GamepadWire.STATE_SIZE)
        GamepadWire.writeState(state, 0x1fffe, bytes)
        assertArrayEquals(
            byteArrayOf(1, 1, -2, -1, -11, -9, 0, -128, -1, 127, 0, -64, 0, 64, -128, -1),
            bytes,
        )
    }

    @Test
    fun `driving controls use resolved sticks and the brake presses LT`() {
        val state = ControllerState(calibrated = true, tiltTarget = Control.RS)
            .withInput(Control.LEFT, GamepadInput(1f))
            .withInput(Control.TILT, GamepadInput(1f))
            .withInput(Control.BRAKE, GamepadInput(1f))
            .withInput(Control.DPAD, GamepadInput(1f, -1f))
        val bytes = ByteArray(GamepadWire.STATE_SIZE)
        GamepadWire.writeState(state, 0, bytes)
        assertArrayEquals(
            byteArrayOf(1, 1, 0, 0, 10, 0, 0, -128, 0, 0, -1, 127, 0, 0, -1, 0),
            bytes,
        )
    }

    @Test
    fun `ping pong and rumble retain all bytes and require exact lengths`() {
        val timestamp = 0xf807060504030201uL
        val ping = ByteArray(GamepadWire.TIMESTAMP_SIZE)
        GamepadWire.writePing(timestamp, ping)
        assertArrayEquals(byteArrayOf(2, 1, 1, 2, 3, 4, 5, 6, 7, -8), ping)
        assertNull(GamepadWire.readPong(ping))
        val pongBuffer = ping.copyOf(32).apply { this[0] = 3 }
        assertEquals(timestamp, GamepadWire.readPong(pongBuffer, 10))
        assertNull(GamepadWire.readPong(pongBuffer, 9))
        assertNull(GamepadWire.readPong(pongBuffer, 11))
        assertNull(GamepadWire.readRumble(byteArrayOf(4, 2, -1, -128)))
        assertEquals(GamepadWire.Rumble(255, 128), GamepadWire.readRumble(byteArrayOf(4, 1, -1, -128)))
    }
}
