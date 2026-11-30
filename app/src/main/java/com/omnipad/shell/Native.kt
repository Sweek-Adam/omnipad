package com.omnipad.shell

/** JNI bindings, see app/src/main/cpp/bridge.c. Used only inside the shell-side user service. */
object Native {
    @JvmStatic external fun uinputCreate(
        name: String, bus: Int, vendor: Int, product: Int, version: Int,
        keys: IntArray, axes: IntArray, props: IntArray, phys: String, rels: IntArray, ffEffects: Int, msc: IntArray,
    ): Int

    @JvmStatic external fun uinputEmit(fd: Int, events: IntArray): Int
    @JvmStatic external fun uinputDestroy(fd: Int)
    @JvmStatic external fun evdevOpen(path: String): Int
    @JvmStatic external fun evdevGrab(fd: Int, grab: Boolean): Int
    @JvmStatic external fun evdevId(fd: Int): IntArray
    @JvmStatic external fun evdevName(fd: Int): String
    @JvmStatic external fun evdevPhys(fd: Int): String
    /** Unique id of an event node (a Bluetooth controller's MAC address with hid-nintendo / hid-playstation). */
    @JvmStatic external fun evdevUniq(fd: Int): String
    @JvmStatic external fun evdevHasCode(fd: Int, type: Int, code: Int): Boolean
    @JvmStatic external fun evdevAbsInfo(fd: Int, code: Int): IntArray
    @JvmStatic external fun evdevPoll(fds: IntArray, timeoutMs: Int, out: IntArray): Int
    @JvmStatic external fun closeFd(fd: Int)

    /** Force-feedback requests from games on a virtual pad: [kind, id, a, b, c] records (see bridge.c). */
    @JvmStatic external fun uinputPollFf(fd: Int, timeoutMs: Int, out: IntArray): Int
    /** Plays a rumble on a real controller's evdev node; 0/0 stops it. */
    @JvmStatic external fun evdevRumble(fd: Int, strong: Int, weak: Int, lengthMs: Int): Int
    @JvmStatic external fun evdevForgetRumble(fd: Int)

    const val FF_UPLOAD = 1
    const val FF_ERASE = 2
    const val FF_PLAY = 3
    const val FF_GAIN = 4

    const val EV_KEY = 1
    const val EV_REL = 2
    const val EV_ABS = 3
}

/** True for our own uinput devices (phys "omnipad/p<N>", "omnipad/mouse"), which the reader must never capture. */
fun isOwnDevice(phys: String): Boolean = phys.startsWith("omnipad/")
