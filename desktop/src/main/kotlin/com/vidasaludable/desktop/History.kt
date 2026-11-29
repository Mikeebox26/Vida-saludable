package com.vidasaludable.desktop

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import com.vidasaludable.app.Blocklist
import com.vidasaludable.app.ExplicitText
import java.io.File

/**
 * Borra del historial de los navegadores las búsquedas y páginas prohibidas, para que no vuelvan a salir
 * como sugerencia al escribir. Usa el SQLite que trae Windows (winsqlite3.dll). Los navegadores bloquean su
 * historial mientras están abiertos, así que cada navegador se limpia apenas se cierra.
 */
object History {

    @Suppress("FunctionName")
    private interface Sqlite : Library {
        fun sqlite3_open_v2(file: String, db: PointerByReference, flags: Int, vfs: String?): Int
        fun sqlite3_prepare_v2(db: Pointer, sql: String, n: Int, stmt: PointerByReference, tail: PointerByReference?): Int
        fun sqlite3_step(stmt: Pointer): Int
        fun sqlite3_column_int64(stmt: Pointer, col: Int): Long
        fun sqlite3_column_text(stmt: Pointer, col: Int): Pointer?
        fun sqlite3_finalize(stmt: Pointer): Int
        fun sqlite3_exec(db: Pointer, sql: String, cb: Pointer?, arg: Pointer?, err: PointerByReference?): Int
        fun sqlite3_busy_timeout(db: Pointer, ms: Int): Int
        fun sqlite3_close(db: Pointer): Int
    }

    private val sqlite: Sqlite? by lazy {
        try { Native.load("winsqlite3", Sqlite::class.java) } catch (e: Throwable) { Log.w("historial: sin SQLite (${e.message})"); null }
    }

    private const val OPEN_READWRITE = 0x2
    private const val ROW = 100

    private class Browser(val exe: String, val files: () -> List<File>, val firefox: Boolean = false)

    private fun chromium(exe: String, dir: String) = Browser(exe, {
        val root = File(System.getenv("LOCALAPPDATA") ?: "", dir)
        (root.listFiles() ?: emptyArray()).filter { it.isDirectory && (it.name == "Default" || it.name.startsWith("Profile")) }
            .flatMap { listOf(File(it, "History"), File(it, "Shortcuts")) }.filter { it.isFile }
    })

    private val BROWSERS = listOf(
        chromium("chrome.exe", "Google\\Chrome\\User Data"),
        chromium("msedge.exe", "Microsoft\\Edge\\User Data"),
        chromium("brave.exe", "BraveSoftware\\Brave-Browser\\User Data"),
        Browser("firefox.exe", {
            val root = File(System.getenv("APPDATA") ?: "", "Mozilla\\Firefox\\Profiles")
            (root.listFiles() ?: emptyArray()).map { File(it, "places.sqlite") }.filter { it.isFile }
        }, firefox = true),
    )

    private val cleaned = mutableMapOf<String, Long>()

    /** Revisa cada minuto; limpia el historial de los navegadores cerrados que cambiaron desde la última vez. */
    fun start() {
        if (!Win.isWindows) return
        Thread({
            Thread.sleep(30_000)
            while (true) {
                try { cleanClosed() } catch (e: Throwable) { Log.w("historial: ${e.message}") }
                Thread.sleep(60_000)
            }
        }, "historial").apply { isDaemon = true; start() }
    }

    private fun running(): Set<String> = ProcessHandle.allProcesses().map { p ->
        p.info().command().map { File(it).name.lowercase() }.orElse("")
    }.toList().toSet()

    @Synchronized fun cleanClosed() {
        if (!Config.protectionOn) return
        val open = running()
        for (b in BROWSERS) {
            if (b.exe in open) continue
            for (f in b.files()) {
                val stamp = f.lastModified()
                if (cleaned[f.path] == stamp) continue
                val n = try { clean(f, b.firefox) } catch (e: Throwable) { Log.w("historial ${f.path}: ${e.message}"); -1 }
                if (n > 0) Log.w("Historial: se borraron $n entradas prohibidas de ${b.exe}")
                cleaned[f.path] = f.lastModified()
            }
        }
    }

    private fun bad(url: String, title: String): Boolean {
        val host = url.substringAfter("://").substringBefore('/').substringBefore(':')
        return Blocklist.isBlocked(host) || ExplicitText.isExplicit(ExplicitText.searchPartOfUrl(url) + " " + title, Config.keywords)
    }

    /** Devuelve cuántas filas prohibidas encontró y borró. */
    private fun clean(file: File, firefox: Boolean): Int {
        val s = sqlite ?: return 0
        val ref = PointerByReference()
        if (s.sqlite3_open_v2(file.absolutePath, ref, OPEN_READWRITE, null) != 0) return 0
        val db = ref.value
        try {
            s.sqlite3_busy_timeout(db, 2000)
            fun ids(sql: String, test: (String, String) -> Boolean): List<Long> {
                val st = PointerByReference()
                if (s.sqlite3_prepare_v2(db, sql, -1, st, null) != 0) return emptyList()
                val out = mutableListOf<Long>()
                try {
                    while (s.sqlite3_step(st.value) == ROW) {
                        val a = s.sqlite3_column_text(st.value, 1)?.getString(0, "UTF-8").orEmpty()
                        val b = s.sqlite3_column_text(st.value, 2)?.getString(0, "UTF-8").orEmpty()
                        if (test(a, b)) out += s.sqlite3_column_int64(st.value, 0)
                    }
                } finally { s.sqlite3_finalize(st.value) }
                return out
            }
            fun exec(sql: String) = s.sqlite3_exec(db, sql, null, null, null)
            val name = file.name.lowercase()
            var total = 0
            when {
                firefox -> {
                    val bad = ids("SELECT id, url, title FROM moz_places", ::bad)
                    if (bad.isNotEmpty()) {
                        val list = bad.joinToString(",")
                        exec("BEGIN")
                        exec("DELETE FROM moz_historyvisits WHERE place_id IN ($list)")
                        exec("DELETE FROM moz_inputhistory WHERE place_id IN ($list)")
                        exec("DELETE FROM moz_places WHERE id IN ($list) AND id NOT IN (SELECT fk FROM moz_bookmarks WHERE fk IS NOT NULL)")
                        exec("COMMIT")
                    }
                    total = bad.size
                }
                name == "shortcuts" -> {
                    val bad = ids("SELECT rowid, url, text || ' ' || contents FROM omni_box_shortcuts", ::bad)
                    if (bad.isNotEmpty()) exec("DELETE FROM omni_box_shortcuts WHERE rowid IN (${bad.joinToString(",")})")
                    total = bad.size
                }
                else -> {
                    val bad = ids("SELECT id, url, title FROM urls", ::bad)
                    val terms = ids("SELECT rowid, term, '' FROM keyword_search_terms") { t, _ -> ExplicitText.isExplicit(t, Config.keywords) }
                    if (bad.isNotEmpty() || terms.isNotEmpty()) {
                        exec("BEGIN")
                        if (bad.isNotEmpty()) {
                            val list = bad.joinToString(",")
                            exec("DELETE FROM visits WHERE url IN ($list)")
                            exec("DELETE FROM keyword_search_terms WHERE url_id IN ($list)")
                            exec("DELETE FROM segment_usage WHERE segment_id IN (SELECT id FROM segments WHERE url_id IN ($list))")
                            exec("DELETE FROM segments WHERE url_id IN ($list)")
                            exec("DELETE FROM urls WHERE id IN ($list)")
                        }
                        if (terms.isNotEmpty()) exec("DELETE FROM keyword_search_terms WHERE rowid IN (${terms.joinToString(",")})")
                        exec("COMMIT")
                    }
                    total = bad.size + terms.size
                }
            }
            return total
        } finally {
            s.sqlite3_close(db)
        }
    }
}
