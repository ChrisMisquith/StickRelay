package dev.tiltcontroller

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.waterfall
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.stateDescription
import androidx.core.view.ViewCompat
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.tiltcontroller.transport.LinkStatus
import kotlin.math.roundToInt

internal val Mint = Color(0xFF9CEAC9)
private val EditButtonWidth = 104.dp
private val EditButtonHeight = 48.dp
private val PcButtonWidth = 62.dp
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
    MaterialTheme(colorScheme = Cockpit) {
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
            val playfieldWidthPx = with(density) { maxWidth.toPx() }
            val playfieldHeightPx = with(density) { maxHeight.toPx() }
            val buttonWidthPx = with(density) { minOf(EditButtonWidth, maxWidth).toPx() }
            val buttonHeightPx = with(density) { EditButtonHeight.toPx() }
            val toolbarWidthPx = with(density) { (EditButtonWidth + PcButtonWidth).toPx() }
            val (toolbarBounds, editBounds) = remember(layout, playfieldWidthPx, playfieldHeightPx, buttonWidthPx, buttonHeightPx, density, cutouts) {
                fun freeBounds(width: Float) = editButtonBounds(
                    layout, ControlSize(width, buttonHeightPx, playfieldWidthPx, playfieldHeightPx), cutouts,
                ) { control ->
                    controlSize(control, playfieldWidthPx, playfieldHeightPx, density.density)
                }
                // Prefer breathing room beside the game buttons on custom layouts.
                val gap = with(density) { 10.dp.toPx() }
                val spaced = freeBounds(toolbarWidthPx + 2 * gap)
                val toolbar = if (spaced != null && spaced.y == 0f) {
                    spaced.copy(x = spaced.x + gap, width = toolbarWidthPx)
                } else freeBounds(toolbarWidthPx)
                toolbar to (toolbar ?: freeBounds(buttonWidthPx))
            }
            BackHandler(enabled = !editing && editBounds == null, onBack = onEdit)
            ControlCanvas(
                state = state,
                layout = layout,
                tiltTarget = tiltTarget,
                editing = editing,
                onConnection = onConnection.takeIf { toolbarBounds == null },
                onChangeLayout = onChangeLayout,
                onChangeTiltTarget = onChangeTiltTarget,
                onDrivingLayout = onDrivingLayout,
                onCancel = onCancel,
                onSave = onSave,
                onToggleTilt = onToggleTilt,
                onCalibrate = onCalibrate,
                onInput = onInput,
            )
            if (!editing && editBounds != null) {
                ControllerToolbar(connectionStatus, onEdit, onConnection.takeIf { toolbarBounds != null }, Modifier.place(editBounds))
            }
        }
    }
}

@Composable
private fun ControllerToolbar(status: LinkStatus, onEdit: () -> Unit, onPc: (() -> Unit)?, modifier: Modifier) {
    val shape = RoundedCornerShape(13.dp)
    val ink = Cockpit.onSurfaceVariant
    val indicator = when (status) {
        LinkStatus.CONNECTED -> Mint
        LinkStatus.CONNECTING, LinkStatus.WAITING -> Color(0xFFFFCD78)
        LinkStatus.FAILED -> Cockpit.error
        LinkStatus.OFFLINE -> Cockpit.outline
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        // The visible surface is slimmer than the 48 dp tap targets.
        Box(Modifier.fillMaxSize().padding(bottom = 10.dp).background(Cockpit.surface, shape)
            .border(1.dp, Cockpit.outline.copy(alpha = .32f), shape))
        Row(Modifier.fillMaxSize().clip(shape), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.width(EditButtonWidth).fillMaxHeight().clickable(onClick = onEdit).padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Canvas(Modifier.size(13.dp)) {
                    val tile = size.width * .42f
                    for (i in 0..3) {
                        val step = size.width - tile
                        drawRoundRect(
                            if (i == 1) Mint else ink, Offset(i % 2 * step, i / 2 * step),
                            androidx.compose.ui.geometry.Size(tile, tile),
                            androidx.compose.ui.geometry.CornerRadius(1.dp.toPx()),
                        )
                    }
                }
                Text("Edit layout", style = MaterialTheme.typography.labelMedium, color = ink, maxLines = 1)
            }
            if (onPc != null) {
                Box(Modifier.padding(bottom = 10.dp).width(1.dp).height(18.dp).background(Cockpit.outline.copy(alpha = .38f)))
                Row(
                    Modifier.weight(1f).fillMaxHeight().clickable(onClick = onPc).padding(bottom = 10.dp).semantics {
                        stateDescription = if (status == LinkStatus.OFFLINE) "Disconnected" else status.label
                    },
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Canvas(Modifier.size(7.dp)) { drawCircle(indicator) }
                    Text("PC", style = MaterialTheme.typography.labelMedium,
                        color = if (status == LinkStatus.CONNECTED) Mint else ink)
                }
            }
        }
    }
}

private data class LayoutDrag(val control: Control, val point: Offset, val fromMenu: Boolean)

@Composable
private fun ControlCanvas(
    state: ControllerState,
    layout: ControlLayout,
    tiltTarget: Control,
    editing: Boolean,
    onConnection: (() -> Unit)?,
    onChangeLayout: (ControlLayout) -> Unit,
    onChangeTiltTarget: (Control) -> Unit,
    onDrivingLayout: () -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    onToggleTilt: () -> Unit,
    onCalibrate: () -> Unit,
    onInput: (Control, GamepadInput, Boolean) -> Unit,
) {
    var showMenu by remember(editing) { mutableStateOf(false) }
    var selected by remember(editing) { mutableStateOf<Control?>(null) }
    var feedback by remember(editing) { mutableStateOf<String?>(null) }
    var resizing by remember(editing) { mutableStateOf(false) }
    var lockAspect by remember(editing) { mutableStateOf(false) }
    var dockAtTop by remember(editing) { mutableStateOf(false) }
    BackHandler(enabled = editing) {
        when {
            showMenu -> showMenu = false
            resizing -> resizing = false
            else -> onCancel()
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val ui = remember(maxWidth, maxHeight) { editorScale(maxWidth, maxHeight) }
        val dockWidth = maxWidth - if (showMenu) ui.menuWidth else 0.dp
        val width = with(density) { maxWidth.toPx() }
        val height = with(density) { maxHeight.toPx() }
        val viewport = remember(width, height, density.density) {
            Control.entries.associateWith { controlSize(it, width, height, density.density) }
        }
        val currentLayout by rememberUpdatedState(layout)
        val changeLayout by rememberUpdatedState(onChangeLayout)
        val currentLockAspect by rememberUpdatedState(lockAspect)
        var drag by remember(editing, viewport) { mutableStateOf<LayoutDrag?>(null) }
        var resizeDrag by remember(editing, viewport) { mutableStateOf<ResizeDrag?>(null) }
        var canvasOrigin by remember { mutableStateOf(Offset.Zero) }

        fun select(control: Control) {
            selected = control
            feedback = null
        }

        fun positionOf(control: Control): ControlPosition {
            val base = viewport.getValue(control)
            return currentLayout[control] ?: base.default(control)
        }

        fun center(control: Control): Offset {
            val position = positionOf(control)
            val bounds = viewport.getValue(control).scaled(position).bounds(position)
            return Offset(bounds.x + bounds.width / 2f, bounds.y + bounds.height / 2f)
        }

        fun finish(active: LayoutDrag): Boolean {
            val existing = currentLayout[active.control]
            val widthScale = existing?.widthScale ?: 1f
            val heightScale = existing?.heightScale ?: 1f
            val position = viewport.getValue(active.control).scaled(widthScale, heightScale)
                .atCenter(active.point.x, active.point.y).sized(widthScale, heightScale)
            val inside = active.point.x in 0f..width && active.point.y in 0f..height
            val valid = (!active.fromMenu || inside) && currentLayout.canPlace(active.control, position, viewport::getValue)
            if (valid) {
                changeLayout(currentLayout.place(active.control, position))
                select(active.control)
            } else {
                feedback = if (inside || !active.fromMenu) "Controls need room" else "Drop on the layout"
            }
            drag = null
            return valid
        }

        fun applyResize(control: Control, widthScale: Float, heightScale: Float) {
            val updated = currentLayout.resize(control, widthScale, heightScale, viewport::getValue)
            feedback = if (updated == null) "Controls need room" else null
            if (updated != null) changeLayout(updated)
        }

        fun resizeAxis(control: Control, requested: Float, isWidth: Boolean) {
            val before = positionOf(control)
            val snapped = (requested / CONTROL_SCALE_STEP).roundToInt() * CONTROL_SCALE_STEP
            val (w, h) = when {
                lockAspect && isWidth -> proportionalSize(before, requestedWidthScale = snapped)
                lockAspect -> proportionalSize(before, requestedHeightScale = snapped)
                isWidth -> snapped to before.heightScale
                else -> before.widthScale to snapped
            }
            applyResize(control, w, h)
        }

        fun add(control: Control) {
            if (control in currentLayout) {
                select(control)
                return
            }
            val sizing = viewport.getValue(control)
            val previous = control.alternate?.takeIf { it in currentLayout }
            val start = previous?.let { center(it) }
            val preferred = if (start == null) sizing.default(control) else sizing.atCenter(start.x, start.y)
            val candidate = sequence {
                yield(preferred)
                for (row in 0..10) for (column in 0..16) yield(ControlPosition(column / 16f, row / 10f))
            }.firstOrNull { currentLayout.canPlace(control, it, viewport::getValue) }
            if (candidate == null) {
                feedback = "Move a control to make room"
            } else {
                changeLayout(currentLayout.place(control, candidate))
                select(control)
            }
        }

        Box(Modifier.fillMaxSize().onGloballyPositioned { canvasOrigin = it.positionInRoot() }) {
            if (editing) EditGridDots()

            for ((control, position) in layout) key(control) {
                val base = viewport.getValue(control)
                val activeMove = drag?.takeIf { it.control == control && !it.fromMenu }
                val activeResize = resizeDrag?.takeIf { it.control == control }
                val widthScale = position?.widthScale ?: 1f
                val heightScale = position?.heightScale ?: 1f
                val placed = when {
                    activeResize != null -> activeResize.previewPosition
                    activeMove != null -> base.scaled(widthScale, heightScale)
                        .atCenter(activeMove.point.x, activeMove.point.y).sized(widthScale, heightScale)
                    else -> position ?: base.default(control)
                }
                val sizing = base.scaled(placed)
                val isBlocked = when {
                    activeResize != null -> activeResize.blocked
                    activeMove != null -> !layout.canPlace(control, placed, viewport::getValue)
                    else -> false
                }
                val move = if (editing) {
                    Modifier.moveGestures(
                        control = control,
                        viewport = viewport,
                        onSelect = { select(control) },
                        onStart = { drag = LayoutDrag(control, center(control), false) },
                        onMove = { delta -> drag?.takeIf { it.control == control }?.let { drag = it.copy(point = it.point + delta) } },
                        onEnd = { drag?.takeIf { it.control == control }?.let(::finish) },
                        onCancel = { drag = null },
                        onStep = { step -> finish(LayoutDrag(control, center(control) + step, false)) },
                    )
                } else Modifier
                val displayState = if (editing) state.copy(tiltTarget = tiltTarget) else state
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
                val chosenPosition = activeResize?.previewPosition ?: positionOf(chosenControl)
                val chosenBounds = viewport.getValue(chosenControl).scaled(chosenPosition).bounds(chosenPosition)
                ResizeHandles(
                    control = chosenControl,
                    bounds = chosenBounds,
                    position = chosenPosition,
                    canvasWidth = width,
                    canvasHeight = height,
                    scale = ui,
                    activeDrag = activeResize,
                    onStart = { handle, hitBounds ->
                        val start = positionOf(chosenControl)
                        feedback = null
                        resizeDrag = ResizeDrag(chosenControl, handle, start, hitBounds, Offset.Zero, start, start, blocked = false)
                    },
                    onDrag = { delta ->
                        val active = resizeDrag ?: return@ResizeHandles
                        val total = active.totalDelta + delta
                        val outcome = currentLayout.resizeFromHandle(
                            active.control, active.startPosition, active.handle,
                            total.x, total.y, currentLockAspect, viewport::getValue,
                        ) ?: return@ResizeHandles
                        resizeDrag = active.copy(
                            totalDelta = total,
                            previewPosition = outcome.position,
                            lastValidPosition = if (outcome.valid) outcome.position else active.lastValidPosition,
                            blocked = !outcome.valid,
                        )
                    },
                    onEnd = {
                        val active = resizeDrag ?: return@ResizeHandles
                        if (active.lastValidPosition != active.startPosition) {
                            changeLayout(currentLayout.place(active.control, active.lastValidPosition))
                        }
                        feedback = if (active.blocked) "Controls need room" else null
                        resizeDrag = null
                    },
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
                        selected = null
                        resizing = false
                        feedback = null
                        showMenu = false
                        if (useDriving) onDrivingLayout() else changeLayout(XboxLayout)
                    },
                    onAdd = ::add,
                    onStartDrag = { control, point ->
                        feedback = null
                        drag = LayoutDrag(control, point, true)
                    },
                    onDrag = { delta -> drag?.takeIf { it.fromMenu }?.let { drag = it.copy(point = it.point + delta) } },
                    onEndDrag = { drag?.takeIf { it.fromMenu }?.let(::finish) },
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
                    menuDrag.control, state.copy(tiltTarget = tiltTarget), true, true,
                    !layout.canPlace(menuDrag.control, position, viewport::getValue),
                    {}, {}, { _, _ -> }, Modifier.zIndex(5f).place(sizing.bounds(position)),
                )
            }
            if (editing && drag == null && resizeDrag == null) {
                val chosenPosition = chosenControl?.let(::positionOf)
                val alignment = when {
                    dockAtTop && showMenu -> Alignment.TopEnd
                    dockAtTop -> Alignment.TopCenter
                    showMenu -> Alignment.BottomEnd
                    else -> Alignment.BottomCenter
                }
                EditorDock(
                    selected = chosenControl,
                    widthScale = chosenPosition?.widthScale ?: 1f,
                    heightScale = chosenPosition?.heightScale ?: 1f,
                    lockAspect = lockAspect,
                    tiltTarget = tiltTarget,
                    resizing = resizing,
                    showMenu = showMenu,
                    dockAtTop = dockAtTop,
                    feedback = feedback,
                    scale = ui,
                    onToggleTiltTarget = { onChangeTiltTarget(if (tiltTarget == Control.RS) Control.LS else Control.RS) },
                    onToggleLockAspect = { lockAspect = !lockAspect },
                    onResizeWidth = { requested -> chosenControl?.let { resizeAxis(it, requested, isWidth = true) } },
                    onResizeHeight = { requested -> chosenControl?.let { resizeAxis(it, requested, isWidth = false) } },
                    onResetSize = { chosenControl?.let { applyResize(it, 1f, 1f) } },
                    onToggleSize = { resizing = !resizing },
                    onRemove = {
                        chosenControl?.let { changeLayout(layout - it) }
                        selected = null
                        resizing = false
                        feedback = null
                    },
                    onToggleMenu = { showMenu = !showMenu },
                    onMoveDock = { dockAtTop = !dockAtTop },
                    onConnection = onConnection,
                    onCancel = onCancel,
                    onSave = onSave,
                    modifier = Modifier.align(alignment).zIndex(6f).widthIn(max = minOf(dockWidth, ui.dockMaxWidth))
                        .padding(ui.panelPadding * .35f),
                )
            }
        }
    }
}

@Composable
private fun EditGridDots() {
    Canvas(Modifier.fillMaxSize()) {
        val step = 18.dp.toPx()
        var y = step / 2
        while (y < size.height) {
            var x = step / 2
            while (x < size.width) {
                drawCircle(Cockpit.outline.copy(alpha = .42f), 1.dp.toPx(), Offset(x, y))
                x += step
            }
            y += step
        }
    }
}

@Composable
private fun Modifier.moveGestures(
    control: Control,
    viewport: Map<Control, ControlSize>,
    onSelect: () -> Unit,
    onStart: () -> Unit,
    onMove: (Offset) -> Unit,
    onEnd: () -> Unit,
    onCancel: () -> Unit,
    onStep: (Offset) -> Boolean,
): Modifier {
    val density = LocalDensity.current
    val stepPx = with(density) { 24.dp.toPx() }
    val selectCallback by rememberUpdatedState(onSelect)
    val startCallback by rememberUpdatedState(onStart)
    val moveCallback by rememberUpdatedState(onMove)
    val endCallback by rememberUpdatedState(onEnd)
    val cancelCallback by rememberUpdatedState(onCancel)
    val stepCallback by rememberUpdatedState(onStep)
    return pointerInput(control) { detectTapGestures(onTap = { selectCallback() }) }
        .pointerInput(control, viewport) {
            detectDragGestures(
                onDragStart = {
                    selectCallback()
                    startCallback()
                },
                onDrag = { change, delta ->
                    change.consume()
                    moveCallback(delta)
                },
                onDragEnd = { endCallback() },
                onDragCancel = { cancelCallback() },
            )
        }.semantics {
            contentDescription = "Move ${control.nameInMenu}"
            onClick("Select") {
                selectCallback()
                true
            }
            customActions = listOf(
                CustomAccessibilityAction("Move left") { stepCallback(Offset(-stepPx, 0f)) },
                CustomAccessibilityAction("Move right") { stepCallback(Offset(stepPx, 0f)) },
                CustomAccessibilityAction("Move up") { stepCallback(Offset(0f, -stepPx)) },
                CustomAccessibilityAction("Move down") { stepCallback(Offset(0f, stepPx)) },
            )
        }
}

@Composable
internal fun Modifier.place(bounds: ControlBounds): Modifier {
    val density = LocalDensity.current
    return absoluteOffset { IntOffset(bounds.x.roundToInt(), bounds.y.roundToInt()) }
        .size(with(density) { bounds.width.toDp() }, with(density) { bounds.height.toDp() })
}
