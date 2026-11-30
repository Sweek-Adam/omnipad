package com.omnipad.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/** What a calibration step asks for, drawn by [PoseImage]. */
enum class Pose { FLAT, STANDING, SIDE, TURN, STICK_REST, STICK_CIRCLE }

/** Which controller is drawn. */
enum class PadShape { JOYCON_LEFT, JOYCON_RIGHT, PAD }

private val TableColor = Color(0xFF8D6E63)
private val Accent = Color(0xFFFFC107)
private val LeftBlue = Color(0xFF0AB9E6)
private val RightRed = Color(0xFFFF3C28)
private val PadGrey = Color(0xFF78909C)
private val Rail = Color(0xFF424242)
private val Parts = Color(0xFF263238)

/**
 * Picture of a calibration step. Flat poses are seen from above (top of the picture = away from you),
 * the others from the front; the edge to point at the ceiling is yellow; the turn and the stick circles are animated.
 */
@Composable
fun PoseImage(pose: Pose, shape: PadShape, modifier: Modifier = Modifier, height: Dp = 170.dp) {
    val outline = MaterialTheme.colorScheme.onSurface
    val spin by rememberInfiniteTransition(label = "pose").animateFloat(
        0f, 360f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "spin",
    )
    Canvas(modifier.fillMaxWidth().height(height)) {
        val h = size.height
        val cx = size.width / 2
        val tableTop = h * 0.88f
        when (pose) {
            Pose.FLAT, Pose.TURN -> {
                drawRoundRect(
                    TableColor.copy(alpha = 0.55f), Offset(size.width * 0.08f, h * 0.02f),
                    Size(size.width * 0.84f, h * 0.96f), CornerRadius(16.dp.toPx()),
                )
                if (pose == Pose.FLAT) {
                    drawController(shape, Offset(cx, h / 2), h * 0.78f, 0f, outline, highlightRight = false)
                } else {
                    turnArrow(Offset(cx, h / 2), h * 0.42f)
                    drawController(shape, Offset(cx, h / 2), h * 0.62f, -spin, outline, highlightRight = false)
                }
            }
            Pose.STANDING -> {
                table(tableTop)
                val (_, ch) = dims(shape, h * 0.76f)
                drawController(shape, Offset(cx, tableTop - ch / 2), h * 0.76f, 0f, outline, highlightRight = false)
            }
            Pose.SIDE -> {
                table(tableTop)
                val long = h * 0.62f
                val (cw, _) = dims(shape, long)
                val c = Offset(cx, tableTop - cw / 2)
                drawController(shape, c, long, -90f, outline, highlightRight = true)
                upArrow(Offset(cx, c.y - cw / 2 - 6.dp.toPx()), h * 0.1f)
            }
            Pose.STICK_REST -> stick(Offset(cx, h / 2), h, null, outline)
            Pose.STICK_CIRCLE -> stick(Offset(cx, h / 2), h, spin, outline)
        }
    }
}

/** Width and height of the controller whose longest side is [long]. */
private fun dims(shape: PadShape, long: Float): Pair<Float, Float> =
    if (shape == PadShape.PAD) long to long * 0.62f else long * 0.38f to long

private fun DrawScope.table(top: Float) {
    drawRect(TableColor, Offset(size.width * 0.08f, top), Size(size.width * 0.84f, size.height * 0.07f))
}

private fun DrawScope.drawController(
    shape: PadShape, c: Offset, long: Float, degrees: Float, outline: Color, highlightRight: Boolean,
) {
    val (w, h) = dims(shape, long)
    rotate(degrees, pivot = c) {
        val tl = Offset(c.x - w / 2, c.y - h / 2)
        val body = when (shape) {
            PadShape.JOYCON_LEFT -> LeftBlue
            PadShape.JOYCON_RIGHT -> RightRed
            PadShape.PAD -> PadGrey
        }
        val corner = CornerRadius(if (shape == PadShape.PAD) h * 0.35f else w * 0.45f)
        drawRoundRect(body, tl, Size(w, h), corner)
        if (shape == PadShape.PAD) padFace(c, w, h) else joyConFace(shape == PadShape.JOYCON_LEFT, c, w, h)
        drawRoundRect(outline, tl, Size(w, h), corner, style = Stroke(3.dp.toPx()))
        if (highlightRight) {
            val inset = corner.x * 0.8f
            drawLine(
                Accent, Offset(c.x + w / 2, c.y - h / 2 + inset), Offset(c.x + w / 2, c.y + h / 2 - inset),
                strokeWidth = 8.dp.toPx(),
            )
        }
    }
}

/** Left Joy-Con: rail on its right, stick above the arrow buttons; right Joy-Con: rail on its left, buttons above the stick. */
private fun DrawScope.joyConFace(left: Boolean, c: Offset, w: Float, h: Float) {
    val railW = w * 0.14f
    val railX = if (left) c.x + w / 2 - railW else c.x - w / 2
    drawRect(Rail, Offset(railX, c.y - h * 0.38f), Size(railW, h * 0.76f))
    val fx = if (left) c.x - railW / 2 else c.x + railW / 2
    val stickY = if (left) c.y - h * 0.2f else c.y + h * 0.14f
    val buttonsY = if (left) c.y + h * 0.14f else c.y - h * 0.2f
    drawCircle(Parts, w * 0.22f, Offset(fx, stickY))
    drawCircle(Color.Gray, w * 0.13f, Offset(fx, stickY))
    diamond(Offset(fx, buttonsY), w * 0.17f, w * 0.075f)
    val sign = Offset(fx, c.y - h * 0.42f)
    drawLine(Parts, sign - Offset(w * 0.07f, 0f), sign + Offset(w * 0.07f, 0f), strokeWidth = 2.5.dp.toPx())
    if (!left) drawLine(Parts, sign - Offset(0f, w * 0.07f), sign + Offset(0f, w * 0.07f), strokeWidth = 2.5.dp.toPx())
}

private fun DrawScope.padFace(c: Offset, w: Float, h: Float) {
    drawCircle(Parts, h * 0.16f, Offset(c.x - w * 0.28f, c.y - h * 0.12f))
    drawCircle(Parts, h * 0.16f, Offset(c.x + w * 0.12f, c.y + h * 0.18f))
    diamond(Offset(c.x + w * 0.3f, c.y - h * 0.12f), h * 0.13f, h * 0.06f)
    val d = Offset(c.x - w * 0.1f, c.y + h * 0.18f)
    val arm = h * 0.11f
    drawLine(Parts, d - Offset(arm, 0f), d + Offset(arm, 0f), strokeWidth = h * 0.07f)
    drawLine(Parts, d - Offset(0f, arm), d + Offset(0f, arm), strokeWidth = h * 0.07f)
}

private fun DrawScope.diamond(c: Offset, spread: Float, r: Float) {
    listOf(Offset(0f, -spread), Offset(spread, 0f), Offset(0f, spread), Offset(-spread, 0f))
        .forEach { drawCircle(Parts, r, c + it) }
}

/** Anticlockwise arrow (a turn to the left, seen from above). */
private fun DrawScope.turnArrow(c: Offset, r: Float) {
    val start = 40f
    val sweep = -290f
    drawArc(
        Accent, start, sweep, useCenter = false, topLeft = Offset(c.x - r, c.y - r), size = Size(2 * r, 2 * r),
        style = Stroke(6.dp.toPx()),
    )
    val t = Math.toRadians((start + sweep).toDouble())
    val p = Offset(c.x + r * cos(t).toFloat(), c.y + r * sin(t).toFloat())
    val dir = Offset(sin(t).toFloat(), -cos(t).toFloat())
    val normal = Offset(cos(t).toFloat(), sin(t).toFloat())
    val a = 14.dp.toPx()
    drawPath(
        Path().apply {
            moveTo(p.x + dir.x * a, p.y + dir.y * a)
            lineTo(p.x + normal.x * a * 0.7f, p.y + normal.y * a * 0.7f)
            lineTo(p.x - normal.x * a * 0.7f, p.y - normal.y * a * 0.7f)
            close()
        },
        Accent,
    )
}

private fun DrawScope.upArrow(bottom: Offset, length: Float) {
    val top = bottom - Offset(0f, length)
    drawLine(Accent, bottom, top, strokeWidth = 5.dp.toPx())
    val a = 10.dp.toPx()
    drawPath(
        Path().apply { moveTo(top.x, top.y - a); lineTo(top.x - a, top.y + a * 0.3f); lineTo(top.x + a, top.y + a * 0.3f); close() },
        Accent,
    )
}

/** A stick seen from above: centred and still, or travelling around its edge. */
private fun DrawScope.stick(c: Offset, h: Float, angle: Float?, outline: Color) {
    val base = h * 0.4f
    drawCircle(PadGrey, base, c)
    drawCircle(outline, base, c, style = Stroke(3.dp.toPx()))
    val cap = h * 0.17f
    val pos = if (angle == null) c else {
        val t = Math.toRadians(angle.toDouble())
        drawCircle(Accent, base - cap, c, style = Stroke(4.dp.toPx()))
        Offset(c.x + (base - cap) * cos(t).toFloat(), c.y + (base - cap) * sin(t).toFloat())
    }
    drawCircle(Parts, cap, pos)
    drawCircle(Color.Gray, cap * 0.6f, pos)
}
