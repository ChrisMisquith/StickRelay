package dev.tiltcontroller

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun <T> ChoiceStrip(
    choices: List<T>,
    selected: T,
    label: (T) -> String,
    title: String? = null,
    compact: Boolean = false,
    choose: (T) -> Unit,
) {
    Row(
        Modifier.heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (title != null) Text(title, color = Cockpit.onSurface, style = MaterialTheme.typography.labelMedium)
        Row(
            Modifier.clip(CircleShape).background(Cockpit.surfaceVariant).padding(3.dp)
                .horizontalScroll(rememberScrollState()).selectableGroup(),
        ) {
            for (choice in choices) {
                val active = choice == selected
                Text(
                    label(choice),
                    modifier = Modifier.clip(CircleShape)
                        .background(if (active) Mint else Cockpit.surfaceVariant)
                        .selectable(active, role = Role.RadioButton) { choose(choice) }
                        .padding(horizontal = if (compact) 7.dp else 12.dp, vertical = 7.dp),
                    color = if (active) Cockpit.onPrimary else Cockpit.onSurface,
                    style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun SteeringOptions(control: Control?, profile: ControllerProfile, change: (ControllerProfile) -> Unit) {
    val settings = profile.settings
    val target = when (control) {
        Control.TILT -> profile.tiltTarget
        Control.WHEEL -> settings.wheelTarget
        Control.STEERING -> settings.sliderTarget
        else -> return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (control == Control.WHEEL) {
            ChoiceStrip(WheelAngles, settings.wheelDegrees, { "$it°" }, title = "Travel") {
                change(profile.copy(settings = settings.copy(wheelDegrees = it)))
            }
        }
        ChoiceStrip(listOf(Control.LS, Control.RS), target, { it.shortLabel }, title = "Steers") { stick ->
            change(when (control) {
                Control.TILT -> profile.copy(tiltTarget = stick)
                Control.WHEEL -> profile.copy(settings = settings.copy(wheelTarget = stick))
                else -> profile.copy(settings = settings.copy(sliderTarget = stick))
            })
        }
    }
}
