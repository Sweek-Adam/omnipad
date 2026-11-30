package com.omnipad.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnipad.R

/** Silhouette drawn for a player / source. */
enum class IconShape { LEFT, RIGHT, PAIR, DUALSENSE, XBOX, GENERIC }

/** Which controller icon to draw: shape, Joy-Con generation ("2" badge), third-party copy (dashed + star). */
data class ControllerKind(val shape: IconShape, val gen2: Boolean = false, val compatible: Boolean = false, val family: String? = null)

/** Controller type shown as a dot + chip (Switch 1 = filled, Switch 2 = ring, compatible = dashed). */
enum class ControllerType(@StringRes val label: Int) {
    SWITCH1(R.string.type_switch1),
    SWITCH2(R.string.type_switch2),
    COMPATIBLE(R.string.type_compatible),
    PLAYSTATION(R.string.type_playstation),
    XBOX(R.string.type_xbox),
    STADIA(R.string.type_stadia),
    OTHER(R.string.type_other),
}

private fun isHalf(key: String) = key.startsWith("L:") || key.startsWith("R:")
private fun isGen2(key: String) = key.substring(2).startsWith("jc2")

/**
 * Icon of a player from its source keys ("L:jc1…", "R:jc2…", "F:pad…"), the family of each full controller and the
 * Joy-Con detected as third-party copies. Pair = both halves; "2" only when every half is a Joy-Con 2; dashed when
 * any half is a copy. A player mixing halves and a full controller (merge all) gets the generic icon.
 */
fun controllerKind(sources: List<String>, families: Map<String, String>, clones: Set<String>): ControllerKind {
    if (sources.isEmpty()) return ControllerKind(IconShape.GENERIC)
    if (sources.all(::isHalf)) {
        val left = sources.any { it.startsWith("L:") }
        val right = sources.any { it.startsWith("R:") }
        val shape = when {
            left && right -> IconShape.PAIR
            left -> IconShape.LEFT
            else -> IconShape.RIGHT
        }
        return ControllerKind(shape, gen2 = sources.all(::isGen2), compatible = sources.any { it in clones })
    }
    val first = sources.first()
    if (sources.any(::isHalf)) return ControllerKind(IconShape.GENERIC, family = if (isHalf(first)) "nintendo" else families[first])
    val family = families[first]
    return when (family) {
        "playstation" -> ControllerKind(IconShape.DUALSENSE, family = family)
        "xbox" -> ControllerKind(IconShape.XBOX, family = family)
        else -> ControllerKind(IconShape.GENERIC, family = family)
    }
}

/** Type (dot and chip) of a player: the Joy-Con generation / copy, or the family of its first controller. */
fun controllerType(sources: List<String>, families: Map<String, String>, clones: Set<String>): ControllerType {
    val first = sources.firstOrNull() ?: return ControllerType.OTHER
    if (sources.all(::isHalf) || isHalf(first)) {
        val halves = sources.filter(::isHalf)
        return when {
            halves.any { it in clones } -> ControllerType.COMPATIBLE
            halves.all(::isGen2) -> ControllerType.SWITCH2
            else -> ControllerType.SWITCH1
        }
    }
    return typeOfFamily(families[first])
}

fun typeOfFamily(family: String?): ControllerType = when (family) {
    "playstation" -> ControllerType.PLAYSTATION
    "xbox" -> ControllerType.XBOX
    "stadia" -> ControllerType.STADIA
    "nintendo" -> ControllerType.SWITCH1
    else -> ControllerType.OTHER
}

/** Accent colour of a kind: Joy-Con generation colour, else the family colour. */
fun ControllerKind.color(): Color = when (shape) {
    IconShape.LEFT, IconShape.RIGHT, IconShape.PAIR -> if (gen2) FamilyColors.JoyCon2 else FamilyColors.JoyCon
    else -> FamilyColors.forFamily(family)
}

/** Colour of a type's dot / chip. A compatible Joy-Con keeps the colour of its generation ([gen2]). */
fun ControllerType.color(gen2: Boolean = false): Color = when (this) {
    ControllerType.SWITCH1 -> FamilyColors.JoyCon
    ControllerType.SWITCH2 -> FamilyColors.JoyCon2
    ControllerType.COMPATIBLE -> if (gen2) FamilyColors.JoyCon2 else FamilyColors.JoyCon
    ControllerType.PLAYSTATION -> FamilyColors.PlayStation
    ControllerType.XBOX -> FamilyColors.Xbox
    ControllerType.STADIA -> FamilyColors.Stadia
    ControllerType.OTHER -> FamilyColors.Other
}

/** The controller silhouette, drawn on a 56 x 56 grid (same shapes as the approved icon sheet). */
@Composable
fun ControllerIcon(kind: ControllerKind, modifier: Modifier = Modifier, size: Dp = 34.dp, color: Color = kind.color()) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier.size(size)) {
        val u = this.size.minDimension / 56f
        // Butt caps on the dashed outline: round caps would close the gaps between dashes.
        val main = Stroke(2.5f * u, cap = if (kind.compatible) StrokeCap.Butt else StrokeCap.Round, join = StrokeJoin.Round,
            pathEffect = if (kind.compatible) PathEffect.dashPathEffect(floatArrayOf(5f * u, 4f * u)) else null)
        val detail = Stroke(2f * u, cap = StrokeCap.Round)
        fun p(x: Float, y: Float) = Offset(x * u, y * u)
        fun circle(x: Float, y: Float, r: Float) = drawCircle(color, r * u, p(x, y), style = detail)
        fun dot(x: Float, y: Float, r: Float) = drawCircle(color, r * u, p(x, y))
        fun cross(x: Float, y: Float, h: Float) {
            drawLine(color, p(x, y - h), p(x, y + h), detail.width, StrokeCap.Round)
            drawLine(color, p(x - h, y), p(x + h, y), detail.width, StrokeCap.Round)
        }
        fun badge(x: Float, y: Float, r: Float) {
            dot(x, y, r)
            val t = measurer.measure("2", TextStyle(fontSize = (12f * u).toSp(), fontWeight = FontWeight.ExtraBold, color = Color(0xFF2A0D15)))
            drawText(t, topLeft = Offset(x * u - t.size.width / 2f, y * u - t.size.height / 2f))
        }
        fun star(x: Float, y: Float, s: Float) = drawPath(starPath(x * u, y * u, s * u), color)
        when (kind.shape) {
            IconShape.LEFT, IconShape.RIGHT -> {
                val right = kind.shape == IconShape.RIGHT
                // The right half is the left one mirrored; its own details are placed in mirrored coordinates.
                scale(if (right) -1f else 1f, 1f, pivot = Offset(this.size.width / 2f, this.size.height / 2f)) {
                    drawPath(halfPath(18f * u, 6f * u, 36f * u, 50f * u, 12f * u), color, style = main)
                }
                if (!right) {
                    circle(27f, 20f, 4f)
                    if (!kind.gen2 && !kind.compatible) cross(27f, 34f, 3f)
                } else {
                    if (!kind.gen2 && !kind.compatible) { dot(29f, 17f, 1.6f); dot(29f, 25f, 1.6f); dot(25f, 21f, 1.6f); dot(33f, 21f, 1.6f) }
                    circle(29f, 35f, 4f)
                }
                if (kind.compatible) {
                    if (kind.gen2) star(if (right) 10f else 46f, 4f, 0.75f) else star(if (right) 11f else 45f, 37f, 1f)
                }
                if (kind.gen2) badge(if (right) 12f else 44f, 44f, 9f)
            }
            IconShape.PAIR -> {
                drawPath(halfPath(10f * u, 8f * u, 25f * u, 48f * u, 10f * u), color, style = main)
                scale(-1f, 1f, pivot = Offset(this.size.width / 2f, this.size.height / 2f)) {
                    drawPath(halfPath(10f * u, 8f * u, 25f * u, 48f * u, 10f * u), color, style = main)
                }
                circle(18f, 21f, 3f)
                circle(38f, 33f, 3f)
                if (kind.compatible) { if (kind.gen2) star(49f, 2f, 0.75f) else star(47f, 38f, 0.92f) }
                if (kind.gen2) badge(47f, 45f, 8.5f)
            }
            IconShape.DUALSENSE -> {
                drawPath(dualSensePath(u), color, style = main)
                drawRoundRect(color, p(21f, 19f), Size(14f * u, 8f * u), CornerRadius(2f * u), style = detail)
                circle(19f, 33f, 3f)
                circle(37f, 33f, 3f)
            }
            IconShape.XBOX -> {
                drawPath(xboxPath(u), color, style = main)
                circle(17f, 24f, 3.5f)
                circle(34f, 32f, 3f)
                cross(22f, 33f, 3f)
                dot(41f, 22f, 1.6f)
                dot(44f, 25f, 1.6f)
            }
            IconShape.GENERIC -> {
                drawRoundRect(color, p(6f, 18f), Size(44f * u, 22f * u), CornerRadius(11f * u), style = main)
                cross(17f, 29f, 4f)
                dot(37f, 27f, 1.8f)
                dot(42f, 31f, 1.8f)
            }
        }
    }
}

/** A Joy-Con half: rounded on the left, flat on the right (mirror it for a right half). */
private fun halfPath(left: Float, top: Float, right: Float, bottom: Float, r: Float) = Path().apply {
    addRoundRect(RoundRect(left, top, right, bottom, topLeftCornerRadius = CornerRadius(r), bottomLeftCornerRadius = CornerRadius(r)))
}

private val starDeltas = floatArrayOf(2.4f, 4.9f, 5.4f, 0.8f, -3.9f, 3.8f, 0.9f, 5.4f, -4.8f, -2.6f, -4.8f, 2.6f, 0.9f, -5.4f, -3.9f, -3.8f, 5.4f, -0.8f)

/** Five-pointed star starting at its top point ([x], [y]), [s] = scale of the 11-unit wide reference star. */
private fun starPath(x: Float, y: Float, s: Float) = Path().apply {
    moveTo(x, y)
    var i = 0
    while (i < starDeltas.size) { relativeLineTo(starDeltas[i] * s, starDeltas[i + 1] * s); i += 2 }
    close()
}

private fun dualSensePath(u: Float) = Path().apply {
    moveTo(14f * u, 16f * u)
    lineTo(42f * u, 16f * u)
    cubicTo(49f * u, 16f * u, 52f * u, 22f * u, 53f * u, 30f * u)
    lineTo(54f * u, 39f * u)
    cubicTo(55f * u, 45f * u, 50f * u, 47f * u, 47f * u, 44f * u)
    lineTo(41f * u, 37f * u)
    lineTo(15f * u, 37f * u)
    lineTo(9f * u, 44f * u)
    cubicTo(6f * u, 47f * u, 1f * u, 45f * u, 2f * u, 39f * u)
    lineTo(3f * u, 30f * u)
    cubicTo(4f * u, 22f * u, 7f * u, 16f * u, 14f * u, 16f * u)
    close()
}

private fun xboxPath(u: Float) = Path().apply {
    moveTo(16f * u, 15f * u)
    lineTo(40f * u, 15f * u)
    cubicTo(48f * u, 15f * u, 52f * u, 22f * u, 53f * u, 31f * u)
    lineTo(54f * u, 38f * u)
    cubicTo(55f * u, 45f * u, 49f * u, 47f * u, 45f * u, 43f * u)
    lineTo(40f * u, 38f * u)
    lineTo(16f * u, 38f * u)
    lineTo(11f * u, 43f * u)
    cubicTo(7f * u, 47f * u, 1f * u, 45f * u, 2f * u, 38f * u)
    lineTo(3f * u, 31f * u)
    cubicTo(4f * u, 22f * u, 8f * u, 15f * u, 16f * u, 15f * u)
    close()
}

/** Big rounded pad of the home hero card (64 x 64 grid). */
@Composable
fun HeroPadGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(64.dp)) {
        val u = size.minDimension / 64f
        val s = Stroke(3f * u)
        drawRoundRect(color, Offset(6f * u, 18f * u), Size(52f * u, 30f * u), CornerRadius(15f * u), style = s)
        drawCircle(color, 5f * u, Offset(21f * u, 33f * u), style = s)
        drawCircle(color, 2.5f * u, Offset(43f * u, 30f * u))
        drawCircle(color, 2.5f * u, Offset(48f * u, 36f * u))
    }
}

/** Type dot: filled (Switch 1 and other families), ring around a dot (Switch 2), dashed circle (compatible). */
@Composable
fun TypeDot(type: ControllerType, modifier: Modifier = Modifier, size: Dp = 12.dp, gen2: Boolean = false) {
    val c = type.color(gen2)
    Canvas(modifier.size(size)) {
        val u = this.size.minDimension / 28f
        val centre = Offset(this.size.width / 2, this.size.height / 2)
        when (type) {
            ControllerType.SWITCH2 -> {
                drawCircle(c, 11.5f * u, centre, style = Stroke(2.5f * u))
                drawCircle(c, 6.5f * u, centre)
            }
            ControllerType.COMPATIBLE -> drawCircle(
                c, 10f * u, centre, style = Stroke(3.5f * u, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.5f * u, 3.5f * u))),
            )
            else -> drawCircle(c, 11f * u, centre)
        }
    }
}

/** Pale version of a family colour for text on a tinted chip. */
fun Color.onTint(): Color = lerp(this, Color.White, 0.55f)

/** Type label in a pill: tinted for official controllers, dashed outline for compatible ones. */
@Composable
fun TypeChip(type: ControllerType, modifier: Modifier = Modifier, gen2: Boolean = false) {
    val c = type.color(gen2)
    val shape = RoundedCornerShape(50)
    val m = if (type == ControllerType.COMPATIBLE) {
        modifier.clip(shape).drawBehind {
            val w = 1.5.dp.toPx()
            drawRoundRect(
                c, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(size.height / 2),
                style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
            )
        }
    } else modifier.clip(shape).background(c.copy(alpha = 0.18f))
    Box(m.padding(horizontal = 10.dp, vertical = 5.dp)) {
        Text(stringResource(type.label), color = c.onTint(), fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

/** Rounded square holding a controller icon (lists). */
@Composable
fun ControllerIconTile(kind: ControllerKind, modifier: Modifier = Modifier, ring: Color? = null) {
    val bg = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHighest
    Box(
        modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(bg)
            .then(if (ring != null) Modifier.border(2.dp, ring, RoundedCornerShape(16.dp)) else Modifier),
        contentAlignment = Alignment.Center,
    ) { ControllerIcon(kind, size = 34.dp) }
}

/** Dot + label of a type on one line ("● Switch 2"). */
@Composable
fun TypeLine(type: ControllerType, extra: String? = null, gen2: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TypeDot(type, size = 10.dp, gen2 = gen2)
        Text(
            stringResource(type.label) + (extra?.let { " · $it" } ?: ""),
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
