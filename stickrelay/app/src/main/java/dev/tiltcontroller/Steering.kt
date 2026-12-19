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
