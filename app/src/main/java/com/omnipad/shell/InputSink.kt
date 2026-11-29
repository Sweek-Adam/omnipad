package com.omnipad.shell

/** Everything needed to create one uinput device. */
class DeviceSpec(
    val name: String,
    val bus: Int,
    val vendor: Int,
    val product: Int,
    val version: Int,
    val keys: IntArray,
    /** [code, min, max, fuzz, flat, resolution] per absolute axis. */
    val axes: IntArray,
    val props: IntArray,
    val phys: String,
    val rels: IntArray,
    /** Number of force-feedback effects (0 = no rumble). */
    val ffEffects: Int = 0,
    /** MSC event codes (e.g. MSC_TIMESTAMP) the device sends. */
    val msc: IntArray = IntArray(0),
)

/** Where VirtualPad writes: real uinput devices in production, a recorder in tests. */
interface InputSink {
    /** Returns a handle (>= 0) or a negative errno. */
    fun create(spec: DeviceSpec): Int
    fun emit(handle: Int, events: IntArray)
    fun destroy(handle: Int)
    /** Force-feedback requests read back from a device: [kind, id, a, b, c] records (see bridge.c). */
    fun pollFf(handle: Int, timeoutMs: Int, out: IntArray): Int
}

object NativeSink : InputSink {
    override fun create(spec: DeviceSpec): Int = Native.uinputCreate(
        spec.name, spec.bus, spec.vendor, spec.product, spec.version,
        spec.keys, spec.axes, spec.props, spec.phys, spec.rels, spec.ffEffects, spec.msc,
    )

    override fun emit(handle: Int, events: IntArray) {
        Native.uinputEmit(handle, events)
    }

    override fun destroy(handle: Int) = Native.uinputDestroy(handle)

    override fun pollFf(handle: Int, timeoutMs: Int, out: IntArray): Int = Native.uinputPollFf(handle, timeoutMs, out)
}
