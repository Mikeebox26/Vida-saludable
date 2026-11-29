package com.vidasaludable.desktop

import com.vidasaludable.app.DnsFilter
import java.io.File

/**
 * Las reglas de Windows que hacen lo mismo que el celular:
 * - Navegadores (Chrome, Brave, Edge, Firefox): sin incógnito ni invitado, SafeSearch y YouTube restringido
 *   obligatorios y sin DNS cifrado (que se saltaría el filtro). Son políticas oficiales de cada navegador.
 * - DNS del computador apuntando al filtro (127.0.0.1) y, si la app está cerrada, al DNS familiar.
 * - Inicio automático con permisos de administrador (tarea programada) que la vuelve a abrir cada minuto.
 */
object Protection {

    private class Policy(val key: String, val name: String, val type: String, val value: String)

    private const val CHROME = "HKLM\\SOFTWARE\\Policies\\Google\\Chrome"
    private const val BRAVE = "HKLM\\SOFTWARE\\Policies\\BraveSoftware\\Brave"
    private const val EDGE = "HKLM\\SOFTWARE\\Policies\\Microsoft\\Edge"
    private const val FIREFOX = "HKLM\\SOFTWARE\\Policies\\Mozilla\\Firefox"
    private const val DWORD = "REG_DWORD"
    private const val SZ = "REG_SZ"

    private fun chromium(key: String) = listOf(
        Policy(key, "IncognitoModeAvailability", DWORD, "1"), // 1 = incógnito no disponible
        Policy(key, "BrowserGuestModeEnabled", DWORD, "0"),
        Policy(key, "ForceGoogleSafeSearch", DWORD, "1"),
        Policy(key, "ForceYouTubeRestrict", DWORD, "2"),       // 2 = modo restringido estricto
        Policy(key, "DnsOverHttpsMode", SZ, "off"),
    )

    private val POLICIES = chromium(CHROME) + chromium(BRAVE) + listOf(
        Policy(BRAVE, "TorDisabled", DWORD, "1"),               // ventana privada con Tor
        Policy(EDGE, "InPrivateModeAvailability", DWORD, "1"),
        Policy(EDGE, "BrowserGuestModeEnabled", DWORD, "0"),
        Policy(EDGE, "ForceGoogleSafeSearch", DWORD, "1"),
        Policy(EDGE, "ForceYouTubeRestrict", DWORD, "2"),
        Policy(EDGE, "ForceBingSafeSearch", DWORD, "2"),
        Policy(EDGE, "DnsOverHttpsMode", SZ, "off"),
        Policy(FIREFOX, "DisablePrivateBrowsing", DWORD, "1"),
        Policy("$FIREFOX\\DNSOverHTTPS", "Enabled", DWORD, "0"),
        Policy("$FIREFOX\\DNSOverHTTPS", "Locked", DWORD, "1"),
    )

    const val TASK = "VidaSaludable"

    /** Pone (o vuelve a poner) todas las reglas. Se llama al abrir y cada 5 minutos. */
    @Synchronized fun apply(localDns: Boolean) {
        if (!Win.isWindows) return
        for (p in POLICIES) {
            val now = Win.run("reg", "query", p.key, "/v", p.name, timeoutSec = 10).out
            if (!now.contains(p.value, ignoreCase = true) || !now.contains(p.name)) {
                Win.run("reg", "add", p.key, "/v", p.name, "/t", p.type, "/d", p.value, "/f", timeoutSec = 10)
            }
        }
        setDns(localDns)
        Win.exePath()?.let { registerTask(it) }
    }

    /** Quita todo (solo con PIN). */
    @Synchronized fun remove() {
        if (!Win.isWindows) return
        for (p in POLICIES) Win.run("reg", "delete", p.key, "/v", p.name, "/f", timeoutSec = 10)
        Win.powershell(
            "Get-NetAdapter | ForEach-Object { Set-DnsClientServerAddress -InterfaceIndex \$_.ifIndex -ResetServerAddresses }; Clear-DnsClientCache"
        )
        Win.run("schtasks", "/Delete", "/TN", TASK, "/F", timeoutSec = 15)
    }

    private fun setDns(localDns: Boolean) {
        val v4 = DnsFilter.UPSTREAMS.take(2)
        val v6 = DnsFilter.UPSTREAMS_V6
        val list = (if (localDns) listOf("127.0.0.1") + v4.take(1) + listOf("::1") + v6.take(1) else v4 + v6)
        val arr = list.joinToString(",") { "'$it'" }
        // Solo se cambia si hace falta, así no se corta la conexión cada 5 minutos.
        Win.powershell(
            """
            ${'$'}want = @($arr)
            ${'$'}changed = ${'$'}false
            Get-NetAdapter | Where-Object { ${'$'}_.Status -eq 'Up' } | ForEach-Object {
              ${'$'}now = @(Get-DnsClientServerAddress -InterfaceIndex ${'$'}_.ifIndex | ForEach-Object { ${'$'}_.ServerAddresses })
              if ((${'$'}now -join ',') -ne (${'$'}want -join ',')) {
                Set-DnsClientServerAddress -InterfaceIndex ${'$'}_.ifIndex -ServerAddresses ${'$'}want
                ${'$'}changed = ${'$'}true
              }
            }
            if (${'$'}changed) { Clear-DnsClientCache }
            """.trimIndent()
        )
    }

    /** Tarea programada: abre la app al iniciar sesión y la revisa cada minuto, sin pedir permiso cada vez. */
    private fun registerTask(exe: String) {
        if (Win.run("schtasks", "/Query", "/TN", TASK, timeoutSec = 15).code == 0) return
        val xml = """
            <?xml version="1.0" encoding="UTF-16"?>
            <Task version="1.2" xmlns="http://schemas.microsoft.com/windows/2004/02/mit/task">
              <RegistrationInfo><Description>Vida Saludable: mantiene la protección encendida.</Description></RegistrationInfo>
              <Triggers>
                <LogonTrigger><Enabled>true</Enabled></LogonTrigger>
                <TimeTrigger>
                  <StartBoundary>2025-01-01T00:00:00</StartBoundary>
                  <Enabled>true</Enabled>
                  <Repetition><Interval>PT1M</Interval><StopAtDurationEnd>false</StopAtDurationEnd></Repetition>
                </TimeTrigger>
              </Triggers>
              <Principals>
                <Principal id="Author"><LogonType>InteractiveToken</LogonType><RunLevel>HighestAvailable</RunLevel></Principal>
              </Principals>
              <Settings>
                <MultipleInstancesPolicy>IgnoreNew</MultipleInstancesPolicy>
                <DisallowStartIfOnBatteries>false</DisallowStartIfOnBatteries>
                <StopIfGoingOnBatteries>false</StopIfGoingOnBatteries>
                <ExecutionTimeLimit>PT0S</ExecutionTimeLimit>
                <StartWhenAvailable>true</StartWhenAvailable>
                <Enabled>true</Enabled>
              </Settings>
              <Actions Context="Author">
                <Exec><Command>${escape(exe)}</Command><Arguments>--fondo</Arguments></Exec>
              </Actions>
            </Task>
        """.trimIndent()
        val f = File(Config.dir, "tarea.xml")
        f.writeText("\uFEFF" + xml, Charsets.UTF_16LE)
        val r = Win.run("schtasks", "/Create", "/TN", TASK, "/XML", f.absolutePath, "/F", timeoutSec = 30)
        if (r.code != 0) Log.w("No se pudo crear la tarea: ${r.out}")
        f.delete()
    }

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    // ---------- Estado ----------

    class Status(val browsers: Boolean, val dns: Boolean, val task: Boolean)

    fun status(): Status {
        if (!Win.isWindows) return Status(false, false, false)
        val incognito = Win.run("reg", "query", CHROME, "/v", "IncognitoModeAvailability", timeoutSec = 10).out.contains("0x1")
        val dns = Win.powershell(
            "Get-NetAdapter | Where-Object { \$_.Status -eq 'Up' } | ForEach-Object { (Get-DnsClientServerAddress -InterfaceIndex \$_.ifIndex -AddressFamily IPv4).ServerAddresses }"
        ).out
        val dnsOk = dns.isNotBlank() && dns.lines().filter { it.isNotBlank() }.all { l ->
            l.trim() == "127.0.0.1" || l.trim() in DnsFilter.UPSTREAMS
        }
        val task = Win.run("schtasks", "/Query", "/TN", TASK, timeoutSec = 15).code == 0
        return Status(incognito, dnsOk, task)
    }
}
