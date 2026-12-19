package dev.tiltcontroller

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.waterfall
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.view.ViewCompat
import dev.tiltcontroller.transport.LinkStatus

internal val Mint = Color(0xFF9CEAC9)
internal val Cockpit = darkColorScheme(
    background = Color(0xFF101617), surface = Color(0xFF1B2526), surfaceVariant = Color(0xFF2B3939),
    onSurface = Color(0xFFEDF6F2), onSurfaceVariant = Color(0xFFB7CAC3),
    primary = Mint, onPrimary = Color(0xFF10261E), outline = Color(0xFF778D84), error = Color(0xFFFFB4AB),
)

@Composable
internal fun ControllerScreen(
    state: ControllerState,
    layout: ControlLayout,
    tiltTarget: Control,
    editing: Boolean,
    connectionStatus: LinkStatus,
    onConnection: () -> Unit,
    onPresets: () -> Unit,
    onSettings: (Control?) -> Unit,
    onEdit: () -> Unit,
    onChangeLayout: (ControlLayout) -> Unit,
    onChangeTiltTarget: (Control) -> Unit,
    onDrivingLayout: () -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    onToggleTilt: () -> Unit,
    onCalibrate: () -> Unit,
    onInput: (Control, GamepadInput, Boolean) -> Unit,
) {
    val protectedInsets = WindowInsets.waterfall.union(WindowInsets.captionBar)
    val view = LocalView.current
    var cutouts by remember(view) { mutableStateOf(emptyList<ControlBounds>()) }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Cockpit.background)
            .windowInsetsPadding(protectedInsets).padding(4.dp)
            .onGloballyPositioned { coordinates ->
                val origin = coordinates.positionInWindow()
                val gap = 4f * view.resources.displayMetrics.density
                cutouts = ViewCompat.getRootWindowInsets(view)?.displayCutout?.boundingRects.orEmpty().map {
                    ControlBounds(
                        it.left - origin.x - gap, it.top - origin.y - gap,
                        it.width() + 2 * gap, it.height() + 2 * gap,
                    )
                }
            },
    ) {
        val density = LocalDensity.current
        val width = with(density) { maxWidth.toPx() }
        val height = with(density) { maxHeight.toPx() }
        val viewport = remember(width, height, density.density) {
            Control.entries.associateWith { controlSize(it, width, height, density.density) }
        }
        val toolbar = remember(layout, viewport, cutouts) {
            toolbarPlacement(layout, viewport, cutouts, width, height, density)
        }
        BackHandler(enabled = !editing && toolbar.bounds == null, onBack = onEdit)
        val current = rememberUpdatedState(layout)
        val change = rememberUpdatedState(onChangeLayout)
        val editor = remember(editing, viewport) { LayoutEditorState(current, change, viewport) }
        val ui = remember(maxWidth, maxHeight) { editorScale(maxWidth, maxHeight) }
        var canvasOrigin by remember { mutableStateOf(Offset.Zero) }

        with(editor) {
            BackHandler(enabled = editing) {
                when {
                    showMenu -> showMenu = false
                    resizing -> resizing = false
                    else -> onCancel()
                }
            }

            val dockWidth = maxWidth - if (showMenu) ui.menuWidth else 0.dp
            Box(Modifier.fillMaxSize().onGloballyPositioned { canvasOrigin = it.positionInRoot() }) {
                if (editing) EditGridDots()

                val displayState = if (editing) state.copy(tiltTarget = tiltTarget) else state
                for ((control, position) in layout) key(control) {
                    val base = viewport.getValue(control)
                    val activeMove = drag?.takeIf { it.control == control && !it.fromMenu }
                    val activeResize = resizeDrag?.takeIf { it.control == control }
                    val placed = when {
                        activeResize != null -> activeResize.previewPosition
                        activeMove != null -> base.movedTo(activeMove.point.x, activeMove.point.y, position)
                        else -> position ?: base.default(control)
                    }
                    val sizing = base.scaled(placed)
                    val isBlocked = when {
                        activeResize != null -> activeResize.blocked
                        activeMove != null -> !layout.canPlace(control, placed, viewport::getValue)
                        else -> false
                    }
                    val move = if (editing) Modifier.moveGestures(control, editor) else Modifier
                    val z = when {
                        activeMove != null || activeResize != null -> 3f
                        selected == control -> 1f
                        else -> 0f
                    }
                    ControllerControl(
                        control, displayState, editing, selected == control, isBlocked,
                        onToggleTilt, onCalibrate, { input, touching -> onInput(control, input, touching) },
                        Modifier.zIndex(z).place(sizing.bounds(placed)).then(move),
                    )
                }

                val chosenControl = selected?.takeIf(layout::containsKey)
                if (editing && chosenControl != null && drag == null) {
                    val activeResize = resizeDrag?.takeIf { it.control == chosenControl }
                    val chosenPosition = activeResize?.previewPosition ?: layout.positionOf(chosenControl, viewport)
                    val chosenBounds = viewport.getValue(chosenControl).scaled(chosenPosition).bounds(chosenPosition)
                    ResizeHandles(
                        control = chosenControl,
                        bounds = chosenBounds,
                        position = chosenPosition,
                        canvasWidth = width,
                        canvasHeight = height,
                        scale = ui,
                        activeDrag = activeResize,
                        onStart = { handle, bounds -> startResize(chosenControl, handle, bounds) },
                        onDrag = editor::resizeBy,
                        onEnd = editor::endResize,
                        onCancel = { resizeDrag = null },
                    )
                }

                val menuDrag = drag?.takeIf { it.fromMenu }
                if (showMenu) {
                    ControlPalette(
                        layout = layout,
                        sensorAvailable = state.sensorAvailable,
                        origin = canvasOrigin,
                        scale = ui,
                        onClose = { showMenu = false },
                        onPreset = { useDriving ->
                            clearSelection()
                            showMenu = false
                            if (useDriving) onDrivingLayout() else onChangeLayout(XboxLayout)
                        },
                        onAdd = editor::add,
                        onStartDrag = { control, point ->
                            feedback = null
                            drag = LayoutDrag(control, point, true)
                        },
                        onDrag = { move(it) },
                        onEndDrag = { endMove() },
                        onCancelDrag = { drag = null },
                        modifier = Modifier.align(Alignment.CenterStart).zIndex(4f)
                            .windowInsetsPadding(WindowInsets.displayCutout).width(ui.menuWidth)
                            .fillMaxHeight().padding(ui.panelPadding * .35f).alpha(if (drag == null) 1f else 0f),
                    )
                }
                if (menuDrag != null) {
                    val sizing = viewport.getValue(menuDrag.control)
                    val position = sizing.atCenter(menuDrag.point.x, menuDrag.point.y)
                    ControllerControl(
                        menuDrag.control, displayState, true, true,
                        !layout.canPlace(menuDrag.control, position, viewport::getValue),
                        {}, {}, { _, _ -> }, Modifier.zIndex(5f).place(sizing.bounds(position)),
                    )
                }
                if (editing && drag == null && resizeDrag == null) {
                    val alignment = when {
                        dockAtTop && showMenu -> Alignment.TopEnd
                        dockAtTop -> Alignment.TopCenter
                        showMenu -> Alignment.BottomEnd
                        else -> Alignment.BottomCenter
                    }
                    EditorDock(
                        editor = editor,
                        selected = chosenControl,
                        tiltTarget = tiltTarget,
                        scale = ui,
                        onToggleTiltTarget = { onChangeTiltTarget(if (tiltTarget == Control.RS) Control.LS else Control.RS) },
                        onConnection = onConnection.takeUnless { toolbar.includesPc },
                        onPresets = {
                            clearSelection()
                            showMenu = false
                            onPresets()
                        },
                        onSettings = { onSettings(chosenControl) },
                        onCancel = onCancel,
                        onSave = onSave,
                        modifier = Modifier.align(alignment).zIndex(6f).widthIn(max = minOf(dockWidth, ui.dockMaxWidth))
                            .padding(ui.panelPadding * .35f),
                    )
                }
            }
        }
        if (!editing && toolbar.bounds != null) {
            ControllerToolbar(
                connectionStatus, onEdit, onConnection.takeIf { toolbar.includesPc },
                Modifier.place(toolbar.bounds),
            )
        }
    }
}
