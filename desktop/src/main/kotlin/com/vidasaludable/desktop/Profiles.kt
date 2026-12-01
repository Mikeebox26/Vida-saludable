package com.vidasaludable.desktop

import java.awt.Component
import java.awt.FlowLayout
import javax.swing.BoxLayout
import javax.swing.JComponent
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.JPasswordField
import javax.swing.SwingUtilities

/**
 * Perfiles: varias personas usan Vida Saludable en el mismo computador, cada una con su cuenta (correo y contraseña
 * o Google), agenda, notas, límites, uso del día, tema y asistente. Hay una sesión activa; para cambiar a otra se pide
 * la contraseña de ESE perfil (o entrar con su Google), y el PIN siempre sirve. Crear o borrar perfiles pide PIN.
 * Para que cambiar de perfil no sirva para saltarse un bloqueo: con el modo investigación activo, cambiar pide PIN.
 * La protección (filtro, palabras y sitios prohibidos, PIN) es del equipo y vale igual para todos los perfiles.
 */
object Profiles {

    class Info(val id: String, val name: String, val email: String, val google: String, val hasPassword: Boolean) {
        val active get() = id == Config.profileId
    }

    fun list(): List<Info> = Config.profileIds().map { id ->
        val mail = Config.profileValue(id, "cuenta_correo").orEmpty()
        val g = Config.profileValue(id, "google_correo").orEmpty()
        val name = Config.profileValue(id, "nombre").orEmpty()
            .ifBlank { mail.substringBefore('@') }.ifBlank { g.substringBefore('@') }.ifBlank { "Perfil $id" }
        Info(id, name, mail, g, Config.profileValue(id, "cuenta_huella").orEmpty().isNotBlank())
    }

    fun current(): Info = list().first { it.active }

    /** Agrega un perfil (pide PIN), lo deja activo y reabre la app para que la persona cree su cuenta. */
    fun add(parent: Component?) {
        if (!Pin.ask(parent, "Agregar un perfil pide el PIN")) return
        val name = JOptionPane.showInputDialog(parent, "¿Cómo se llama la persona del nuevo perfil?", "Nuevo perfil", JOptionPane.QUESTION_MESSAGE)
            ?.trim() ?: return
        if (name.isEmpty()) return
        val id = Config.newProfile()
        Log.w("perfil nuevo $id")
        Config.activateProfile(id)
        Config.profileName = name
        JOptionPane.showMessageDialog(parent, "Listo. La app se reabre con el perfil de $name para crear su cuenta (correo y contraseña o Google).")
        Win.restartApp()
    }

    /** Cambia al perfil [target] si se comprueba quién es, y reabre la app con sus datos. */
    fun switchTo(parent: Component?, target: Info) {
        if (target.active) return
        // Con el tiempo agotado no se puede escapar a otro perfil sin el PIN.
        if (Config.researchMode && !Pin.ask(parent, "Estás en modo investigación hasta medianoche.\nCambiar de perfil pide el PIN.")) return
        else if (!Config.researchMode && !verify(parent, target)) return
        Log.w("cambio a perfil ${target.id}")
        Config.activateProfile(target.id)
        Win.restartApp()
    }

    /** Contraseña del perfil, su cuenta de Google o el PIN. */
    private fun verify(parent: Component?, t: Info): Boolean {
        val options = buildList {
            if (t.hasPassword) add("Entrar")
            if (t.google.isNotBlank() && Google.configured) add("Con Google")
            add("Usar PIN")
            add("Cancelar")
        }
        val field = JPasswordField(16)
        val msg: Array<Any> = if (t.hasPassword) arrayOf("Contraseña de ${t.name} (${t.email}):", field)
            else arrayOf("Para entrar al perfil de ${t.name}" + (if (t.google.isNotBlank()) " inicia con su Google (${t.google})" else "") + " o usa el PIN.")
        val pick = JOptionPane.showOptionDialog(parent, msg, "Cambiar a ${t.name}", JOptionPane.DEFAULT_OPTION,
            JOptionPane.QUESTION_MESSAGE, null, options.toTypedArray(), options.first())
        return when (options.getOrNull(pick)) {
            "Entrar" -> {
                val ok = Account.check(Config.profileValue(t.id, "cuenta_huella").orEmpty(), String(field.password))
                if (!ok) JOptionPane.showMessageDialog(parent, "Contraseña incorrecta.", "Vida Saludable", JOptionPane.ERROR_MESSAGE)
                ok
            }
            "Con Google" -> googleCheck(parent, t)
            "Usar PIN" -> Pin.ask(parent, "PIN para entrar al perfil de ${t.name}")
            else -> false
        }
    }

    /** Abre Google en el navegador y espera (con una ventana que se puede cancelar) a que elija la cuenta del perfil. */
    private fun googleCheck(parent: Component?, t: Info): Boolean {
        var result: String? = null
        var error: String? = null
        val pane = JOptionPane("Se abrió Google en tu navegador: elige la cuenta ${t.google}…", JOptionPane.INFORMATION_MESSAGE,
            JOptionPane.DEFAULT_OPTION, null, arrayOf<Any>("Cancelar"))
        val d = pane.createDialog(parent, "Cambiar a ${t.name}")
        Thread {
            try { result = Google.identify(t.google) } catch (e: Exception) { error = e.message }
            SwingUtilities.invokeLater { d.dispose() }
        }.apply { isDaemon = true; start() }
        d.isVisible = true
        val mail = result
        return when {
            mail == null -> { if (error != null) JOptionPane.showMessageDialog(parent, "No se pudo: $error"); false }
            !mail.equals(t.google, ignoreCase = true) -> {
                JOptionPane.showMessageDialog(parent, "Elegiste $mail, pero el perfil de ${t.name} es de ${t.google}.", "Vida Saludable", JOptionPane.ERROR_MESSAGE)
                false
            }
            else -> true
        }
    }

    /** Borra un perfil que no está activo (pide PIN). Sus datos en este computador se pierden. */
    fun delete(parent: Component?, t: Info) {
        if (t.active) return
        val sure = JOptionPane.showConfirmDialog(parent, "¿Borrar el perfil de ${t.name}? Se pierden su agenda, notas y límites en este computador.",
            "Vida Saludable", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE)
        if (sure != JOptionPane.YES_OPTION || !Pin.ask(parent, "Borrar un perfil pide el PIN")) return
        Config.deleteProfile(t.id)
        Log.w("perfil borrado ${t.id}")
    }

    /** Tarjeta "Perfiles" de Configuración: quién tiene la sesión, cambiar, agregar y borrar. */
    fun card(): JComponent {
        val c = Theme.Card().apply { layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        val rows = JPanel().apply { isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS); alignmentX = 0f }
        fun build() {
            rows.removeAll()
            for (pr in list()) {
                val r = JPanel(FlowLayout(FlowLayout.LEFT, 8, 4)).apply { isOpaque = false; alignmentX = 0f }
                val who = listOf(pr.email, pr.google).filter { it.isNotBlank() }.distinct().joinToString(" · ").ifBlank { "sin cuenta todavía" }
                r.add(Theme.label(pr.name + (if (pr.active) "  (sesión activa)" else ""), 15f, Theme.TEXT, bold = pr.active, icon = Ico.Kind.USER))
                r.add(Theme.label(who, 13f, Theme.MUTED))
                if (!pr.active) {
                    r.add(Theme.button("Cambiar a este perfil", Theme.Kind.SOFT) { switchTo(c, pr) })
                    r.add(Theme.button("Borrar", Theme.Kind.DANGER) { delete(c, pr); build() })
                }
                rows.add(r)
            }
            rows.revalidate(); rows.repaint()
        }
        c.add(Theme.label("Perfiles", 17f, Theme.GREEN_DARK, bold = true, icon = Ico.Kind.USER))
        c.add(Theme.text("Cada persona que usa este computador tiene su propio perfil: su cuenta, agenda, notas, límites, tema y asistente. " +
            "Para cambiar de perfil se pide la contraseña de esa persona (o su Google, o el PIN). Agregar o borrar perfiles pide el PIN. " +
            "La protección contra contenido +18 y el PIN son los mismos para todos, y con el modo investigación activo cambiar de perfil pide el PIN."))
        c.add(Theme.gap(6))
        c.add(rows)
        c.add(Theme.gap(6))
        c.add(JPanel(FlowLayout(FlowLayout.LEFT, 0, 0)).apply { isOpaque = false; alignmentX = 0f
            add(Theme.button("Agregar perfil", icon = Ico.Kind.PLUS) { add(c) }) })
        build()
        return c
    }
}
