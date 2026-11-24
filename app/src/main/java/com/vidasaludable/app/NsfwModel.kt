package com.vidasaludable.app

import android.content.Context
import android.graphics.Bitmap
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * Detector de fotos sexuales que funciona dentro del teléfono, sin internet.
 * Modelo: nsfw_model de GantMan (MobileNet V2, licencia MIT), que separa 5 clases:
 * dibujos, hentai, neutral, porno y provocativo. Se descarga al compilar (ver build-apk.yml).
 * Nunca envía las fotos a ningún lado.
 */
object NsfwModel {
    private const val FILE = "nsfw.tflite"
    private const val SIZE = 224
    private var interpreter: Interpreter? = null

    // Orden de las clases del modelo.
    private const val HENTAI = 1
    private const val PORN = 3
    private const val SEXY = 4

    fun available(c: Context): Boolean = try { c.assets.openFd(FILE).close(); true } catch (_: Exception) { false }

    private fun load(c: Context): Interpreter? = interpreter ?: try {
        c.assets.openFd(FILE).use { fd ->
            FileInputStream(fd.fileDescriptor).channel.use { ch ->
                val buf = ch.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
                Interpreter(buf, Interpreter.Options().setNumThreads(2))
            }
        }.also { interpreter = it }
    } catch (_: Throwable) { null }

    /** Puntajes de las 5 clases (0 a 1) o null si el modelo no está. */
    @Synchronized
    fun scores(c: Context, bmp: Bitmap): FloatArray? {
        val model = load(c) ?: return null
        val scaled = Bitmap.createScaledBitmap(bmp, SIZE, SIZE, true)
        val px = IntArray(SIZE * SIZE)
        scaled.getPixels(px, 0, SIZE, 0, 0, SIZE, SIZE)
        if (scaled !== bmp) scaled.recycle()
        val input = ByteBuffer.allocateDirect(4 * SIZE * SIZE * 3).order(ByteOrder.nativeOrder())
        for (p in px) {
            input.putFloat(((p shr 16) and 0xFF) / 255f)
            input.putFloat(((p shr 8) and 0xFF) / 255f)
            input.putFloat((p and 0xFF) / 255f)
        }
        input.rewind()
        val out = Array(1) { FloatArray(5) }
        model.run(input, out)
        return out[0]
    }

    /** Sexual: porno o hentai. En modo estricto, también fotos provocativas. */
    fun isSexual(s: FloatArray, strict: Boolean): Boolean {
        val explicit = s[PORN] + s[HENTAI]
        if (explicit >= 0.6f) return true
        return strict && (explicit + s[SEXY] >= 0.7f || s[SEXY] >= 0.6f)
    }

    fun close() { try { interpreter?.close() } catch (_: Exception) {}; interpreter = null }
}
