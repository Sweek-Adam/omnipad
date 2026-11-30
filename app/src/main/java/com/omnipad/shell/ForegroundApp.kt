package com.omnipad.shell

import android.content.ComponentName
import android.os.IBinder
import java.lang.reflect.Method

/**
 * Package of the app in front, read in the shell process through the hidden IActivityTaskManager (the shell may
 * query tasks). Tries getFocusedRootTaskInfo() (Android 12+), then getTasks(1, …) whose arguments vary between
 * versions. Any failure gives "" (the app then simply keeps the current profile).
 */
object ForegroundApp {
    @Volatile private var atm: Any? = null
    @Volatile private var focused: Method? = null
    @Volatile private var tasks: Method? = null

    fun packageName(): String = runCatching { read() }.getOrNull().orEmpty()

    @android.annotation.SuppressLint("PrivateApi", "DiscouragedPrivateApi", "BlockedPrivateApi")
    private fun service(): Any {
        atm?.let { return it }
        val binder = Class.forName("android.os.ServiceManager")
            .getMethod("getService", String::class.java).invoke(null, "activity_task") as IBinder
        val s = Class.forName("android.app.IActivityTaskManager\$Stub")
            .getMethod("asInterface", IBinder::class.java).invoke(null, binder)!!
        val methods = s.javaClass.methods
        focused = methods.firstOrNull { it.name == "getFocusedRootTaskInfo" && it.parameterTypes.isEmpty() }
        tasks = methods.filter { it.name == "getTasks" }.minByOrNull { it.parameterTypes.size }
        atm = s
        return s
    }

    private fun read(): String? {
        val s = service()
        focused?.let { m ->
            runCatching { topPackage(m.invoke(s)) }.getOrNull()?.let { return it }
        }
        val m = tasks ?: return null
        // getTasks(int maxNum[, boolean filterOnlyVisibleRecents, boolean keepIntentExtra[, int displayId]])
        val args = m.parameterTypes.mapIndexed<Class<*>, Any?> { i, t ->
            when (t) {
                Int::class.javaPrimitiveType -> if (i == 0) 1 else 0 // displayId 0 = default display
                Boolean::class.javaPrimitiveType -> false
                else -> null
            }
        }.toTypedArray()
        val list = m.invoke(s, *args) as? List<*> ?: return null
        return list.firstOrNull()?.let { topPackage(it) }
    }

    /** topActivity (TaskInfo / RootTaskInfo field) package of a task info object. */
    private fun topPackage(info: Any?): String? {
        info ?: return null
        val f = generateSequence<Class<*>>(info.javaClass) { it.superclass }
            .firstNotNullOfOrNull { c -> runCatching { c.getDeclaredField("topActivity") }.getOrNull() } ?: return null
        f.isAccessible = true
        return (f.get(info) as? ComponentName)?.packageName
    }
}
