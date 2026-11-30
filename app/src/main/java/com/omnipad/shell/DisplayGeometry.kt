package com.omnipad.shell

import android.graphics.Point
import android.os.IBinder

/**
 * Size of the built-in display in its natural orientation and its current rotation, read in the shell process
 * through hidden APIs: DisplayManagerGlobal.getDisplayInfo(0) (logical size in the current orientation + rotation),
 * else IWindowManager.getInitialDisplaySize + getDefaultDisplayRotation / getRotation. Null when nothing works
 * (touch injection then stays off).
 */
object DisplayGeometry {
    fun read(): TouchGeometry? = runCatching { fromDisplayInfo() }.getOrNull() ?: runCatching { fromWindowManager() }.getOrNull()

    /** Current rotation only (0..3), -1 when unknown. */
    fun rotation(): Int = read()?.rotation ?: -1

    @android.annotation.SuppressLint("PrivateApi", "DiscouragedPrivateApi", "BlockedPrivateApi")
    private fun fromDisplayInfo(): TouchGeometry? {
        val dmg = Class.forName("android.hardware.display.DisplayManagerGlobal")
        val global = dmg.getMethod("getInstance").invoke(null) ?: return null
        val info = dmg.getMethod("getDisplayInfo", Int::class.javaPrimitiveType).invoke(global, 0) ?: return null
        val c = info.javaClass
        val w = c.getField("logicalWidth").getInt(info)
        val h = c.getField("logicalHeight").getInt(info)
        val rotation = c.getField("rotation").getInt(info) and 3
        if (w <= 0 || h <= 0) return null
        // logical size is in the current orientation: swap back to the natural one when rotated a quarter turn.
        return if (rotation and 1 == 1) TouchGeometry(h, w, rotation) else TouchGeometry(w, h, rotation)
    }

    @android.annotation.SuppressLint("PrivateApi", "DiscouragedPrivateApi", "BlockedPrivateApi")
    private fun fromWindowManager(): TouchGeometry? {
        val binder = Class.forName("android.os.ServiceManager")
            .getMethod("getService", String::class.java).invoke(null, "window") as IBinder
        val wm = Class.forName("android.view.IWindowManager\$Stub")
            .getMethod("asInterface", IBinder::class.java).invoke(null, binder) ?: return null
        val methods = wm.javaClass.methods
        val p = Point()
        methods.first { it.name == "getInitialDisplaySize" && it.parameterTypes.size == 2 }.invoke(wm, 0, p)
        val rot = methods.firstOrNull { it.name == "getDefaultDisplayRotation" && it.parameterTypes.isEmpty() }
            ?: methods.first { it.name == "getRotation" && it.parameterTypes.isEmpty() }
        val rotation = (rot.invoke(wm) as Int) and 3
        if (p.x <= 0 || p.y <= 0) return null
        return TouchGeometry(p.x, p.y, rotation)
    }
}
