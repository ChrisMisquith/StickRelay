package dev.tiltcontroller

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.tiltcontroller.transport.LinkStatus

private val EditButtonWidth = 104.dp
private val EditButtonHeight = 48.dp
private val PcButtonWidth = 62.dp

internal data class ToolbarPlacement(val bounds: ControlBounds?, val includesPc: Boolean)

internal fun toolbarPlacement(
    layout: ControlLayout,
    viewport: Map<Control, ControlSize>,
    cutouts: List<ControlBounds>,
    widthPx: Float,
    heightPx: Float,
    density: Density,
): ToolbarPlacement = with(density) {
    fun freeBounds(width: Float) = editButtonBounds(
        layout, ControlSize(width, EditButtonHeight.toPx(), widthPx, heightPx),
        cutouts, viewport::getValue,
    )

    // Prefer a gap on the top row. If space is tight, move PC into the editor.
    val width = (EditButtonWidth + PcButtonWidth).toPx()
    val gap = 10.dp.toPx()
    val spaced = freeBounds(width + 2 * gap)
    val toolbar = if (spaced != null && spaced.y == 0f) {
        spaced.copy(x = spaced.x + gap, width = width)
    } else freeBounds(width)
    val fallback = minOf(EditButtonWidth.toPx(), widthPx)
    ToolbarPlacement(toolbar ?: freeBounds(fallback), includesPc = toolbar != null)
}

@Composable
internal fun ControllerToolbar(
    status: LinkStatus,
    onEdit: () -> Unit,
    onPc: (() -> Unit)?,
    modifier: Modifier,
) {
    val shape = RoundedCornerShape(13.dp)
    val ink = Cockpit.onSurfaceVariant
    val indicator = when (status) {
        LinkStatus.CONNECTED -> Mint
        LinkStatus.VERIFY, LinkStatus.CONNECTING, LinkStatus.WAITING -> Color(0xFFFFCD78)
        LinkStatus.REVOKED, LinkStatus.BUSY, LinkStatus.FAILED -> Cockpit.error
        LinkStatus.OFFLINE -> Cockpit.outline
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        // The visible surface is slimmer than the 48 dp tap targets.
        Box(
            Modifier.fillMaxSize().padding(bottom = 10.dp)
                .background(Cockpit.surface, shape)
                .border(1.dp, Cockpit.outline.copy(alpha = .32f), shape),
        )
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
                            Size(tile, tile),
                            CornerRadius(1.dp.toPx()),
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
