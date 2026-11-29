package com.vidasaludable.app

/**
 * La decisión del filtro de adultos, igual en el celular (VPN local) y en el computador (DNS en 127.0.0.1).
 * Solo decide; quien la usa se encarga de recibir la consulta y enviar la respuesta.
 */
object DnsFilter {

    /** DNS familiar de CleanBrowsing (bloquea adultos y fuerza SafeSearch) y respaldo de Cloudflare familiar. */
    val UPSTREAMS = listOf("185.228.168.168", "185.228.169.168", "1.1.1.3")
    val UPSTREAMS_V6 = listOf("2a0d:2a00:1::", "2a0d:2a00:2::")

    /**
     * Devuelve la respuesta DNS para la consulta, o null si no hubo respuesta del servidor de subida.
     * [forward] manda una consulta al DNS familiar y devuelve lo que contestó.
     */
    fun answer(q: Dns.Query, researchMode: Boolean, forward: (ByteArray) -> ByteArray?): ByteArray? = when {
        Blocklist.isBlocked(q.name) -> Dns.nxdomain(q)
        researchMode && Blocklist.isEntertainment(q.name) -> Dns.nxdomain(q)
        else -> {
            val target = Blocklist.safeSearchTarget(q.name)
            if (target == null) {
                forward(q.dns)
            } else if (q.qtype == Dns.TYPE_A || q.qtype == Dns.TYPE_AAAA) {
                val up = forward(Dns.buildQuery(Dns.id(q.dns), target, q.qtype))
                up?.let { Dns.cnameResponse(q, target, Dns.answers(it)) }
            } else {
                Dns.empty(q)
            }
        }
    }
}
