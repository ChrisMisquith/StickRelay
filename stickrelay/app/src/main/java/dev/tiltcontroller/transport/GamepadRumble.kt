package dev.tiltcontroller.transport

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

internal class GamepadRumble(private val context: Context) {
    @Suppress("DEPRECATION")
    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            context.getSystemService(Vibrator::class.java)
        }
    }
    private var intensity = 0
    val hasVibrator get() = vibrator?.hasVibrator() == true
    val adjustableStrength get() = vibrator?.hasAmplitudeControl() == true

    fun pulse(durationMs: Int, strength: Int) {
        // A one-shot would replace the repeating waveform. Give game rumble priority.
        if (intensity > 0) return
        val device = vibrator?.takeIf { it.hasVibrator() } ?: return
        val amplitude = if (device.hasAmplitudeControl()) strength * 255 / 100 else VibrationEffect.DEFAULT_AMPLITUDE
        device.vibrate(VibrationEffect.createOneShot(durationMs.toLong(), amplitude))
    }

    fun update(next: Int) {
        if (intensity == next) return
        intensity = next
        val device = vibrator?.takeIf { it.hasVibrator() } ?: return
        device.cancel()
        if (next > 0) {
            val amplitude = if (device.hasAmplitudeControl()) next else VibrationEffect.DEFAULT_AMPLITUDE
            device.vibrate(VibrationEffect.createWaveform(longArrayOf(250L), intArrayOf(amplitude), 0))
        }
    }
}
