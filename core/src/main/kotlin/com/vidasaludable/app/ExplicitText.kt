package com.vidasaludable.app

import java.text.Normalizer

/**
 * Detector de búsquedas y títulos sexuales, pensado para que sea difícil esquivarlo:
 *  - quita tildes y letras "raras" (ｐｏｒｎ, pørn, letras cirílicas que parecen latinas),
 *  - convierte números y símbolos en letras (p0rn, s3x0, @nal, $exo),
 *  - junta letras separadas (p o r n, p.o.r.n, po rn, p-o-r-n),
 *  - ignora letras repetidas (pooorn, seeexo),
 *  - decodifica direcciones (%20, +) para revisar lo que se buscó.
 *
 * Hay tres niveles:
 *  1) raíces que siempre son sexuales (porn, hentai, xvideos…) aunque estén dentro de otra palabra;
 *  2) palabras que solas son sexuales (follando, nudes…);
 *  3) palabras ambiguas que solo cuentan juntas ("chicas" + "calientes", "sexo" + "video").
 * Buscar ayuda ("cómo dejar la pornografía", "adicción al porno") sí se permite si no trae nada más.
 * Todo se calcula en el teléfono; no se envía nada.
 */
object ExplicitText {

    /** Motivo del bloqueo (la palabra que lo delató) o null si el texto está bien. */
    fun reason(text: String, extra: List<String> = emptyList()): String? {
        val r = reasons(text, extra)
        if (r.isEmpty()) return null
        // Buscar ayuda para dejarlo: permitido si solo aparecen palabras generales.
        if (r.all { it in GENERIC } && helpAsked(text)) return null
        return r.first()
    }

    fun isExplicit(text: String, extra: List<String> = emptyList()) = reason(text, extra) != null

    /** True si hay algo más que una palabra general (sirve para revisar páginas y listas de videos). */
    fun isStrongHit(text: String): Boolean = reasons(text, emptyList()).any { it !in GENERIC }

    private fun helpAsked(text: String): Boolean {
        val words = normalize(text).split(' ')
        return words.any { w -> HELP.any { w.startsWith(it) } }
    }

    private fun reasons(text: String, extra: List<String>): Set<String> {
        if (text.length < 3) return emptySet()
        val norm = normalize(text)
        if (norm.isBlank()) return emptySet()
        val tokens = norm.split(' ').filter { it.isNotEmpty() }
        val collapsed = tokens.map { key(it) }
        val segments = joinedSegments(tokens)
        val compactAll = tokens.joinToString("")

        val reasons = LinkedHashSet<String>()

        // 1) Raíces dentro de cualquier palabra o de letras separadas que se juntaron.
        val pieces = (tokens + collapsed + segments + segments.map { collapse(it) }).toSet()
        for (root in ROOTS) {
            val c = ROOTS_COLLAPSED.getValue(root)
            if (pieces.any { it.contains(root) || (c.length >= 4 && collapse(it).contains(c)) }) reasons += root
        }
        // Nombres y frases de varias palabras (también escritas juntas: "miakhalifa", "stepsister").
        val spaced = " " + collapsed.joinToString(" ") + " "
        for (p in PHRASES) {
            if (spaced.contains(" ${PHRASES_COLLAPSED.getValue(p)} ") || compactAll.contains(p.replace(" ", ""))) reasons += p
        }

        // 2) y 3) Palabras completas.
        val words = (tokens + collapsed + segments + segments.map { key(it) }).toSet()
        fun has(set: Set<String>) = words.filter { it in set }
        reasons += has(ALONE)
        val strong = has(STRONG)
        val weak = has(WEAK)
        val person = has(PERSON)
        val personStrong = has(PERSON_STRONG)
        val cue = has(CUE)
        if (strong.isNotEmpty() && (strong.size >= 2 || weak.isNotEmpty() || person.isNotEmpty() || cue.isNotEmpty() || personStrong.isNotEmpty())) {
            reasons += strong
        }
        if (weak.isNotEmpty() && (person.isNotEmpty() || personStrong.isNotEmpty())) reasons += weak
        if (personStrong.isNotEmpty() && (cue.isNotEmpty() || weak.isNotEmpty() || strong.isNotEmpty())) reasons += personStrong

        // Palabras que el usuario agregó (comparadas también sin tildes ni trucos).
        for (k in extra) {
            val nk = normalize(k).trim()
            if (nk.isEmpty()) continue
            if (nk.length >= 3 && (spaced.contains(nk) || norm.contains(nk) || compactAll.contains(nk.replace(" ", "")))) reasons += nk
        }

        return reasons.map { key(it) }.toSet()
    }

    /** Solo lo que se buscó: dominio, ruta y los parámetros de búsqueda de una dirección. */
    fun searchPartOfUrl(url: String): String {
        val u = url.trim()
        val afterScheme = u.substringAfter("://")
        val hostPath = afterScheme.substringBefore('?').substringBefore('#')
        val query = if (u.contains('?')) u.substringAfter('?').substringBefore('#') else ""
        if (query.isEmpty()) return hostPath
        val params = query.split('&').mapNotNull {
            val k = it.substringBefore('=').lowercase()
            if (k in SEARCH_PARAMS) it.substringAfter('=', "") else null
        }
        return (listOf(hostPath) + params).joinToString(" ")
    }

    // ---------------- Normalización ----------------

    fun normalize(input: String): String {
        var s = decodeUrl(input)
        s = Normalizer.normalize(s, Normalizer.Form.NFKD)
        val sb = StringBuilder(s.length)
        for (ch in s) {
            if (Character.getType(ch) == Character.NON_SPACING_MARK.toInt()) continue
            if (ch in INVISIBLE) continue
            val low = ch.lowercaseChar()
            sb.append(HOMOGLYPHS[low] ?: low)
        }
        // Números y símbolos dentro de palabras -> letras (p0rn -> porn, $exo -> sexo, @nal -> anal).
        val out = StringBuilder(sb.length)
        val t = sb.toString()
        for (i in t.indices) {
            val ch = t[i]
            val leet = LEET[ch]
            if (leet != null && (letterAt(t, i - 1) || letterAt(t, i + 1))) out.append(leet)
            else if (ch.isLetterOrDigit()) out.append(ch)
            else out.append(' ')
        }
        return out.toString().replace(Regex(" +"), " ").trim()
    }

    private fun letterAt(s: String, i: Int) = i in s.indices && s[i].isLetter()

    private fun decodeUrl(s: String): String {
        if (!s.contains('%') && !s.contains('+')) return s
        return try { java.net.URLDecoder.decode(s.replace("%(?![0-9a-fA-F]{2})".toRegex(), "%25"), "UTF-8") } catch (_: Exception) { s.replace('+', ' ') }
    }

    /** Forma para comparar: sin letras repetidas, salvo que quede muy corta ("xxx" sigue siendo "xxx"). */
    private fun key(s: String): String { val c = collapse(s); return if (c.length >= 3) c else s }

    /** "pooorn" -> "porn": quita letras repetidas seguidas. */
    fun collapse(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) if (sb.isEmpty() || sb[sb.length - 1] != ch) sb.append(ch)
        return sb.toString()
    }

    /** Junta letras sueltas con sus vecinas: "p o r n", "p orn", "x videos", "s e x o" -> una palabra. */
    private fun joinedSegments(tokens: List<String>): List<String> {
        val out = ArrayList<String>()
        var i = 0
        while (i < tokens.size) {
            if (tokens[i].length != 1) { i++; continue }
            var j = i
            val sb = StringBuilder()
            while (j < tokens.size && tokens[j].length == 1 && sb.length < 14) { sb.append(tokens[j]); j++ }
            val seg = sb.toString()
            val prev = tokens.getOrNull(i - 1)
            val next = tokens.getOrNull(j)
            if (seg.length >= 2) out += seg
            if (next != null) out += seg + next
            if (prev != null) out += prev + seg
            if (prev != null && next != null) out += prev + seg + next
            i = j
        }
        return out
    }

    private val INVISIBLE = setOf('​', '‌', '‍', '⁠', '﻿', '­')

    /** Letras de otros alfabetos que se ven iguales a las latinas. */
    private val HOMOGLYPHS = mapOf(
        'а' to 'a', 'в' to 'b', 'е' to 'e', 'ё' to 'e', 'к' to 'k', 'м' to 'm', 'н' to 'h', 'о' to 'o', 'р' to 'p',
        'с' to 'c', 'т' to 't', 'у' to 'y', 'х' to 'x', 'і' to 'i', 'ј' to 'j', 'ѕ' to 's', 'ԁ' to 'd', 'ɡ' to 'g',
        'α' to 'a', 'β' to 'b', 'ε' to 'e', 'η' to 'n', 'ι' to 'i', 'κ' to 'k', 'ν' to 'v', 'ο' to 'o', 'ρ' to 'p',
        'τ' to 't', 'υ' to 'u', 'χ' to 'x', 'ø' to 'o', 'ß' to 's', 'æ' to 'a', 'œ' to 'o', 'ł' to 'l', 'đ' to 'd',
        'ı' to 'i', 'ŀ' to 'l', 'ɑ' to 'a', 'ⅹ' to 'x',
    )

    private val LEET = mapOf(
        '0' to 'o', '1' to 'i', '3' to 'e', '4' to 'a', '5' to 's', '7' to 't', '8' to 'b', '9' to 'g',
        '@' to 'a', '$' to 's', '!' to 'i', '|' to 'l', '€' to 'e', '£' to 'l', '¡' to 'i',
    )

    private val SEARCH_PARAMS = setOf("q", "query", "search_query", "p", "text", "k", "keyword", "keywords", "wd", "search", "term", "s", "oq")

    // ---------------- Listas ----------------

    /** Raíces que se buscan dentro de cualquier palabra. Solo raíces que no aparecen en palabras normales. */
    private val ROOTS = listOf(
        "porn", "nopor", "xxx", "nsfw", "hentai", "hanime", "nhentai", "rule34", "xvideo", "xnxx", "xhamster",
        "redtube", "youporn", "pornhub", "spankbang", "eporner", "onlyfan", "fansly", "chaturbate", "stripchat",
        "bongacam", "livejasmin", "camsoda", "myfreecam", "brazzers", "bangbros", "realitykings", "naughtyamerica",
        "teamskeet", "faketaxi", "publicagent", "motherless", "noodlemagazine", "missav", "javhd",
        "gelbooru", "sankaku", "stepsis", "stepbro", "stepmom", "stepdad", "stepdaughter", "stepsister", "stepmother",
        "creampie", "blowjob", "handjob", "footjob", "rimjob", "gangbang", "bukkake", "deepthroat", "cumshot",
        "camgirl", "sexcam", "milf", "cuckold", "bdsm", "pornstar", "lolicon", "shotacon", "jailbait",
        "follando", "follame", "culiando", "culeando", "masturband", "masturbate", "masturbat", "squirting",
        "tetona", "culona", "nalgona", "putita", "encuerad", "pajeand", "pajearse", "putaria", "transando", "buceta",
        "sexting", "sexchat", "sexycam", "nudista", "desnudand", "xvid", "sexvideo", "sexovideo", "videosexo", "videoporno",
    )
    private val ROOTS_COLLAPSED = ROOTS.associateWith { collapse(it) }

    /** Frases y nombres artísticos muy buscados (se detectan también sin espacios). */
    private val PHRASES = listOf(
        "step sister", "step mom", "step mother", "step bro", "step brother", "step dad", "step daughter",
        "masaje final feliz", "happy ending massage", "sexo oral", "big tits", "big ass", "big boobs", "big cock",
        "hot wife", "only fans", "porn hub", "x videos", "pack filtrado", "packs filtrados", "videos caseros xxx",
        "mia khalifa", "johnny sins", "lana rhoades", "riley reid", "sasha grey", "abella danger", "angela white",
        "eva elfie", "sweetie fox", "esperanza gomez", "amaranta hank", "mia marin", "lena paul", "brandi love",
        "lisa ann", "dani daniels", "kendra lust", "violet myers", "mia malkova",
    )
    private val PHRASES_COLLAPSED = PHRASES.associateWith { p -> p.split(' ').joinToString(" ") { key(it) } }

    /** Palabras que solas ya son sexuales. */
    private val ALONE = setOf(
        "nudes", "nude", "desnudas", "desnudos", "follar", "follada", "folladas", "follan", "follo", "cojiendo", "culiar",
        "culear", "tetonas", "culonas", "nalgonas", "putitas", "pajote", "pajero", "chaqueteo", "masturbacion",
        "masturbarse", "masturbando", "masturbandose", "orgasmo", "orgasmos", "squirt", "tits", "titties", "boobs",
        "pussy", "cum", "dildo", "dildos", "consolador", "striptease", "stripper", "strippers",
        "webcamers", "eyaculacion", "eyacular", "felacion", "cunnilingus", "porno", "pornografia", "pornography",
        "xxx", "seggs", "secso", "erome", "prn", "nsfw", "onlyfans", "hentai", "rule34", "pron", "nopor", "lewd", "ecchi", "ahegao",
        "gemidos", "orgia", "orgias", "threesome", "foursome", "gangbang", "twerking", "encuerada", "encueradas",
        "sexting", "sexcam", "camgirls", "buceta", "gostosa", "gostosas", "putaria", "xota", "xoxota", "vergota",
    ).map { key(it) }.toSet()

    /** Palabras sexuales que cuentan si van con otra palabra sospechosa. */
    private val STRONG = setOf(
        "sexo", "sex", "anal", "puta", "putas", "verga", "vergas", "mamada", "mamadas", "culo", "culos", "nalgas", "tetas",
        "vagina", "pene", "desnudo", "desnuda", "erotico", "erotica", "eroticos", "eroticas", "lesbianas", "lesbian",
        "lesbians", "cogiendo", "cogida", "chupandola", "hardcore", "fetiche", "fetish", "nalgada", "cachonda",
        "cachondas", "arrecha", "arrechas", "gemir", "escort", "escorts", "vibrador", "corrida", "chaqueta",
    ).map { key(it) }.toSet()

    /** Adjetivos y palabras que solo cuentan junto a personas ("chicas calientes", "vecina infiel"). */
    private val WEAK = setOf(
        "caliente", "calientes", "hot", "sensual", "sensuales", "bikini", "bikinis", "infiel", "infieles", "casero",
        "caseros", "casera", "caseras", "amateur", "filtrado", "filtrados", "filtrada", "filtradas", "leak", "leaked",
        "leaks", "pack", "packs", "trio", "banandose", "duchandose", "webcam", "twerk", "perreo", "lenceria", "tanga",
        "tangas", "sexy", "mojada", "mojadas", "zorra", "zorras", "perra", "perras", "bichota",
    ).map { key(it) }.toSet()

    /** Personas: no son malas solas, pero con una palabra sexual delatan la búsqueda. */
    private val PERSON = setOf(
        "chica", "chicas", "girl", "girls", "mujer", "mujeres", "latina", "latinas", "teen", "teens", "madura",
        "maduras", "mature", "prima", "primas", "cuñada", "cunada", "vecina", "vecinas", "wife",
        "babe", "babes", "asian", "ebony", "mom", "sister", "hermana", "tia", "señora", "senora", "jovencita",
        "jovencitas", "nena", "nenas", "morra", "morras", "chava", "chavas", "colombiana", "colombianas", "venezolana",
        "venezolanas", "mexicana", "mexicanas", "argentina", "argentinas", "rusa", "rusas", "japonesa", "japonesas",
        "gordita", "flaquita", "rubia", "rubias", "morena", "morenas", "pelirroja", "modelo", "modelos", "actriz",
        "influencer", "tiktoker", "streamer", "alumna", "maestra", "profesora", "enfermera", "secretaria",
    ).map { key(it) }.toSet()

    /** Personas que en una búsqueda casi siempre son de pornografía. */
    private val PERSON_STRONG = setOf(
        "hermanastra", "hermanastras", "madrastra", "hermanastro", "stepsister", "stepmother", "colegiala",
        "colegialas",
    ).map { key(it) }.toSet()

    /** Palabras de "ver un video". */
    private val CUE = setOf(
        "video", "videos", "vid", "vids", "gratis", "free", "hd", "full", "completo", "completos", "real", "reales",
        "uncensored", "censura", "online", "ver", "mp4", "4k", "clip", "clips", "fotos", "foto", "pics", "pic",
        "galeria", "telegram", "link", "links", "descargar", "download",
    ).map { key(it) }.toSet()

    /** Palabras generales: si la búsqueda es para pedir ayuda, se permiten. */
    private val GENERIC = setOf(
        "porn", "porno", "pornografia", "pornography", "masturbacion", "masturbat", "masturbarse", "orgasmo",
        "orgasmos", "eyaculacion", "sexo", "sexual", "sexuales", "sex", "xxx", "pornstar",
    ).map { key(it) }.toSet() + setOf("porn", "masturbat")

    /** Palabras de ayuda: "dejar", "adicción", "superar"… */
    private val HELP = listOf(
        "adiccion", "adicto", "adicta", "addict", "dejar", "deja", "superar", "salir", "quit", "stop", "recuper",
        "recover", "ayuda", "help", "terapia", "therapy", "psicolog", "psychol", "efecto", "effect", "cerebro", "brain",
        "nofap", "abstinencia", "rehab", "prevenir", "prevencion", "proteger", "control", "parental", "educacion",
        "riesgo", "dano", "consecuencia", "cura", "tratamiento", "libro", "estudio", "salud", "embarazo", "seguro",
        "anticoncep", "biologia", "significado", "definicion", "denunciar", "reportar",
    )
}
