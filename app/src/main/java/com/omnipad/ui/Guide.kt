package com.omnipad.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import rikka.shizuku.Shizuku

const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

/** What can be detected automatically about the Shizuku setup. `null` = cannot be detected. */
data class SetupState(
    val shizukuInstalled: Boolean,
    val developerOptions: Boolean,
    val wifi: Boolean,
    val wirelessDebugging: Boolean?,
    val shizukuRunning: Boolean,
    val permission: Boolean,
) {
    val ready get() = shizukuRunning && permission

    companion object {
        fun read(context: Context): SetupState {
            val cr = context.contentResolver
            val installed = try {
                context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0); true
            } catch (_: PackageManager.NameNotFoundException) {
                false
            }
            val dev = Settings.Global.getInt(cr, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
            val wifi = context.getSystemService(ConnectivityManager::class.java).let { cm ->
                cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            }
            val adbWifi = try {
                Settings.Global.getInt(cr, "adb_wifi_enabled") == 1
            } catch (_: Exception) {
                null
            }
            val running = Shizuku.pingBinder()
            val granted = running && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            return SetupState(installed, dev, wifi, adbWifi, running, granted)
        }
    }
}

private class Step(
    val title: String,
    val done: Boolean,
    val instructions: List<String>,
    val actions: List<Pair<String, () -> Unit>>,
)

/** Step-by-step manual: install, enable and start Shizuku, then how to use OmniPad. */
@Composable
fun GuideScreen(context: Context, state: SetupState, onBack: () -> Unit) {
    fun open(intent: Intent) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
        }
    }
    fun openShizuku() {
        context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)?.let { open(it) }
    }
    // Opens developer options scrolled to (and highlighting) the "Wireless debugging" row.
    val wirelessDebugging = {
        open(
            Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                .putExtra(":settings:fragment_args_key", "toggle_adb_wireless")
                .putExtra(":settings:show_fragment_args", android.os.Bundle().apply {
                    putString(":settings:fragment_args_key", "toggle_adb_wireless")
                }),
        )
    }

    val steps = listOf(
        Step(
            "Installer Shizuku",
            state.shizukuInstalled,
            listOf(
                "Shizuku est une application gratuite qui donne à OmniPad les droits nécessaires, sans rooter le téléphone.",
                "Installez-la depuis le Play Store (ou GitHub si le Play Store n'est pas disponible).",
            ),
            listOf(
                "Play Store" to { open(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$SHIZUKU_PACKAGE"))) },
                "GitHub" to { open(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/RikkaApps/Shizuku/releases"))) },
            ),
        ),
        Step(
            "Activer les options de développement",
            state.developerOptions,
            listOf(
                "Ouvrez « À propos du téléphone » avec le bouton ci-dessous.",
                "Touchez « Informations sur le logiciel ».",
                "Touchez 7 fois « Numéro de version » jusqu'au message « Mode développeur activé ».",
            ),
            listOf("Ouvrir « À propos du téléphone »" to { open(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) }),
        ),
        Step(
            "Se connecter à un réseau Wi-Fi",
            state.wifi,
            listOf(
                "Le débogage sans fil ne fonctionne qu'en Wi-Fi.",
                "Aucun ordinateur n'est nécessaire : n'importe quel réseau convient (box, partage de connexion…).",
            ),
            listOf("Ouvrir le Wi-Fi" to { open(Intent(Settings.Panel.ACTION_WIFI)) }),
        ),
        Step(
            "Activer le débogage sans fil",
            state.wirelessDebugging ?: state.shizukuRunning,
            listOf(
                "Ouvrez « Débogage sans fil » avec le bouton ci-dessous.",
                "Activez l'interrupteur.",
                "Confirmez « Autoriser » pour ce réseau Wi-Fi.",
            ),
            listOf("Ouvrir « Débogage sans fil »" to wirelessDebugging),
        ),
        Step(
            "Appairer Shizuku (une seule fois)",
            state.shizukuRunning,
            listOf(
                "Ouvrez Shizuku et touchez « Appairage » dans la carte « Démarrer via le débogage sans fil ».",
                "Revenez dans « Débogage sans fil » et touchez « Associer l'appareil avec un code d'association ».",
                "Un code à 6 chiffres s'affiche : sans fermer cet écran, déroulez les notifications.",
                "Saisissez le code dans la notification de Shizuku.",
                "Astuce : l'écran partagé (Shizuku + Paramètres) facilite cette étape.",
            ),
            listOf("Ouvrir Shizuku" to { openShizuku() }, "Ouvrir « Débogage sans fil »" to wirelessDebugging),
        ),
        Step(
            "Démarrer Shizuku",
            state.shizukuRunning,
            listOf(
                "Dans Shizuku, touchez « Démarrer » (carte « Démarrer via le débogage sans fil »).",
                "Après quelques secondes : « Shizuku est en cours d'exécution ».",
            ),
            listOf("Ouvrir Shizuku" to { openShizuku() }),
        ),
        Step(
            "Autoriser OmniPad",
            state.permission,
            listOf("Touchez le bouton ci-dessous, puis « Toujours autoriser »."),
            listOf("Autoriser OmniPad" to { if (state.shizukuRunning) Shizuku.requestPermission(1) }),
        ),
    )
    val current = steps.indexOfFirst { !it.done }.let { if (it < 0) steps.size else it }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
    // Top bar, always visible: back button + title.
    Surface(Modifier.fillMaxWidth(), tonalElevation = 3.dp, shadowElevation = 6.dp) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(onClick = onBack) {
                Text("←", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("  Retour", style = MaterialTheme.typography.titleSmall)
            }
            Text(
                "Manuel",
                Modifier.padding(start = 16.dp),
                style = MaterialTheme.typography.titleLarge,
            )
        }
    }
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Manuel d'utilisation", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Touchez un titre pour ouvrir ou fermer une section.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        CollapsibleCard(
            "guide_shizuku", "Installer et activer Shizuku",
            summary = if (current >= steps.size) "✓ terminé" else "étape ${current + 1} sur ${steps.size}",
        ) {
            Text(
                if (current >= steps.size) "✓ Tout est prêt, vous pouvez revenir à l'écran principal."
                else "Étape ${current + 1} sur ${steps.size}. Les étapes se cochent toutes seules.",
                style = MaterialTheme.typography.bodyMedium,
            )
            steps.forEachIndexed { i, step -> StepCard(i + 1, step, isCurrent = i == current) }
        }

        CollapsibleCard("guide_reboot", "Après un redémarrage du téléphone", defaultExpanded = false) {
            BulletList(
                listOf(
                    "Shizuku s'arrête à chaque redémarrage (sauf téléphone rooté).",
                    "L'appairage est conservé : pas besoin de le refaire.",
                    "Il suffit de : Wi-Fi activé → débogage sans fil activé → « Démarrer » dans Shizuku.",
                ),
            )
        }

        CollapsibleCard("guide_use", "Utiliser OmniPad", defaultExpanded = false) {
            BulletList(
                listOf(
                    "Choisissez le type de manette émulée : Xbox, PS5 ou Switch Pro.",
                    "Choisissez vos manettes sources (voir ci-dessous).",
                    "Touchez « Démarrer », puis lancez votre jeu.",
                    "La notification OmniPad permet d'arrêter à tout moment.",
                ),
                numbered = true,
            )
            TintedBlock(color = FamilyColors.JoyCon) {
                Text("Joy-Con Switch 1", style = MaterialTheme.typography.titleSmall)
                BulletList(listOf("Appairez-les dans Paramètres › Bluetooth (bouton SYNC sur la tranche)."))
            }
            TintedBlock(color = FamilyColors.JoyCon) {
                Text("Joy-Con Switch 2", style = MaterialTheme.typography.titleSmall)
                BulletList(
                    listOf(
                        "Rien à appairer dans les réglages.",
                        "Après « Démarrer », maintenez SYNC jusqu'à ce que le voyant s'allume.",
                        "À refaire à chaque connexion.",
                    ),
                )
            }
            TintedBlock(brush = FamilyColors.gamepadsBrush) {
                Text("Manettes Xbox / PS / Stadia / autres", style = MaterialTheme.typography.titleSmall)
                BulletList(
                    listOf(
                        "Appairez-les normalement (Bluetooth ou USB).",
                        "Activez « Manettes Xbox / PS / Stadia / autres ».",
                        "Elles sont ré-exposées sous le type choisi (ex. Xbox → PS5).",
                    ),
                )
            }
        }

        CollapsibleCard("guide_comfort", "Raccourcis et confort", defaultExpanded = false) {
            BulletList(
                listOf(
                    "Tuile OmniPad : tirez le volet du haut, touchez le crayon et ajoutez la tuile « OmniPad ». Un appui démarre ou arrête OmniPad avec vos derniers réglages.",
                    "Démarrage automatique : activez l'option dans « Manettes sources ». OmniPad démarre quand une manette Bluetooth se connecte (pas les Joy-Con 2, qui se connectent via OmniPad).",
                    "Batterie : affichée dans la carte « Joueurs » et la notification. Une alerte prévient sous 15 %.",
                    "Bouton « Tester » : montre en direct ce que reçoit chaque manette virtuelle et permet de tester la vibration.",
                ),
            )
        }

        CollapsibleCard("guide_remap", "Remappage des boutons", defaultExpanded = false) {
            BulletList(
                listOf(
                    "Carte « Remappage » : créez un profil avec « Nouveau », touchez un bouton puis choisissez ce qu'il envoie.",
                    "Vous pouvez aussi échanger les deux sticks ou inverser leur axe vertical.",
                    "Le profil coché s'applique à toutes les manettes, immédiatement, même en pleine partie.",
                    "Le profil « Par défaut » ne change rien et ne peut pas être supprimé.",
                    "Les gestes SL+SR / L+R restent lus sur les vrais boutons, même remappés.",
                ),
            )
        }

        CollapsibleCard("guide_players", "Jouer à plusieurs", defaultExpanded = false) {
            BulletList(
                listOf(
                    "Jusqu'à 4 joueurs, chacun avec sa propre manette virtuelle.",
                    "Une manette complète = un joueur ; une Joy-Con gauche + une droite = un joueur.",
                    "À deux avec une seule paire : maintenez SL+SR 1,5 s sur une Joy-Con, chacune devient une petite manette horizontale.",
                    "Pour les réunir : maintenez L+R ensemble 1 s sur les deux Joy-Con horizontales.",
                    "La carte « Joueurs » permet aussi de séparer, associer, passer à l'horizontale et changer l'ordre.",
                    "« Tout sur le joueur 1 » fusionne toutes les manettes en une seule, comme avant.",
                    "Les voyants des Joy-Con indiquent le numéro du joueur.",
                ),
            )
        }

        CollapsibleCard("guide_pointer", "Souris et pavé tactile", defaultExpanded = false) {
            BulletList(
                listOf(
                    "Le curseur se pilote au stick, comme une souris.",
                    "Vitesse et sensibilité se règlent dans « Curseur / souris », même pendant le jeu.",
                    "Mode « Pavé tactile PS5 » : pilote le pavé tactile émulé ; un appui bref sur le modificateur = un tap (clic).",
                    "Sous Android, cliquer à gauche ou à droite du pavé donne le même clic gauche.",
                ),
            )
            Text("Commandes par manette (touchez un nom) :", style = MaterialTheme.typography.bodyMedium)
            PointerHelp()
        }

        CollapsibleCard("guide_dsu", "Gyroscope dans les émulateurs (DSU)", defaultExpanded = false) {
            BulletList(
                listOf(
                    "La plupart des jeux et émulateurs lisent le gyroscope directement sur la manette virtuelle (profils PS5 et Switch Pro).",
                    "Certains émulateurs le lisent en « DSU / Cemuhook » : activez « Serveur DSU » dans la carte « Gyroscope ».",
                    "Dans l'émulateur, choisissez la source de mouvement DSU / Cemuhook, adresse 127.0.0.1, port 26760.",
                    "Les joueurs 1 à 4 correspondent aux emplacements 1 à 4. Le serveur n'écoute que sur le téléphone lui-même.",
                ),
            )
        }

        CollapsibleCard("guide_updates", "Mises à jour depuis l'app", defaultExpanded = false) {
            Text(
                "Le dépôt d'OmniPad est privé : l'app a besoin d'un « jeton » GitHub, une sorte de mot de passe limité " +
                    "à la lecture de ce seul dépôt. Il est stocké chiffré sur le téléphone.",
                style = MaterialTheme.typography.bodyMedium,
            )
            BulletList(
                listOf(
                    "Touchez le bouton ci-dessous (connectez-vous à GitHub si besoin).",
                    "Nom : « OmniPad », expiration au choix (par exemple 1 an).",
                    "Repository access : « Only select repositories », puis choisissez « omnipad ».",
                    "Permissions › Repository permissions › Contents : « Read-only ».",
                    "Touchez « Generate token », puis copiez le jeton (il commence par « github_pat_ »).",
                    "Dans OmniPad, carte « Mises à jour » : collez-le et touchez « Enregistrer ».",
                ),
                numbered = true,
            )
            Button(onClick = {
                open(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/settings/personal-access-tokens/new")))
            }, modifier = Modifier.fillMaxWidth()) { Text("Créer le jeton sur GitHub") }
            Text(
                "Ensuite, OmniPad vérifie les nouvelles versions une fois par jour ; « Vérifier » le fait tout de suite. " +
                    "Si le jeton expire ou est révoqué, l'app le signale : collez-en un nouveau.",
                style = MaterialTheme.typography.bodySmall,
            )
        }

        CollapsibleCard("guide_trouble", "En cas de problème", defaultExpanded = false) {
            BulletList(
                listOf(
                    "« Shizuku n'est pas démarré » : refaites l'étape « Démarrer Shizuku ».",
                    "Une Joy-Con 2 ne se connecte pas : maintenez SYNC plus longtemps, rapprochez-la du téléphone.",
                    "Le jeu voit deux manettes : arrêtez puis redémarrez OmniPad.",
                    "Le bouton A agit comme B : activez « Boutons selon l'étiquette Nintendo ».",
                ),
            )
        }
        Text(
            "OmniPad v${com.omnipad.BuildConfig.VERSION_NAME} - développée par Adam SOUIKI",
            Modifier.fillMaxWidth().padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
    }
    }
}

@Composable
private fun StepCard(number: Int, step: Step, isCurrent: Boolean) {
    val expanded = rememberExpanded("step_$number", default = false)
    val open = isCurrent || expanded.value
    val colors = if (isCurrent) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    else CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    Card(Modifier.fillMaxWidth().clickable { expanded.value = !expanded.value }, colors = colors) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(30.dp).clip(CircleShape).background(
                        if (step.done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (step.done) "✓" else "$number",
                        color = if (step.done) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    step.title,
                    Modifier.padding(start = 12.dp).weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (!isCurrent) Text(if (open) "▾" else "▸", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (open) {
                BulletList(step.instructions, numbered = step.instructions.size > 1)
                step.actions.forEachIndexed { i, (label, action) ->
                    if (i == 0) Button(onClick = action, modifier = Modifier.fillMaxWidth()) { Text(label) }
                    else OutlinedButton(onClick = action, modifier = Modifier.fillMaxWidth()) { Text(label) }
                }
            }
        }
    }
}
