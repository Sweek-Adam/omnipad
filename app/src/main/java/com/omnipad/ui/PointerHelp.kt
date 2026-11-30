package com.omnipad.ui

import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.omnipad.R

private class Family(@StringRes val title: Int, val color: Color, @ArrayRes val lines: Int, val id: String)

private val families = listOf(
    Family(R.string.pointer_joycon_title, FamilyColors.JoyCon, R.array.pointer_joycon_lines, "joycon"),
    Family(R.string.pointer_xbox_title, FamilyColors.Xbox, R.array.pointer_xbox_lines, "xbox"),
    Family(R.string.pointer_playstation_title, FamilyColors.PlayStation, R.array.pointer_playstation_lines, "playstation"),
    Family(R.string.pointer_stadia_title, FamilyColors.Stadia, R.array.pointer_stadia_lines, "stadia"),
    Family(R.string.pointer_other_title, FamilyColors.Other, R.array.pointer_other_lines, "other"),
)

/**
 * Pointer (mouse / touchpad) controls, one block per controller family (marked by its colour dot).
 * Each block folds down to its name (touch the name); the state is saved.
 */
@Composable
fun PointerHelp() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        families.forEach { f ->
            val expanded = rememberExpanded("help_${f.id}", default = false)
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable { expanded.value = !expanded.value }.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(f.color))
                    Text(
                        stringResource(f.title), Modifier.weight(1f).padding(start = 10.dp), fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    ExpandChevron(expanded.value, MaterialTheme.colorScheme.onSurfaceVariant)
                }
                AnimatedVisibility(expanded.value) { BulletList(stringArrayResource(f.lines).toList()) }
            }
        }
    }
}
