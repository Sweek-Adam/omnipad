package com.omnipad.shell

import android.os.IBinder

/** Android input device id whose Bluetooth address is [address] (any case), among (id, address) pairs. */
fun pickDevice(address: String, devices: List<Pair<Int, String?>>): Int? =
    devices.firstOrNull { it.second.equals(address, ignoreCase = true) }?.first

/** An Android input device as the shell sees it: id, name, ids, Bluetooth address (null when not Bluetooth). */
data class AndroidPad(val id: Int, val name: String, val vendor: Int, val product: Int, val btAddress: String?)

/**
 * The Android input device of a real controller read by the shell (evdev [name], [vendor], [product], unique id
 * [uniq]): same name and ids — which leaves out OmniPad's own virtual pads (other name or product) — and, when
 * several match, the same Bluetooth address.
 */
fun pickPad(devices: List<AndroidPad>, name: String, vendor: Int, product: Int, uniq: String): Int? {
    val same = devices.filter { it.name == name && it.vendor == vendor && it.product == product }
    if (same.size > 1 && uniq.isNotEmpty()) same.firstOrNull { it.btAddress.equals(uniq, ignoreCase = true) }?.let { return it.id }
    return same.firstOrNull()?.id
}

/**
 * Finds the Android input device of a Bluetooth controller from its address, so the app can drive the lights of
 * exactly that Joy-Con. Shell process only: hidden IInputManager, BLUETOOTH permission held by the shell.
 */
object AndroidInputIds {
    fun forAddress(address: String): Int? = runCatching {
        pickDevice(address, devices().map { it.id to it.btAddress })
    }.getOrNull()

    /** Android input device of a real controller (see [pickPad]), or null. */
    fun forPad(name: String, vendor: Int, product: Int, uniq: String): Int? = runCatching {
        pickPad(devices(), name, vendor, product, uniq)
    }.getOrNull()

    @android.annotation.SuppressLint("PrivateApi", "DiscouragedPrivateApi", "BlockedPrivateApi")
    private fun devices(): List<AndroidPad> {
        val binder = Class.forName("android.os.ServiceManager")
            .getMethod("getService", String::class.java).invoke(null, "input") as IBinder
        val im = Class.forName("android.hardware.input.IInputManager\$Stub")
            .getMethod("asInterface", IBinder::class.java).invoke(null, binder)!!
        val ids = im.javaClass.getMethod("getInputDeviceIds").invoke(im) as IntArray
        val deviceOf = im.javaClass.getMethod("getInputDevice", Int::class.javaPrimitiveType)
        val addressOf = im.javaClass.getMethod("getInputDeviceBluetoothAddress", Int::class.javaPrimitiveType)
        return ids.toList().mapNotNull { id ->
            val d = runCatching { deviceOf.invoke(im, id) as android.view.InputDevice? }.getOrNull() ?: return@mapNotNull null
            AndroidPad(id, d.name, d.vendorId, d.productId, runCatching { addressOf.invoke(im, id) as String? }.getOrNull())
        }
    }
}
