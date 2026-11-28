package com.omnipad.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private class Family(val title: String, val color: Color, val lines: List<String>)

private val families = listOf(
    Family(
        "Joy-Con (Switch 1 et 2)", Color(0xFFC62828),
        listOf(
            "Maintenir C ou SL → stick gauche = curseur, stick droit = défilement",
            "Maintenir SR → stick droit = curseur, stick gauche = défilement",
            "Clic gauche : L, R, Capture ou clic d'un stick",
            "Clic droit : ZL ou ZR",
            "Joy-Con 2 : glisser la Joy-Con à plat sur une table déplace aussi le curseur",
        ),
    ),
    Family(
        "Xbox", Color(0xFF2E7D32),
        listOf(
            "Maintenir View (⧉) → stick gauche = curseur, stick droit = défilement",
            "Clic gauche : LB, RB, Partager (Series) ou clic d'un stick",
            "Clic droit : LT ou RT",
            "Un appui bref sur View seul reste envoyé au jeu",
        ),
    ),
    Family(
        "PlayStation (PS5 / PS4)", Color(0xFF1565C0),
        listOf(
            "Maintenir Create / Share → stick gauche = curseur, stick droit = défilement",
            "Clic gauche : L1, R1 ou clic d'un stick",
            "Clic droit : L2 ou R2",
            "Un appui bref sur Create seul reste envoyé au jeu",
            "Le pavé tactile d'une vraie DualSense n'est pas encore transmis",
        ),
    ),
    Family(
        "Google Stadia", Color(0xFFE65100),
        listOf(
            "Maintenir Assistant → stick gauche = curseur, stick droit = défilement",
            "ou maintenir Options (⋯) comme sur les autres manettes",
            "Clic gauche : L1, R1, Capture ou clic d'un stick",
            "Clic droit : L2 ou R2",
        ),
    ),
    Family(
        "Autres manettes", Color(0xFF5D4037),
        listOf(
            "Maintenir Select / Back / − → stick gauche = curseur, stick droit = défilement",
            "Clic gauche : gâchettes hautes (L1 / R1) ou clic d'un stick",
            "Clic droit : gâchettes basses (L2 / R2)",
        ),
    ),
)

/** Pointer (mouse / touchpad) controls, one colour-coded block per controller family. */
@Composable
fun PointerHelp() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        families.forEach { f ->
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(f.color).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(f.title, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                f.lines.forEach { Text("• $it", color = Color.White, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}
