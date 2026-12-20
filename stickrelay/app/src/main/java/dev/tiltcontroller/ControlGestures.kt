package dev.tiltcontroller

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import kotlin.math.roundToInt

@Composable
internal fun Modifier.playInput(
    control: Control,
    value: GamepadInput,
    onInput: (GamepadInput, Boolean) -> Unit,
): Modifier {
    val update by rememberUpdatedState(onInput)
    val settings = LocalControlSettings.current
    return pointerInput(control, settings) {
        awaitEachGesture {
            val down = awaitFirstDown()
            if (control.kind == InputKind.DPAD &&
                (down.position.x < 0f || down.position.x >= size.width ||
                    down.position.y < 0f || down.position.y >= size.height)
            ) return@awaitEachGesture
            down.consume()
            val wheel = if (control == Control.WHEEL) WheelGesture(settings.wheelDegrees) else null
            fun inputAt(point: Offset) = wheel?.move(
                (point.x - size.width / 2f) / minOf(size.width, size.height),
                (point.y - size.height / 2f) / minOf(size.width, size.height),
            )
                ?: control.inputAt(point.x, point.y, size.width, size.height, settings)
            try {
                var previous = inputAt(down.position)
                update(previous, true)
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed || change.isConsumed) break
                    change.consume()
                    val next = inputAt(change.position)
                    if (next != previous) {
                        update(next, true)
                        previous = next
                    }
                }
            } finally {
                update(Neutral, false)
            }
        }
    }.semantics(mergeDescendants = true) {
        contentDescription = control.nameInMenu
        stateDescription = when (control.kind) {
            InputKind.STICK, InputKind.DPAD -> "X ${(value.x * 100).roundToInt()}, Y ${(value.y * 100).roundToInt()}"
            InputKind.TRIGGER, InputKind.WHEEL, InputKind.STEERING -> "${(value.x * 100).roundToInt()}%"
            else -> if (value == Neutral) "Released" else "Pressed"
        }
        if (control.kind == InputKind.BUTTON) {
            role = Role.Button
            onClick(label = if (value == Neutral) "Press" else "Release") {
                onInput(if (value == Neutral) GamepadInput(1f) else Neutral, false)
                true
            }
        } else if (control.kind == InputKind.TRIGGER || control.kind == InputKind.STEERING || control == Control.WHEEL) {
            val range = if (control.kind == InputKind.TRIGGER) 0f..1f else -1f..1f
            progressBarRangeInfo = ProgressBarRangeInfo(value.x, range)
            setProgress {
                onInput(GamepadInput(it.coerceIn(range)), false)
                true
            }
            customActions = listOf(CustomAccessibilityAction("Release") {
                onInput(Neutral, false)
                true
            })
        }
    }
}
