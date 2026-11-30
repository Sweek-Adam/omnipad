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
import androidx.compose.material3.Switch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.Dp
import com.omnipad.ui.theme.OverlineStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One colour per controller family, used everywhere in the UI. */
object FamilyColors {
    /** Joy-Con 1 (Switch 1). */
    val JoyCon = Color(0xFFEF5560)
    /** Joy-Con 2 (Switch 2): a lighter pink, to tell the generations apart. */
    val JoyCon2 = Color(0xFFFF7A9A)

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
    val Xbox = Color(0xFF5FD17F)
    val PlayStation = Color(0xFF4C8DFF)
    val Stadia = Color(0xFFFF9F4A)
    val Other = Color(0xFFB39B8E)
}

/** Remembers which cards / sections are folded, across app restarts. */
object UiPrefs {
    private var prefs: SharedPreferences? = null
    fun init(context: Context) {
        if (prefs == null) prefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
    }
    fun expanded(id: String, default: Boolean) = prefs?.getBoolean("expanded_$id", default) ?: default
    fun setExpanded(id: String, value: Boolean) { prefs?.edit()?.putBoolean("expanded_$id", value)?.apply() }
    /** "Later" touched in the Shizuku setup: it no longer opens by itself at launch (UI preference, not backed up). */
    fun setupDismissed() = prefs?.getBoolean("setup_dismissed", false) ?: false
    fun setSetupDismissed(value: Boolean) { prefs?.edit()?.putBoolean("setup_dismissed", value)?.apply() }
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
 * Inside a settings page the cards are shown open, without their fold header (the page already says what it is);
 * [showTitles] keeps each card's title as a section heading when a page hosts several cards.
 */
data class SectionMode(val flat: Boolean = false, val showTitles: Boolean = false)
val LocalSectionMode = staticCompositionLocalOf { SectionMode() }

/** Rounded card on the near-black background (24 dp corners, surfaceContainerLow). */
@Composable
fun SurfaceCard(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    padding: Dp = 16.dp,
    spacing: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(color).padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

/** Section title (17 sp bold) above a group of cards. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
}

/** Small uppercase heading of a settings group ("GAME", "APP"). */
@Composable
fun GroupLabel(text: String) {
    Text(
        text.uppercase(), Modifier.padding(start = 4.dp, top = 12.dp),
        style = OverlineStyle, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * Card whose body can be folded by touching the title. The folded state is saved.
 * [summary] is shown next to the title when folded (e.g. the current choice).
 * In a settings page ([LocalSectionMode] flat) it is always open and has no fold header.
 */
@Composable
fun CollapsibleCard(
    id: String,
    title: String,
    summary: String? = null,
    defaultExpanded: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val mode = LocalSectionMode.current
    if (mode.flat) {
        if (mode.showTitles) SectionTitle(title)
        SurfaceCard(content = content)
        return
    }
    val expanded = rememberExpanded(id, defaultExpanded)
    SurfaceCard {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable { expanded.value = !expanded.value },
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
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        }
    }
}

/** Label + switch on one line (the whole line is a 48 dp touch target). */
@Composable
fun ToggleRow(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

/** Hint under a setting: small, muted. */
@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

/** Full-screen top bar: round back button then [title] (22 sp bold), optional trailing content. */
@Composable
fun BackTopBar(title: String, onBack: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundBackButton(onBack)
        Text(
            title, Modifier.padding(start = 8.dp).weight(1f),
            style = MaterialTheme.typography.headlineSmall, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
        trailing?.invoke()
    }
}

/** Big tab title (28 sp bold) with an optional muted line under it. */
@Composable
fun TabHeader(title: String, subtitle: String? = null, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.headlineMedium)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        trailing?.invoke()
    }
}
