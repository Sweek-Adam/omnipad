package com.omnipad.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Horizontal scale of a drawing that shows the reading direction (back arrow, "open" chevron): -1 mirrors it in
 * right-to-left. Controller drawings never use it: they show physical objects.
 */
fun directionScale(dir: LayoutDirection): Float = if (dir == LayoutDirection.Rtl) -1f else 1f

/** Rotation of the closed [ExpandChevron] (drawn pointing down): toward the end side, right in LTR, left in RTL. */
fun closedChevronAngle(dir: LayoutDirection): Float = if (dir == LayoutDirection.Rtl) 90f else -90f

/** Rounded chevron in a soft circle: points to the end side when closed and turns down (animated) when open. */
@Composable
fun ExpandChevron(expanded: Boolean, tint: Color, modifier: Modifier = Modifier) {
    val angle by animateFloatAsState(if (expanded) 0f else closedChevronAngle(LocalLayoutDirection.current), tween(220), label = "chevron")
    Box(
        modifier.size(30.dp).clip(CircleShape).background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(14.dp).rotate(angle)) {
            val w = size.width
            val h = size.height
            val path = Path().apply {
                moveTo(w * 0.12f, h * 0.32f)
                lineTo(w * 0.5f, h * 0.72f)
                lineTo(w * 0.88f, h * 0.32f)
            }
            drawPath(path, tint, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** Back arrow drawn with round caps (Material style), pointing right in right-to-left. */
@Composable
fun BackArrowIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(20.dp).scale(scaleX = directionScale(LocalLayoutDirection.current), scaleY = 1f)) {
        val w = size.width
        val h = size.height
        val stroke = 2.4.dp.toPx()
        drawLine(tint, Offset(w * 0.86f, h / 2), Offset(w * 0.16f, h / 2), stroke, cap = StrokeCap.Round)
        val head = Path().apply {
            moveTo(w * 0.5f, h * 0.18f)
            lineTo(w * 0.16f, h / 2)
            lineTo(w * 0.5f, h * 0.82f)
        }
        drawPath(head, tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Round 48 dp back button with the drawn arrow (top bars). */
@Composable
fun RoundBackButton(onClick: () -> Unit) {
    val label = androidx.compose.ui.res.stringResource(com.omnipad.R.string.common_back)
    IconButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = label }) {
        BackArrowIcon(MaterialTheme.colorScheme.onSurface)
    }
}

/** Simple line icons drawn on a 24 x 24 grid (the app has no icon library). */
enum class LineIcon { HOME, GAMEPAD, SLIDERS, CHEVRON, CHECK, PLAY, STOP, DRAG, GYRO, STICK, TEST, CALIBRATE, PROFILES, APPS, TOUCH, CARTRIDGE }

@Composable
fun LineIconView(icon: LineIcon, tint: Color, modifier: Modifier = Modifier, size: Dp = 22.dp) {
    // Only the chevron shows a direction ("open"); play, check and the others look the same in right-to-left.
    val flip = if (icon == LineIcon.CHEVRON) directionScale(LocalLayoutDirection.current) else 1f
    Canvas(modifier.size(size).scale(scaleX = flip, scaleY = 1f)) {
        val u = this.size.minDimension / 24f
        val s = Stroke(2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun p(x: Float, y: Float) = Offset(x * u, y * u)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(tint, p(x1, y1), p(x2, y2), s.width, StrokeCap.Round)
        fun ring(x: Float, y: Float, r: Float) = drawCircle(tint, r * u, p(x, y), style = s)
        fun dot(x: Float, y: Float, r: Float) = drawCircle(tint, r * u, p(x, y))
        fun poly(vararg pts: Float, closed: Boolean = false, fill: Boolean = false) {
            val path = Path().apply {
                moveTo(pts[0] * u, pts[1] * u)
                var i = 2
                while (i < pts.size) { lineTo(pts[i] * u, pts[i + 1] * u); i += 2 }
                if (closed) close()
            }
            if (fill) drawPath(path, tint) else drawPath(path, tint, style = s)
        }
        when (icon) {
            LineIcon.HOME -> poly(3f, 11f, 12f, 4f, 21f, 11f, 21f, 21f, 15f, 21f, 15f, 15f, 9f, 15f, 9f, 21f, 3f, 21f, closed = true)
            LineIcon.GAMEPAD -> {
                drawRoundRect(tint, p(2f, 7f), androidx.compose.ui.geometry.Size(20f * u, 11f * u), androidx.compose.ui.geometry.CornerRadius(5.5f * u), style = s)
                line(7f, 11f, 7f, 14f); line(5.5f, 12.5f, 8.5f, 12.5f)
                dot(16f, 11.5f, 1.1f); dot(18f, 13.5f, 1.1f)
            }
            LineIcon.SLIDERS -> {
                line(4f, 6f, 14f, 6f); line(18f, 6f, 20f, 6f); line(4f, 12f, 8f, 12f); line(12f, 12f, 20f, 12f); line(4f, 18f, 16f, 18f)
                ring(16f, 6f, 2f); ring(10f, 12f, 2f); ring(18f, 18f, 2f)
            }
            LineIcon.CHEVRON -> poly(9f, 6f, 15f, 12f, 9f, 18f)
            LineIcon.CHECK -> poly(5f, 12f, 10f, 17f, 19f, 7f)
            LineIcon.PLAY -> poly(7f, 5f, 19f, 12f, 7f, 19f, closed = true, fill = true)
            LineIcon.STOP -> drawRoundRect(tint, p(6f, 6f), androidx.compose.ui.geometry.Size(12f * u, 12f * u), androidx.compose.ui.geometry.CornerRadius(2f * u))
            LineIcon.DRAG -> for (y in listOf(6f, 12f, 18f)) { dot(9f, y, 1.3f); dot(15f, y, 1.3f) }
            LineIcon.GYRO -> {
                ring(12f, 12f, 8f)
                drawArc(tint, -90f, 90f, false, p(4f, 4f), androidx.compose.ui.geometry.Size(16f * u, 16f * u), style = Stroke(3f * u, cap = StrokeCap.Round))
                ring(12f, 12f, 2f)
            }
            LineIcon.STICK -> { ring(12f, 12f, 8f); ring(12f, 12f, 3.5f) }
            LineIcon.TEST -> { ring(12f, 12f, 8f); poly(8f, 12f, 11f, 15f, 16f, 9f) }
            LineIcon.CALIBRATE -> { ring(12f, 12f, 7f); line(12f, 2f, 12f, 6f); line(12f, 18f, 12f, 22f); line(2f, 12f, 6f, 12f); line(18f, 12f, 22f, 12f) }
            LineIcon.PROFILES -> { line(5f, 7f, 19f, 7f); line(5f, 12f, 19f, 12f); line(5f, 17f, 13f, 17f) }
            LineIcon.APPS -> for ((x, y) in listOf(4f to 4f, 14f to 4f, 4f to 14f, 14f to 14f)) {
                drawRoundRect(tint, p(x, y), androidx.compose.ui.geometry.Size(6f * u, 6f * u), androidx.compose.ui.geometry.CornerRadius(1.8f * u), style = s)
            }
            LineIcon.TOUCH -> { dot(12f, 12f, 2.5f); ring(12f, 12f, 6f); drawArc(tint, 200f, 140f, false, p(2f, 2f), androidx.compose.ui.geometry.Size(20f * u, 20f * u), style = s) }
            // A game cartridge: body with a notched top, a label and the contacts.
            LineIcon.CARTRIDGE -> {
                poly(5f, 3f, 19f, 3f, 19f, 21f, 5f, 21f, closed = true)
                drawRoundRect(tint, p(8f, 6f), androidx.compose.ui.geometry.Size(8f * u, 7f * u), androidx.compose.ui.geometry.CornerRadius(1.2f * u), style = s)
                for (x in listOf(8.5f, 11f, 13.5f, 16f)) line(x - 0.5f, 17f, x - 0.5f, 19f)
            }
        }
    }
}
