package com.omnipad.shell

/** Where controller readers send what they read (the player hub in production). */
interface InputRouter {
    /** null or `connected = false` = the source went away. */
    fun update(key: String, input: PadInput?)
    fun updateMotion(key: String, m: Motion?)
}
