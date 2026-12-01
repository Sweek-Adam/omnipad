package com.omnipad.ui.home

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.omnipad.PLAY_LOG_KEY
import com.omnipad.PLAY_STATS_PREFS
import com.omnipad.PROFILE_LABELS
import com.omnipad.PlayLog
import com.omnipad.PlayTotal
import com.omnipad.R
import com.omnipad.decodePlayLog
import com.omnipad.playDuration
import com.omnipad.ui.AppIcon
import com.omnipad.ui.Hint
import com.omnipad.ui.SectionTitle
import com.omnipad.ui.SurfaceCard
import com.omnipad.ui.appIcon
import com.omnipad.ui.appLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Saved play time (preferences [PLAY_STATS_PREFS], not backed up). */
fun readPlayLog(context: Context): PlayLog =
    decodePlayLog(context.getSharedPreferences(PLAY_STATS_PREFS, Context.MODE_PRIVATE).getString(PLAY_LOG_KEY, "") ?: "")

/** "2 h 15", "45 min", "Under 1 min". */
fun playTimeText(context: Context, seconds: Long): String {
    val d = playDuration(seconds)
    return when {
        d.hours > 0 -> context.getString(R.string.playtime_hours, d.hours, d.minutes)
        d.minutes > 0 -> context.getString(R.string.playtime_minutes, d.minutes)
        else -> context.getString(R.string.playtime_less_than_minute)
    }
}

private class PlayRow(val total: PlayTotal, val label: String, val icon: ImageBitmap?)

/** "Play time" card of the home tab: the 5 games played most over the last 7 days, as bars. Hidden without any. */
@Composable
fun PlayTimeCard() {
    val context = LocalContext.current
    // Read again every minute (the service writes the counted time once a minute).
    val rows by produceState(emptyList<PlayRow>()) {
        while (true) {
            value = withContext(Dispatchers.IO) {
                readPlayLog(context).topWeek(java.time.LocalDate.now().toEpochDay())
                    .map { PlayRow(it, appLabel(context, it.pkg), appIcon(context, it.pkg)) }
            }
            delay(60_000)
        }
    }
    if (rows.isEmpty()) return
    val max = rows.maxOf { it.total.total }.coerceAtLeast(1)
    SectionTitle(stringResource(R.string.home_playtime_title))
    SurfaceCard {
        for (r in rows) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AppIcon(r.icon)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(r.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                        Text(playTimeText(context, r.total.total), style = MaterialTheme.typography.labelLarge)
                    }
                    Box(
                        Modifier.fillMaxWidth(r.total.total.toFloat() / max).height(8.dp).clip(RoundedCornerShape(4.dp))
                            .background(MaterialTheme.colorScheme.primary),
                    )
                    // By emulated type, when more than one was used.
                    val types = r.total.byType.withIndex().filter { it.value >= 60 }
                    if (types.size > 1) {
                        Text(
                            types.joinToString(" · ") { (t, s) -> PROFILE_LABELS[t] + " " + playTimeText(context, s) },
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Hint(stringResource(R.string.home_playtime_hint))
    }
}
