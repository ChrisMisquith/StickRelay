package dev.tiltcontroller

internal fun decodeStickTarget(name: String?): Control =
    if (name == Control.RS.name) Control.RS else Control.LS

// Also used for the unsaved editor draft when Android recreates the activity.
internal fun encodeSettings(settings: ControlSettings) = with(settings) {
    fun Response.encode() = "$deadZone,$fullAt"
    listOf(
        "wheel=$wheelDegrees", "wheelTarget=$wheelTarget", "sliderTarget=$sliderTarget",
        "lt=${lt.encode()}", "rt=${rt.encode()}", "ls=${ls.encode()}", "rs=${rs.encode()}",
        "tilt=${tilt.encode()}", "tap=$tapToCenter", "highlight=$highlightFull",
        "ltPulse=$ltPulse", "rtPulse=$rtPulse", "tiltPulse=$tiltPulse", "rumble=$gameRumble",
        "ms=$pulseMs", "strength=$pulseStrength",
    ).joinToString(";")
}

internal fun decodeSettings(raw: String?): ControlSettings {
    val defaults = ControlSettings()
    if (raw == null) return defaults
    val values = raw.split(';').associate { it.substringBefore('=') to it.substringAfter('=', "") }
    fun flag(key: String, fallback: Boolean) = values[key]?.toBooleanStrictOrNull() ?: fallback
    fun response(key: String, fallback: Response, tilt: Boolean = false): Response {
        val pair = values[key]?.split(',') ?: return fallback
        if (pair.size != 2) return fallback
        val dead = pair[0].toIntOrNull() ?: return fallback
        val full = pair[1].toIntOrNull() ?: return fallback
        if (dead !in deadZoneRange(tilt) || full !in fullRange(tilt)) return fallback
        return Response(dead, full)
    }
    return ControlSettings(
        wheelDegrees = values["wheel"]?.toIntOrNull()?.takeIf { it in WheelAngles } ?: defaults.wheelDegrees,
        wheelTarget = decodeStickTarget(values["wheelTarget"]),
        sliderTarget = decodeStickTarget(values["sliderTarget"]),
        lt = response("lt", defaults.lt), rt = response("rt", defaults.rt),
        ls = response("ls", defaults.ls), rs = response("rs", defaults.rs),
        tilt = response("tilt", defaults.tilt, tilt = true),
        tapToCenter = flag("tap", defaults.tapToCenter),
        highlightFull = flag("highlight", defaults.highlightFull),
        ltPulse = flag("ltPulse", defaults.ltPulse), rtPulse = flag("rtPulse", defaults.rtPulse),
        tiltPulse = flag("tiltPulse", defaults.tiltPulse), gameRumble = flag("rumble", defaults.gameRumble),
        pulseMs = values["ms"]?.toIntOrNull()?.takeIf { it in PulseDuration } ?: defaults.pulseMs,
        pulseStrength = values["strength"]?.toIntOrNull()?.takeIf { it in PulseStrength } ?: defaults.pulseStrength,
    )
}
