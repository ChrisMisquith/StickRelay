package dev.tiltcontroller

import kotlin.math.abs
import kotlin.math.roundToInt

private const val HANDLE_SCALE_STEP = 0.01f

internal enum class ResizeHandle(val dx: Int, val dy: Int, val label: String) {
    TOP_LEFT(-1, -1, "top-left corner"),
    TOP(0, -1, "top edge"),
    TOP_RIGHT(1, -1, "top-right corner"),
    LEFT(-1, 0, "left edge"),
    RIGHT(1, 0, "right edge"),
    BOTTOM_LEFT(-1, 1, "bottom-left corner"),
    BOTTOM(0, 1, "bottom edge"),
    BOTTOM_RIGHT(1, 1, "bottom-right corner");

    val isCorner: Boolean get() = dx != 0 && dy != 0
}

internal data class ResizeOutcome(val position: ControlPosition, val valid: Boolean)

internal fun ControlLayout.resize(
    control: Control,
    scale: Float,
    sizeOf: (Control) -> ControlSize,
): ControlLayout? = resize(control, scale, scale, sizeOf)

internal fun ControlLayout.resize(
    control: Control,
    widthScale: Float,
    heightScale: Float,
    sizeOf: (Control) -> ControlSize,
): ControlLayout? {
    if (control !in this || !widthScale.isFinite() || !heightScale.isFinite()) return null
    val base = sizeOf(control)
    val before = this[control] ?: base.default(control)
    val bounds = base.scaled(before).bounds(before)
    val targetW = widthScale.coerceIn(control.minScale, MAX_CONTROL_SCALE)
    val targetH = if (control.fixedRatio) targetW else heightScale.coerceIn(control.minScale, MAX_CONTROL_SCALE)
    val position = base.scaled(targetW, targetH)
        .atCenter(bounds.x + bounds.width / 2, bounds.y + bounds.height / 2)
        .sized(targetW, targetH)
    // Shrinking stays within the space the control already occupies, which also lets
    // users resolve collisions when a saved layout is opened at a smaller size.
    return if (isShrinking(before, targetW, targetH) || canPlace(control, position, sizeOf)) {
        place(control, position)
    } else null
}

internal fun ControlLayout.resizeFromHandle(
    control: Control,
    startPosition: ControlPosition,
    handle: ResizeHandle,
    deltaX: Float,
    deltaY: Float,
    lockAspect: Boolean,
    sizeOf: (Control) -> ControlSize,
): ResizeOutcome? {
    if (control !in this || !deltaX.isFinite() || !deltaY.isFinite()) return null
    val base = sizeOf(control)
    if (base.width <= 0f || base.height <= 0f) return null
    val startBounds = base.scaled(startPosition).bounds(startPosition)

    val availableW = availableSpan(handle.dx, startBounds.x, startBounds.width, base.canvasWidth)
    val availableH = availableSpan(handle.dy, startBounds.y, startBounds.height, base.canvasHeight)
    val rawW = startBounds.width + handle.dx * deltaX
    val rawH = startBounds.height + handle.dy * deltaY

    val (targetW, targetH) = if (control.fixedRatio || lockAspect) {
        lockedHandleScales(startPosition, startBounds, base, handle, rawW, rawH, availableW, availableH)
    } else {
        freeHandleScale(handle.dx, startPosition.widthScale, rawW, base.width, availableW) to
            freeHandleScale(handle.dy, startPosition.heightScale, rawH, base.height, availableH)
    }

    val safeW = targetW.coerceIn(control.minScale, MAX_CONTROL_SCALE)
    val safeH = targetH.coerceIn(control.minScale, MAX_CONTROL_SCALE)
    val finalSize = base.scaled(safeW, safeH)
    val newLeft = pinnedOrigin(handle.dx, startBounds.x, startBounds.width, finalSize.width, base.canvasWidth)
    val newTop = pinnedOrigin(handle.dy, startBounds.y, startBounds.height, finalSize.height, base.canvasHeight)
    val position = finalSize
        .atCenter(newLeft + finalSize.width / 2f, newTop + finalSize.height / 2f)
        .sized(safeW, safeH)
    return ResizeOutcome(position, isShrinking(startPosition, safeW, safeH) || canPlace(control, position, sizeOf))
}

private fun isShrinking(before: ControlPosition, targetW: Float, targetH: Float): Boolean =
    targetW <= before.widthScale && targetH <= before.heightScale &&
        (targetW < before.widthScale || targetH < before.heightScale)

private fun availableSpan(direction: Int, start: Float, size: Float, canvasSpan: Float): Float = when (direction) {
    1 -> (canvasSpan - start).coerceAtLeast(1f)
    -1 -> (start + size).coerceAtLeast(1f)
    else -> canvasSpan
}

private fun pinnedOrigin(direction: Int, start: Float, oldSize: Float, newSize: Float, canvasSpan: Float): Float {
    val maxOrigin = (canvasSpan - newSize).coerceAtLeast(0f)
    val origin = when (direction) {
        -1 -> start + oldSize - newSize
        1 -> start
        else -> start + (oldSize - newSize) / 2f
    }
    return origin.coerceIn(0f, maxOrigin)
}

private fun snapScale(scale: Float, step: Float = HANDLE_SCALE_STEP): Float =
    ((scale / step).roundToInt() * step).coerceIn(MIN_CONTROL_SCALE, MAX_CONTROL_SCALE)

private fun freeHandleScale(
    direction: Int,
    startScale: Float,
    rawSize: Float,
    baseSize: Float,
    availableSize: Float,
): Float {
    if (direction == 0) return startScale
    val maxSize = minOf(baseSize * MAX_CONTROL_SCALE, availableSize)
    val minSize = minOf(baseSize * MIN_CONTROL_SCALE, maxSize)
    return snapScale(rawSize.coerceIn(minSize, maxSize) / baseSize)
}

private fun lockedHandleScales(
    start: ControlPosition,
    startBounds: ControlBounds,
    base: ControlSize,
    handle: ResizeHandle,
    rawW: Float,
    rawH: Float,
    availableW: Float,
    availableH: Float,
): Pair<Float, Float> {
    val factorX = if (handle.dx != 0) maxOf(rawW, 1f) / startBounds.width else null
    val factorY = if (handle.dy != 0) maxOf(rawH, 1f) / startBounds.height else null
    val requested = when {
        factorX != null && factorY != null -> if (abs(factorX - 1f) >= abs(factorY - 1f)) factorX else factorY
        else -> factorX ?: factorY ?: 1f
    }
    val minFactor = maxOf(MIN_CONTROL_SCALE / start.widthScale, MIN_CONTROL_SCALE / start.heightScale)
    val maxFactor = minOf(
        MAX_CONTROL_SCALE / start.widthScale,
        MAX_CONTROL_SCALE / start.heightScale,
        base.canvasWidth / (base.width * start.widthScale),
        base.canvasHeight / (base.height * start.heightScale),
        if (handle.dx != 0) availableW / startBounds.width else Float.POSITIVE_INFINITY,
        if (handle.dy != 0) availableH / startBounds.height else Float.POSITIVE_INFINITY,
    ).coerceAtLeast(minFactor)
    val factor = requested.coerceIn(minFactor, maxFactor)
    return snapScale(start.widthScale * factor) to snapScale(start.heightScale * factor)
}

internal fun proportionalSize(
    before: ControlPosition,
    requestedWidthScale: Float? = null,
    requestedHeightScale: Float? = null,
): Pair<Float, Float> {
    val startW = before.widthScale.coerceIn(MIN_CONTROL_SCALE, MAX_CONTROL_SCALE)
    val startH = before.heightScale.coerceIn(MIN_CONTROL_SCALE, MAX_CONTROL_SCALE)
    val rawFactor = when {
        requestedWidthScale != null -> requestedWidthScale / startW
        requestedHeightScale != null -> requestedHeightScale / startH
        else -> 1f
    }
    if (!rawFactor.isFinite() || rawFactor <= 0f) return startW to startH
    val minFactor = maxOf(MIN_CONTROL_SCALE / startW, MIN_CONTROL_SCALE / startH)
    val maxFactor = minOf(MAX_CONTROL_SCALE / startW, MAX_CONTROL_SCALE / startH)
    val factor = rawFactor.coerceIn(minFactor, maxFactor)
    return (startW * factor).coerceIn(MIN_CONTROL_SCALE, MAX_CONTROL_SCALE) to
        (startH * factor).coerceIn(MIN_CONTROL_SCALE, MAX_CONTROL_SCALE)
}
