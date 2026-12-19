package dev.tiltcontroller

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

internal data class ResizeDrag(
    val control: Control,
    val handle: ResizeHandle,
    val startPosition: ControlPosition,
    val startHandleBounds: ControlBounds,
    val totalDelta: Offset,
    val previewPosition: ControlPosition,
    val lastValidPosition: ControlPosition,
    val blocked: Boolean,
)

@Composable
internal fun ResizeHandles(
    control: Control,
    bounds: ControlBounds,
    position: ControlPosition,
    canvasWidth: Float,
    canvasHeight: Float,
    scale: EditorScale,
    activeDrag: ResizeDrag?,
    onStart: (ResizeHandle, ControlBounds) -> Unit,
    onDrag: (Offset) -> Unit,
    onEnd: () -> Unit,
    onCancel: () -> Unit,
) {
    val density = LocalDensity.current
    val touchPx = with(density) { scale.handleTouch.toPx() }
    val visualPx = with(density) { scale.handleVisual.toPx() }
    val outsetPx = visualPx * .35f
    val minEdgeForMidHandle = visualPx * 3.1f
    val visibleHandles = remember(bounds.width, bounds.height, minEdgeForMidHandle) {
        ResizeHandle.entries.filter { handle ->
            when {
                handle.isCorner -> true
                handle.dx == 0 -> bounds.width >= minEdgeForMidHandle
                else -> bounds.height >= minEdgeForMidHandle
            }
        }
    }
    val startCallback by rememberUpdatedState(onStart)
    val dragCallback by rememberUpdatedState(onDrag)
    val endCallback by rememberUpdatedState(onEnd)
    val cancelCallback by rememberUpdatedState(onCancel)
    val frameColor = if (activeDrag?.blocked == true) Cockpit.error else Mint

    SelectionFrameOverlay(
        bounds = bounds,
        visibleHandles = visibleHandles,
        activeHandle = activeDrag?.handle,
        frameColor = frameColor,
        visualPx = visualPx,
        canvasWidth = canvasWidth,
        canvasHeight = canvasHeight,
    )

    if (activeDrag != null) {
        ResizeReadoutBadge(
            bounds = bounds,
            position = position,
            blocked = activeDrag.blocked,
            canvasWidth = canvasWidth,
            canvasHeight = canvasHeight,
            scale = scale,
        )
    }

    // Separate touch targets; keep the active handle pinned at its start box during drag
    // so moving the visual border doesn't oscillate the pointer's local coordinates.
    for (handle in visibleHandles) key(control, handle) {
        val isActive = activeDrag?.handle == handle
        val hitBounds = if (isActive) {
            activeDrag.startHandleBounds
        } else {
            handleHitBounds(bounds, handle, canvasWidth, canvasHeight, touchPx, outsetPx)
        }
        val latestHitBounds by rememberUpdatedState(hitBounds)
        if (activeDrag == null || isActive) {
            Box(
                Modifier.zIndex(if (isActive) 4f else 2f)
                    .place(hitBounds)
                    .pointerInput(control, handle) {
                        detectDragGestures(
                            onDragStart = { startCallback(handle, latestHitBounds) },
                            onDrag = { change, delta ->
                                change.consume()
                                dragCallback(delta)
                            },
                            onDragEnd = { endCallback() },
                            onDragCancel = { cancelCallback() },
                        )
                    }
                    .semantics {
                        contentDescription = "Resize ${control.nameInMenu} ${handle.label}"
                    },
            )
        }
    }
}

@Composable
private fun SelectionFrameOverlay(
    bounds: ControlBounds,
    visibleHandles: List<ResizeHandle>,
    activeHandle: ResizeHandle?,
    frameColor: Color,
    visualPx: Float,
    canvasWidth: Float,
    canvasHeight: Float,
) {
    Canvas(Modifier.fillMaxSize().zIndex(3.5f)) {
        val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
        drawRoundRect(
            color = frameColor.copy(alpha = .78f),
            topLeft = Offset(bounds.x, bounds.y),
            size = Size(bounds.width, bounds.height),
            cornerRadius = CornerRadius(6.dp.toPx()),
            style = Stroke(1.5.dp.toPx(), pathEffect = dash),
        )
        val visualHalf = visualPx / 2f
        val barLong = visualPx * 1.45f
        val barShort = visualPx * .52f
        for (handle in visibleHandles) {
            val center = handleAnchor(bounds, handle, canvasWidth, canvasHeight, outset = 0f, halfW = visualHalf, halfH = visualHalf)
            val fill = if (activeHandle == handle) Cockpit.onSurface else frameColor
            val outline = Cockpit.background
            if (handle.isCorner) {
                drawCircle(outline, visualHalf + 1.5.dp.toPx(), center)
                drawCircle(fill, visualHalf, center)
            } else {
                val w = if (handle.dx == 0) barLong else barShort
                val h = if (handle.dy == 0) barLong else barShort
                val radius = CornerRadius(minOf(w, h) / 2f)
                val pad = 1.dp.toPx()
                drawRoundRect(outline, Offset(center.x - w / 2f - pad, center.y - h / 2f - pad), Size(w + pad * 2f, h + pad * 2f), radius)
                drawRoundRect(fill, Offset(center.x - w / 2f, center.y - h / 2f), Size(w, h), radius)
            }
        }
    }
}

@Composable
private fun ResizeReadoutBadge(
    bounds: ControlBounds,
    position: ControlPosition,
    blocked: Boolean,
    canvasWidth: Float,
    canvasHeight: Float,
    scale: EditorScale,
) {
    val density = LocalDensity.current
    val badgeW = with(density) { 104.dp.toPx() }
    val badgeH = with(density) { 28.dp.toPx() }
    val gap = with(density) { 10.dp.toPx() }
    val badgeX = (bounds.x + bounds.width / 2f - badgeW / 2f).coerceIn(4f, (canvasWidth - badgeW - 4f).coerceAtLeast(4f))
    val badgeY = if (bounds.y > badgeH + gap + 4f) {
        bounds.y - badgeH - gap
    } else {
        (bounds.y + bounds.height + gap).coerceAtMost((canvasHeight - badgeH - 4f).coerceAtLeast(4f))
    }
    Surface(
        modifier = Modifier.zIndex(4.5f).place(ControlBounds(badgeX, badgeY, badgeW, badgeH)),
        shape = RoundedCornerShape(50),
        color = if (blocked) Cockpit.error else Cockpit.surfaceVariant,
        border = BorderStroke(1.dp, if (blocked) Cockpit.error else Mint.copy(alpha = .7f)),
        shadowElevation = 4.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                "${(position.widthScale * 100f).roundToInt()}% × ${(position.heightScale * 100f).roundToInt()}%",
                color = if (blocked) Cockpit.onPrimary else Cockpit.onSurface,
                fontSize = scale.captionSp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

private fun handleHitBounds(
    bounds: ControlBounds,
    handle: ResizeHandle,
    canvasWidth: Float,
    canvasHeight: Float,
    touchPx: Float,
    outsetPx: Float,
): ControlBounds {
    val edgeWidth = if (handle.dx == 0) (bounds.width - touchPx * .85f).coerceIn(touchPx * .7f, touchPx * 1.4f) else touchPx
    val edgeHeight = if (handle.dy == 0) (bounds.height - touchPx * .85f).coerceIn(touchPx * .7f, touchPx * 1.4f) else touchPx
    val center = handleAnchor(bounds, handle, canvasWidth, canvasHeight, outsetPx, edgeWidth / 2f, edgeHeight / 2f)
    return ControlBounds(center.x - edgeWidth / 2f, center.y - edgeHeight / 2f, edgeWidth, edgeHeight)
}

private fun handleAnchor(
    bounds: ControlBounds,
    handle: ResizeHandle,
    canvasWidth: Float,
    canvasHeight: Float,
    outset: Float,
    halfW: Float,
    halfH: Float,
): Offset {
    val x = axisAnchor(handle.dx, bounds.x, bounds.width, canvasWidth, outset, halfW)
    val y = axisAnchor(handle.dy, bounds.y, bounds.height, canvasHeight, outset, halfH)
    return Offset(x, y)
}

private fun axisAnchor(direction: Int, start: Float, span: Float, canvasSpan: Float, outset: Float, half: Float): Float {
    val raw = when (direction) {
        -1 -> start - outset
        1 -> start + span + outset
        else -> start + span / 2f
    }
    return raw.coerceIn(half, (canvasSpan - half).coerceAtLeast(half))
}
