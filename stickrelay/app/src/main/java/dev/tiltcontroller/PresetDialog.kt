package dev.tiltcontroller

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private enum class PresetAction(val label: String) {
    CREATE("Save preset"), RENAME("Rename"), UPDATE("Update"), DELETE("Delete"),
}

@Composable
internal fun PresetDialog(
    profile: ControllerProfile,
    preferences: ControllerPreferences,
    onLoad: (ControllerProfile) -> Unit,
    onDismiss: () -> Unit,
) {
    var presets by remember { mutableStateOf(preferences.loadPresets()) }
    var selected by remember { mutableStateOf<GamePreset?>(null) }
    var action by remember { mutableStateOf<PresetAction?>(null) }
    val pending = action
    if (pending != null) {
        PresetPrompt(pending, selected, presets, onDismiss = { action = null }) { name ->
            val replacement = when (pending) {
                PresetAction.CREATE -> GamePreset(name, profile)
                PresetAction.RENAME -> requireNotNull(selected).copy(name = name)
                PresetAction.UPDATE -> requireNotNull(selected).copy(profile = profile)
                PresetAction.DELETE -> null
            }
            presets = presets.changePreset(selected, replacement)
            preferences.savePresets(presets)
            action = null
        }
        return
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.padding(12.dp).widthIn(max = 560.dp).fillMaxWidth(),
            shape = RoundedCornerShape(22.dp), color = Cockpit.surface,
        ) {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Game presets", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onDismiss) { Text("Close") }
                    Button(onClick = {
                        selected = null
                        action = PresetAction.CREATE
                    }) { Text("Save as new") }
                }
                Text(
                    "Load into the editor, then tap Done to play. Preset changes save immediately.",
                    Modifier.padding(vertical = 8.dp), color = Cockpit.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
                LazyColumn(
                    Modifier.heightIn(max = 340.dp).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (presets.isEmpty()) {
                        item {
                            Text(
                                "Save your current layout, tilt target and control settings for a game.",
                                Modifier.padding(vertical = 16.dp),
                            )
                        }
                    }
                    items(presets, key = { it.name }) { preset ->
                        PresetRow(preset, preset.profile == profile, onLoad) {
                            selected = preset
                            action = it
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetRow(
    preset: GamePreset,
    matches: Boolean,
    onLoad: (ControllerProfile) -> Unit,
    onAction: (PresetAction) -> Unit,
) {
    val profile = preset.profile
    val summary = buildList {
        add("${profile.layout.size} controls")
        if (Control.TILT in profile.layout) add("Tilt → ${profile.tiltTarget.shortLabel}")
        if (Control.RT_ANALOG in profile.layout) add("Full RT at ${profile.settings.rt.fullAt}%")
    }
    Surface(shape = RoundedCornerShape(14.dp), color = Cockpit.surfaceVariant) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(preset.name, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(summary.joinToString("  ·  "), color = Cockpit.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            var expanded by remember { mutableStateOf(false) }
            Column {
                TextButton(onClick = { expanded = true }) { Text("Manage") }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    for (action in listOf(PresetAction.RENAME, PresetAction.UPDATE, PresetAction.DELETE)) {
                        DropdownMenuItem(
                            text = { Text(if (action == PresetAction.UPDATE) "Update from editor" else action.label) },
                            onClick = {
                                expanded = false
                                onAction(action)
                            },
                        )
                    }
                }
            }
            if (matches) {
                Text("In editor", color = Mint, modifier = Modifier.padding(horizontal = 6.dp))
            } else {
                Button(onClick = { onLoad(profile) }) { Text("Load") }
            }
        }
    }
}

@Composable
private fun PresetPrompt(
    action: PresetAction,
    original: GamePreset?,
    presets: List<GamePreset>,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val naming = action == PresetAction.CREATE || action == PresetAction.RENAME
    var name by remember { mutableStateOf(original?.name.orEmpty()) }
    val valid = presets.canName(name, original)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(action.label) },
        text = {
            if (naming) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= MAX_PRESET_NAME) name = it },
                    singleLine = true,
                    label = { Text("Preset name") },
                    placeholder = { Text("e.g. BeamNG.drive") },
                    isError = name.isNotBlank() && !valid,
                    supportingText = {
                        Text(if (!valid && name.isNotBlank()) "Choose a different name" else "Up to 32 characters")
                    },
                )
            } else if (action == PresetAction.UPDATE) {
                Text("Replace “$name” with the current editor layout and settings?")
            } else {
                Text("Delete “$name” from this device? Your current layout will stay in the editor.")
            }
        },
        confirmButton = {
            Button(enabled = !naming || valid, onClick = { onConfirm(name.trim()) }) { Text(action.label) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
