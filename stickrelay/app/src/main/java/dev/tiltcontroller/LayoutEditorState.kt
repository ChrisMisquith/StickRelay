package dev.tiltcontroller

import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import kotlin.math.roundToInt

internal data class LayoutDrag(val control: Control, val point: Offset, val fromMenu: Boolean)

// One instance per editor session. Gesture callbacks read the latest draft while dragging.
internal class LayoutEditorState(
    layout: State<ControlLayout>,
    change: State<(ControlLayout) -> Unit>,
    val viewport: Map<Control, ControlSize>,
) {
    private val currentLayout by layout
    private val changeLayout by change
    var showMenu by mutableStateOf(false)
    var selected by mutableStateOf<Control?>(null)
    var feedback by mutableStateOf<String?>(null)
    var resizing by mutableStateOf(false)
    var lockAspect by mutableStateOf(false)
    var dockAtTop by mutableStateOf(false)
    var drag by mutableStateOf<LayoutDrag?>(null)
    var resizeDrag by mutableStateOf<ResizeDrag?>(null)

    fun clearSelection() {
        selected = null
        resizing = false
        feedback = null
    }

    fun startMove(control: Control) {
        select(control)
        drag = LayoutDrag(control, currentLayout.centerOf(control, viewport), false)
    }

    fun step(control: Control, delta: Offset) =
        finish(LayoutDrag(control, currentLayout.centerOf(control, viewport) + delta, false))

    // A drag originating from the palette has no existing control on the canvas.
    private fun LayoutDrag.belongsTo(owner: Control?) =
        if (owner == null) fromMenu else !fromMenu && control == owner

    fun move(delta: Offset, control: Control? = null) {
        val active = drag ?: return
        if (active.belongsTo(control)) {
            drag = active.copy(point = active.point + delta)
        }
    }

    fun endMove(control: Control? = null) {
        val active = drag ?: return
        if (active.belongsTo(control)) finish(active)
    }

    fun select(control: Control) {
        selected = control
        feedback = null
    }

    private fun finish(active: LayoutDrag): Boolean {
        val canvas = viewport.getValue(active.control)
        val position = canvas.movedTo(active.point.x, active.point.y, currentLayout[active.control])
        val inside = active.point.x in 0f..canvas.canvasWidth && active.point.y in 0f..canvas.canvasHeight
        val valid = (!active.fromMenu || inside) && currentLayout.canPlace(active.control, position, viewport::getValue)
        if (valid) {
            changeLayout(currentLayout.place(active.control, position))
            select(active.control)
        } else {
            feedback = if (inside || !active.fromMenu) "Controls need room" else "Drop on the layout"
        }
        drag = null
        return valid
    }

    fun applyResize(control: Control, widthScale: Float, heightScale: Float) {
        val updated = currentLayout.resize(control, widthScale, heightScale, viewport::getValue)
        feedback = if (updated == null) "Controls need room" else null
        if (updated != null) changeLayout(updated)
    }

    fun resizeAxis(control: Control, requested: Float, isWidth: Boolean) {
        val before = currentLayout.positionOf(control, viewport)
        val snapped = (requested / CONTROL_SCALE_STEP).roundToInt() * CONTROL_SCALE_STEP
        val (w, h) = when {
            lockAspect && isWidth -> proportionalSize(before, requestedWidthScale = snapped)
            lockAspect -> proportionalSize(before, requestedHeightScale = snapped)
            isWidth -> snapped to before.heightScale
            else -> before.widthScale to snapped
        }
        applyResize(control, w, h)
    }

    fun remove(control: Control) {
        changeLayout(currentLayout - control)
        clearSelection()
    }

    fun position(control: Control) = currentLayout.positionOf(control, viewport)

    fun add(control: Control) {
        if (control in currentLayout) {
            select(control)
            return
        }
        val candidate = currentLayout.availablePosition(control, viewport)
        if (candidate == null) {
            feedback = "Move a control to make room"
        } else {
            changeLayout(currentLayout.place(control, candidate))
            select(control)
        }
    }

    fun startResize(control: Control, handle: ResizeHandle, hitBounds: ControlBounds) {
        val start = currentLayout.positionOf(control, viewport)
        feedback = null
        resizeDrag = ResizeDrag(control, handle, start, hitBounds, Offset.Zero, start, start, blocked = false)
    }

    fun resizeBy(delta: Offset) {
        val active = resizeDrag ?: return
        val total = active.totalDelta + delta
        val outcome = currentLayout.resizeFromHandle(
            active.control, active.startPosition, active.handle,
            total.x, total.y, lockAspect, viewport::getValue,
        ) ?: return
        resizeDrag = active.copy(
            totalDelta = total,
            previewPosition = outcome.position,
            lastValidPosition = if (outcome.valid) outcome.position else active.lastValidPosition,
            blocked = !outcome.valid,
        )
    }

    fun endResize() {
        val active = resizeDrag ?: return
        if (active.lastValidPosition != active.startPosition) {
            changeLayout(currentLayout.place(active.control, active.lastValidPosition))
        }
        feedback = if (active.blocked) "Controls need room" else null
        resizeDrag = null
    }
}

internal fun ControlLayout.positionOf(control: Control, viewport: Map<Control, ControlSize>) =
    this[control] ?: viewport.getValue(control).default(control)

internal fun ControlLayout.centerOf(control: Control, viewport: Map<Control, ControlSize>): Offset {
    val position = positionOf(control, viewport)
    val bounds = viewport.getValue(control).scaled(position).bounds(position)
    return Offset(bounds.x + bounds.width / 2f, bounds.y + bounds.height / 2f)
}

// Preserve the location of the replaced trigger before searching a grid for a free spot.
internal fun ControlLayout.availablePosition(control: Control, viewport: Map<Control, ControlSize>): ControlPosition? {
    val size = viewport.getValue(control)
    val previous = control.alternate?.takeIf { it in this }?.let { centerOf(it, viewport) }
    val preferred = previous?.let { size.atCenter(it.x, it.y) } ?: size.default(control)
    if (canPlace(control, preferred, viewport::getValue)) return preferred
    for (row in 0..10) for (column in 0..16) {
        val candidate = ControlPosition(column / 16f, row / 10f)
        if (canPlace(control, candidate, viewport::getValue)) return candidate
    }
    return null
}
