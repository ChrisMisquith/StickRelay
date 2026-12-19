package dev.tiltcontroller

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val EditorPanelSurface = Color(0xF51D2829)

private enum class PaletteTab(val label: String, val controls: List<Control>) {
    BUTTONS(
        "Buttons",
        listOf(
            Control.A, Control.B, Control.X, Control.Y, Control.LB, Control.RB,
            Control.VIEW, Control.MENU, Control.GUIDE, Control.SHARE,
        ),
    ),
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
                                onStartDrag = { itemOrigin, touch -> onStartDrag(control, itemOrigin - origin + touch) },
                                onDrag = onDrag,
                                onEndDrag = onEndDrag,
                                onCancelDrag = onCancelDrag,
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
