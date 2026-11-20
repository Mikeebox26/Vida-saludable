package com.vidasaludable.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.DateFormat
import java.util.Date

class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var content: LinearLayout
    private val admin by lazy { ComponentName(this, AdminReceiver::class.java) }
    private val dpm by lazy { getSystemService(DevicePolicyManager::class.java) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = dp(16)
            setPadding(p, dp(32), p, dp(32))
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#F5F7F5"))
            addView(content)
        })
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        content.removeAllViews()
        val locked = prefs.isLocked
        title("Vida Saludable")
        text("Tu escudo contra el contenido que no quieres en tu vida.")

        // 1. Filtro de sitios
        val vpnOn = FilterVpnService.running
        section("1. Filtro de sitios para adultos", vpnOn,
            "Bloquea páginas para adultos en todos los navegadores y apps, y obliga a Google y YouTube a usar el modo seguro.")
        if (!vpnOn) button("Activar filtro") { startVpn() }
        else if (!locked) button("Apagar filtro") {
            prefs.filterEnabled = false
            startService(Intent(this, FilterVpnService::class.java).setAction(FilterVpnService.ACTION_STOP))
            content.postDelayed({ render() }, 500)
        }
        if (vpnOn) button("Hacerlo permanente (VPN siempre activa)") {
            Toast.makeText(this, "Toca el engranaje de Vida Saludable y activa \"VPN siempre activa\" y \"Bloquear conexiones sin VPN\".", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
        }

        // 2. Guardián
        val guardOn = GuardAccessibilityService.running
        section("2. Guardián (bloquea incógnito)", guardOn,
            "Cierra las pestañas de incógnito o privadas en Chrome, Brave y otros navegadores, y sale de páginas con palabras prohibidas.")
        if (!guardOn) button("Activar guardián") {
            AlertDialog.Builder(this)
                .setTitle("Activar guardián")
                .setMessage("En la lista, busca \"Vida Saludable: guardián\" (puede estar en \"Apps descargadas\" o \"Servicios instalados\") y actívalo.\n\nEn Oppo: si no te deja, ve a Ajustes > Apps > Vida Saludable > menú ⋮ > \"Permitir ajustes restringidos\" y vuelve a intentarlo.")
                .setPositiveButton("Abrir ajustes") { _, _ -> startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                .show()
        }

        // 3. Anti desinstalación
        val adminOn = dpm.isAdminActive(admin)
        section("3. Protección contra desinstalar", adminOn,
            "Mientras esté activa, la app no se puede desinstalar sin desactivarla primero.")
        if (!adminOn) button("Activar protección") {
            startActivity(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin)
                .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, getString(R.string.admin_description)))
        }

        // 4. Modo bloqueo con PIN
        section("4. Modo bloqueo con PIN", locked,
            "Con el modo bloqueo, nadie puede apagar el filtro, el guardián ni desinstalar la app desde Ajustes sin el PIN. Idea: pide a una persona de confianza que invente el PIN y lo guarde ella.")
        when {
            !prefs.hasPin -> button("Crear PIN") { askPin("Crea un PIN (mínimo 4 números)") { pin ->
                if (pin.length < 4) toast("El PIN debe tener al menos 4 números")
                else { prefs.setPin(pin); toast("PIN guardado"); render() }
            } }
            !prefs.lockEnabled -> {
                button("Activar modo bloqueo") {
                    if (!guardOn) toast("Primero activa el guardián")
                    else { prefs.lockEnabled = true; prefs.unlockedUntil = 0; render() }
                }
                button("Cambiar PIN") { askPin("Nuevo PIN") { pin -> if (pin.length >= 4) { prefs.setPin(pin); toast("PIN cambiado") } } }
            }
            locked -> {
                button("Pausar 15 minutos con PIN") { askPin("Escribe tu PIN") { pin ->
                    if (prefs.checkPin(pin)) {
                        prefs.unlockedUntil = System.currentTimeMillis() + Prefs.PAUSE_MS
                        toast("Protección en pausa 15 minutos"); render()
                    } else toast("PIN incorrecto")
                } }
                val req = prefs.unlockRequestedAt
                if (req == 0L) button("Olvidé el PIN: desbloquear en 24 horas") {
                    AlertDialog.Builder(this)
                        .setMessage("Dentro de 24 horas podrás entrar 15 minutos sin PIN. Si en ese tiempo cambias de opinión, puedes cancelarlo. ¿Seguro?")
                        .setPositiveButton("Sí") { _, _ -> prefs.unlockRequestedAt = System.currentTimeMillis(); render() }
                        .setNegativeButton("No", null).show()
                } else {
                    text("Desbloqueo pedido. Disponible desde: " +
                        DateFormat.getDateTimeInstance().format(Date(req + Prefs.UNLOCK_WAIT_MS)))
                    button("Cancelar desbloqueo") { prefs.unlockRequestedAt = 0; render() }
                }
            }
            else -> {
                val until = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(prefs.unlockedUntil))
                text("En pausa hasta las $until. Puedes cambiar ajustes ahora.")
                button("Volver a bloquear ya") { prefs.unlockedUntil = 0; render() }
                button("Quitar modo bloqueo") { prefs.lockEnabled = false; render() }
            }
        }

        // 5. Palabras prohibidas
        section("5. Palabras prohibidas", null,
            "Si una dirección o búsqueda contiene alguna de estas palabras, el guardián sale de la página. Sepáralas con comas.")
        val field = EditText(this).apply {
            setText(prefs.keywords.joinToString(", "))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
            isEnabled = !locked
        }
        content.addView(field)
        if (locked) text("Para quitar palabras, pausa la protección con tu PIN.")
        else button("Guardar palabras") {
            prefs.keywords = field.text.toString().split(",").map { it.trim().lowercase() }.filter { it.length >= 3 }
            toast("Palabras guardadas")
        }

        text("\nConsejos:\n• En Brave, cambia el buscador a Google (Ajustes > Buscador) para que funcione la búsqueda segura.\n• En Chrome y Brave, desactiva \"Usar DNS seguro\" (Ajustes > Privacidad y seguridad).\n• En Oppo, permite que la app funcione en segundo plano: Ajustes > Batería > Vida Saludable > Permitir actividad en segundo plano.")
    }

    private fun startVpn() {
        val consent = VpnService.prepare(this)
        if (consent != null) startActivityForResult(consent, REQ_VPN)
        else onActivityResult(REQ_VPN, RESULT_OK, null)
    }

    @Deprecated("API de Activity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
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

    private fun title(s: String) = content.addView(TextView(this).apply {
        text = s; textSize = 28f; setTypeface(typeface, Typeface.BOLD); setTextColor(Color.parseColor("#1B5E20"))
    })

    private fun text(s: String) = content.addView(TextView(this).apply {
        text = s; textSize = 15f; setTextColor(Color.parseColor("#37474F")); setPadding(0, dp(4), 0, dp(4))
    })

    private fun section(name: String, on: Boolean?, desc: String) {
        content.addView(View(this).apply { minimumHeight = dp(20) })
        val status = when (on) { true -> "  ✅ Activo"; false -> "  ⚪ Apagado"; null -> "" }
        content.addView(TextView(this).apply {
            text = name + status; textSize = 18f; setTypeface(typeface, Typeface.BOLD); setTextColor(Color.parseColor("#212121"))
        })
        text(desc)
    }

    private fun button(label: String, onClick: () -> Unit) = content.addView(Button(this).apply {
        text = label; isAllCaps = false; setOnClickListener { onClick() }
    })

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object { private const val REQ_VPN = 1 }
}
