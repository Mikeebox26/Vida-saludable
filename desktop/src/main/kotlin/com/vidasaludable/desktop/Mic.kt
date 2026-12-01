package com.vidasaludable.desktop

import java.io.ByteArrayOutputStream
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import javax.sound.sampled.TargetDataLine

/**
 * Micrófono y parlantes con Java (sin depender del reconocimiento de voz de Windows):
 * graba una frase (empieza cuando hablas y termina tras un silencio) y reproduce la voz natural.
 */
object Mic {

    private val FORMAT = AudioFormat(16000f, 16, 1, true, false)
    @Volatile private var stopFlag = false
    @Volatile private var playing: SourceDataLine? = null

    fun stop() { stopFlag = true; playing?.let { runCatching { it.stop(); it.flush() } } }

    class NoMic(msg: String) : Exception(msg)

    /** Graba hasta que la persona termina de hablar. Devuelve WAV, o null si no habló (8 s de silencio). */
    fun record(maxSeconds: Int = 20): ByteArray? {
        stopFlag = false
        val line: TargetDataLine = try {
            AudioSystem.getTargetDataLine(FORMAT).apply { open(FORMAT); start() }
        } catch (e: Exception) {
            throw NoMic("No puedo usar el micrófono. Revisa que esté conectado y que Windows deje usarlo a las apps de escritorio " +
                "(Configuración > Privacidad > Micrófono).")
        }
        try {
            val buf = ByteArray(1600) // 50 ms
            val out = ByteArrayOutputStream()
            val pre = ArrayDeque<ByteArray>()
            var noise = 0.0; var samples = 0
            var speaking = false; var silentMs = 0; var waitedMs = 0; var totalMs = 0
            while (!stopFlag) {
                val n = line.read(buf, 0, buf.size)
                if (n <= 0) continue
                val level = rms(buf, n)
                if (samples < 6) { noise += level; samples++; continue }
                val threshold = maxOf(noise / samples * 2.8, 420.0)
                if (!speaking) {
                    pre.addLast(buf.copyOf(n)); if (pre.size > 6) pre.removeFirst()
                    waitedMs += 50
                    if (level > threshold) { speaking = true; pre.forEach { out.write(it) } }
                    else if (waitedMs > 8000) return null
                } else {
                    out.write(buf, 0, n)
                    totalMs += 50
                    silentMs = if (level < threshold) silentMs + 50 else 0
                    if (silentMs >= 850 || totalMs >= maxSeconds * 1000) break
                }
            }
            if (!speaking || stopFlag) return null
            return wav(out.toByteArray())
        } finally {
            runCatching { line.stop(); line.close() }
        }
    }

    private fun rms(b: ByteArray, n: Int): Double {
        var sum = 0.0; var i = 0
        while (i + 1 < n) { val v = (b[i].toInt() and 0xFF) or (b[i + 1].toInt() shl 8); sum += v.toDouble() * v; i += 2 }
        return Math.sqrt(sum / (n / 2).coerceAtLeast(1))
    }

    private fun wav(pcm: ByteArray, rate: Int = 16000): ByteArray {
        val o = ByteArrayOutputStream()
        fun i32(v: Int) { o.write(v and 0xFF); o.write(v shr 8 and 0xFF); o.write(v shr 16 and 0xFF); o.write(v shr 24 and 0xFF) }
        fun i16(v: Int) { o.write(v and 0xFF); o.write(v shr 8 and 0xFF) }
        o.write("RIFF".toByteArray()); i32(36 + pcm.size); o.write("WAVE".toByteArray())
        o.write("fmt ".toByteArray()); i32(16); i16(1); i16(1); i32(rate); i32(rate * 2); i16(2); i16(16)
        o.write("data".toByteArray()); i32(pcm.size); o.write(pcm)
        return o.toByteArray()
    }

    /** Reproduce PCM de 16 bits mono (la voz de Gemini viene a 24 kHz) y espera a que termine. */
    fun play(pcm: ByteArray, rate: Float = 24000f) {
        stopFlag = false
        val fmt = AudioFormat(rate, 16, 1, true, false)
        val line = AudioSystem.getSourceDataLine(fmt)
        playing = line
        try {
            line.open(fmt); line.start()
            var i = 0
            val size = pcm.size and 1.inv() // múltiplo de 2 bytes (una muestra), si no Java falla a mitad de la frase
            while (i < size && !stopFlag) { val n = minOf(4800, size - i); line.write(pcm, i, n); i += n }
            if (!stopFlag) line.drain()
        } finally {
            runCatching { line.stop(); line.close() }
            playing = null
        }
    }
}
