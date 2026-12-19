package dev.tiltcontroller

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class SteeringTest {
    @Test
    fun `wheel direction follows the screen even when held at an incline`() {
        val steering = TiltSteering()
        steering.update(orientation(55.0, 0.0))
        steering.calibrate()

        assertEquals(0.5f, steering.update(orientation(55.0, 18.5)), 0.0001f)
        assertEquals(-0.5f, steering.update(orientation(55.0, -18.5)), 0.0001f)
    }

    @Test
    fun `small movement stays neutral and large movement saturates`() {
        val steering = TiltSteering()
        steering.update(orientation(0.0, 10.0))
        steering.calibrate()

        assertEquals(0f, steering.update(orientation(0.0, 11.0)), 0f)
        assertEquals(1f, steering.update(orientation(0.0, 80.0)), 0f)
        assertEquals(-1f, steering.update(orientation(0.0, -80.0)), 0f)
    }

    @Test
    fun `custom tilt response respects a new center and both limits`() {
        val steering = TiltSteering()
        val response = Response(4, 20)
        steering.update(orientation(20.0, 5.0), response)
        steering.calibrate()
        assertEquals(0f, steering.update(orientation(20.0, 8.0), response), 0f)
        assertEquals(.5f, steering.update(orientation(20.0, 17.0), response), .0001f)
        steering.calibrate()
        assertEquals(0f, steering.update(orientation(20.0, 17.0), response), 0f)
        assertEquals(-1f, steering.update(orientation(20.0, -5.0), response), 0f)
    }

    @Test
    fun `reset and recalibration clear the previous steering position`() {
        val steering = TiltSteering()
        steering.update(orientation(0.0, 0.0))
        steering.calibrate()
        steering.update(orientation(0.0, 13.0))
        steering.calibrate()
        assertEquals(0f, steering.update(orientation(0.0, 13.0)), 0f)

        steering.reset()
        steering.calibrate()
        assertFalse(steering.calibrated)
        assertEquals(0f, steering.update(orientation(0.0, 60.0)), 0f)
    }

    @Test
    fun `clearing calibration pauses steering while preserving sensor orientation for quick toggle`() {
        val steering = TiltSteering()
        steering.update(orientation(20.0, 0.0))
        steering.calibrate()
        assertEquals(0.5f, steering.update(orientation(20.0, 18.5)), 0.0001f)

        steering.clearCalibration()
        assertFalse(steering.calibrated)
        assertEquals(0f, steering.update(orientation(20.0, 18.5)), 0f)

        steering.calibrate()
        assertEquals(true, steering.calibrated)
        assertEquals(0f, steering.update(orientation(20.0, 18.5)), 0.0001f)
        assertEquals(-0.5f, steering.update(orientation(20.0, 0.0)), 0.0001f)
    }

    private fun orientation(incline: Double, clockwise: Double): FloatArray {
        val pitch = Math.toRadians(incline)
        val turn = Math.toRadians(-clockwise)
        val c = cos(turn).toFloat()
        val s = sin(turn).toFloat()
        val cp = cos(pitch).toFloat()
        val sp = sin(pitch).toFloat()

        return floatArrayOf(c, -s, 0f, cp * s, cp * c, -sp, sp * s, sp * c, cp)
    }
}
