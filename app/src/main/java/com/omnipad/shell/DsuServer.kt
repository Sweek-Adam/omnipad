package com.omnipad.shell

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketAddress
import kotlin.random.Random

/** Clients asking for pad data; a subscription lasts [TTL_MS] unless renewed (DSU clients re-request ~every second). */
class DsuSubscriptions(private val clockMs: () -> Long) {
    private class Sub(val allSlots: Boolean, val slot: Int, var until: Long)
    private val subs = HashMap<Pair<Any, Int>, Sub>()

    @Synchronized
    fun subscribe(addr: Any, req: DsuRequest.PadData) {
        val all = req.flags != 1
        val key = addr to (if (all) -1 else req.slot)
        subs[key] = Sub(all, req.slot, clockMs() + TTL_MS)
    }

    @Synchronized
    fun targets(slot: Int): List<Any> {
        val now = clockMs()
        subs.values.removeAll { it.until < now }
        return subs.entries.filter { it.value.allSlots || it.value.slot == slot }.map { it.key.first }.distinct()
    }

    companion object {
        const val TTL_MS = 5_000L
    }
}

/**
 * DSU (Cemuhook) server on 127.0.0.1:26760 only. Slots 0..3 = players 1..4. Answers version / ports requests
 * and streams pad data (~100 Hz) to subscribed clients.
 */
class DsuServer(private val hub: PlayerHub, private val log: (String) -> Unit) {
    private val serverId = Random.nextInt()
    private val subs = DsuSubscriptions { System.nanoTime() / 1_000_000 }
    private val packetNumbers = IntArray(4)
    @Volatile private var socket: DatagramSocket? = null

    fun start() {
        val s = try {
            DatagramSocket(InetSocketAddress(InetAddress.getByName("127.0.0.1"), PORT))
        } catch (e: Exception) {
            log("Serveur DSU : port $PORT indisponible (${e.message})")
            return
        }
        socket = s
        log("Serveur DSU actif sur 127.0.0.1:$PORT")
        Thread({ receiveLoop(s) }, "dsu-receive").apply { isDaemon = true; start() }
        Thread({ sendLoop(s) }, "dsu-send").apply { isDaemon = true; start() }
    }

    fun close() {
        socket?.close()
        socket = null
    }

    private fun receiveLoop(s: DatagramSocket) {
        val buf = ByteArray(128)
        while (!s.isClosed) {
            val p = DatagramPacket(buf, buf.size)
            try { s.receive(p) } catch (_: Exception) { break }
            val req = DsuProtocol.parseRequest(buf.copyOf(p.length)) ?: continue
            val to = p.socketAddress
            when (req) {
                DsuRequest.Version -> send(s, to, DsuProtocol.versionResponse(serverId))
                is DsuRequest.Ports -> req.slots.filter { it in 0..3 }.forEach {
                    send(s, to, DsuProtocol.portInfo(serverId, hub.dsuSlot(it, nowUs())))
                }
                is DsuRequest.PadData -> subs.subscribe(to, req)
            }
        }
    }

    private fun sendLoop(s: DatagramSocket) {
        while (!s.isClosed) {
            for (slot in 0..3) {
                val targets = subs.targets(slot)
                if (targets.isEmpty()) continue
                val packet = DsuProtocol.padData(serverId, hub.dsuSlot(slot, nowUs()), packetNumbers[slot]++)
                targets.forEach { send(s, it as SocketAddress, packet) }
            }
            try { Thread.sleep(10) } catch (_: InterruptedException) { break }
        }
    }

    private fun send(s: DatagramSocket, to: SocketAddress, data: ByteArray) {
        try { s.send(DatagramPacket(data, data.size, to)) } catch (_: Exception) {}
    }

    private fun nowUs() = System.nanoTime() / 1000

    companion object {
        const val PORT = 26760
    }
}
