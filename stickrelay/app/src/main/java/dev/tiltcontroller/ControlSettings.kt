package dev.tiltcontroller

// Percentages for touch controls, degrees for tilt. Keep units out of the wire protocol.
internal data class Response(val deadZone: Int, val fullAt: Int) {
    init {
        require(deadZone >= 0 && fullAt > deadZone)
    }

    fun apply(distance: Float): Float = when {
        distance <= deadZone -> 0f
        distance >= fullAt -> 1f
        else -> (distance - deadZone) / (fullAt - deadZone)
    }
}

internal fun deadZoneRange(tilt: Boolean) = if (tilt) 0..10 else 0..40
internal fun fullRange(tilt: Boolean) = if (tilt) 15..90 else 50..100
internal val PulseDuration = 8..60
internal val PulseStrength = 5..100

internal val TriggerResponse = Response(5, 85)
internal val StickResponse = Response(8, 100)
internal val TiltResponse = Response(2, 35)

internal val WheelAngles = listOf(180, 270, 360)

internal data class ControlSettings(
    val lt: Response = TriggerResponse,
    val rt: Response = TriggerResponse,
    val ls: Response = StickResponse,
    val rs: Response = StickResponse,
    val tilt: Response = TiltResponse,
    val tapToCenter: Boolean = true,
    val highlightFull: Boolean = true,
    val ltPulse: Boolean = true,
    val rtPulse: Boolean = true,
    val tiltPulse: Boolean = true,
    val gameRumble: Boolean = true,
    val pulseMs: Int = 18,
    val pulseStrength: Int = 45,
    val wheelDegrees: Int = 270,
    val wheelTarget: Control = Control.LS,
    val sliderTarget: Control = Control.LS,
) {
    fun response(control: Control) = when (control) {
        Control.LT_ANALOG -> lt
        Control.RT_ANALOG -> rt
        Control.LS -> ls
        Control.RS -> rs
        Control.TILT -> tilt
        else -> error("No analog response for $control")
    }

    fun withResponse(control: Control, response: Response) = when (control) {
        Control.LT_ANALOG -> copy(lt = response)
        Control.RT_ANALOG -> copy(rt = response)
        Control.LS -> copy(ls = response)
        Control.RS -> copy(rs = response)
        Control.TILT -> copy(tilt = response)
        else -> error("No analog response for $control")
    }
}

// Re-arm below full pressure to avoid buzzing repeatedly when a finger jitters.
internal class FullPressurePulse {
    private var armed = true

    fun update(pressure: Float): Boolean {
        if (pressure <= .94f) armed = true
        if (!armed || pressure < 1f) return false
        armed = false
        return true
    }
}
