package com.vidasaludable.app

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/** Utilidades mínimas para leer y armar paquetes IPv4/UDP/DNS. */
object Dns {

    class Query(
        val packet: ByteArray,      // paquete IP completo recibido del túnel (vacío en el computador)
        val ipHeaderLen: Int,
        val dns: ByteArray,         // carga útil DNS
        val name: String,
        val qtype: Int,
        val questionEnd: Int,       // fin de la sección de pregunta dentro de dns
    )

    const val TYPE_A = 1
    const val TYPE_CNAME = 5
    const val TYPE_AAAA = 28

    /** Devuelve la consulta si el paquete es IPv4 + UDP puerto 53 con una pregunta. */
    fun parse(packet: ByteArray, length: Int): Query? {
        if (length < 28) return null
        if ((packet[0].toInt() shr 4) != 4) return null
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (packet[9].toInt() != 17) return null // UDP
        if (length < ihl + 8 + 12) return null
        val dstPort = u16(packet, ihl + 2)
        if (dstPort != 53) return null
        val udpLen = u16(packet, ihl + 4)
        val dnsLen = minOf(udpLen - 8, length - ihl - 8)
        if (dnsLen < 12) return null
        val dns = packet.copyOfRange(ihl + 8, ihl + 8 + dnsLen)
        return parseDns(dns, packet.copyOf(length), ihl)
    }

    /**
     * Lee una consulta DNS sola (sin cabeceras IP/UDP), como llega a un servidor DNS normal.
     * La usa la versión de computador, que recibe las consultas en 127.0.0.1:53.
     */
    fun parsePayload(data: ByteArray, length: Int): Query? {
        if (length < 12) return null
        return parseDns(data.copyOf(length), ByteArray(0), 0)
    }

    private fun parseDns(dns: ByteArray, packet: ByteArray, ihl: Int): Query? {
        if (u16(dns, 4) < 1) return null
        val sb = StringBuilder()
        var p = 12
        while (true) {
            if (p >= dns.size) return null
            val len = dns[p].toInt() and 0xFF
            if (len == 0) { p++; break }
            if (len and 0xC0 != 0) return null
            if (p + 1 + len > dns.size) return null
            if (sb.isNotEmpty()) sb.append('.')
            sb.append(String(dns, p + 1, len, Charsets.US_ASCII))
            p += 1 + len
        }
        if (p + 4 > dns.size) return null
        val qtype = u16(dns, p)
        return Query(packet, ihl, dns, sb.toString().lowercase(), qtype, p + 4)
    }

    /** Respuesta "este dominio no existe" (NXDOMAIN). */
    fun nxdomain(q: Query): ByteArray {
        val out = q.dns.copyOfRange(0, q.questionEnd)
        val rd = out[2].toInt() and 0x01
        out[2] = (0x80 or rd).toByte() // QR=1, RD copiado
        out[3] = 0x83.toByte()         // RA=1, RCODE=3
        setU16(out, 6, 0); setU16(out, 8, 0); setU16(out, 10, 0)
        return out
    }

    /** Respuesta vacía sin error (para tipos que no queremos contestar, p. ej. HTTPS). */
    fun empty(q: Query): ByteArray {
        val out = nxdomain(q)
        out[3] = 0x80.toByte()
        return out
    }

    /** Consulta nueva por otro nombre (mismo id y tipo). */
    fun buildQuery(id: Int, name: String, qtype: Int): ByteArray {
        val b = ByteArrayOutputStream()
        b.write(byteArrayOf((id shr 8).toByte(), id.toByte(), 0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 0))
        b.write(encodeName(name))
        b.write(byteArrayOf((qtype shr 8).toByte(), qtype.toByte(), 0, 1))
        return b.toByteArray()
    }

    class Record(val type: Int, val ttl: Long, val data: ByteArray)

    /** Lee los registros A/AAAA de la sección de respuestas. */
    fun answers(resp: ByteArray): List<Record> {
        val result = mutableListOf<Record>()
        if (resp.size < 12) return result
        val qd = u16(resp, 4)
        val an = u16(resp, 6)
        var p = 12
        repeat(qd) { p = skipName(resp, p) + 4 }
        repeat(an) {
            p = skipName(resp, p)
            if (p + 10 > resp.size) return result
            val type = u16(resp, p)
            val ttl = ByteBuffer.wrap(resp, p + 4, 4).int.toLong() and 0xFFFFFFFFL
            val rdlen = u16(resp, p + 8)
            p += 10
            if (p + rdlen > resp.size) return result
            if (type == TYPE_A || type == TYPE_AAAA) {
                result.add(Record(type, ttl, resp.copyOfRange(p, p + rdlen)))
            }
            p += rdlen
        }
        return result
    }

    /** Respuesta: nombre original -> CNAME destino -> direcciones del destino. */
    fun cnameResponse(q: Query, target: String, records: List<Record>): ByteArray {
        val b = ByteArrayOutputStream()
        val head = q.dns.copyOfRange(0, q.questionEnd)
        val rd = head[2].toInt() and 0x01
        head[2] = (0x80 or rd).toByte()
        head[3] = 0x80.toByte()
        setU16(head, 6, 1 + records.size); setU16(head, 8, 0); setU16(head, 10, 0)
        b.write(head)
        val targetName = encodeName(target)
        val ttl = records.minOfOrNull { it.ttl } ?: 300L
        // CNAME (el nombre apunta a la pregunta, offset 12)
        b.write(byteArrayOf(0xC0.toByte(), 12, 0, TYPE_CNAME.toByte(), 0, 1))
        writeU32(b, ttl)
        b.write(byteArrayOf((targetName.size shr 8).toByte(), targetName.size.toByte()))
        b.write(targetName)
        for (r in records) {
            b.write(targetName)
            b.write(byteArrayOf((r.type shr 8).toByte(), r.type.toByte(), 0, 1))
            writeU32(b, r.ttl)
            b.write(byteArrayOf((r.data.size shr 8).toByte(), r.data.size.toByte()))
            b.write(r.data)
        }
        return b.toByteArray()
    }

    /** Envuelve una respuesta DNS en un paquete IPv4/UDP de vuelta al que preguntó. */
    fun wrapResponse(q: Query, dnsResp: ByteArray): ByteArray {
        val ihl = 20
        val total = ihl + 8 + dnsResp.size
        val out = ByteArray(total)
        val inp = q.packet
        out[0] = 0x45
        setU16(out, 2, total)
        out[6] = 0x40 // no fragmentar
        out[8] = 64   // TTL
        out[9] = 17   // UDP
        System.arraycopy(inp, 16, out, 12, 4) // origen = destino original
        System.arraycopy(inp, 12, out, 16, 4) // destino = origen original
        setU16(out, 10, ipChecksum(out, ihl))
        // UDP
        setU16(out, ihl, u16(inp, q.ipHeaderLen + 2))
        setU16(out, ihl + 2, u16(inp, q.ipHeaderLen))
        setU16(out, ihl + 4, 8 + dnsResp.size)
        setU16(out, ihl + 6, 0) // checksum opcional en IPv4
        System.arraycopy(dnsResp, 0, out, ihl + 8, dnsResp.size)
        return out
    }

    fun id(dns: ByteArray) = u16(dns, 0)

    private fun skipName(b: ByteArray, start: Int): Int {
        var p = start
        while (p < b.size) {
            val len = b[p].toInt() and 0xFF
            if (len == 0) return p + 1
            if (len and 0xC0 == 0xC0) return p + 2
            p += 1 + len
        }
        return p
    }

    private fun encodeName(name: String): ByteArray {
        val b = ByteArrayOutputStream()
        for (label in name.trimEnd('.').split('.')) {
            val bytes = label.toByteArray(Charsets.US_ASCII)
            b.write(bytes.size); b.write(bytes)
        }
        b.write(0)
        return b.toByteArray()
    }

    private fun ipChecksum(b: ByteArray, len: Int): Int {
        var sum = 0L
        var i = 0
        while (i < len) { sum += u16(b, i); i += 2 }
        while (sum shr 16 != 0L) sum = (sum and 0xFFFF) + (sum shr 16)
        return (sum.inv() and 0xFFFF).toInt()
    }

    private fun writeU32(b: ByteArrayOutputStream, v: Long) {
        b.write((v shr 24).toInt() and 0xFF); b.write((v shr 16).toInt() and 0xFF)
        b.write((v shr 8).toInt() and 0xFF); b.write(v.toInt() and 0xFF)
    }

    private fun u16(b: ByteArray, o: Int) = ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)

    private fun setU16(b: ByteArray, o: Int, v: Int) {
        b[o] = (v shr 8).toByte(); b[o + 1] = v.toByte()
    }
}
