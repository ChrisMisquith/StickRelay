package dev.tiltcontroller.protocol

import dev.tiltcontroller.Control
import dev.tiltcontroller.ControllerState
import kotlin.math.roundToInt

internal object GamepadWire {
    const val STATE_SIZE = 16
    const val TIMESTAMP_SIZE = 10
    const val RUMBLE_SIZE = 4
    const val PAIR_SIZE = TIMESTAMP_SIZE + 4

    private const val VERSION: Byte = 1
    private const val STATE: Byte = 0x01
    private const val PING: Byte = 0x02
    private const val PONG: Byte = 0x03
    private const val RUMBLE: Byte = 0x04

    private const val PAIR: Byte = 0x05
    private const val WRONG_PIN: Byte = 0x06
    private const val DISCOVER: Byte = 0x07
    private const val BUSY: Byte = 0x08

    enum class Reply { ACCEPTED, WRONG_PIN, BUSY }

    data class Rumble(val largeMotor: Int, val smallMotor: Int)

    fun writeState(state: ControllerState, sequence: Int, bytes: ByteArray) {
        require(bytes.size == STATE_SIZE)
        // ControllerState resolves tilt, digital steering and manual stick precedence.
        val left = state[Control.LS]
        val right = state[Control.RS]
        bytes[0] = STATE
        bytes[1] = VERSION
        write16(bytes, 2, sequence)
        write16(bytes, 4, buttonBits(state))
        write16(bytes, 6, axis(left.x))
        write16(bytes, 8, axis(left.y))
        write16(bytes, 10, axis(right.x))
        write16(bytes, 12, axis(right.y))
        bytes[14] = trigger(
            maxOf(state[Control.LT_ANALOG].x, state[Control.LT_BUTTON].x, state[Control.BRAKE].x),
        )
        bytes[15] = trigger(maxOf(state[Control.RT_ANALOG].x, state[Control.RT_BUTTON].x))
    }

    fun discreteInputs(state: ControllerState): Int =
        buttonBits(state) or button(state, Control.LT_BUTTON, 0x10000) or
            button(state, Control.RT_BUTTON, 0x20000) or button(state, Control.BRAKE, 0x40000) or
            button(state, Control.LEFT, 0x80000) or button(state, Control.RIGHT, 0x100000)

    private fun buttonBits(state: ControllerState): Int {
        val dpad = state[Control.DPAD]
        val dpadButtons = when {
            dpad.y > 0f -> 0x0001
            dpad.y < 0f -> 0x0002
            else -> 0
        } or when {
            dpad.x < 0f -> 0x0004
            dpad.x > 0f -> 0x0008
            else -> 0
        }
        return dpadButtons or
            button(state, Control.MENU, 0x0010) or button(state, Control.VIEW, 0x0020) or
            button(state, Control.LS_CLICK, 0x0040) or button(state, Control.RS_CLICK, 0x0080) or
            button(state, Control.LB, 0x0100) or button(state, Control.RB, 0x0200) or
            button(state, Control.GUIDE, 0x0400) or
            button(state, Control.A, 0x1000) or button(state, Control.B, 0x2000) or
            button(state, Control.X, 0x4000) or button(state, Control.Y, 0x8000)
    }

    fun writePing(timestampUs: ULong, bytes: ByteArray) {
        require(bytes.size == TIMESTAMP_SIZE)
        writeHeader(PING, timestampUs, bytes)
    }

    fun writeDiscovery(nonce: ULong, bytes: ByteArray) {
        require(bytes.size == TIMESTAMP_SIZE)
        writeHeader(DISCOVER, nonce, bytes)
    }

    fun writePairing(nonce: ULong, pin: Int, bytes: ByteArray) {
        require(bytes.size == PAIR_SIZE)
        writeHeader(PAIR, nonce, bytes)
        for (i in 0 until 4) bytes[TIMESTAMP_SIZE + i] = (pin ushr (8 * i)).toByte()
    }

    private fun writeHeader(kind: Byte, nonce: ULong, bytes: ByteArray) {
        bytes[0] = kind
        bytes[1] = VERSION
        for (i in 0 until 8) bytes[2 + i] = (nonce shr (8 * i)).toByte()
    }

    // Reject delayed replies without modifying the receive buffer or boxing a timestamp.
    fun reply(bytes: ByteArray, length: Int, nonce: ULong): Reply? {
        if (length != TIMESTAMP_SIZE || bytes.size < length || bytes[1] != VERSION) return null
        for (i in 0 until 8) {
            if (bytes[2 + i] != (nonce shr (8 * i)).toByte()) return null
        }
        return when (bytes[0]) {
            PONG -> Reply.ACCEPTED
            WRONG_PIN -> Reply.WRONG_PIN
            BUSY -> Reply.BUSY
            else -> null
        }
    }

    fun readRumble(bytes: ByteArray, length: Int = bytes.size): Rumble? {
        if (length != RUMBLE_SIZE || bytes.size < length || bytes[0] != RUMBLE || bytes[1] != VERSION) return null
        return Rumble(bytes[2].toUByte().toInt(), bytes[3].toUByte().toInt())
    }

    private fun button(state: ControllerState, control: Control, mask: Int): Int =
        if (state[control].x > 0f) mask else 0

    private fun axis(value: Float): Int =
        (value.coerceIn(-1f, 1f) * if (value < 0f) 32768f else 32767f).roundToInt()

    private fun trigger(value: Float): Byte = (value.coerceIn(0f, 1f) * 255f).roundToInt().toByte()

    private fun write16(bytes: ByteArray, index: Int, value: Int) {
        bytes[index] = value.toByte()
        bytes[index + 1] = (value shr 8).toByte()
    }
}
