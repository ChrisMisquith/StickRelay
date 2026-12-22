package dev.tiltcontroller

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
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

// Layout changes during a drag. Keep tracking the original pointer with the latest callbacks.
@Composable
internal fun Modifier.editorDrag(
    control: Control,
    key: Any? = null,
    onStart: (Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onEnd: () -> Unit,
    onCancel: () -> Unit,
): Modifier {
    val start by rememberUpdatedState(onStart)
    val drag by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onEnd)
    val cancel by rememberUpdatedState(onCancel)
    return pointerInput(control, key) {
        detectDragGestures(
            onDragStart = { start(it) },
            onDrag = { change, delta ->
                change.consume()
                drag(delta)
            },
            onDragEnd = { end() },
            onDragCancel = { cancel() },
        )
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
        .editorDrag(
            control, editor,
            onStart = { editor.startMove(control) },
            onDrag = { editor.move(it, control) },
            onEnd = { editor.endMove(control) },
            onCancel = { editor.drag = null },
        ).semantics {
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
