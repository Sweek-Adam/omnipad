package com.omnipad.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private class Family(val title: String, val color: Color, val lines: List<String>)

private val families = listOf(
    Family(
        "Joy-Con (Switch 1 et 2)", FamilyColors.JoyCon,
        listOf(
            "Maintenir C ou SL → stick gauche = curseur, stick droit = défilement",
            "Maintenir SR → stick droit = curseur, stick gauche = défilement",
            "Clic gauche : L, R, Capture ou clic d'un stick",
            "Clic droit : ZL ou ZR",
            "Joy-Con 2 : glisser la Joy-Con à plat sur une table déplace aussi le curseur",
        ),
    ),
    Family(
        "Xbox", FamilyColors.Xbox,
        listOf(
            "Maintenir View (⧉) → stick gauche = curseur, stick droit = défilement",
            "Clic gauche : LB, RB, Partager (Series) ou clic d'un stick",
            "Clic droit : LT ou RT",
            "Un appui bref sur View seul reste envoyé au jeu",
        ),
    ),
    Family(
        "PlayStation (PS5 / PS4)", FamilyColors.PlayStation,
        listOf(
            "Maintenir Create / Share → stick gauche = curseur, stick droit = défilement",
            "Clic gauche : L1, R1 ou clic d'un stick",
            "Clic droit : L2 ou R2",
            "Un appui bref sur Create seul reste envoyé au jeu",
            "Le pavé tactile d'une vraie DualSense n'est pas encore transmis",
        ),
    ),
    Family(
        "Google Stadia", FamilyColors.Stadia,
        listOf(
            "Maintenir Assistant → stick gauche = curseur, stick droit = défilement",
            "ou maintenir Options (⋯) comme sur les autres manettes",
            "Clic gauche : L1, R1, Capture ou clic d'un stick",
            "Clic droit : L2 ou R2",
        ),
    ),
    Family(
        "Autres manettes", FamilyColors.Other,
        listOf(
            "Maintenir Select / Back / − → stick gauche = curseur, stick droit = défilement",
            "Clic gauche : gâchettes hautes (L1 / R1) ou clic d'un stick",
            "Clic droit : gâchettes basses (L2 / R2)",
        ),
    ),
)

/**
 * Pointer (mouse / touchpad) controls, one colour-coded block per controller family.
 * Each block folds down to its name (touch the name); the state is saved.
 */
@Composable
fun PointerHelp() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        families.forEach { f ->
            val expanded = rememberExpanded("help_${f.title}", default = false)
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(f.color)
                    .clickable { expanded.value = !expanded.value }.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        f.title, Modifier.weight(1f), color = Color.White, fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(if (expanded.value) "▾" else "▸", color = Color.White, fontSize = 18.sp)
                }
                AnimatedVisibility(expanded.value) { BulletList(f.lines, color = Color.White) }
            }
        }
    }
}
