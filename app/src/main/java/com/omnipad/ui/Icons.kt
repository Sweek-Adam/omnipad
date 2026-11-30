package com.omnipad.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** Rounded chevron in a soft circle: points right when closed and turns down (animated) when open. */
@Composable
fun ExpandChevron(expanded: Boolean, tint: Color, modifier: Modifier = Modifier) {
    val angle by animateFloatAsState(if (expanded) 0f else -90f, tween(220), label = "chevron")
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

/** Back arrow drawn with round caps (Material style). */
@Composable
fun BackArrowIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(20.dp)) {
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

/** Top-bar back button: tonal pill with the drawn arrow and its label. */
@Composable
fun BackButton(label: String, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, contentPadding = PaddingValues(start = 12.dp, end = 18.dp)) {
        BackArrowIcon(LocalContentColor.current)
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.titleSmall)
    }
}
