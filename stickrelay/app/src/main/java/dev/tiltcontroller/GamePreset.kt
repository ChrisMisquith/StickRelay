package dev.tiltcontroller

internal const val MAX_PRESET_NAME = 32

internal data class GamePreset(val name: String, val profile: ControllerProfile)

// Each record is independent. The three profile fields reuse the active profile's codecs.
internal fun GamePreset.encode(): String = listOf(
    name, profile.tiltTarget.name, encodeLayout(profile.layout), encodeSettings(profile.settings),
).joinToString("\n")

internal fun decodePreset(record: String): GamePreset? {
    val fields = record.split('\n')
    if (fields.size != 4 || !validPresetName(fields[0])) return null
    val target = when (fields[1]) {
        "LS" -> Control.LS
        "RS" -> Control.RS
        else -> return null
    }
    return GamePreset(fields[0], ControllerProfile(decodeLayout(fields[2]), target, decodeSettings(fields[3])))
}

private fun validPresetName(name: String) =
    name.isNotBlank() && name.length <= MAX_PRESET_NAME && name.none { it.isISOControl() }

internal fun List<GamePreset>.canName(name: String, original: GamePreset? = null): Boolean =
    validPresetName(name.trim()) && none { it != original && it.name.equals(name.trim(), ignoreCase = true) }

// A null original creates a snapshot. A null replacement removes one.
internal fun List<GamePreset>.changePreset(original: GamePreset?, replacement: GamePreset?): List<GamePreset> {
    require(original == null || original in this)
    val remaining = filterNot { it == original }
    if (replacement == null) return remaining
    require(remaining.canName(replacement.name))
    return (remaining + replacement.copy(name = replacement.name.trim())).sortedBy { it.name.lowercase() }
}
