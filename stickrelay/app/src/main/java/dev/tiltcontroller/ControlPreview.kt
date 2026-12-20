package dev.tiltcontroller

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
internal fun ControlPreviewIcon(control: Control, size: Dp, enabled: Boolean) {
    val accent = control.accent().copy(alpha = if (enabled) 1f else .45f)
    val surfaceColor = if (enabled) Cockpit.surfaceVariant else Cockpit.surfaceVariant.copy(alpha = .5f)
    when (control.kind) {
        InputKind.STICK -> Canvas(Modifier.size(size)) {
            val radius = this.size.minDimension * .46f
            drawCircle(surfaceColor, radius)
            drawCircle(accent.copy(alpha = if (enabled) .75f else .4f), radius, style = Stroke(1.3.dp.toPx()))
            val offset = if (control == Control.LS) Offset(-radius * .22f, -radius * .12f) else Offset(radius * .22f, radius * .12f)
            drawCircle(accent.copy(alpha = if (enabled) .32f else .2f), radius * .36f, center + offset)
            drawCircle(accent, radius * .36f, center + offset, style = Stroke(1.2.dp.toPx()))
        }
        InputKind.DPAD -> Canvas(Modifier.size(size)) {
            val arm = this.size.minDimension * .28f
            val step = arm * 1.1f
            val r = CornerRadius(arm * .22f)
            drawRoundRect(surfaceColor, center - Offset(arm / 2f, arm / 2f), Size(arm, arm), r)
            drawRoundRect(accent, center + Offset(0f, -step) - Offset(arm / 2f, arm / 2f), Size(arm, arm), r)
            drawRoundRect(surfaceColor, center + Offset(0f, step) - Offset(arm / 2f, arm / 2f), Size(arm, arm), r)
            drawRoundRect(surfaceColor, center + Offset(-step, 0f) - Offset(arm / 2f, arm / 2f), Size(arm, arm), r)
            drawRoundRect(surfaceColor, center + Offset(step, 0f) - Offset(arm / 2f, arm / 2f), Size(arm, arm), r)
        }
        InputKind.TRIGGER -> Canvas(Modifier.size(size * .72f, size)) {
            val r = CornerRadius(this.size.width * .28f)
            drawRoundRect(surfaceColor, Offset.Zero, this.size, r)
            val fillH = this.size.height * .55f
            drawRoundRect(accent.copy(alpha = if (enabled) .45f else .2f), Offset(0f, this.size.height - fillH), Size(this.size.width, fillH), r)
            drawRoundRect(accent.copy(alpha = if (enabled) .75f else .35f), Offset.Zero, this.size, r, style = Stroke(1.2.dp.toPx()))
        }
        InputKind.STEERING -> Canvas(Modifier.size(size * 1.3f, size * .56f)) {
            val r = CornerRadius(this.size.height * .32f)
            drawRoundRect(surfaceColor, Offset.Zero, this.size, r)
            drawRect(accent.copy(alpha = if (enabled) .35f else .15f), Offset(center.x, 0f), Size(this.size.width * .32f, this.size.height))
            val markerX = center.x + this.size.width * .32f
            drawLine(accent, Offset(markerX, 0f), Offset(markerX, this.size.height), 1.8.dp.toPx())
            drawRoundRect(accent.copy(alpha = if (enabled) .65f else .35f), Offset.Zero, this.size, r, style = Stroke(1.2.dp.toPx()))
        }
        InputKind.TILT, InputKind.WHEEL -> Canvas(Modifier.size(size)) {
            val radius = this.size.minDimension * .42f
            val line = (this.size.minDimension * .11f).coerceAtLeast(1.6.dp.toPx())
            rotate(-16f) {
                drawCircle(accent, radius, style = Stroke(line))
                drawLine(accent, center, center + Offset(-.97f, -.24f) * radius, line, StrokeCap.Round)
                drawLine(accent, center, center + Offset(.97f, -.24f) * radius, line, StrokeCap.Round)
                drawLine(accent, center, center + Offset(0f, 1f) * radius, line, StrokeCap.Round)
            }
        }
        InputKind.BUTTON -> {
            val isFace = control in FaceButtons
            val badgeWidth = if (isFace) size else size * 1.34f
            Surface(
                modifier = Modifier.size(badgeWidth, if (isFace) size else size * .78f),
                shape = if (isFace) CircleShape else RoundedCornerShape(30),
                color = surfaceColor,
                border = BorderStroke(1.2.dp, accent.copy(alpha = if (enabled) .75f else .35f)),
            ) {
                BoxWithConstraints(contentAlignment = Alignment.Center) {
                    val label = when (control) {
                        Control.LS_CLICK -> "L3"
                        Control.RS_CLICK -> "R3"
                        else -> control.label
                    }
                    ControlLabel(
                        label,
                        width = maxWidth * .84f,
                        height = maxHeight * .82f,
                        color = accent,
                        limit = 22f,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
