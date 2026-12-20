package dev.tiltcontroller

import kotlin.math.sqrt

internal enum class InputKind { BUTTON, TRIGGER, STICK, DPAD, TILT, STEERING, WHEEL }

internal enum class Control(val label: String, val kind: InputKind = InputKind.BUTTON) {
    A("A"), B("B"), X("X"), Y("Y"),
    DPAD("D-pad", InputKind.DPAD),
    LS("Left stick", InputKind.STICK), RS("Right stick", InputKind.STICK),
    LS_CLICK("L3"), RS_CLICK("R3"), LB("LB"), RB("RB"),
    LT_ANALOG("LT", InputKind.TRIGGER), RT_ANALOG("RT", InputKind.TRIGGER),
    LT_BUTTON("LT"), RT_BUTTON("RT"),
    VIEW("View"), MENU("Menu"), GUIDE("Guide"), SHARE("Share"),
    TILT("Tilt steering", InputKind.TILT), STEERING("Steering slider", InputKind.STEERING),
    LEFT("Left"), RIGHT("Right"), BRAKE("Brake"), WHEEL("Wheel", InputKind.WHEEL);

    val nameInMenu: String
        get() = when (this) {
            LT_ANALOG, RT_ANALOG -> "$label analog"
            LT_BUTTON, RT_BUTTON -> "$label button"
            LS_CLICK -> "L3 · left stick click"
            RS_CLICK -> "R3 · right stick click"
            else -> label
        }

    val alternate: Control?
        get() = when (this) {
            LT_ANALOG -> LT_BUTTON
            RT_ANALOG -> RT_BUTTON
            LT_BUTTON -> LT_ANALOG
            RT_BUTTON -> RT_ANALOG
            else -> null
        }

    val shortLabel: String
        get() = when (this) {
            LS -> "LS"
            RS -> "RS"
            else -> label
        }
}

internal data class GamepadInput(val x: Float = 0f, val y: Float = 0f)

internal val Neutral = GamepadInput()

internal fun stickInput(x: Float, y: Float, response: Response = StickResponse): GamepadInput {
    val length = sqrt(x * x + y * y)
    val magnitude = response.apply(length * 100f)
    if (magnitude == 0f) return Neutral
    return GamepadInput(x / length * magnitude, y / length * magnitude)
}

internal fun dpadInput(x: Float, y: Float): GamepadInput {
    fun direction(value: Float) = when {
        value >= 0.27f -> 1f
        value <= -0.27f -> -1f
        else -> 0f
    }
    return GamepadInput(direction(x), direction(y))
}

internal data class ControllerState(
    val sensorAvailable: Boolean = false,
    val sensorReady: Boolean = false,
    val calibrated: Boolean = false,
    val tiltTarget: Control = Control.LS,
    val wheelTarget: Control = Control.LS,
    val sliderTarget: Control = Control.LS,
    val inputs: Map<Control, GamepadInput> = emptyMap(),
    val activeTouches: Set<Control> = emptySet(),
) {
    val resolvedTiltTarget: Control
        get() = if (tiltTarget == Control.RS) Control.RS else Control.LS

    operator fun get(control: Control): GamepadInput = when (control) {
        Control.LS, Control.RS -> resolvedStick(control)
        else -> inputs[control] ?: Neutral
    }

    fun isTiltControlling(stick: Control): Boolean =
        (stick == Control.LS || stick == Control.RS) &&
            calibrated &&
            resolvedTiltTarget == stick &&
            !isHeld(stick) && manualSteering(stick) == null

    fun withInput(control: Control, input: GamepadInput, touching: Boolean = false) = copy(
        inputs = if (input == Neutral) inputs - control else inputs + (control to input),
        activeTouches = if (touching) activeTouches + control else activeTouches - control,
    )

    fun releaseAll() = copy(inputs = emptyMap(), activeTouches = emptySet())

    private fun isHeld(control: Control) = control in activeTouches || control in inputs

    private fun digitalSteerInput(): GamepadInput? {
        val leftActive = Control.LEFT in inputs
        val rightActive = Control.RIGHT in inputs
        if (!leftActive && !rightActive) return null
        val x = (if (rightActive) 1f else 0f) - (if (leftActive) 1f else 0f)
        return GamepadInput(x)
    }

    private fun manualSteering(stick: Control): GamepadInput? {
        if (stick == wheelTarget && isHeld(Control.WHEEL)) return inputs[Control.WHEEL] ?: Neutral
        if (stick == Control.LS) digitalSteerInput()?.let { return it }
        if (stick == sliderTarget && isHeld(Control.STEERING)) return inputs[Control.STEERING] ?: Neutral
        return null
    }

    private fun resolvedStick(stick: Control): GamepadInput {
        if (isHeld(stick)) return inputs[stick] ?: Neutral
        manualSteering(stick)?.let { return it }
        if (calibrated && resolvedTiltTarget == stick) {
            return inputs[Control.TILT] ?: Neutral
        }
        return Neutral
    }
}

internal fun steeringAt(position: Float) = position.coerceIn(0f, 1f) * 2f - 1f
internal fun pedalAt(position: Float, response: Response = TriggerResponse) =
    response.apply(100f - position * 100f)

// Drawing and touch input must agree on the maximum thumb travel.
internal const val STICK_TRAVEL = .29f

internal fun Control.inputAt(
    x: Float,
    y: Float,
    width: Int,
    height: Int,
    settings: ControlSettings,
): GamepadInput {
    val w = width.coerceAtLeast(1)
    val h = height.coerceAtLeast(1)
    return when (kind) {
        InputKind.STICK -> stickInput(
            (x - width / 2f) / (w * STICK_TRAVEL),
            (height / 2f - y) / (h * STICK_TRAVEL),
            settings.response(this),
        )
        InputKind.DPAD -> dpadInput(x / w * 2f - 1f, 1f - y / h * 2f)
        InputKind.STEERING -> GamepadInput(steeringAt(x / w))
        InputKind.TRIGGER -> GamepadInput(pedalAt(y / h, settings.response(this)))
        else -> GamepadInput(1f)
    }
}
