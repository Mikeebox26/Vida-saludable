package com.vidasaludable.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.Executors

/**
 * "VPN" local que solo intercepta las consultas DNS. Nada sale del teléfono hacia servidores
 * propios: los dominios bloqueados reciben "no existe" y el resto se pregunta al DNS familiar
 * de CleanBrowsing, que filtra contenido adulto y fuerza búsqueda segura.
 */
class FilterVpnService : VpnService() {

    private var tun: ParcelFileDescriptor? = null
    private var worker: Thread? = null
    private val pool = Executors.newFixedThreadPool(8)
    private lateinit var output: FileOutputStream
    private val prefs by lazy { Prefs(this) }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try { MediaGuard.start(this) } catch (_: Exception) {}
        SafeReset.applyOnce(this)
        // Filtro apagado (por ejemplo tras la versión de emergencia): si Android lo arranca solo, se detiene.
        if (intent?.action == ACTION_STOP || !prefs.filterEnabled) {
            // Si Android lo inició como servicio en primer plano, hay que mostrar el aviso antes de cerrarlo.
            if (intent?.action != ACTION_STOP) try { startForegroundNotice() } catch (_: Exception) {}
            stopFilter()
            try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Exception) {}
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_RESET && tun != null) {
            // Una red VPN nueva obliga a Android y a las apps a olvidar las direcciones guardadas.
            val old = tun
            tun = null
            startFilter()
            try { old?.close() } catch (_: Exception) {}
            return START_STICKY
        }
        startForegroundNotice()
        if (tun == null) startFilter()
        return START_STICKY
    }

    private fun startFilter() {
        val builder = Builder()
            .setSession("Vida Saludable")
            .addAddress(TUN_ADDRESS, 32)
            .addDnsServer(FAKE_DNS)
            .addRoute(FAKE_DNS, 32)
            .setBlocking(true)
            .setConfigureIntent(
                PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            )
        // Bancos y billeteras quedan fuera de la VPN: su conexión no pasa por aquí y no ven ninguna VPN.
        for (bank in Scope.installedFinance(this)) {
            if (bank == packageName) continue
            try { builder.addDisallowedApplication(bank) } catch (_: Exception) {}
        }
        val fd = builder.establish() ?: run { stopSelf(); return }
        tun = fd
        running = true
        output = FileOutputStream(fd.fileDescriptor)
        worker = Thread({ loop(fd) }, "dns-filter").also { it.start() }
    }

    private fun loop(fd: ParcelFileDescriptor) {
        val input = FileInputStream(fd.fileDescriptor)
        val buf = ByteArray(32767)
        try {
            while (!Thread.interrupted()) {
                val n = input.read(buf)
                if (n <= 0) continue
                val q = Dns.parse(buf, n) ?: continue
                pool.execute { handle(q) }
            }
        } catch (e: Exception) {
            Log.i(TAG, "túnel cerrado: ${e.message}")
        }
    }

    private fun handle(q: Dns.Query) {
        try {
            val resp: ByteArray? = when {
                Blocklist.isBlocked(q.name) -> Dns.nxdomain(q)
                Usage.isResearchMode(prefs) && Blocklist.isEntertainment(q.name) -> Dns.nxdomain(q)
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
            if (resp != null) {
                val pkt = Dns.wrapResponse(q, resp)
                synchronized(this) { output.write(pkt) }
            }
        } catch (e: Exception) {
            Log.w(TAG, "error con ${q.name}: ${e.message}")
        }
    }

    /** Pregunta al DNS familiar (con un servidor de respaldo). */
    private fun forward(query: ByteArray): ByteArray? {
        for (server in UPSTREAMS) {
            try {
                DatagramSocket().use { s ->
                    protect(s)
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

    private fun stopFilter() {
        running = false
        worker?.interrupt()
        try { tun?.close() } catch (_: Exception) {}
        tun = null
    }

    override fun onRevoke() {
        // Otra VPN tomó el control o el usuario lo apagó desde Ajustes.
        stopFilter()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopFilter()
        pool.shutdownNow()
        super.onDestroy()
    }

    private fun startForegroundNotice() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Protección activa", NotificationManager.IMPORTANCE_LOW)
        )
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle("Vida Saludable te protege")
            .setContentText("Filtro de sitios para adultos activo")
            .setOngoing(true)
            .setContentIntent(
                PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            )
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
    }

    companion object {
        private const val TAG = "VidaSaludableVpn"
        private const val CHANNEL = "proteccion"
        const val ACTION_STOP = "com.vidasaludable.app.STOP"
        const val ACTION_RESET = "com.vidasaludable.app.RESET"

        /** Reinicia el túnel para que el bloqueo de un modo nuevo aplique de inmediato. */
        fun reset(context: Context) {
            if (!running) return
            try { context.startService(Intent(context, FilterVpnService::class.java).setAction(ACTION_RESET)) } catch (_: Exception) {}
        }
        private const val TUN_ADDRESS = "10.111.222.1"
        private const val FAKE_DNS = "10.111.222.2"
        // CleanBrowsing Family: bloquea adultos y fuerza SafeSearch. Cloudflare Families de respaldo.
        private val UPSTREAMS = listOf("185.228.168.168", "185.228.169.168", "1.1.1.3")

        @Volatile var running = false

        /** Arranca el filtro si el usuario ya dio permiso de VPN. */
        fun startIfAllowed(context: Context): Boolean {
            if (prepare(context) != null) return false
            val i = Intent(context, FilterVpnService::class.java)
            context.startForegroundService(i)
            return true
        }
    }
}
