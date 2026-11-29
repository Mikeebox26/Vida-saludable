package com.vidasaludable.desktop

import com.vidasaludable.app.Dns
import com.vidasaludable.app.DnsFilter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.Executors

/**
 * Filtro de adultos del computador: un DNS en 127.0.0.1 que decide igual que el celular (DnsFilter del core)
 * y pregunta al DNS familiar de CleanBrowsing.
 */
object DnsServer {

    @Volatile var running = false
        private set

    private val pool = Executors.newFixedThreadPool(8) { r -> Thread(r, "dns").apply { isDaemon = true } }

    /** Devuelve true si logró escuchar en el puerto 53 de 127.0.0.1. */
    fun start(): Boolean {
        if (running) return true
        val v4 = listen("127.0.0.1")
        listen("::1")
        running = v4
        return v4
    }

    private fun listen(address: String): Boolean = try {
        val socket = DatagramSocket(null).apply { reuseAddress = false; bind(InetSocketAddress(InetAddress.getByName(address), 53)) }
        Thread({ loop(socket) }, "dns-$address").apply { isDaemon = true; start() }
        true
    } catch (e: Exception) {
        Log.w("No se pudo abrir el DNS en $address:53: ${e.message}")
        false
    }

    private fun loop(socket: DatagramSocket) {
        val buf = ByteArray(4096)
        while (true) {
            try {
                val packet = DatagramPacket(buf, buf.size)
                socket.receive(packet)
                val q = Dns.parsePayload(packet.data, packet.length) ?: continue
                val from = packet.socketAddress
                pool.execute {
                    try {
                        val resp = DnsFilter.answer(q, Config.researchMode && Config.protectionOn) { forward(it) }
                        if (resp != null) socket.send(DatagramPacket(resp, resp.size, from))
                    } catch (e: Exception) {
                        Log.w("DNS ${q.name}: ${e.message}")
                    }
                }
            } catch (e: Exception) {
                Log.w("DNS: ${e.message}")
            }
        }
    }

    private fun forward(query: ByteArray): ByteArray? {
        for (server in DnsFilter.UPSTREAMS) {
            try {
                DatagramSocket().use { s ->
                    s.soTimeout = 4000
                    s.send(DatagramPacket(query, query.size, InetAddress.getByName(server), 53))
                    val buf = ByteArray(4096)
                    val p = DatagramPacket(buf, buf.size)
                    s.receive(p)
                    return buf.copyOf(p.length)
                }
            } catch (_: Exception) {
                // probar el siguiente
            }
        }
        return null
    }
}
