package com.vidasaludable.app

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Busca la última versión en GitHub Releases (repositorio privado, con la clave de solo lectura
 * que el usuario pega en la app), la descarga e instala encima con el instalador de Android.
 */
object Updater {

    class Release(val version: Int, val name: String, val assetApiUrl: String)

    sealed class Result {
        class Available(val release: Release) : Result()
        object UpToDate : Result()
        object NeedsToken : Result()
        class Error(val message: String) : Result()
    }

    /** Llamar fuera del hilo principal. */
    fun check(context: Context): Result {
        val token = Prefs(context).githubToken
        if (token.isNullOrBlank()) return Result.NeedsToken
        return try {
            val conn = open("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest", token)
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            when (conn.responseCode) {
                401, 403, 404 -> return Result.NeedsToken
                200 -> {}
                else -> return Result.Error("GitHub respondió ${conn.responseCode}")
            }
            val json = JSONObject(conn.inputStream.bufferedReader().readText())
            val tag = json.getString("tag_name")
            val version = tag.substringAfterLast('.').toIntOrNull() ?: 0
            val assets = json.getJSONArray("assets")
            var apiUrl: String? = null
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.getString("name").endsWith(".apk")) apiUrl = a.getString("url")
            }
            if (apiUrl == null) return Result.Error("La versión $tag no tiene APK")
            if (version > BuildConfig.VERSION_CODE) Result.Available(Release(version, tag, apiUrl))
            else Result.UpToDate
        } catch (e: Exception) {
            Result.Error("Sin conexión con GitHub (${e.javaClass.simpleName})")
        }
    }

    /** Descarga el APK dentro de una sesión del instalador y pide la confirmación. Fuera del hilo principal. */
    fun downloadAndInstall(context: Context, release: Release) {
        val token = Prefs(context).githubToken ?: error("Falta la clave")
        // La API responde con una redirección a un enlace temporal; ese enlace no lleva la clave.
        val first = open(release.assetApiUrl, token)
        first.setRequestProperty("Accept", "application/octet-stream")
        first.instanceFollowRedirects = false
        val conn = when (first.responseCode) {
            200 -> first
            301, 302, 303, 307, 308 -> {
                val location = first.getHeaderField("Location")
                (URL(location).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000; readTimeout = 60000
                }
            }
            else -> error("No se pudo descargar (${first.responseCode})")
        }
        if (conn.responseCode != 200) error("No se pudo descargar (${conn.responseCode})")

        // Mientras se instala, el guardián deja pasar la pantalla del instalador.
        Prefs(context).allowInstallerUntil = System.currentTimeMillis() + 10 * 60 * 1000L

        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            conn.inputStream.use { input ->
                session.openWrite("vida-saludable.apk", 0, -1).use { out ->
                    input.copyTo(out)
                    session.fsync(out)
                }
            }
            val pi = PendingIntent.getBroadcast(
                context, sessionId,
                Intent(context, InstallResultReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(pi.intentSender)
        }
    }

    private fun open(url: String, token: String) =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 60000
            setRequestProperty("Authorization", "Bearer ${token.trim()}")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "VidaSaludable-Android")
        }
}

/** Recibe el resultado del instalador: si pide confirmación, abre la pantalla de Android. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                Prefs(context).allowInstallerUntil = System.currentTimeMillis() + 10 * 60 * 1000L
                // Android 14+ puede impedir abrir la confirmación desde segundo plano:
                // además se deja una notificación que la abre con un toque.
                try { context.startActivity(confirm) } catch (_: Exception) {}
                try {
                    val nm = context.getSystemService(android.app.NotificationManager::class.java)
                    nm.createNotificationChannel(android.app.NotificationChannel("avisos", "Avisos", android.app.NotificationManager.IMPORTANCE_HIGH))
                    val pi = android.app.PendingIntent.getActivity(context, 990, confirm,
                        android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
                    nm.notify(990, android.app.Notification.Builder(context, "avisos")
                        .setSmallIcon(R.drawable.ic_shield)
                        .setContentTitle("Actualización lista")
                        .setContentText("Toca aquí para confirmar la instalación")
                        .setContentIntent(pi)
                        .setAutoCancel(true)
                        .build())
                } catch (_: Exception) {}
            }
            PackageInstaller.STATUS_SUCCESS -> {}
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "error desconocido"
                android.widget.Toast.makeText(context, "No se pudo actualizar: $msg", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }
}
