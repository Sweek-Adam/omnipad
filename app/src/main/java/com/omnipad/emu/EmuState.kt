package com.omnipad.emu

import android.content.Context

/** What OmniPad remembers per emulator. Device-only: these keys are not in SettingsSpec, so never backed up. */
interface StateStore {
    fun prepared(): Set<String>
    fun setPrepared(id: String, on: Boolean)
    fun signature(id: String): String?
    fun setSignature(id: String, sig: String?)
    fun pending(): Set<String>
    fun setPending(id: String, on: Boolean)
    /** Players written last time (the writers' previousPlayers). */
    fun players(id: String): Int
    fun setPlayers(id: String, n: Int)
    fun wiiToo(): Boolean
    fun setWiiToo(on: Boolean)
}

/** [StateStore] over the device-only preferences "emulators". */
class EmuState(context: Context) : StateStore {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun set(key: String) = prefs.getStringSet(key, emptySet())!!.toSet()
    private fun toggle(key: String, id: String, on: Boolean) =
        prefs.edit().putStringSet(key, if (on) set(key) + id else set(key) - id).apply()

    override fun prepared() = set("prepared")
    override fun setPrepared(id: String, on: Boolean) = toggle("prepared", id, on)
    override fun signature(id: String): String? = prefs.getString("sig_$id", null)
    override fun setSignature(id: String, sig: String?) = prefs.edit().putString("sig_$id", sig).apply()
    override fun pending() = set("pending")
    override fun setPending(id: String, on: Boolean) = toggle("pending", id, on)
    override fun players(id: String) = prefs.getInt("players_$id", 0)
    override fun setPlayers(id: String, n: Int) = prefs.edit().putInt("players_$id", n).apply()
    override fun wiiToo() = prefs.getBoolean("wii_too", false)
    override fun setWiiToo(on: Boolean) = prefs.edit().putBoolean("wii_too", on).apply()

    companion object {
        const val PREFS = "emulators"
    }
}
