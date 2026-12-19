package dev.tiltcontroller

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
internal fun EditGridDots() {
    Canvas(Modifier.fillMaxSize()) {
        val step = 18.dp.toPx()
        var y = step / 2
        while (y < size.height) {
            var x = step / 2
            while (x < size.width) {
                drawCircle(Cockpit.outline.copy(alpha = .42f), 1.dp.toPx(), Offset(x, y))
                x += step
            }
            y += step
        }
    }
}

@Composable
internal fun Modifier.moveGestures(
    control: Control,
    editor: LayoutEditorState,
): Modifier {
    val stepPx = with(LocalDensity.current) { 24.dp.toPx() }
    fun step(delta: Offset) = editor.step(control, delta)
    return pointerInput(control, editor) { detectTapGestures(onTap = { editor.select(control) }) }
        .pointerInput(control, editor) {
            detectDragGestures(
                onDragStart = { editor.startMove(control) },
                onDrag = { change, delta ->
                    change.consume()
                    editor.move(delta, control)
                },
                onDragEnd = { editor.endMove(control) },
                onDragCancel = { editor.drag = null },
            )
        }.semantics {
            contentDescription = "Move ${control.nameInMenu}"
            onClick("Select") {
                editor.select(control)
                true
            }
            customActions = listOf(
                CustomAccessibilityAction("Move left") { step(Offset(-stepPx, 0f)) },
                CustomAccessibilityAction("Move right") { step(Offset(stepPx, 0f)) },
                CustomAccessibilityAction("Move up") { step(Offset(0f, -stepPx)) },
                CustomAccessibilityAction("Move down") { step(Offset(0f, stepPx)) },
            )
        }
}

@Composable
internal fun Modifier.place(bounds: ControlBounds): Modifier {
    val density = LocalDensity.current
    return absoluteOffset { IntOffset(bounds.x.roundToInt(), bounds.y.roundToInt()) }
        .size(with(density) { bounds.width.toDp() }, with(density) { bounds.height.toDp() })
}
