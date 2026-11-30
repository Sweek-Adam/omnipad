package com.omnipad.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnipad.R

/** One colour per controller family, used everywhere in the UI. */
object FamilyColors {
    /** Joy-Con 1 (Switch 1). */
    val JoyCon = Color(0xFFC62828)
    /** Joy-Con 2 (Switch 2): a deeper crimson, to tell the generations apart. */
    val JoyCon2 = Color(0xFF880E2E)

    /** Colour of a full controller family ("playstation", "xbox", "stadia", "nintendo"), brown for others. */
    fun forFamily(family: String?): Color = when (family) {
        "playstation" -> PlayStation
        "xbox" -> Xbox
        "stadia" -> Stadia
        "nintendo" -> JoyCon
        else -> Other
    }

    /** Joy-Con colour for a set of source keys: Joy-Con 2 when they are all Joy-Con 2, else Joy-Con 1. */
    fun forJoyCons(keys: List<String>): Color =
        if (keys.isNotEmpty() && keys.all { it.contains(":jc2") }) JoyCon2 else JoyCon
    val Xbox = Color(0xFF2E7D32)
    val PlayStation = Color(0xFF1565C0)
    val Stadia = Color(0xFFE65100)
    val Other = Color(0xFF5D4037)

    /** Real controllers re-exposed: Xbox, PlayStation, Stadia, others. */
    val gamepadsBrush get() = Brush.horizontalGradient(
        listOf(Xbox, PlayStation, Stadia, Other).map { it.copy(alpha = 0.22f) },
    )
}

/** Remembers which cards / sections are folded, across app restarts. */
object UiPrefs {
    private var prefs: SharedPreferences? = null
    fun init(context: Context) {
        if (prefs == null) prefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
    }
    fun expanded(id: String, default: Boolean) = prefs?.getBoolean("expanded_$id", default) ?: default
    fun setExpanded(id: String, value: Boolean) { prefs?.edit()?.putBoolean("expanded_$id", value)?.apply() }
}

@Composable
fun rememberExpanded(id: String, default: Boolean = true): MutableState<Boolean> =
    remember(id) {
        object : MutableState<Boolean> {
            private val inner = mutableStateOf(UiPrefs.expanded(id, default))
            override var value: Boolean
                get() = inner.value
                set(v) { inner.value = v; UiPrefs.setExpanded(id, v) }
            override fun component1() = value
            override fun component2(): (Boolean) -> Unit = { value = it }
        }
    }

/**
 * Card whose body can be folded by touching the title. The folded state is saved.
 * [summary] is shown next to the title when folded (e.g. the current choice).
 */
@Composable
fun CollapsibleCard(
    id: String,
    title: String,
    summary: String? = null,
    defaultExpanded: Boolean = true,
    colors: CardColors = CardDefaults.cardColors(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val expanded = rememberExpanded(id, defaultExpanded)
    Card(Modifier.fillMaxWidth(), colors = colors) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable { expanded.value = !expanded.value },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    if (!expanded.value && summary != null) {
                        Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                ExpandChevron(expanded.value, MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AnimatedVisibility(expanded.value) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
            }
        }
    }
}

/** Bulleted (or numbered) list with comfortable line spacing. */
@Composable
fun BulletList(items: List<String>, numbered: Boolean = false, color: Color = Color.Unspecified) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEachIndexed { i, item ->
            Row {
                Text(
                    if (numbered) "${i + 1}." else "•",
                    Modifier.width(if (numbered) 22.dp else 14.dp),
                    style = MaterialTheme.typography.bodyMedium, color = color, fontWeight = FontWeight.Bold,
                )
                Text(item, style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp), color = color)
            }
        }
    }
}

/** Small tinted block, e.g. one controller source in the color of its family. */
@Composable
fun TintedBlock(
    color: Color? = null,
    brush: Brush? = null,
    modifier: Modifier = Modifier,
    /** Diagonal stripes over the tint: third-party controllers (NYXI…), same colour family, told apart at a glance. */
    striped: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val base = modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
    val tinted = when {
        brush != null -> base.background(brush)
        color != null -> base.background(color.copy(alpha = 0.18f))
        else -> base
    }
    val bg = if (striped && color != null) tinted.drawBehind {
        val step = 14.dp.toPx()
        val stroke = 5.dp.toPx()
        var x = 0f
        while (x < size.width + size.height) {
            drawLine(color.copy(alpha = 0.22f), Offset(x, 0f), Offset(x - size.height, size.height), stroke)
            x += step
        }
    } else tinted
    Column(bg.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
}

/** Full-screen top bar: "← Back" button then [title]. */
@Composable
fun BackTopBar(title: String, onBack: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    Surface(Modifier.fillMaxWidth(), tonalElevation = 3.dp, shadowElevation = 6.dp) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            BackButton(stringResource(R.string.test_back), onBack)
            Text(title, Modifier.padding(start = 16.dp).weight(1f), style = MaterialTheme.typography.titleLarge)
            trailing?.invoke()
        }
    }
}
