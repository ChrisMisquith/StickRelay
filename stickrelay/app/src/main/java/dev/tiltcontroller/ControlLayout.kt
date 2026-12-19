package dev.tiltcontroller

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

internal const val MIN_CONTROL_SCALE = 0.40f
internal const val MAX_CONTROL_SCALE = 2.60f
internal const val CONTROL_SCALE_STEP = 0.05f
private const val HANDLE_SCALE_STEP = 0.01f
internal const val SCALE_EPSILON = 0.001f
private const val DPAD_FOOTPRINT = 0.76f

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

internal data class ControlPosition(
    val x: Float,
    val y: Float,
    val scale: Float = 1f,
    val heightScale: Float = scale,
) {
    val widthScale: Float get() = scale
    val isUniform: Boolean get() = abs(widthScale - heightScale) < SCALE_EPSILON

    fun movedBy(dx: Float, dy: Float, horizontalTravel: Float, verticalTravel: Float) = copy(
        x = if (horizontalTravel > 0f) (x + dx / horizontalTravel).coerceIn(0f, 1f) else x,
        y = if (verticalTravel > 0f) (y + dy / verticalTravel).coerceIn(0f, 1f) else y,
    )

    fun sized(widthScale: Float, heightScale: Float = widthScale) = copy(
        scale = widthScale,
        heightScale = heightScale,
    )
}

internal data class ControlBounds(val x: Float, val y: Float, val width: Float, val height: Float) {
    fun overlaps(other: ControlBounds): Boolean =
        x < other.x + other.width && x + width > other.x &&
            y < other.y + other.height && y + height > other.y
}

internal data class ControlSize(
    val width: Float,
    val height: Float,
    val canvasWidth: Float,
    val canvasHeight: Float,
) {
    private val horizontalTravel get() = (canvasWidth - width).coerceAtLeast(0f)
    private val verticalTravel get() = (canvasHeight - height).coerceAtLeast(0f)

    // Players can deliberately place controls across the camera cutout.
    fun bounds(position: ControlPosition) =
        ControlBounds(position.x * horizontalTravel, position.y * verticalTravel, width, height)

    fun atCenter(x: Float, y: Float) =
        ControlPosition(0f, 0f).movedBy(x - width / 2, y - height / 2, horizontalTravel, verticalTravel)

    fun scaled(widthScale: Float, heightScale: Float = widthScale): ControlSize = copy(
        width = (width * widthScale).coerceAtMost(canvasWidth),
        height = (height * heightScale).coerceAtMost(canvasHeight),
    )

    fun scaled(position: ControlPosition?): ControlSize =
        if (position == null) this else scaled(position.widthScale, position.heightScale)

    fun default(control: Control): ControlPosition {
        val center = defaultCenter(control)
        return atCenter(center.x * canvasWidth, center.y * canvasHeight)
    }
}

internal typealias ControlLayout = Map<Control, ControlPosition?>

internal val XboxLayout: ControlLayout = listOf(
    Control.LT_ANALOG, Control.RT_ANALOG, Control.LB, Control.RB,
    Control.VIEW, Control.GUIDE, Control.MENU, Control.SHARE,
    Control.LS, Control.DPAD, Control.RS, Control.LS_CLICK, Control.RS_CLICK,
    Control.A, Control.B, Control.X, Control.Y,
).associateWith { null }

internal fun ControlLayout.place(control: Control, position: ControlPosition): ControlLayout {
    val alternate = control.alternate
    return (if (alternate == null) this else this - alternate) + (control to position)
}

private fun defaultCenter(control: Control): ControlPosition = when (control) {
    Control.LT_ANALOG, Control.LT_BUTTON -> ControlPosition(.08f, .15f)
    Control.RT_ANALOG, Control.RT_BUTTON -> ControlPosition(.92f, .15f)
    Control.LB -> ControlPosition(.23f, .15f)
    Control.RB -> ControlPosition(.77f, .15f)
    Control.VIEW -> ControlPosition(.38f, .15f)
    Control.GUIDE -> ControlPosition(.50f, .23f)
    Control.MENU -> ControlPosition(.62f, .15f)
    Control.SHARE -> ControlPosition(.50f, .41f)
    Control.LS -> ControlPosition(.14f, .52f)
    Control.DPAD -> ControlPosition(.34f, .79f)
    Control.RS -> ControlPosition(.68f, .76f)
    Control.LS_CLICK -> ControlPosition(.14f, .88f)
    Control.RS_CLICK -> ControlPosition(.51f, .79f)
    Control.Y -> ControlPosition(.88f, .39f)
    Control.X -> ControlPosition(.80f, .59f)
    Control.B -> ControlPosition(.96f, .59f)
    Control.A -> ControlPosition(.88f, .79f)
    Control.TILT -> ControlPosition(.50f, .60f)
    Control.STEERING -> ControlPosition(.22f, .55f)
    Control.LEFT -> ControlPosition(.08f, .58f)
    Control.RIGHT -> ControlPosition(.22f, .58f)
    Control.BRAKE -> ControlPosition(.88f, .83f)
}

internal fun controlSize(control: Control, width: Float, height: Float, density: Float): ControlSize {
    val dp = when (control.kind) {
        InputKind.STICK, InputKind.DPAD -> minOf(104f * density, width * .15f, height * .35f)
        InputKind.BUTTON, InputKind.TILT -> minOf(54f * density, width * .086f, height * .16f)
        else -> 0f
    }
    val wideButtonWidth = minOf(70f * density, width * .105f)
    val size = when (control.kind) {
        InputKind.TILT -> wideButtonWidth to dp
        InputKind.DPAD -> (dp * DPAD_FOOTPRINT).let { it to it }
        InputKind.STEERING -> minOf(198f * density, width * .30f) to minOf(84f * density, height * .36f)
        InputKind.TRIGGER -> minOf(67f * density, width * .13f) to minOf(105f * density, height * .28f)
        InputKind.BUTTON -> if (control in setOf(Control.MENU, Control.VIEW, Control.SHARE, Control.BRAKE)) {
            wideButtonWidth to dp
        } else dp to dp
        else -> dp to dp
    }
    return ControlSize(size.first, size.second, width, height)
}

internal fun ControlLayout.canPlace(
    control: Control,
    position: ControlPosition,
    sizeOf: (Control) -> ControlSize,
): Boolean {
    val target = sizeOf(control).scaled(position)
    val bounds = target.bounds(position)
    return none { (other, otherPosition) ->
        val size = sizeOf(other).scaled(otherPosition)
        other != control && other != control.alternate && bounds.overlaps(size.bounds(otherPosition ?: size.default(other)))
    }
}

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
    val targetW = widthScale.coerceIn(MIN_CONTROL_SCALE, MAX_CONTROL_SCALE)
    val targetH = heightScale.coerceIn(MIN_CONTROL_SCALE, MAX_CONTROL_SCALE)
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

    val (targetW, targetH) = if (lockAspect) {
        lockedHandleScales(startPosition, startBounds, base, handle, rawW, rawH, availableW, availableH)
    } else {
        freeHandleScale(handle.dx, startPosition.widthScale, rawW, base.width, availableW) to
            freeHandleScale(handle.dy, startPosition.heightScale, rawH, base.height, availableH)
    }

    val safeW = targetW.coerceIn(MIN_CONTROL_SCALE, MAX_CONTROL_SCALE)
    val safeH = targetH.coerceIn(MIN_CONTROL_SCALE, MAX_CONTROL_SCALE)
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

internal fun editButtonBounds(
    layout: ControlLayout,
    button: ControlSize,
    cutouts: List<ControlBounds> = emptyList(),
    sizeOf: (Control) -> ControlSize,
): ControlBounds? {
    val maxX = button.canvasWidth - button.width
    val maxY = button.canvasHeight - button.height
    if (maxX < 0f || maxY < 0f) return null
    val centerX = maxX / 2f
    val occupied = layout.map { (control, position) ->
        val size = sizeOf(control).scaled(position)
        size.bounds(position ?: size.default(control))
    } + cutouts

    // A free rectangle can start at a wall or at the edge of an occupied rectangle.
    val columns = buildSet {
        add(centerX)
        add(0f)
        add(maxX)
        occupied.forEach { bounds ->
            add(floor(bounds.x - button.width))
            add(ceil(bounds.x + bounds.width))
        }
    }.filter { it in 0f..maxX }.sortedBy { abs(it - centerX) }
    val rows = (occupied.map { ceil(it.y + it.height) } + 0f).distinct().filter { it <= maxY }.sorted()
    for (y in rows) {
        for (x in columns) {
            val bounds = ControlBounds(x, y, button.width, button.height)
            if (occupied.none(bounds::overlaps)) return bounds
        }
    }
    return null
}
