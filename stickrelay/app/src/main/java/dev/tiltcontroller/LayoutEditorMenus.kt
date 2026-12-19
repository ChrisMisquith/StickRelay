package dev.tiltcontroller

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

private val EditorPanelSurface = Color(0xF51D2829)
private val DockSurface = Color(0xF0222E2F)

internal data class EditorScale(
    val menuWidth: Dp,
    val menuColumns: Int,
    val panelRadius: Dp,
    val panelPadding: Dp,
    val itemSpacing: Dp,
    val tileMinHeight: Dp,
    val tileIconSize: Dp,
    val titleSp: TextUnit,
    val bodySp: TextUnit,
    val captionSp: TextUnit,
    val chipHeight: Dp,
    val buttonHeight: Dp,
    val buttonPaddingH: Dp,
    val axisLabelWidth: Dp,
    val percentLabelWidth: Dp,
    val handleVisual: Dp,
    val handleTouch: Dp,
    val dockMaxWidth: Dp,
)

internal fun editorScale(width: Dp, height: Dp): EditorScale {
    val shortest = minOf(width.value, height.value)
    // Scale smoothly from ~320dp phone landscape up to 800dp+ tablets.
    val t = ((shortest - 320f) / 480f).coerceIn(0f, 1f)
    val menuWidth = (width * .39f).coerceIn(minOf(276.dp, width * .50f), minOf(520.dp, width * .48f))
    return EditorScale(
        menuWidth = menuWidth,
        menuColumns = if (menuWidth >= 460.dp) 3 else 2,
        panelRadius = (16f + 8f * t).dp,
        panelPadding = (10f + 10f * t).dp,
        itemSpacing = (6f + 6f * t).dp,
        tileMinHeight = (58f + 34f * t).dp,
        tileIconSize = (24f + 16f * t).dp,
        titleSp = (15f + 7f * t).sp,
        bodySp = (12f + 4.5f * t).sp,
        captionSp = (10f + 3f * t).sp,
        chipHeight = (32f + 12f * t).dp,
        buttonHeight = (36f + 14f * t).dp,
        buttonPaddingH = (7f + 2.5f * t).dp,
        axisLabelWidth = (20f + 8f * t).dp,
        percentLabelWidth = (40f + 12f * t).dp,
        handleVisual = (11f + 4f * t).dp,
        handleTouch = (28f + 12f * t).dp,
        dockMaxWidth = (480f + 260f * t).dp,
    )
}

@Composable
internal fun EditorDock(
    selected: Control?,
    widthScale: Float,
    heightScale: Float,
    lockAspect: Boolean,
    tiltTarget: Control,
    resizing: Boolean,
    showMenu: Boolean,
    dockAtTop: Boolean,
    feedback: String?,
    scale: EditorScale,
    onToggleTiltTarget: () -> Unit,
    onToggleLockAspect: () -> Unit,
    onResizeWidth: (Float) -> Unit,
    onResizeHeight: (Float) -> Unit,
    onResetSize: () -> Unit,
    onToggleSize: () -> Unit,
    onRemove: () -> Unit,
    onToggleMenu: () -> Unit,
    onMoveDock: () -> Unit,
    onConnection: (() -> Unit)?,
    onSettings: () -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(scale.panelRadius),
        color = DockSurface,
        border = BorderStroke(1.dp, Cockpit.outline.copy(alpha = .42f)),
        shadowElevation = 8.dp,
    ) {
        Column(
            Modifier.padding(horizontal = scale.panelPadding, vertical = scale.panelPadding * .45f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (feedback != null) {
                Text(
                    feedback,
                    modifier = Modifier.padding(vertical = 2.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    color = Cockpit.error,
                    fontSize = scale.captionSp,
                    fontWeight = FontWeight.Medium,
                )
            }
            if (selected != null && resizing) {
                SizePanel(
                    control = selected,
                    widthScale = widthScale,
                    heightScale = heightScale,
                    lockAspect = lockAspect,
                    scale = scale,
                    onToggleLockAspect = onToggleLockAspect,
                    onResizeWidth = onResizeWidth,
                    onResizeHeight = onResizeHeight,
                    onResetSize = onResetSize,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (selected != null) {
                    if (selected == Control.TILT) {
                        DockAction("Steers: ${tiltTarget.shortLabel}", scale, onToggleTiltTarget)
                    }
                    DockAction(if (resizing) "Close size" else "Size", scale, onToggleSize)
                    DockAction("Remove", scale, onRemove)
                }
                DockAction(if (showMenu) "Close menu" else "Add controls", scale, onToggleMenu)
                DockAction("Control settings", scale, onSettings)
                DockAction(if (dockAtTop) "Dock bottom" else "Dock top", scale, onMoveDock)
                if (onConnection != null) {
                    DockAction("PC connection", scale, onConnection)
                }
                DockAction("Cancel", scale, onCancel)
                Button(
                    onClick = onSave,
                    modifier = Modifier.padding(start = 4.dp).heightIn(min = scale.buttonHeight),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                ) {
                    Text("Done", fontSize = scale.bodySp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun DockAction(label: String, scale: EditorScale, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.heightIn(min = scale.buttonHeight),
        contentPadding = PaddingValues(horizontal = scale.buttonPaddingH, vertical = 0.dp),
    ) {
        Text(label, fontSize = scale.bodySp, maxLines = 1)
    }
}

@Composable
private fun SizePanel(
    control: Control,
    widthScale: Float,
    heightScale: Float,
    lockAspect: Boolean,
    scale: EditorScale,
    onToggleLockAspect: () -> Unit,
    onResizeWidth: (Float) -> Unit,
    onResizeHeight: (Float) -> Unit,
    onResetSize: () -> Unit,
) {
    val isDefaultSize = abs(widthScale - 1f) < SCALE_EPSILON && abs(heightScale - 1f) < SCALE_EPSILON
    Row(
        Modifier.fillMaxWidth().padding(bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(scale.itemSpacing),
    ) {
        Text(
            "${control.label} · ${(widthScale * 100f).roundToInt()}% × ${(heightScale * 100f).roundToInt()}%",
            fontSize = scale.bodySp,
            fontWeight = FontWeight.SemiBold,
            color = Cockpit.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        FilterChip(
            selected = lockAspect,
            onClick = onToggleLockAspect,
            modifier = Modifier.height(scale.chipHeight),
            label = {
                Text(if (lockAspect) "Ratio locked" else "Lock ratio", fontSize = scale.captionSp, maxLines = 1)
            },
        )
        TextButton(
            onClick = onResetSize,
            enabled = !isDefaultSize,
            modifier = Modifier.height(scale.chipHeight),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
        ) {
            Text("Reset", fontSize = scale.captionSp, maxLines = 1)
        }
    }
    SizeSliderRow("W", widthScale, "Control width", scale, onResizeWidth)
    SizeSliderRow("H", heightScale, "Control height", scale, onResizeHeight)
}

@Composable
private fun SizeSliderRow(
    axisLabel: String,
    value: Float,
    description: String,
    scale: EditorScale,
    onChange: (Float) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = scale.buttonHeight * .82f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            axisLabel,
            fontSize = scale.bodySp,
            fontWeight = FontWeight.SemiBold,
            color = Mint,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(scale.axisLabelWidth),
        )
        TextButton(
            onClick = { onChange(value - CONTROL_SCALE_STEP) },
            enabled = value > MIN_CONTROL_SCALE,
            modifier = Modifier.size(scale.buttonHeight * .85f),
            contentPadding = PaddingValues(0.dp),
        ) { Text("−", fontSize = scale.titleSp) }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = MIN_CONTROL_SCALE..MAX_CONTROL_SCALE,
            colors = SliderDefaults.colors(
                thumbColor = Mint,
                activeTrackColor = Mint,
                inactiveTrackColor = Cockpit.outline.copy(alpha = .40f),
            ),
            modifier = Modifier.weight(1f).semantics { contentDescription = description },
        )
        TextButton(
            onClick = { onChange(value + CONTROL_SCALE_STEP) },
            enabled = value < MAX_CONTROL_SCALE,
            modifier = Modifier.size(scale.buttonHeight * .85f),
            contentPadding = PaddingValues(0.dp),
        ) { Text("+", fontSize = scale.titleSp) }
        Text(
            "${(value * 100f).roundToInt()}%",
            fontSize = scale.captionSp,
            color = Cockpit.onSurfaceVariant,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.width(scale.percentLabelWidth),
        )
    }
}

private enum class PaletteTab(val label: String, val controls: List<Control>) {
    BUTTONS("Buttons", listOf(Control.A, Control.B, Control.X, Control.Y, Control.LB, Control.RB, Control.VIEW, Control.MENU, Control.GUIDE, Control.SHARE)),
    STICKS("Sticks", listOf(Control.DPAD, Control.LS, Control.RS, Control.LS_CLICK, Control.RS_CLICK)),
    TRIGGERS("Triggers", listOf(Control.LT_ANALOG, Control.RT_ANALOG, Control.LT_BUTTON, Control.RT_BUTTON)),
    MORE("More", listOf(Control.TILT, Control.STEERING, Control.LEFT, Control.RIGHT, Control.BRAKE)),
}

@Composable
internal fun ControlPalette(
    layout: ControlLayout,
    sensorAvailable: Boolean,
    origin: Offset,
    scale: EditorScale,
    onClose: () -> Unit,
    onPreset: (Boolean) -> Unit,
    onAdd: (Control) -> Unit,
    onStartDrag: (Control, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onEndDrag: () -> Unit,
    onCancelDrag: () -> Unit,
    modifier: Modifier,
) {
    var tab by remember { mutableStateOf(PaletteTab.BUTTONS) }
    val dragStart by rememberUpdatedState(onStartDrag)
    val move by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onEndDrag)
    val cancel by rememberUpdatedState(onCancelDrag)
    val canvasOrigin by rememberUpdatedState(origin)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(scale.panelRadius),
        color = EditorPanelSurface,
        border = BorderStroke(1.dp, Cockpit.outline.copy(alpha = .42f)),
        shadowElevation = 8.dp,
    ) {
        Column(Modifier.fillMaxSize().padding(scale.panelPadding)) {
            PaletteHeader(scale, onClose)
            Spacer(Modifier.height(scale.itemSpacing))
            PaletteTabBar(selected = tab, scale = scale, onSelect = { tab = it })
            Spacer(Modifier.height(scale.itemSpacing))
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(scale.itemSpacing),
            ) {
                for (line in tab.controls.chunked(scale.menuColumns)) {
                    Row(
                        Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(scale.itemSpacing),
                    ) {
                        for (control in line) key(control) {
                            PaletteTile(
                                control = control,
                                placed = control in layout,
                                unavailable = control == Control.TILT && !sensorAvailable,
                                scale = scale,
                                onAdd = { onAdd(control) },
                                onStartDrag = { itemOrigin, touch -> dragStart(control, itemOrigin - canvasOrigin + touch) },
                                onDrag = { move(it) },
                                onEndDrag = { end() },
                                onCancelDrag = { cancel() },
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                        repeat(scale.menuColumns - line.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                if (tab == PaletteTab.MORE) {
                    Spacer(Modifier.height(scale.itemSpacing * .5f))
                    Text(
                        "Layout presets",
                        fontSize = scale.captionSp,
                        fontWeight = FontWeight.SemiBold,
                        color = Cockpit.onSurfaceVariant,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(scale.itemSpacing)) {
                        PresetCard("Xbox default", "Full gamepad", scale, Modifier.weight(1f)) { onPreset(false) }
                        PresetCard("Driving layout", "Tilt & pedals", scale, Modifier.weight(1f)) { onPreset(true) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PaletteHeader(scale: EditorScale, onClose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(scale.itemSpacing),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "Add controls",
                fontSize = scale.titleSp,
                fontWeight = FontWeight.SemiBold,
                color = Cockpit.onSurface,
                maxLines = 1,
            )
            Text(
                "Drag onto layout or tap to add",
                fontSize = scale.captionSp,
                color = Cockpit.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Surface(
            onClick = onClose,
            modifier = Modifier.size(scale.buttonHeight * .88f).semantics { contentDescription = "Close add controls menu" },
            shape = CircleShape,
            color = Cockpit.surface,
            border = BorderStroke(1.dp, Cockpit.outline.copy(alpha = .38f)),
        ) {
            Canvas(Modifier.fillMaxSize().padding(scale.buttonHeight * .26f)) {
                val stroke = 2.dp.toPx()
                drawLine(Cockpit.onSurfaceVariant, Offset.Zero, Offset(size.width, size.height), stroke, StrokeCap.Round)
                drawLine(Cockpit.onSurfaceVariant, Offset(size.width, 0f), Offset(0f, size.height), stroke, StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun PaletteTabBar(selected: PaletteTab, scale: EditorScale, onSelect: (PaletteTab) -> Unit) {
    val scrollIfNarrow = scale.menuWidth < 250.dp
    Surface(
        shape = RoundedCornerShape(scale.panelRadius * .6f),
        color = Cockpit.surface,
        border = BorderStroke(1.dp, Cockpit.outline.copy(alpha = .28f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        val rowModifier = Modifier.fillMaxWidth()
            .then(if (scrollIfNarrow) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
            .padding(3.dp)
        Row(rowModifier, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (section in PaletteTab.entries) {
                val isSelected = selected == section
                Surface(
                    onClick = { onSelect(section) },
                    modifier = (if (scrollIfNarrow) Modifier else Modifier.weight(1f)).height(scale.chipHeight),
                    shape = RoundedCornerShape(scale.panelRadius * .48f),
                    color = if (isSelected) Mint.copy(alpha = .2f) else Color.Transparent,
                    border = if (isSelected) BorderStroke(1.dp, Mint.copy(alpha = .7f)) else null,
                ) {
                    Box(Modifier.padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                        Text(
                            section.label,
                            fontSize = scale.captionSp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isSelected) Mint else Cockpit.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PaletteTile(
    control: Control,
    placed: Boolean,
    unavailable: Boolean,
    scale: EditorScale,
    onAdd: () -> Unit,
    onStartDrag: (Offset, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onEndDrag: () -> Unit,
    onCancelDrag: () -> Unit,
    modifier: Modifier,
) {
    val enabled = !placed && !unavailable
    var itemOrigin by remember { mutableStateOf(Offset.Zero) }
    val startCallback by rememberUpdatedState(onStartDrag)
    val dragCallback by rememberUpdatedState(onDrag)
    val endCallback by rememberUpdatedState(onEndDrag)
    val cancelCallback by rememberUpdatedState(onCancelDrag)
    val gesture = if (enabled) Modifier.pointerInput(control) {
        detectDragGestures(
            onDragStart = { touch -> startCallback(itemOrigin, touch) },
            onDrag = { change, delta ->
                change.consume()
                dragCallback(delta)
            },
            onDragEnd = { endCallback() },
            onDragCancel = { cancelCallback() },
        )
    } else Modifier
    val label = when (control) {
        Control.LS_CLICK -> "L3 click"
        Control.RS_CLICK -> "R3 click"
        else -> control.nameInMenu
    }
    val borderColor = when {
        placed -> Mint.copy(alpha = .28f)
        unavailable -> Cockpit.outline.copy(alpha = .2f)
        else -> Cockpit.outline.copy(alpha = .42f)
    }
    Surface(
        onClick = onAdd,
        enabled = enabled,
        modifier = modifier.heightIn(min = scale.tileMinHeight)
            .onGloballyPositioned { itemOrigin = it.positionInRoot() }
            .then(gesture),
        shape = RoundedCornerShape(scale.panelRadius * .68f),
        color = if (enabled) Cockpit.surface else Cockpit.surface.copy(alpha = .5f),
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = scale.itemSpacing, vertical = scale.itemSpacing * 1.15f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(scale.itemSpacing * .65f, Alignment.Top),
        ) {
            Box(Modifier.height(scale.tileIconSize), contentAlignment = Alignment.Center) {
                ControlPreviewIcon(control, scale.tileIconSize, enabled)
            }
            Text(
                label,
                fontSize = scale.bodySp,
                fontWeight = FontWeight.Medium,
                color = if (enabled) Cockpit.onSurface else Cockpit.onSurfaceVariant.copy(alpha = .65f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (placed || unavailable) {
                Text(
                    if (placed) "Added" else "No sensor",
                    fontSize = scale.captionSp,
                    color = if (placed) Mint.copy(alpha = .75f) else Cockpit.error.copy(alpha = .75f),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun PresetCard(
    title: String,
    subtitle: String,
    scale: EditorScale,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = scale.buttonHeight * 1.3f),
        shape = RoundedCornerShape(scale.panelRadius * .68f),
        color = Mint.copy(alpha = .12f),
        border = BorderStroke(1.dp, Mint.copy(alpha = .45f)),
    ) {
        Column(
            Modifier.padding(horizontal = scale.itemSpacing * 1.2f, vertical = scale.itemSpacing),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(title, fontSize = scale.bodySp, fontWeight = FontWeight.SemiBold, color = Mint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontSize = scale.captionSp, color = Cockpit.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
