package com.omnipad.shell

/**
 * Texts produced by the shell service (status panel, log). The shell process has no Android resources,
 * so it keeps this small table; the app sends its language in BridgeConfig.lang.
 */
object ShellText {
    /** Language used by [t] without an explicit language (set at start from BridgeConfig.lang). */
    @Volatile var lang: String = "en"

    private val en = mapOf(
        "native_missing" to "Error: native library not found (%1\$s)",
        "jc1_rumble_unavailable" to "Joy-Con 1 rumble over Bluetooth unavailable (%1\$s)",
        "rumble_refused" to "%1\$s refused the rumble (error %2\$d)",
        "rumble_requested" to "Rumble requested by the game (player %1\$d)",
        "pad_create_failed" to "Error: could not create the virtual controller",
        "pad_created" to "Virtual controller created: %1\$s",
        "pad_stopped" to "Virtual controller: stopped",
        "pad_active" to "Virtual controller: active (%1\$s)",
        "max_players" to "No free player: controller ignored",
        "player_pad_failed" to "Could not create player %1\$d's controller",
        "player_new_pad" to "Player %1\$d: new virtual controller",
        "touch_created" to "Touchscreen created: %1\$d x %2\$d (rotation %3\$d)",
        "touch_create_failed" to "Could not create the touchscreen (error %1\$d)",
        "touch_orientation" to "Touch layout made in the other orientation (portrait / landscape): touches paused",
        "dsu_port_busy" to "DSU server: port %1\$d unavailable (%2\$s)",
        "dsu_active" to "DSU server active on 127.0.0.1:%1\$d",
        "reader_switch1_left" to "Switch 1 left: %1\$s",
        "reader_switch1_right" to "Switch 1 right: %1\$s",
        "reader_gamepad" to "Controller: %1\$s (%2\$s)",
        "reader_sensors" to "Sensors: %1\$s",
        "reader_touchpad" to "Touchpad (click shown on the test screen): %1\$s",
        "reader_disconnected" to "Disconnected: %1\$s",
        "reader_grab_failed" to "Could not capture %1\$s (%2\$d): the game will also see it separately",
        "reader_detected" to "Detected: %1\$s",
        "label_pad" to "Controller",
        "label_left" to "L",
        "label_right" to "R",
        "player_line" to "P%1\$d [%2\$s] %3\$s  stick %4\$d,%5\$d",
    )

    private val fr = mapOf(
        "native_missing" to "Erreur : bibliothèque native introuvable (%1\$s)",
        "jc1_rumble_unavailable" to "Vibration Bluetooth des Joy-Con 1 indisponible (%1\$s)",
        "rumble_refused" to "%1\$s refuse la vibration (erreur %2\$d)",
        "rumble_requested" to "Vibration demandée par le jeu (joueur %1\$d)",
        "pad_create_failed" to "Erreur : impossible de créer la manette virtuelle",
        "pad_created" to "Manette virtuelle créée : %1\$s",
        "pad_stopped" to "Manette virtuelle : arrêtée",
        "pad_active" to "Manette virtuelle : active (%1\$s)",
        "max_players" to "Aucun joueur libre : manette ignorée",
        "player_pad_failed" to "Impossible de créer la manette du joueur %1\$d",
        "player_new_pad" to "Joueur %1\$d : nouvelle manette virtuelle",
        "touch_created" to "Écran tactile créé : %1\$d x %2\$d (rotation %3\$d)",
        "touch_create_failed" to "Impossible de créer l'écran tactile (erreur %1\$d)",
        "touch_orientation" to "Disposition tactile faite dans l'autre orientation (portrait / paysage) : appuis en pause",
        "dsu_port_busy" to "Serveur DSU : port %1\$d indisponible (%2\$s)",
        "dsu_active" to "Serveur DSU actif sur 127.0.0.1:%1\$d",
        "reader_switch1_left" to "Switch 1 gauche : %1\$s",
        "reader_switch1_right" to "Switch 1 droite : %1\$s",
        "reader_gamepad" to "Manette : %1\$s (%2\$s)",
        "reader_sensors" to "Capteurs : %1\$s",
        "reader_touchpad" to "Pavé tactile (clic affiché dans l'écran Tester) : %1\$s",
        "reader_disconnected" to "Déconnectée : %1\$s",
        "reader_grab_failed" to "Impossible de capturer %1\$s (%2\$d) : le jeu la verra aussi séparément",
        "reader_detected" to "Détectée : %1\$s",
        "label_pad" to "Manette",
        "label_left" to "G",
        "label_right" to "D",
        "player_line" to "J%1\$d [%2\$s] %3\$s  stick %4\$d,%5\$d",
    )

    private fun table(lang: String) = if (lang.startsWith("fr")) fr else en

    fun keys(lang: String): Set<String> = table(lang).keys

    /**
     * Text for [key] in [lang] (unknown language → English, unknown key → the key itself).
     * Named differently from [t] on purpose: an overload t(lang, key, …) would swallow t(key, "text").
     */
    fun tIn(lang: String, key: String, vararg args: Any): String {
        val pattern = table(lang)[key] ?: return key
        return if (args.isEmpty()) pattern else String.format(java.util.Locale.ROOT, pattern, *args)
    }

    /** Text in the current [lang]. */
    fun t(key: String, vararg args: Any): String = tIn(lang, key, *args)
}
