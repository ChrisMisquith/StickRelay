package dev.tiltcontroller

import kotlin.math.abs
import kotlin.math.atan2

internal class TiltSteering {
    private var current: FloatArray? = null
    private var center: FloatArray? = null

    val calibrated: Boolean get() = center != null

    fun update(rotation: FloatArray, response: Response = TiltResponse): Float {
        val latest = current ?: FloatArray(9).also { current = it }
        rotation.copyInto(latest)
        val reference = center ?: return 0f

        // Columns are the screen axes expressed in world coordinates. Projecting the
        // latest axes onto the calibrated axes gives the relative rotation.
        val xx = dotColumns(reference, 0, latest, 0)
        val xy = dotColumns(reference, 0, latest, 1)
        val yx = dotColumns(reference, 1, latest, 0)
        val yy = dotColumns(reference, 1, latest, 1)
        val clockwiseDegrees = -Math.toDegrees(atan2(yx - xy, xx + yy).toDouble()).toFloat()
        val magnitude = response.apply(abs(clockwiseDegrees))
        return if (clockwiseDegrees < 0f && magnitude > 0f) -magnitude else magnitude
    }

    fun calibrate() {
        center = current?.copyOf()
    }

    fun clearCalibration() {
        center = null
    }

    fun reset() {
        current = null
        center = null
    }

    private fun dotColumns(first: FloatArray, a: Int, second: FloatArray, b: Int): Float =
        first[a] * second[b] + first[a + 3] * second[b + 3] + first[a + 6] * second[b + 6]
}

// Relative rotation lets a thumb grab anywhere on the rim without snapping the stick.
internal class WheelGesture(degrees: Int) {
    private val limit = Math.toRadians(degrees / 2.0)
    private var angle = 0.0
    private var previous: Double? = null

    fun move(x: Float, y: Float): GamepadInput {
        // Passing through the hub would otherwise introduce a sudden half-turn.
        val next = if (x * x + y * y < .01f) null else kotlin.math.atan2(y.toDouble(), x.toDouble())
        val start = previous
        previous = next
        if (start != null && next != null) {
            val delta = Math.IEEEremainder(next - start, 2 * Math.PI)
            angle = (angle + delta).coerceIn(-limit, limit)
        }
        return GamepadInput((angle / limit).toFloat())
    }
}
