package dev.tiltcontroller

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

internal const val MIN_CONTROL_SCALE = 0.40f
internal const val MAX_CONTROL_SCALE = 2.60f
internal const val CONTROL_SCALE_STEP = 0.05f
internal const val SCALE_EPSILON = 0.001f
internal val FaceButtons = setOf(Control.A, Control.B, Control.X, Control.Y)
internal val Control.circular get() = kind == InputKind.STICK || this == Control.WHEEL || this in FaceButtons
internal val Control.fixedRatio get() = circular || this == Control.DPAD
internal val Control.minScale get() = if (this == Control.TILT) 1f else MIN_CONTROL_SCALE
private const val DPAD_FOOTPRINT = 0.76f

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
    val fixedRatio: Boolean = false,
) {
    private val horizontalTravel get() = (canvasWidth - width).coerceAtLeast(0f)
    private val verticalTravel get() = (canvasHeight - height).coerceAtLeast(0f)

    // Players can deliberately place controls across the camera cutout.
    fun bounds(position: ControlPosition) =
        ControlBounds(position.x * horizontalTravel, position.y * verticalTravel, width, height)

    fun atCenter(x: Float, y: Float) =
        ControlPosition(0f, 0f).movedBy(x - width / 2, y - height / 2, horizontalTravel, verticalTravel)

    fun movedTo(x: Float, y: Float, original: ControlPosition?): ControlPosition {
        val w = original?.widthScale ?: 1f
        val h = original?.heightScale ?: 1f
        return scaled(w, h).atCenter(x, y).sized(w, h)
    }

    fun scaled(widthScale: Float, heightScale: Float = widthScale): ControlSize {
        val w = (width * widthScale).coerceAtMost(canvasWidth)
        val h = (height * heightScale).coerceAtMost(canvasHeight)
        return if (fixedRatio) copy(width = minOf(w, h), height = minOf(w, h))
        else copy(width = w, height = h)
    }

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
    Control.WHEEL -> ControlPosition(.25f, .55f)
    Control.STEERING -> ControlPosition(.22f, .55f)
    Control.LEFT -> ControlPosition(.08f, .58f)
    Control.RIGHT -> ControlPosition(.22f, .58f)
    Control.BRAKE -> ControlPosition(.88f, .83f)
}

private val WideButtons = setOf(Control.MENU, Control.VIEW, Control.SHARE, Control.BRAKE)

internal fun controlSize(control: Control, width: Float, height: Float, density: Float): ControlSize {
    val dp = when (control.kind) {
        InputKind.STICK, InputKind.DPAD -> minOf(104f * density, width * .15f, height * .35f)
        InputKind.BUTTON -> minOf(54f * density, width * .086f, height * .16f)
        else -> 0f
    }
    val wideButtonWidth = minOf(70f * density, width * .105f)
    val size = when (control.kind) {
        InputKind.TILT -> 112f * density to 48f * density
        InputKind.WHEEL -> minOf(184f * density, height * .53f, width * .32f).let { it to it }
        InputKind.DPAD -> (dp * DPAD_FOOTPRINT).let { it to it }
        InputKind.STEERING -> minOf(198f * density, width * .30f) to minOf(84f * density, height * .36f)
        InputKind.TRIGGER -> minOf(67f * density, width * .13f) to minOf(105f * density, height * .28f)
        InputKind.BUTTON -> if (control in WideButtons) {
            wideButtonWidth to dp
        } else dp to dp
        else -> dp to dp
    }
    return ControlSize(size.first, size.second, width, height, control.fixedRatio)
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
