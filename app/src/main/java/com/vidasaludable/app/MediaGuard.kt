package com.vidasaludable.app

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Fotos sexuales en WhatsApp (y WhatsApp Business y Telegram).
 *
 * Cuando llega una foto, WhatsApp la guarda en la carpeta de fotos del teléfono. Vida Saludable mira las fotos
 * nuevas de esas carpetas, las revisa con el detector del teléfono (NsfwModel, sin internet) y si es sexual:
 *  - con "Acceso a todos los archivos": la saca de WhatsApp al instante y la guarda en una cuarentena privada
 *    (no se puede ver; se puede devolver con el PIN por si fue un error, y se borra sola a los 7 días),
 *  - sin ese permiso: avisa y, al tocar el aviso, Android pide confirmar para borrarla.
 * En el chat queda la burbuja, pero la imagen ya no se puede abrir.
 *
 * Lo que Android NO permite: leer la conversación, saber quién la mandó ni reportarla a WhatsApp de forma
 * automática. Reportar se hace a mano en WhatsApp (nombre del contacto > Reportar).
 */
object MediaGuard {

    private val exec = Executors.newSingleThreadExecutor()
    private val running = AtomicBoolean(false)
    private val again = AtomicBoolean(false)
    private val main = Handler(Looper.getMainLooper())
    private var observer: ContentObserver? = null

    private val FOLDERS = listOf("%/WhatsApp%", "%/Telegram/%", "%/Telegram Images/%")
    private const val QUARANTINE_DAYS = 7
    const val EXTRA_DELETE_PENDING = "media_delete_pending"

    fun canRead(c: Context): Boolean = if (Build.VERSION.SDK_INT >= 33)
        c.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
    else c.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    /** Puede borrar fotos de otras apps sin preguntar (Android 11+: "Acceso a todos los archivos"). */
    fun canDelete(c: Context): Boolean = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
    else c.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    fun readPermission(): String = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES
    else Manifest.permission.READ_EXTERNAL_STORAGE

    /** Empieza a escuchar fotos nuevas (se llama desde el guardián y el filtro; se puede llamar varias veces). */
    fun start(context: Context) {
        val c = context.applicationContext
        if (!Prefs(c).mediaGuard || !canRead(c)) return
        if (observer == null) {
            val obs = object : ContentObserver(main) {
                override fun onChange(selfChange: Boolean) {
                    // Esperar un poco: WhatsApp termina de escribir la foto.
                    main.removeCallbacks(delayed)
                    main.postDelayed(delayed, 2500)
                }
            }
            appContext = c
            try {
                c.contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, obs)
                observer = obs
            } catch (_: Exception) {}
        }
        scanSoon(c)
    }

    private var appContext: Context? = null
    private val delayed = Runnable { appContext?.let { scanSoon(it) } }

    fun stop(context: Context) {
        val obs = observer ?: return
        try { context.applicationContext.contentResolver.unregisterContentObserver(obs) } catch (_: Exception) {}
        observer = null
    }

    fun scanSoon(context: Context) {
        val c = context.applicationContext
        val prefs = Prefs(c)
        if (!prefs.mediaGuard || !canRead(c)) return
        if (!running.compareAndSet(false, true)) { again.set(true); return }
        exec.execute {
            try {
                do { again.set(false); scan(c) } while (again.get())
                purgeOld(c)
            } catch (_: Throwable) {
            } finally { running.set(false) }
        }
    }

    /** Revisa todas las fotos guardadas de WhatsApp y Telegram, no solo las nuevas. */
    fun scanAll(context: Context) {
        Prefs(context).mediaLastScan = 1L
        scanSoon(context)
    }

    private fun scan(c: Context) {
        val prefs = Prefs(c)
        if (!NsfwModel.available(c)) return
        var since = prefs.mediaLastScan
        if (since == 0L) since = System.currentTimeMillis() / 1000 - 3 * 86_400L // al activarlo: últimos 3 días
        val strict = prefs.mediaStrict
        @Suppress("DEPRECATION") val dataCol = MediaStore.Images.Media.DATA
        val proj = arrayOf(MediaStore.Images.Media._ID, dataCol, MediaStore.Images.Media.DATE_ADDED)
        val sel = "${MediaStore.Images.Media.DATE_ADDED} > ? AND (" + FOLDERS.joinToString(" OR ") { "$dataCol LIKE ?" } + ")"
        val args = arrayOf(since.toString()) + FOLDERS
        var newest = since
        var removed = 0
        var pending = 0
        c.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, proj, sel, args,
            "${MediaStore.Images.Media.DATE_ADDED} ASC")?.use { cur ->
            while (cur.moveToNext()) {
                val id = cur.getLong(0)
                val path = cur.getString(1) ?: continue
                val added = cur.getLong(2)
                val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                when (check(c, uri, path, strict)) {
                    Result.REMOVED -> removed++
                    Result.PENDING -> pending++
                    else -> {}
                }
                if (added > newest) { newest = added; prefs.mediaLastScan = newest }
            }
        }
        // Estados de WhatsApp: están ocultos para la galería, solo se ven con acceso a todos los archivos.
        if (canDelete(c)) {
            val cutoff = since * 1000
            for (dir in statusDirs()) {
                dir.listFiles()?.filter { it.isFile && it.lastModified() > cutoff && isImage(it.name) }?.forEach { f ->
                    if (check(c, Uri.fromFile(f), f.absolutePath, strict) == Result.REMOVED) removed++
                    if (f.lastModified() / 1000 > newest) { newest = f.lastModified() / 1000; prefs.mediaLastScan = newest }
                }
            }
        }
        if (prefs.mediaLastScan == 0L) prefs.mediaLastScan = newest
        if (removed > 0) {
            Commitment.notify(c, "🛡 Foto sexual quitada de WhatsApp",
                "Llegaron $removed foto(s) con contenido sexual y se quitaron antes de que las vieras. " +
                    "Si conoces a quien la envió, puedes reportarlo en WhatsApp: abre el chat, toca su nombre y elige Reportar.",
                Intent(c, FiltersActivity::class.java))
        }
        if (pending > 0) {
            Commitment.notify(c, "🛡 Foto sexual en WhatsApp",
                "Se encontró $pending foto(s) con contenido sexual. Toca aquí para borrarlas.",
                Intent(c, FiltersActivity::class.java).putExtra(EXTRA_DELETE_PENDING, true))
        }
    }

    private enum class Result { OK, REMOVED, PENDING, ERROR }

    private fun check(c: Context, uri: Uri, path: String, strict: Boolean): Result {
        val prefs = Prefs(c)
        val bmp = try { decode(c, uri) } catch (_: Throwable) { null } ?: return Result.ERROR
        val s = try { NsfwModel.scores(c, bmp) } catch (_: Throwable) { null } finally { bmp.recycle() }
        prefs.mediaChecked = prefs.mediaChecked + 1
        if (s == null || !NsfwModel.isSexual(s, strict)) return Result.OK
        return if (quarantine(c, uri, path)) { prefs.mediaRemoved = prefs.mediaRemoved + 1; Result.REMOVED }
        else { addPending(c, uri); Result.PENDING }
    }

    private fun decode(c: Context, uri: Uri): android.graphics.Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 300 && bounds.outHeight / (sample * 2) >= 300) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }

    // ---------- Cuarentena ----------

    private fun qDir(c: Context) = File(c.filesDir, "cuarentena").apply { mkdirs() }
    private fun index(c: Context) = File(qDir(c), "lista.json")

    class Item(val file: String, val original: String, val at: Long)

    fun quarantined(c: Context): List<Item> = try {
        val a = JSONArray(index(c).readText())
        (0 until a.length()).map { a.getJSONObject(it) }.map { Item(it.getString("file"), it.getString("original"), it.getLong("at")) }
    } catch (_: Exception) { emptyList() }

    private fun saveIndex(c: Context, list: List<Item>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("file", it.file).put("original", it.original).put("at", it.at)) }
        index(c).writeText(a.toString())
    }

    /** Copia la foto a la cuarentena privada y la borra de WhatsApp. False si no se pudo borrar. */
    @Synchronized
    private fun quarantine(c: Context, uri: Uri, path: String): Boolean {
        if (!canDelete(c)) return false
        val name = "${System.currentTimeMillis()}.bin"
        val dest = File(qDir(c), name)
        try {
            val input = if (uri.scheme == "file") File(path).inputStream() else c.contentResolver.openInputStream(uri)
            input?.use { i -> dest.outputStream().use { o -> i.copyTo(o) } } ?: return false
        } catch (_: Exception) { dest.delete(); return false }
        var deleted = try { uri.scheme != "file" && c.contentResolver.delete(uri, null, null) > 0 } catch (_: Exception) { false }
        if (!deleted) deleted = try { File(path).delete() } catch (_: Exception) { false }
        if (!deleted) { dest.delete(); return false }
        saveIndex(c, quarantined(c) + Item(name, path, System.currentTimeMillis()))
        return true
    }

    /** Devuelve una foto de la cuarentena a su carpeta (fue un error del detector). Pide PIN la pantalla. */
    @Synchronized
    fun restore(c: Context, item: Item): Boolean {
        val src = File(qDir(c), item.file)
        val target = File(item.original)
        return try {
            target.parentFile?.mkdirs()
            src.inputStream().use { i -> target.outputStream().use { o -> i.copyTo(o) } }
            src.delete()
            saveIndex(c, quarantined(c).filter { it.file != item.file })
            android.media.MediaScannerConnection.scanFile(c, arrayOf(target.absolutePath), null, null)
            true
        } catch (_: Exception) { false }
    }

    @Synchronized
    fun deleteAllQuarantine(c: Context) {
        quarantined(c).forEach { File(qDir(c), it.file).delete() }
        saveIndex(c, emptyList())
    }

    private fun purgeOld(c: Context) {
        val limit = System.currentTimeMillis() - QUARANTINE_DAYS * 86_400_000L
        val all = quarantined(c)
        val old = all.filter { it.at < limit }
        if (old.isEmpty()) return
        old.forEach { File(qDir(c), it.file).delete() }
        saveIndex(c, all - old.toSet())
    }

    // ---------- Sin permiso de borrar: Android pide confirmar ----------

    private fun addPending(c: Context, uri: Uri) {
        if (uri.scheme == "file") return
        val sp = c.getSharedPreferences("media_guard", Context.MODE_PRIVATE)
        val set = HashSet(sp.getStringSet("pendientes", emptySet())!!); set += uri.toString()
        sp.edit().putStringSet("pendientes", set).apply()
    }

    fun pending(c: Context): List<Uri> =
        c.getSharedPreferences("media_guard", Context.MODE_PRIVATE).getStringSet("pendientes", emptySet())!!.map { Uri.parse(it) }

    fun clearPending(c: Context) =
        c.getSharedPreferences("media_guard", Context.MODE_PRIVATE).edit().remove("pendientes").apply()

    /** Ventana de Android para borrar las fotos pendientes (Android 11+). */
    fun deleteRequest(c: Context): android.app.PendingIntent? {
        if (Build.VERSION.SDK_INT < 30) return null
        val uris = pending(c)
        if (uris.isEmpty()) return null
        return try { MediaStore.createDeleteRequest(c.contentResolver, uris) } catch (_: Exception) { null }
    }

    // ---------- Carpetas ----------

    private fun isImage(n: String) = n.lowercase().let { it.endsWith(".jpg") || it.endsWith(".jpeg") || it.endsWith(".png") || it.endsWith(".webp") }

    @Suppress("DEPRECATION")
    private fun statusDirs(): List<File> {
        val root = Environment.getExternalStorageDirectory()
        return listOf(
            File(root, "Android/media/com.whatsapp/WhatsApp/Media/.Statuses"),
            File(root, "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses"),
            File(root, "WhatsApp/Media/.Statuses"),
        ).filter { it.isDirectory }
    }
}
