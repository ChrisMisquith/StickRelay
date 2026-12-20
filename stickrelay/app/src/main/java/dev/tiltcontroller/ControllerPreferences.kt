package dev.tiltcontroller

import android.content.Context
import dev.tiltcontroller.transport.DEFAULT_PC_PORT
import dev.tiltcontroller.transport.PcEndpoint

internal data class ControllerProfile(
    val layout: ControlLayout = XboxLayout,
    val tiltTarget: Control = Control.LS,
    val settings: ControlSettings = ControlSettings(),
)

internal class ControllerPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("controller", Context.MODE_PRIVATE)

    fun loadProfile() = ControllerProfile(
        layout = preferences.getString("gamepad.layout", null)?.let(::decodeLayout) ?: XboxLayout,
        tiltTarget = if (preferences.getString("gamepad.tiltTarget", null) == Control.RS.name) Control.RS else Control.LS,
        settings = decodeSettings(preferences.getString("controls.v1", null)),
    )

    fun saveProfile(profile: ControllerProfile) {
        preferences.edit()
            .putString("gamepad.layout", encodeLayout(profile.layout))
            .putString("gamepad.tiltTarget", profile.tiltTarget.name)
            .putString("controls.v1", encodeSettings(profile.settings))
            .apply()
    }

    fun loadPresets(): List<GamePreset> =
        preferences.getStringSet("gamepad.presets.v1", emptySet()).orEmpty()
            .mapNotNull(::decodePreset)
            .sortedBy { it.name.lowercase() }

    fun savePresets(presets: List<GamePreset>) {
        val records = presets.mapTo(mutableSetOf()) { it.encode() }
        preferences.edit().putStringSet("gamepad.presets.v1", records).apply()
    }

    fun loadPc(): PcEndpoint = PcEndpoint(
        preferences.getString("pc.address", "").orEmpty(),
        preferences.getInt("pc.port", DEFAULT_PC_PORT),
        preferences.getBoolean("pc.usb", false),
    )

    fun savePc(endpoint: PcEndpoint) {
        preferences.edit()
            .putString("pc.address", endpoint.address)
            .putInt("pc.port", endpoint.port)
            .putBoolean("pc.usb", endpoint.wired)
            .apply()
    }

    // Keep the previous driving configuration accessible as a preset after upgrading.
    fun drivingLayout(): ControlLayout {
        val steering = preferences.getString("steering", "TILT")
        val pedals = preferences.getString("pedals", "BUTTONS")
        fun position(oldName: String): ControlPosition? {
            val key = "layout.$steering.$pedals.$oldName"
            val x = preferences.getFloat("$key.x", -1f)
            val y = preferences.getFloat("$key.y", -1f)
            return if (x in 0f..1f && y in 0f..1f) ControlPosition(x, y) else null
        }
        return buildMap {
            when (steering) {
                "ANALOG" -> put(Control.STEERING, position("STEERING"))
                "BUTTONS" -> {
                    put(Control.LEFT, position("LEFT"))
                    put(Control.RIGHT, position("RIGHT"))
                }
                else -> put(Control.TILT, position("TILT_WHEEL"))
            }
            val left = if (pedals == "ANALOG") Control.LT_ANALOG else Control.LT_BUTTON
            val right = if (pedals == "ANALOG") Control.RT_ANALOG else Control.RT_BUTTON
            put(left, position("REVERSE") ?: ControlPosition(.75f, .9f))
            put(right, position("FORWARD") ?: ControlPosition(1f, .9f))
            put(Control.BRAKE, position("BRAKE") ?: ControlPosition(1f, 0f))
        }
    }
}

internal fun encodeLayout(layout: ControlLayout): String =
    layout.entries.joinToString("|") { (control, position) ->
        when {
            position == null -> control.name
            position.isUniform -> "${control.name}:${position.x}:${position.y}:${position.widthScale}"
            else -> "${control.name}:${position.x}:${position.y}:${position.widthScale}:${position.heightScale}"
        }
    }

internal fun decodeLayout(value: String): ControlLayout = buildMap {
    for (item in value.split('|')) {
        val parts = item.split(':')
        val control = Control.entries.firstOrNull { it.name == parts[0] } ?: continue
        val x = parts.getOrNull(1)?.toFloatOrNull()
        val y = parts.getOrNull(2)?.toFloatOrNull()
        val widthScale = parts.getOrNull(3)?.toFloatOrNull()
            ?.takeIf { it in MIN_CONTROL_SCALE..MAX_CONTROL_SCALE } ?: 1f
        val heightScale = parts.getOrNull(4)?.toFloatOrNull()
            ?.takeIf { it in MIN_CONTROL_SCALE..MAX_CONTROL_SCALE } ?: widthScale
        control.alternate?.let { remove(it) }
        val position = if (x != null && y != null && x in 0f..1f && y in 0f..1f) {
            // Fit previously stretched controls inside their original bounds.
            if (control.fixedRatio) ControlPosition(x, y, minOf(widthScale, heightScale))
            else ControlPosition(x, y, widthScale.coerceAtLeast(control.minScale), heightScale.coerceAtLeast(control.minScale))
        } else null
        put(control, position)
    }
}
