package dev.tiltcontroller

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt

internal val LocalControlSettings = staticCompositionLocalOf { ControlSettings() }

private val adjustable = listOf(Control.LT_ANALOG, Control.RT_ANALOG, Control.LS, Control.RS, Control.TILT, Control.WHEEL, Control.STEERING)

@Composable
internal fun ControlSettingsDialog(
    selected: Control?,
    initial: ControllerProfile,
    hasVibrator: Boolean,
    adjustableStrength: Boolean,
    onApply: (ControllerProfile) -> Unit,
    onDismiss: () -> Unit,
) {
    var profile by remember { mutableStateOf(initial) }
    val settings = profile.settings
    fun change(value: ControlSettings) { profile = profile.copy(settings = value) }
    var tab by remember { mutableStateOf<Control?>(selected?.takeIf { it in adjustable } ?: Control.RT_ANALOG) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.padding(horizontal = 14.dp, vertical = 6.dp).widthIn(max = 580.dp).fillMaxWidth(),
            shape = RoundedCornerShape(22.dp), color = Cockpit.surface,
        ) {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Control settings", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Button(onClick = { onApply(profile) }) { Text("Apply") }
                }
                ChoiceStrip(adjustable + listOf(null), tab, {
                    when (it) {
                        null -> "Vibration"
                        Control.TILT -> "Tilt"
                        Control.STEERING -> "Slider"
                        else -> it.shortLabel
                    }
                }) { tab = it }
                key(tab) {
                    Column(Modifier.heightIn(max = 310.dp).verticalScroll(rememberScrollState())) {
                        val control = tab
                        SteeringOptions(control, profile) { profile = it }
                        if (control == null) {
                            if (hasVibrator) {
                                VibrationPanel(settings, adjustableStrength, ::change)
                            } else {
                                Text("No vibration motor detected on this device.")
                            }
                        } else if (control == Control.WHEEL) {
                            Text("Drag the rim to steer. Release to center. More travel gives finer control.")
                        } else if (control == Control.STEERING) {
                            Text("Slide left or right to steer. Release to center.")
                        } else {
                            ResponsePanel(control, settings, ::change)
                        }
                        TextButton(onClick = { change(ControlSettings()) }) { Text("Reset all control settings") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResponsePanel(control: Control, settings: ControlSettings, change: (ControlSettings) -> Unit) {
    val tilt = control == Control.TILT
    val response = settings.response(control)
    val unit = if (tilt) "°" else "%"
    Text(
        when (control.kind) {
            InputKind.TILT -> "Smaller full-steering angles turn faster. Add Tilt from More to use it."
            InputKind.STICK -> "Distance from the center. The same response applies in every direction."
            else -> if (response.fullAt == 100) "Full pressure at the top edge."
                else "Measured from the bottom. The top ${100 - response.fullAt}% gives full pressure."
        },
        color = Cockpit.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
    )
    SettingSlider("Deadzone", response.deadZone, deadZoneRange(tilt), unit) {
        change(settings.withResponse(control, response.copy(deadZone = it)))
    }
    SettingSlider(if (tilt) "Full steering at" else "Full output at", response.fullAt, fullRange(tilt), unit) {
        change(settings.withResponse(control, response.copy(fullAt = it)))
    }
    if (tilt) {
        SettingSwitch("Tap tilt to recenter • use On/Off to toggle", settings.tapToCenter) {
            change(settings.copy(tapToCenter = it))
        }
        if (!settings.tapToCenter) Text("Tap to toggle tilt. Hold to recenter.", style = MaterialTheme.typography.bodySmall)
    }
    if (control.kind == InputKind.TRIGGER) {
        SettingSwitch("Highlight both triggers at 100%", settings.highlightFull) {
            change(settings.copy(highlightFull = it))
        }
    }
    TextButton(onClick = { change(settings.withResponse(control, ControlSettings().response(control))) }) {
        Text("Reset this response")
    }
}

@Composable
private fun VibrationPanel(
    settings: ControlSettings,
    adjustableStrength: Boolean,
    change: (ControlSettings) -> Unit,
) {
    SettingSwitch("LT at full pressure", settings.ltPulse) { change(settings.copy(ltPulse = it)) }
    SettingSwitch("RT at full pressure", settings.rtPulse) { change(settings.copy(rtPulse = it)) }
    SettingSwitch("Tilt recenter", settings.tiltPulse) { change(settings.copy(tiltPulse = it)) }
    SettingSwitch("Game rumble from PC", settings.gameRumble) { change(settings.copy(gameRumble = it)) }
    if (settings.ltPulse || settings.rtPulse || settings.tiltPulse) {
        SettingSlider("Pulse length", settings.pulseMs, PulseDuration, " ms") { change(settings.copy(pulseMs = it)) }
        if (adjustableStrength) {
            SettingSlider("Pulse strength", settings.pulseStrength, PulseStrength, "%") {
                change(settings.copy(pulseStrength = it))
            }
        } else {
            Text("This device uses fixed vibration strength.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SettingSwitch(label: String, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(enabled, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = enabled, onCheckedChange = null)
    }
}

@Composable
private fun SettingSlider(label: String, value: Int, range: IntRange, unit: String, change: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(.5f), style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = value.toFloat(),
            onValueChange = { change(it.roundToInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            modifier = Modifier.weight(1f).semantics {
                contentDescription = label
                stateDescription = "$value$unit"
            },
        )
        Text("$value$unit", Modifier.padding(start = 12.dp).widthIn(min = 54.dp), color = Mint)
    }
}
