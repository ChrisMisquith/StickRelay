package dev.tiltcontroller

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

internal fun Control.accent(): Color = when (this) {
    Control.B -> Color(0xFFFFA39E)
    Control.X -> Color(0xFF99C6FF)
    Control.Y -> Color(0xFFFFD482)
    else -> Mint
}

@Composable
internal fun ControllerControl(
    control: Control,
    state: ControllerState,
    editing: Boolean,
    selected: Boolean,
    blocked: Boolean,
    onToggleTilt: () -> Unit,
    onCalibrate: () -> Unit,
    onInput: (GamepadInput, Boolean) -> Unit,
    modifier: Modifier,
) {
    val value = if (editing) Neutral else state[control]
    val accent = control.accent()
    val tiltActive = control.kind == InputKind.TILT && !editing && state.calibrated
    val active = control.kind == InputKind.BUTTON && value != Neutral
    val input = if (editing || control.kind == InputKind.TILT) Modifier else Modifier.playInput(control, value, onInput)

    Surface(
        modifier = modifier.then(input),
        shape = if (control.kind == InputKind.STICK || control in FaceButtons) CircleShape else RoundedCornerShape(26),
        border = when {
            blocked -> BorderStroke(2.dp, Cockpit.error)
            selected -> BorderStroke(2.dp, Mint)
            editing -> BorderStroke(1.dp, Cockpit.outline)
            tiltActive -> BorderStroke(1.5.dp, Mint)
            control.kind == InputKind.TRIGGER || control.kind == InputKind.STEERING || control.kind == InputKind.TILT ->
                BorderStroke(1.dp, Cockpit.outline.copy(alpha = .58f))
            else -> null
        },
        color = when {
            control.kind == InputKind.DPAD -> Color.Transparent
            active -> accent
            tiltActive -> Mint.copy(alpha = .16f)
            else -> Cockpit.surface
        },
        contentColor = if (active) Cockpit.onPrimary else Cockpit.onSurface,
    ) {
        when (control.kind) {
            InputKind.STICK -> Stick(control, value, accent, tiltDriven = !editing && state.isTiltControlling(control))
            InputKind.DPAD -> DirectionPad(value)
            InputKind.TRIGGER -> Track(control, value.x, accent, horizontal = false)
            InputKind.STEERING -> Track(control, value.x, accent, horizontal = true)
            InputKind.TILT -> TiltButton(state, value.x, editing, onToggleTilt, onCalibrate)
            InputKind.BUTTON -> BoxWithConstraints(contentAlignment = Alignment.Center) {
                ControlLabel(
                    control.label,
                    width = maxWidth * .88f,
                    height = maxHeight * if (control in FaceButtons) .80f else .67f,
                    color = if (active) Cockpit.onPrimary else accent,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

internal val FaceButtons = setOf(Control.A, Control.B, Control.X, Control.Y)

@Composable
private fun Stick(control: Control, value: GamepadInput, accent: Color, tiltDriven: Boolean) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val boxWidth = maxWidth
        val boxHeight = maxHeight
        val diameter = minOf(boxWidth, boxHeight)
        Canvas(Modifier.matchParentSize()) {
            val outerSize = Size(size.width * .93f, size.height * .93f)
            val outerTopLeft = Offset((size.width - outerSize.width) / 2f, (size.height - outerSize.height) / 2f)
            drawOval(Cockpit.surfaceVariant, outerTopLeft, outerSize)
            drawOval(
                if (tiltDriven) accent.copy(alpha = .78f) else Cockpit.outline.copy(alpha = .62f),
                outerTopLeft,
                outerSize,
                style = Stroke(if (tiltDriven) 1.25.dp.toPx() else .65.dp.toPx()),
            )
            val point = center + Offset(value.x * size.width * STICK_TRAVEL, -value.y * size.height * STICK_TRAVEL)
            drawCircle(accent.copy(alpha = if (tiltDriven) .30f else .22f), size.minDimension * .15f, point)
            drawCircle(accent.copy(alpha = if (tiltDriven) .82f else .55f), size.minDimension * .15f, point, style = Stroke(.65.dp.toPx()))
        }
        ControlLabel(
            control.shortLabel,
            modifier = Modifier.absoluteOffset {
                val travelX = boxWidth.toPx() * STICK_TRAVEL
                val travelY = boxHeight.toPx() * STICK_TRAVEL
                IntOffset((value.x * travelX).roundToInt(), (-value.y * travelY).roundToInt())
            },
            color = if (tiltDriven) accent else Cockpit.onSurface.copy(alpha = .69f),
            width = diameter * .29f,
            height = diameter * .29f,
            limit = 26f,
        )
    }
}

@Composable
private fun DirectionPad(value: GamepadInput) {
    Canvas(Modifier.fillMaxSize()) {
        val armW = size.width * .29f
        val armH = size.height * .29f
        val radius = CornerRadius(minOf(armW, armH) * .21f)
        fun segment(x: Int, y: Int, active: Boolean) {
            val spacingX = armW * 1.13f
            val spacingY = armH * 1.13f
            val point = center + Offset(x * spacingX, y * spacingY) - Offset(armW / 2f, armH / 2f)
            drawRoundRect(if (active) Mint else Cockpit.surfaceVariant, point, Size(armW, armH), radius)
        }
        segment(0, 0, false)
        segment(0, -1, value.y > 0)
        segment(0, 1, value.y < 0)
        segment(-1, 0, value.x < 0)
        segment(1, 0, value.x > 0)
    }
}

@Composable
private fun Track(control: Control, value: Float, accent: Color, horizontal: Boolean) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val full = !horizontal && value == 1f && LocalControlSettings.current.highlightFull
        val labelWidth = maxWidth * if (horizontal) .53f else .85f
        val amountWidth = maxWidth * if (horizontal) .32f else .85f
        val labelHeight = maxHeight * if (horizontal) .72f else .35f
        val amountHeight = maxHeight * if (horizontal) .72f else .43f
        val gap = minOf(6.dp, maxWidth * .03f)
        Canvas(Modifier.matchParentSize()) {
            drawRect(Cockpit.surfaceVariant)
            if (horizontal) {
                val end = center.x + center.x * value
                drawRect(
                    accent.copy(alpha = .27f),
                    Offset(minOf(end, center.x), 0f),
                    Size(kotlin.math.abs(end - center.x), size.height),
                )
                drawLine(accent.copy(alpha = .72f), Offset(end, 0f), Offset(end, size.height), 1.dp.toPx())
            } else if (value > 0f) {
                val top = size.height * (1f - value)
                val fillHeight = size.height - top
                if (fillHeight > 0f) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = if (full) {
                                listOf(accent.copy(alpha = .45f), accent.copy(alpha = .75f))
                            } else {
                                listOf(accent.copy(alpha = .19f), accent.copy(alpha = .49f))
                            },
                            startY = top,
                            endY = size.height,
                        ),
                        topLeft = Offset(0f, top),
                        size = Size(size.width, fillHeight),
                    )
                }
            }
        }
        val label = if (horizontal) "Steering" else control.label
        val percent = (value * 100f).roundToInt()
        val amount = if (!horizontal && value < 1f && percent == 100) "99%" else "$percent%"
        val labels: @Composable () -> Unit = {
            val ink = if (full) Cockpit.onPrimary else Cockpit.onSurface
            ControlLabel(label, labelWidth, labelHeight, ink.copy(alpha = if (full) .95f else .65f), limit = 30f)
            ControlLabel(amount, amountWidth, amountHeight, ink.copy(alpha = if (full) 1f else .89f), limit = 34f)
        }
        if (horizontal) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
                labels()
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) { labels() }
        }
    }
}

@Composable
internal fun ControlLabel(
    text: String,
    width: Dp,
    height: Dp,
    color: Color,
    modifier: Modifier = Modifier,
    limit: Float = 42f,
    fontWeight: FontWeight = FontWeight.Medium,
) {
    val availableSize = minOf(height * .44f, width / (.65f * text.length + .35f))
    val pointSize = with(LocalDensity.current) { availableSize.toSp().value.coerceIn(4f, limit).sp }
    Text(
        text, modifier = modifier, color = color, fontSize = pointSize, lineHeight = pointSize * 1.15f,
        letterSpacing = 0.sp, fontWeight = fontWeight, maxLines = 1, softWrap = false,
    )
}

@Composable
private fun TiltButton(
    state: ControllerState,
    value: Float,
    editing: Boolean,
    onToggleTilt: () -> Unit,
    onCalibrate: () -> Unit,
) {
    val settings = LocalControlSettings.current
    val recenterOnTap = settings.tapToCenter && state.calibrated
    val interaction = if (editing) {
        Modifier
    } else {
        Modifier
            .combinedClickable(
                enabled = state.sensorReady,
                onClickLabel = when {
                    recenterOnTap -> "Recenter tilt"
                    state.calibrated -> "Turn off tilt steering"
                    else -> "Turn on and calibrate tilt steering"
                },
                onLongClickLabel = if (recenterOnTap) "Turn off tilt steering" else "Recenter tilt",
                role = Role.Button,
                hapticFeedbackEnabled = false,
                onClick = if (recenterOnTap) onCalibrate else onToggleTilt,
                onLongClick = if (recenterOnTap) onToggleTilt else onCalibrate,
            )
            .semantics(mergeDescendants = true) {
                contentDescription = "Tilt steering (${state.resolvedTiltTarget.shortLabel})"
                stateDescription = when {
                    !state.sensorAvailable -> "Unavailable"
                    !state.sensorReady -> "Starting sensor"
                    !state.calibrated -> "Off"
                    else -> "On, ${(value * 100f).roundToInt()}%"
                }
                if (state.sensorReady) {
                    customActions = listOf(
                        CustomAccessibilityAction("Recalibrate") {
                            onCalibrate()
                            true
                        },
                    )
                }
            }
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().then(interaction).padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        val iconSize = minOf(20.dp, maxHeight * .48f, maxWidth * .48f)
        val showLabel = maxWidth >= 52.dp
        val showTarget = (state.sensorAvailable || editing) && maxHeight >= 40.dp
        val labelWidth = (maxWidth - iconSize - 5.dp).coerceAtLeast(0.dp)
        val primaryHeight = maxHeight * if (showTarget) .56f else .84f
        val targetHeight = maxHeight * .4f
        val active = state.calibrated && !editing
        val iconColor = when {
            !state.sensorAvailable && !editing -> Cockpit.outline
            active -> Mint
            else -> Cockpit.onSurfaceVariant
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Canvas(Modifier.size(iconSize)) {
                val radius = size.minDimension * .42f
                val line = (size.minDimension * .11f).coerceAtLeast(1.5.dp.toPx())
                rotate(if (active) value * settings.tilt.fullAt else 0f) {
                    drawCircle(iconColor, radius, style = Stroke(line))
                    drawLine(iconColor, center, center + Offset(-.97f, -.24f) * radius, line, StrokeCap.Round)
                    drawLine(iconColor, center, center + Offset(.97f, -.24f) * radius, line, StrokeCap.Round)
                    drawLine(iconColor, center, center + Offset(0f, 1f) * radius, line, StrokeCap.Round)
                }
            }
            if (showLabel) {
                val target = state.resolvedTiltTarget.shortLabel
                val primaryText = when {
                    !state.sensorAvailable && !editing -> "N/A"
                    active -> "${(value * 100f).roundToInt()}%"
                    else -> "Tilt"
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    ControlLabel(
                        primaryText,
                        width = labelWidth,
                        height = primaryHeight,
                        color = if (active) Cockpit.onSurface else Cockpit.onSurfaceVariant,
                        limit = 26f,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    )
                    if (showTarget) {
                        ControlLabel(
                            target,
                            width = labelWidth,
                            height = targetHeight,
                            color = if (active) Mint else Cockpit.onSurfaceVariant.copy(alpha = .72f),
                            limit = 19f,
                        )
                    }
                }
            }
        }
    }
}
