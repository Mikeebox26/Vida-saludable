package com.vidasaludable.desktop

import java.awt.Component
import javax.swing.JOptionPane
import javax.swing.JPasswordField

/** PIN: el mismo cálculo de huella que el celular (Shared.pinHash). */
object Pin {

    private fun read(parent: Component?, message: String): String? {
        val field = JPasswordField(10)
        val ok = JOptionPane.showConfirmDialog(parent, arrayOf<Any>(message, field), "Vida Saludable",
            JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE)
        return if (ok == JOptionPane.OK_OPTION) String(field.password).trim() else null
    }

    /** Pide el PIN. Si todavía no hay PIN, deja pasar. */
    fun ask(parent: Component?, message: String = "Escribe tu PIN"): Boolean {
        if (!Config.hasPin) return true
        val pin = read(parent, message) ?: return false
        if (Config.checkPin(pin)) return true
        JOptionPane.showMessageDialog(parent, "PIN incorrecto.", "Vida Saludable", JOptionPane.ERROR_MESSAGE)
        return false
    }

    /** Crea un PIN nuevo (mínimo 4 números). Devuelve true si quedó guardado. */
    fun create(parent: Component?): Boolean {
        val a = read(parent, "Crea un PIN de al menos 4 números.\nLo necesitarás para apagar la protección o subir límites.\nMejor si lo guarda otra persona de confianza.") ?: return false
        if (a.length < 4 || !a.all { it.isDigit() }) {
            JOptionPane.showMessageDialog(parent, "El PIN debe tener al menos 4 números.")
            return false
        }
        val b = read(parent, "Escribe el PIN otra vez") ?: return false
        if (a != b) {
            JOptionPane.showMessageDialog(parent, "Los PIN no coinciden.")
            return false
        }
        Config.setPin(a)
        return true
    }
}
