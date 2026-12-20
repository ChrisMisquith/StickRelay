package dev.tiltcontroller

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
    val maxPanel = minOf(520.dp, width * .48f)
    val menuWidth = (width * .39f).coerceIn(minOf(276.dp, maxPanel), maxPanel)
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
    editor: LayoutEditorState,
    selected: Control?,
    profile: ControllerProfile,
    scale: EditorScale,
    onChangeProfile: (ControllerProfile) -> Unit,
    onConnection: (() -> Unit)?,
    onPresets: () -> Unit,
    onSettings: () -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier,
) {
    val feedback = editor.feedback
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
            if (selected != null && editor.resizing) {
                val position = editor.position(selected)
                SizePanel(
                    control = selected,
                    widthScale = position.widthScale,
                    heightScale = position.heightScale,
                    lockAspect = editor.lockAspect,
                    scale = scale,
                    onToggleLockAspect = { editor.lockAspect = !editor.lockAspect },
                    onResizeWidth = { editor.resizeAxis(selected, it, isWidth = true) },
                    onResizeHeight = { editor.resizeAxis(selected, it, isWidth = false) },
                    onResetSize = { editor.applyResize(selected, 1f, 1f) },
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (selected != null) {
                    SteeringOptions(selected, profile, onChangeProfile)
                    DockAction(if (editor.resizing) "Close size" else "Size", scale) { editor.resizing = !editor.resizing }
                    DockAction("Remove", scale) { editor.remove(selected) }
                }
                DockAction(if (editor.showMenu) "Close menu" else "Add controls", scale) { editor.showMenu = !editor.showMenu }
                DockAction("Presets", scale, onPresets)
                DockAction("Control settings", scale, onSettings)
                DockAction(if (editor.dockAtTop) "Dock bottom" else "Dock top", scale) { editor.dockAtTop = !editor.dockAtTop }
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
        val width = (widthScale * 100f).roundToInt()
        val size = if (control.fixedRatio) "$width%" else "$width% × ${(heightScale * 100f).roundToInt()}%"
        Text(
            "${control.label} · $size",
            fontSize = scale.bodySp,
            fontWeight = FontWeight.SemiBold,
            color = Cockpit.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!control.fixedRatio) {
            ChoiceStrip(listOf(false, true), lockAspect, { if (it) "Locked" else "Free" }, title = "Ratio") {
                if (it != lockAspect) onToggleLockAspect()
            }
        }
        TextButton(
            onClick = onResetSize,
            enabled = !isDefaultSize,
            modifier = Modifier.height(scale.chipHeight),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
        ) {
            Text("Reset", fontSize = scale.captionSp, maxLines = 1)
        }
    }
    if (control.fixedRatio) {
        SizeSliderRow(control.minScale, "↔", widthScale, "Control size", scale, onResizeWidth)
        return
    }
    SizeSliderRow(control.minScale, "W", widthScale, "Control width", scale, onResizeWidth)
    SizeSliderRow(control.minScale, "H", heightScale, "Control height", scale, onResizeHeight)
}

@Composable
private fun SizeSliderRow(
    minimum: Float,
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
            enabled = value > minimum,
            modifier = Modifier.size(scale.buttonHeight * .85f),
            contentPadding = PaddingValues(0.dp),
        ) { Text("−", fontSize = scale.titleSp) }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = minimum..MAX_CONTROL_SCALE,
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
