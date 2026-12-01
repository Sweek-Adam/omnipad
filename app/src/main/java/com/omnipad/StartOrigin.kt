package com.omnipad

/** What started OmniPad, written in its log so a manual start and an automatic one can be told apart. */
enum class StartOrigin(val id: String) {
    APP("app"),
    TILE("tile"),
    WIDGET("widget"),
    AUTO("auto"),
    /** The "My games" library screen. */
    LIBRARY("library"),
    /** An automation command (Tasker, Modes and routines, adb): com.omnipad.action.START. */
    AUTOMATION("automation");

    companion object {
        /** Missing (system restart, older intent) or unknown → [APP]. */
        fun parse(id: String?): StartOrigin = entries.firstOrNull { it.id == id } ?: APP
    }
}
