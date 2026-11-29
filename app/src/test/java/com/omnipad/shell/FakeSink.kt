package com.omnipad.shell

/** Records every device created and every event emitted, per handle. */
class FakeSink : InputSink {
    val specs = LinkedHashMap<Int, DeviceSpec>()
    val events = HashMap<Int, MutableList<IntArray>>() // handle -> [type, code, value] triples
    private var next = 10

    override fun create(spec: DeviceSpec): Int {
        val h = next++
        specs[h] = spec
        events[h] = mutableListOf()
        return h
    }

    override fun emit(handle: Int, events: IntArray) {
        val list = this.events.getValue(handle)
        var i = 0
        while (i + 2 < events.size) {
            list += intArrayOf(events[i], events[i + 1], events[i + 2]); i += 3
        }
    }

    override fun destroy(handle: Int) {
        specs.remove(handle)
    }

    override fun pollFf(handle: Int, timeoutMs: Int, out: IntArray): Int = 0

    fun handleNamed(name: String): Int = specs.entries.first { it.value.name == name }.key
    fun emitted(handle: Int, type: Int, code: Int): List<Int> =
        events.getValue(handle).filter { it[0] == type && it[1] == code }.map { it[2] }
}
