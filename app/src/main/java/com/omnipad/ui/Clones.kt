package com.omnipad.ui

import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.Context

/**
 * Third-party Joy-Con 1 (NYXI…) copy the names, Nintendo ids and even Nintendo's address prefix, but not the radio:
 * official Joy-Con 1 are classic Bluetooth only (type 1, class 0x000508), the copies seen so far are dual mode
 * (type 3) with the "limited discoverable" service bit (class 0x002508). Heuristic, from two pairs of each.
 */
fun isLikelyJoyConClone(type: Int, deviceClass: Int): Boolean = type == 3 || (deviceClass and 0x2000) != 0

/** Clone check per Bluetooth address, cached (the radio of a controller does not change). */
object JoyConClones {
    private val cache = HashMap<String, Boolean>()

    @android.annotation.SuppressLint("MissingPermission")
    fun isClone(context: Context, address: String): Boolean = synchronized(cache) {
        cache.getOrPut(address.uppercase()) {
            runCatching {
                val d = context.getSystemService(BluetoothManager::class.java).adapter.getRemoteDevice(address.uppercase())
                val c = d.bluetoothClass
                val cls = (c?.deviceClass ?: 0) or
                    if (c?.hasService(BluetoothClass.Service.LIMITED_DISCOVERABILITY) == true) 0x2000 else 0
                isLikelyJoyConClone(d.type, cls)
            }.getOrDefault(false)
        }
    }
}
