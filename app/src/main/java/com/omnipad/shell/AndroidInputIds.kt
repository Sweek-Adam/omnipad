package com.omnipad.shell

import android.os.IBinder

/** Android input device id whose Bluetooth address is [address] (any case), among (id, address) pairs. */
fun pickDevice(address: String, devices: List<Pair<Int, String?>>): Int? =
    devices.firstOrNull { it.second.equals(address, ignoreCase = true) }?.first

/**
 * Finds the Android input device of a Bluetooth controller from its address, so the app can drive the lights of
 * exactly that Joy-Con. Shell process only: hidden IInputManager, BLUETOOTH permission held by the shell.
 */
object AndroidInputIds {
    @android.annotation.SuppressLint("PrivateApi", "DiscouragedPrivateApi", "BlockedPrivateApi")
    fun forAddress(address: String): Int? = runCatching {
        val binder = Class.forName("android.os.ServiceManager")
            .getMethod("getService", String::class.java).invoke(null, "input") as IBinder
        val im = Class.forName("android.hardware.input.IInputManager\$Stub")
            .getMethod("asInterface", IBinder::class.java).invoke(null, binder)!!
        val ids = im.javaClass.getMethod("getInputDeviceIds").invoke(im) as IntArray
        val addressOf = im.javaClass.getMethod("getInputDeviceBluetoothAddress", Int::class.javaPrimitiveType)
        pickDevice(address, ids.map { id -> id to runCatching { addressOf.invoke(im, id) as String? }.getOrNull() })
    }.getOrNull()
}
