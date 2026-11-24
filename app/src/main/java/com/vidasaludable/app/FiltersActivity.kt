package com.vidasaludable.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Switch
import android.widget.Toast
import com.vidasaludable.app.Ui.card
import com.vidasaludable.app.Ui.cardHeader
import com.vidasaludable.app.Ui.dp
import com.vidasaludable.app.Ui.label
import com.vidasaludable.app.Ui.primaryButton
import com.vidasaludable.app.Ui.spacer
import java.text.DateFormat
import java.util.Date

class FiltersActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var content: LinearLayout
    private val admin by lazy { ComponentName(this, AdminReceiver::class.java) }
    private val dpm by lazy { getSystemService(DevicePolicyManager::class.java) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.parseColor(Ui.GREEN_DARK)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(32))
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.parseColor(Ui.BG))
            addView(content)
        })
    }

    override fun onResume() {
        super.onResume()
        Thread { try { Owner.sync(this) } catch (_: Exception) {} }.start()
        if (prefs.mediaGuard) MediaGuard.start(this)
        render()
        if (intent?.getBooleanExtra(MediaGuard.EXTRA_DELETE_PENDING, false) == true) {
            intent.removeExtra(MediaGuard.EXTRA_DELETE_PENDING)
            deletePending()
        }
    }

    private fun render() {
        content.removeAllViews()
        val locked = prefs.isLocked
        val vpnOn = FilterVpnService.running
        val guardOn = GuardAccessibilityService.running
        val adminOn = dpm.isAdminActive(admin)
        val lockOn = prefs.lockEnabled
        val done = listOf(vpnOn, guardOn, adminOn, lockOn).count { it }

        header(done)
        statusCard()

        // 1. Filtro de sitios
        step("1", "Filtro de sitios para adultos", vpnOn,
            "Bloquea páginas para adultos en todos los navegadores y apps, y obliga a Google y YouTube a usar el modo seguro. Una vez tengas PIN, solo se apaga con él.") {
            if (!vpnOn) add(primaryButton("Activar filtro") { startVpn() })
            else {
                add(primaryButton("Hacerlo permanente", filled = false) {
                    toast("Toca el engranaje de Vida Saludable y activa \"VPN siempre activa\" y \"Bloquear conexiones sin VPN\".")
                    startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
                })
                add(primaryButton("Apagar filtro (pide PIN)", filled = false) {
                    if (!prefs.hasPin) toast("Primero crea tu PIN en el paso 4. El filtro solo se apaga con PIN.")
                    else askPin("Escribe tu PIN para apagar el filtro") { pin ->
                        if (prefs.checkPin(pin)) {
                            prefs.filterEnabled = false
                            if (Owner.isOwner(this@FiltersActivity)) Owner.sync(this@FiltersActivity)
                            startService(Intent(this@FiltersActivity, FilterVpnService::class.java).setAction(FilterVpnService.ACTION_STOP))
                            content.postDelayed({ render() }, 500)
                        } else toast("PIN incorrecto")
                    }
                })
            }
        }

        // 2. Guardián
        step("2", "Guardián contra incógnito", guardOn,
            "Cierra las pestañas de incógnito o privadas y sale de páginas o anuncios con palabras prohibidas. " +
                "Solo mira navegadores, juegos y Ajustes: bancos, billeteras y tarjetas nunca.") {
            if (!guardOn) {
                add(label(
                    "Android protege este permiso en apps instaladas desde un APK. Hazlo así:\n\n" +
                        "1. Toca \"Abrir accesibilidad\", entra en \"Vida Saludable: guardián\" e intenta activarlo. " +
                        "Si sale \"A la app se le negó el acceso\", toca Cerrar.\n" +
                        "2. Toca \"Permitir ajustes restringidos\": se abre la información de la app. " +
                        "Toca el menú ⋮ (arriba a la derecha) > \"Permitir ajustes restringidos\" y confirma con tu huella o PIN.\n" +
                        "3. Vuelve a \"Abrir accesibilidad\" y activa el guardián.\n\n" +
                        "Si al instalar Play Protect avisa que la app es desconocida, toca \"Más detalles\" > \"Instalar de todas formas\".",
                    14f, Ui.MUTED,
                ).apply {
                    background = Ui.rounded(Ui.AMBER_BG, dp(12).toFloat())
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = dp(12) }
                })
                add(primaryButton("Abrir accesibilidad") {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                })
                add(primaryButton("Permitir ajustes restringidos", filled = false) {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                })
            }
            add(primaryButton("Ver qué apps vigila", filled = false) { showWatched() })
        }

        // 3. Anti desinstalación
        step("3", "Protección contra desinstalar", adminOn,
            "Mientras esté activa, la app no se puede desinstalar sin desactivarla primero.") {
            if (!adminOn) add(primaryButton("Activar protección") {
                startActivity(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                    .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin)
                    .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, getString(R.string.admin_description)))
            })
        }

        // 4. Modo bloqueo con PIN
        step("4", "Modo bloqueo con PIN", lockOn,
            "Nadie puede apagar el filtro, el guardián ni desinstalar la app desde Ajustes sin el PIN. " +
                "Idea: pide a una persona de confianza que invente el PIN y lo guarde.") {
            when {
                !prefs.hasPin -> add(primaryButton("Crear PIN") { askPin("Crea un PIN (mínimo 4 números)") { pin ->
                    if (pin.length < 4) toast("El PIN debe tener al menos 4 números")
                    else { prefs.setPin(pin); toast("PIN guardado"); render() }
                } })
                !lockOn -> {
                    add(primaryButton("Activar modo bloqueo") {
                        if (!GuardAccessibilityService.running) toast("Primero activa el guardián")
                        else { prefs.lockEnabled = true; prefs.unlockedUntil = 0; render() }
                    })
                    add(primaryButton("Cambiar PIN", filled = false) {
                        askPin("Nuevo PIN") { pin -> if (pin.length >= 4) { prefs.setPin(pin); toast("PIN cambiado") } }
                    })
                }
                locked -> {
                    add(primaryButton("Pausar 15 minutos con PIN", filled = false) { askPin("Escribe tu PIN") { pin ->
                        if (prefs.checkPin(pin)) {
                            prefs.unlockedUntil = System.currentTimeMillis() + Prefs.PAUSE_MS
                            toast("Protección en pausa 15 minutos"); render()
                        } else toast("PIN incorrecto")
                    } })
                    val req = prefs.unlockRequestedAt
                    if (req == 0L) add(primaryButton("Olvidé el PIN: desbloquear en 24 horas", filled = false) {
                        AlertDialog.Builder(this@FiltersActivity)
                            .setMessage("Dentro de 24 horas podrás entrar 15 minutos sin PIN. Si cambias de opinión, puedes cancelarlo. ¿Seguro?")
                            .setPositiveButton("Sí") { _, _ -> prefs.unlockRequestedAt = System.currentTimeMillis(); render() }
                            .setNegativeButton("No", null).show()
                    }) else {
                        add(label("Desbloqueo pedido. Disponible desde: " +
                            DateFormat.getDateTimeInstance().format(Date(req + Prefs.UNLOCK_WAIT_MS)), 14f, Ui.MUTED))
                        add(primaryButton("Cancelar desbloqueo", filled = false) { prefs.unlockRequestedAt = 0; render() })
                    }
                }
                else -> {
                    val until = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(prefs.unlockedUntil))
                    add(label("En pausa hasta las $until. Puedes cambiar ajustes ahora.", 14f, Ui.AMBER, bold = true))
                    add(primaryButton("Volver a bloquear ya") { prefs.unlockedUntil = 0; render() })
                    add(primaryButton("Quitar modo bloqueo", filled = false) { prefs.lockEnabled = false; render() })
                }
            }
        }

        // Control total: ya no se ofrece. Si quedó activo de antes, solo se puede quitar.
        if (Owner.isOwner(this)) step("🔒", "Control total (antiguo)", true,
            "Esta opción ya no se usa. Puedes quitarla con tu PIN; la protección normal sigue funcionando.") {
            add(primaryButton("Quitar control total (pide PIN)", filled = false) {
                if (!prefs.hasPin) { Owner.release(this@FiltersActivity); render() }
                else askPin("Escribe tu PIN para quitar el control total") { pin ->
                    if (prefs.checkPin(pin)) {
                        Owner.release(this@FiltersActivity); toast("Control total quitado"); render()
                    } else toast("PIN incorrecto")
                }
            })
        }

        // 5. Palabras prohibidas (se guardan ocultas: nunca se muestran en pantalla)
        step("5", "Palabras prohibidas", null,
            "La app ya trae cientos de palabras, frases, títulos y nombres de videos sexuales, y entiende trucos como p0rn, s e x o, " +
                "letras repetidas o en otros idiomas. Si lo escribes en un buscador (Google, YouTube, TikTok, la tienda…) se borra al instante, " +
                "y si una página o lista de videos muestra esos títulos, se cierra. Buscar ayuda para dejarlo sí se permite. " +
                "Aquí puedes agregar palabras tuyas; por tu tranquilidad no se muestran.") {
            add(label("🔒 Tienes ${prefs.keywords.size} palabras guardadas.", 14f, Ui.TEXT, bold = true).apply { setPadding(0, dp(10), 0, 0) })
            val field = EditText(this@FiltersActivity).apply {
                hint = "Escribe palabras nuevas, separadas por comas"
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                background = Ui.rounded(Ui.BG, dp(12).toFloat(), "#DCE8DF", dp(1))
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(12) }
            }
            add(field)
            add(primaryButton("Agregar palabras", filled = false) {
                val nuevas = field.text.toString().split(",").map { it.trim().lowercase() }.filter { it.length >= 3 }
                if (nuevas.isEmpty()) { toast("Escribe al menos una palabra de 3 letras o más"); return@primaryButton }
                prefs.keywords = (prefs.keywords + nuevas).distinct()
                field.setText("")
                toast("Agregadas ${nuevas.size} palabras")
                recreate()
            })
            if (!locked) add(primaryButton("Volver a las palabras de fábrica", filled = false) {
                AlertDialog.Builder(this@FiltersActivity)
                    .setMessage("Se borrarán las palabras que agregaste y quedarán solo las de fábrica. ¿Seguro?")
                    .setPositiveButton("Sí") { _, _ -> prefs.resetKeywords(); toast("Listo"); recreate() }
                    .setNegativeButton("No", null).show()
            }) else add(label("Para borrar palabras, pausa la protección con tu PIN.", 13f, Ui.MUTED))
        }

        // Limpiar mi algoritmo
        step("🧹", "Limpiar mi algoritmo", if (prefs.cleanAlgorithm) true else null,
            "Escribe los temas que no quieres ver. Cuando aparezca una publicación o video de esos temas en YouTube, Facebook, " +
                "Instagram o TikTok, el guardián toca por ti \"No me interesa\". Además, cuando tú toques \"No me interesa\" en una app, " +
                "las palabras de esa publicación se agregan a la lista. Así tus redes se van limpiando poco a poco.") {
            add(label("🧹 Temas guardados: ${prefs.cleanTopics.size}", 14f, Ui.TEXT, bold = true).apply { setPadding(0, dp(10), 0, 0) })
            add(Switch(this@FiltersActivity).apply {
                text = "Limpiar mi algoritmo automáticamente"
                isChecked = prefs.cleanAlgorithm
                setOnCheckedChangeListener { _, on -> prefs.cleanAlgorithm = on }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(8) }
            })
            val topics = EditText(this@FiltersActivity).apply {
                hint = "Temas, separados por comas (ej. chismes, apuestas, peleas)"
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                background = Ui.rounded(Ui.BG, dp(12).toFloat(), "#DCE8DF", dp(1))
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(10) }
            }
            add(topics)
            add(primaryButton("Agregar temas", filled = false) {
                val nuevos = topics.text.toString().split(",").map { it.trim().lowercase() }.filter { it.length >= 3 }
                if (nuevos.isEmpty()) { toast("Escribe al menos un tema de 3 letras o más"); return@primaryButton }
                prefs.cleanTopics = prefs.cleanTopics + nuevos
                toast("Agregados ${nuevos.size} temas"); recreate()
            })
            if (prefs.cleanTopics.isNotEmpty()) add(primaryButton("Borrar todos los temas", filled = false) {
                prefs.cleanTopics = emptySet(); toast("Temas borrados"); recreate()
            })
        }

        // Entrenar mi algoritmo: lo que SÍ quiero ver
        step("🌱", "Lo que sí quiero ver", if (prefs.trainAlgorithm && prefs.wantTopics.isNotEmpty()) true else null,
            "Escribe los temas que quieres que te aparezcan (ej. recetas saludables, finanzas personales, programación). " +
                "Cuando abras YouTube, Instagram, TikTok o Facebook (máximo cada 3 horas por app), Vida Saludable busca uno de tus temas " +
                "y en YouTube abre el primer video. Buscar y ver esos temas es lo que más le enseña al algoritmo qué mostrarte.") {
            val want = prefs.wantTopics
            add(label(if (want.isEmpty()) "Aún no tienes temas." else "🌱 Tus temas: ${want.sorted().joinToString(", ")}", 14f, Ui.TEXT, bold = true)
                .apply { setPadding(0, dp(10), 0, 0) })
            add(Switch(this@FiltersActivity).apply {
                text = "Buscar mis temas al abrir las redes"
                isChecked = prefs.trainAlgorithm
                setOnCheckedChangeListener { _, on -> prefs.trainAlgorithm = on }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(8) }
            })
            val wantField = EditText(this@FiltersActivity).apply {
                hint = "Temas, separados por comas (ej. recetas saludables, inglés, ejercicio en casa)"
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                background = Ui.rounded(Ui.BG, dp(12).toFloat(), "#DCE8DF", dp(1))
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(10) }
            }
            add(wantField)
            add(primaryButton("Agregar temas", filled = false) {
                val nuevos = wantField.text.toString().split(",").map { it.trim().lowercase() }.filter { it.length >= 3 }
                if (nuevos.isEmpty()) { toast("Escribe al menos un tema de 3 letras o más"); return@primaryButton }
                prefs.wantTopics = prefs.wantTopics + nuevos
                toast("Agregados ${nuevos.size} temas"); recreate()
            })
            if (want.isNotEmpty()) {
                val apps = listOf("YouTube" to "com.google.android.youtube", "Instagram" to "com.instagram.android",
                    "TikTok" to "com.zhiliaoapp.musically", "Facebook" to "com.facebook.katana")
                for ((name, pkg) in apps) {
                    val installed = try { packageManager.getPackageInfo(pkg, 0); true } catch (_: Exception) { false }
                    if (!installed) continue
                    add(primaryButton("Buscar mis temas en $name ahora", filled = false) {
                        val i = prefs.trainIndex
                        prefs.trainIndex = i + 1
                        val sorted = want.sorted()
                        GuardAccessibilityService.openTopicSearch(this@FiltersActivity, pkg, sorted[Math.floorMod(i, sorted.size)])
                    })
                }
                add(primaryButton("Borrar mis temas", filled = false) {
                    prefs.wantTopics = emptySet(); toast("Temas borrados"); recreate()
                })
            }
        }

        // 6. Fotos sexuales en WhatsApp
        step("6", "Fotos sexuales en WhatsApp", if (prefs.mediaGuard && MediaGuard.canRead(this)) true else null,
            "Cuando llega una foto a WhatsApp, WhatsApp Business o Telegram, el teléfono la revisa (sin internet, nada sale del celular). " +
                "Si es pornografía, se quita de WhatsApp antes de que la abras y queda en una cuarentena que no se puede ver. " +
                "En el chat queda la burbuja, pero la foto ya no abre. Reportar a quien la envió se hace a mano en WhatsApp.") {
            if (!NsfwModel.available(this@FiltersActivity)) {
                add(label("⚠️ Esta versión no trae el detector de fotos. Actualiza la app.", 13f, Ui.AMBER, bold = true))
            }
            add(Switch(this@FiltersActivity).apply {
                text = "Revisar las fotos que llegan"
                isChecked = prefs.mediaGuard
                setOnCheckedChangeListener { b, on ->
                    if (!on && locked) { b.isChecked = true; toast("Pausa la protección con tu PIN para apagarlo"); return@setOnCheckedChangeListener }
                    prefs.mediaGuard = on
                    if (on) {
                        if (!MediaGuard.canRead(this@FiltersActivity)) requestPermissions(arrayOf(MediaGuard.readPermission()), REQ_MEDIA)
                        else MediaGuard.start(this@FiltersActivity)
                    } else MediaGuard.stop(this@FiltersActivity)
                    render()
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(10) }
            })
            if (prefs.mediaGuard) {
                if (!MediaGuard.canRead(this@FiltersActivity)) add(primaryButton("Permitir ver las fotos") {
                    requestPermissions(arrayOf(MediaGuard.readPermission()), REQ_MEDIA)
                })
                if (!MediaGuard.canDelete(this@FiltersActivity)) {
                    add(label("Falta un permiso para quitar las fotos sin preguntarte: \"Acceso a todos los archivos\". Sin él, solo te aviso y Android te pide confirmar.",
                        13f, Ui.AMBER).apply { setPadding(0, dp(8), 0, 0) })
                    add(primaryButton("Permitir quitar fotos sexuales") {
                        try {
                            if (Build.VERSION.SDK_INT >= 30) startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
                            else requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), REQ_MEDIA)
                        } catch (_: Exception) {
                            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                        }
                    })
                }
                add(Switch(this@FiltersActivity).apply {
                    text = "Modo estricto: quitar también fotos provocativas (ropa interior, poses). Recomendado si el teléfono es de un niño."
                    isChecked = prefs.mediaStrict
                    setOnCheckedChangeListener { b, on ->
                        if (!on && locked) { b.isChecked = true; toast("Pausa la protección con tu PIN para apagarlo"); return@setOnCheckedChangeListener }
                        prefs.mediaStrict = on
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = dp(10) }
                })
                add(label("Fotos revisadas: ${prefs.mediaChecked} · quitadas: ${prefs.mediaRemoved}", 13f, Ui.MUTED).apply { setPadding(0, dp(8), 0, 0) })
                add(primaryButton("Revisar también las fotos que ya tengo", filled = false) {
                    MediaGuard.scanAll(this@FiltersActivity); toast("Revisando en segundo plano. Puede tardar unos minutos.")
                })
                if (MediaGuard.pending(this@FiltersActivity).isNotEmpty()) add(primaryButton("Borrar las fotos sexuales encontradas") { deletePending() })
                val q = MediaGuard.quarantined(this@FiltersActivity)
                if (q.isNotEmpty()) {
                    add(label("🔒 En cuarentena: ${q.size} foto(s). Se borran solas a los 7 días.", 13f, Ui.TEXT, bold = true).apply { setPadding(0, dp(8), 0, 0) })
                    add(primaryButton("Devolver una foto (fue un error, pide PIN)", filled = false) { restoreQuarantine() })
                    add(primaryButton("Borrar la cuarentena ya", filled = false) {
                        MediaGuard.deleteAllQuarantine(this@FiltersActivity); toast("Cuarentena borrada"); render()
                    })
                }
            }
        }

        // YouTube sano
        step("▶", "YouTube sano", if (prefs.blockShorts) true else null,
            "Nadie puede cambiar el algoritmo de YouTube por dentro, pero sí lo que ves: eso es lo que le enseña qué mostrarte. " +
                "Los Shorts (videos cortos sin fin) se cierran y en su lugar se busca un tema que te hace crecer. YouTube siempre va en modo restringido.") {
            add(Switch(this@FiltersActivity).apply {
                text = "Bloquear YouTube Shorts"
                isChecked = prefs.blockShorts
                setOnCheckedChangeListener { b, on ->
                    if (!on && locked) { b.isChecked = true; toast("Pausa la protección con tu PIN para apagarlo"); return@setOnCheckedChangeListener }
                    prefs.blockShorts = on
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(10) }
            })
            if (prefs.wantTopics.isEmpty()) add(primaryButton("Usar temas sanos sugeridos", filled = false) {
                prefs.wantTopics = HealthyVideos.TOPICS.toSet(); toast("Listo: se buscarán estos temas al abrir YouTube"); recreate()
            })
            add(primaryButton("Ver canales educativos y lecturas", filled = false) { startActivity(Intent(this@FiltersActivity, ReadingsActivity::class.java)) })
        }

        updatesCard()

        // Consejos
        val tips = card()
        tips.addView(label("Consejos para tu Oppo", 16f, Ui.TEXT, bold = true))
        tips.addView(label(
            "• Batería: Ajustes > Batería > Vida Saludable > Permitir actividad en segundo plano.\n" +
                "• Chrome y Brave: desactiva \"Usar DNS seguro\" en Privacidad y seguridad.\n" +
                "• Brave: pon Google como buscador para que funcione la búsqueda segura.",
            14f, Ui.MUTED,
        ).apply { setPadding(0, dp(8), 0, 0) })
        content.addView(tips)
    }

    private var updateStatus: String? = null
    private var pendingRelease: Updater.Release? = null

    private fun updatesCard() {
        step("↻", "Actualizaciones", null, "Versión instalada: ${BuildConfig.VERSION_NAME}") {
            if (prefs.githubToken.isNullOrBlank()) {
                add(label(
                    "Para descargar versiones nuevas de tu repositorio privado, pega aquí una clave de GitHub de solo lectura. Se guarda solo en este teléfono.",
                    14f, Ui.MUTED,
                ).apply { setPadding(0, dp(8), 0, 0) })
                add(primaryButton("Pegar clave de GitHub") { askToken() })
            } else {
                updateStatus?.let { add(label(it, 14f, Ui.TEXT, bold = true).apply { setPadding(0, dp(8), 0, 0) }) }
                val rel = pendingRelease
                if (rel != null) add(primaryButton("Instalar ${rel.name}") { install(rel) })
                else add(primaryButton("Buscar actualización") { checkUpdates() })
                add(primaryButton("Cambiar clave de GitHub", filled = false) { askToken() })
            }
        }
    }

    private fun askToken() {
        val input = EditText(this).apply {
            hint = "github_pat_…"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        }
        AlertDialog.Builder(this).setTitle("Clave de GitHub (solo lectura)").setView(input)
            .setPositiveButton("Guardar") { _, _ ->
                val t = input.text.toString().trim()
                if (t.isNotEmpty()) { prefs.githubToken = t; checkUpdates() }
            }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun checkUpdates() {
        updateStatus = "Buscando…"; render()
        Thread {
            val r = Updater.check(this)
            runOnUiThread {
                pendingRelease = null
                updateStatus = when (r) {
                    is Updater.Result.Available -> { pendingRelease = r.release; "Hay una versión nueva: ${r.release.name}" }
                    Updater.Result.UpToDate -> "Ya tienes la última versión ✅"
                    Updater.Result.NeedsToken -> "La clave no funciona. Revisa que tenga permiso de lectura de \"Contents\" en vida-saludable."
                    is Updater.Result.Error -> r.message
                }
                render()
            }
        }.start()
    }

    private fun install(rel: Updater.Release) {
        if (!packageManager.canRequestPackageInstalls()) {
            prefs.allowInstallerUntil = System.currentTimeMillis() + 5 * 60 * 1000L
            toast("Activa \"Permitir de esta fuente\" y vuelve a tocar Instalar.")
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return
        }
        updateStatus = "Descargando ${rel.name}…"; render()
        Thread {
            val error = try { Updater.downloadAndInstall(this, rel); null } catch (e: Exception) { e.message }
            runOnUiThread {
                updateStatus = error?.let { "No se pudo actualizar: $it" } ?: "Confirma la instalación en la ventana de Android."
                render()
            }
        }.start()
    }

    /** Diagnóstico rápido, reinicio de la protección y compromiso de 30 días. */
    private fun statusCard() {
        Commitment.start(prefs)
        val guardEnabled = Commitment.guardianEnabled(this)
        val guardRunning = GuardAccessibilityService.running
        val c = card()
        c.addView(label("Estado de la protección", 17f, Ui.TEXT, bold = true))
        val lines = listOf(
            (if (FilterVpnService.running) "✅" else "⚪") + " Filtro de sitios",
            when {
                guardRunning -> "✅ Guardián funcionando"
                guardEnabled -> "⚠️ Guardián encendido pero detenido: toca Reiniciar"
                else -> "⚪ Guardián apagado en Accesibilidad"
            },
            (if (Usage.isResearchMode(prefs)) "📚 Modo investigación activo" else "⚪ Modo investigación apagado (se activa al agotar un límite o a mano)"),
            (if (Owner.isOwner(this)) "🔒 Control total activo" else "⚪ Control total no activado"),
            if (Commitment.active(prefs)) "⏳ Incógnito y anti desinstalar: quedan ${Commitment.daysLeft(prefs)} de ${Commitment.DAYS} días"
            else "✔️ Terminaron los ${Commitment.DAYS} días de incógnito y anti desinstalar",
        )
        c.addView(label(lines.joinToString("\n"), 14f, Ui.MUTED).apply { setPadding(0, dp(8), 0, 0) })
        c.addView(primaryButton("Reiniciar protección") { restartProtection() })
        if (!guardEnabled) c.addView(primaryButton("Abrir accesibilidad", filled = false) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        c.addView(primaryButton(
            if (Commitment.active(prefs)) "Reiniciar los 30 días desde hoy" else "Renovar 30 días más", filled = false,
        ) {
            AlertDialog.Builder(this)
                .setMessage("El bloqueo de incógnito y la protección contra desinstalar seguirán ${Commitment.DAYS} días desde hoy. Al terminar se apagan solos.")
                .setPositiveButton("Renovar") { _, _ ->
                    Thread { Commitment.renew(this) }.start()
                    if (!dpm.isAdminActive(admin)) toast("Vuelve a activar la protección contra desinstalar (paso 3).")
                    content.postDelayed({ render() }, 400)
                }
                .setNegativeButton("Cancelar", null).show()
        })
        content.addView(c)
    }

    private fun restartProtection() {
        if (prefs.filterEnabled) {
            startService(Intent(this, FilterVpnService::class.java).setAction(FilterVpnService.ACTION_STOP))
            content.postDelayed({ try { FilterVpnService.startIfAllowed(this) } catch (_: Exception) {} }, 1200)
        }
        GuardAccessibilityService.instance?.restart()
        Thread {
            try { Owner.sync(this) } catch (_: Exception) {}
            try { Agenda.scheduleNext(this) } catch (_: Exception) {}
        }.start()
        val msg = if (Commitment.guardianEnabled(this) && !GuardAccessibilityService.running)
            "Android no ha iniciado el guardián. Apágalo y vuelve a encenderlo en Accesibilidad."
        else "Protección reiniciada ✅"
        toast(msg)
        content.postDelayed({ render() }, 2000)
    }

    private fun header(done: Int) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.gradient(dp(24).toFloat())
            setPadding(dp(20), dp(24), dp(20), dp(22))
        }
        box.addView(label("🛡️  Filtros", 26f, "#FFFFFF", bold = true))
        box.addView(label("Lo que no quieres ver, fuera de tu teléfono.", 15f, "#E0F2F1").apply {
            setPadding(0, dp(6), 0, dp(16))
        })
        box.addView(label(
            if (done == 4) "Protección completa ✅" else "Protección: $done de 4 pasos activos",
            14f, "#FFFFFF", bold = true,
        ))
        box.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 4
            progress = done
            progressTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#80FFFFFF"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(8),
            ).apply { topMargin = dp(8) }
        })
        content.addView(box)
        content.addView(spacer(4))
    }

    private class StepScope(val box: LinearLayout) {
        fun add(v: android.view.View) = box.addView(v)
    }

    private fun step(number: String, title: String, on: Boolean?, desc: String, body: StepScope.() -> Unit) {
        val box = card()
        box.addView(cardHeader(number, title, on))
        box.addView(label(desc, 14f, Ui.MUTED).apply { setPadding(0, dp(8), 0, 0) })
        StepScope(box).body()
        content.addView(box)
    }

    private fun showWatched() {
        val browsers = Scope.browsers(this).map { Scope.label(this, it) }.sorted()
        val games = Scope.games(this).map { Scope.label(this, it) }.sorted()
        val msg = buildString {
            append("Navegadores (${browsers.size}):\n")
            append(browsers.joinToString("\n") { "• $it" }.ifEmpty { "Ninguno" })
            append("\n\nJuegos (${games.size}):\n")
            append(games.joinToString("\n") { "• $it" }.ifEmpty { "Ninguno" })
            append("\n\nTambién Ajustes, solo para que no se apague la protección sin tu PIN.")
            append("\n\nTodas las demás apps (bancos, tarjetas, billeteras, mensajes…) quedan fuera: Android no le muestra nada de ellas al guardián.")
        }
        AlertDialog.Builder(this).setTitle("Apps que vigila el guardián").setMessage(msg)
            .setPositiveButton("Entendido", null).show()
    }

    private fun startVpn() {
        val consent = VpnService.prepare(this)
        if (consent != null) startActivityForResult(consent, REQ_VPN)
        else onActivityResult(REQ_VPN, RESULT_OK, null)
    }

    @Deprecated("API de Activity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_DELETE) {
            if (resultCode == RESULT_OK) { MediaGuard.clearPending(this); toast("Fotos borradas") }
            render(); return
        }
        if (requestCode == REQ_VPN && resultCode == RESULT_OK) {
            prefs.filterEnabled = true
            FilterVpnService.startIfAllowed(this)
            content.postDelayed({ render() }, 800)
        }
    }

    private fun askPin(titleText: String, onPin: (String) -> Unit) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this).setTitle(titleText).setView(input)
            .setPositiveButton("Aceptar") { _, _ -> onPin(input.text.toString()) }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_MEDIA) {
            if (MediaGuard.canRead(this)) MediaGuard.start(this)
            render()
        }
    }

    /** Sin "Acceso a todos los archivos": Android muestra su ventana para confirmar el borrado. */
    private fun deletePending() {
        val req = MediaGuard.deleteRequest(this)
        if (req == null) { toast("Activa \"Permitir quitar fotos sexuales\" para borrarlas"); return }
        try { startIntentSenderForResult(req.intentSender, REQ_DELETE, null, 0, 0, 0) } catch (_: Exception) {}
    }

    /** Devuelve una foto en cuarentena (por si el detector se equivocó). Las fotos nunca se muestran aquí. */
    private fun restoreQuarantine() {
        val list = MediaGuard.quarantined(this).sortedByDescending { it.at }
        if (list.isEmpty()) return
        val fmt = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        val names = list.map { "${fmt.format(Date(it.at))} · " + (if (it.original.contains("Telegram")) "Telegram" else "WhatsApp") }.toTypedArray()
        val pick = {
            AlertDialog.Builder(this).setTitle("¿Qué foto devolver?")
                .setItems(names) { _, i ->
                    if (MediaGuard.restore(this, list[i])) toast("Foto devuelta a su carpeta") else toast("No se pudo devolver")
                    render()
                }
                .setNegativeButton("Cancelar", null).show()
        }
        if (!prefs.hasPin) pick() else askPin("Escribe tu PIN para devolver una foto") { pin ->
            if (prefs.checkPin(pin)) pick() else toast("PIN incorrecto")
        }
    }

    companion object {
        private const val REQ_VPN = 1
        private const val REQ_MEDIA = 3
        private const val REQ_DELETE = 4
    }
}
