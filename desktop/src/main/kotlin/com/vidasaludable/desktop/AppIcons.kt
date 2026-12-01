package com.vidasaludable.desktop

import java.awt.AlphaComposite
import java.awt.BasicStroke
import java.awt.Color
import java.awt.GradientPaint
import java.awt.Graphics2D
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
import java.awt.Shape
import java.awt.geom.AffineTransform
import java.awt.geom.Area
import java.awt.geom.Ellipse2D
import java.awt.geom.GeneralPath
import java.awt.geom.Line2D
import java.awt.geom.Point2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import javax.swing.Icon
import javax.swing.ImageIcon

/**
 * Íconos propios de Vida Saludable y de sus apps internas (Crece TV, Notas, Agenda…), dibujados con código para que
 * se vean nítidos en cualquier tamaño. Cada app tiene su color y su símbolo blanco sobre un cuadro redondeado; el
 * asistente es una esfera de colores con un destello. No usa Theme: sus colores son fijos, como los de una marca,
 * y así también sirven para el .ico del instalador (ver [main]).
 */
object AppIcons {

    enum class App(val label: String, val top: Color, val bottom: Color) {
        VIDA("Vida Saludable", Color(0x48, 0xDE, 0x9A), Color(0x0B, 0x5E, 0x4E)),
        CRECE_TV("Crece TV", Color(0x9B, 0x6B, 0xFF), Color(0x24, 0x4F, 0xC4)),
        NOTAS("Notas", Color(0xFF, 0xD1, 0x5C), Color(0xEE, 0x7B, 0x1E)),
        AGENDA("Agenda", Color(0xFF, 0x86, 0x7C), Color(0xC9, 0x2A, 0x5A)),
        USO("Uso del tiempo", Color(0x5C, 0xD0, 0xFF), Color(0x1D, 0x4E, 0xD8)),
        PROTECCION("Protección", Color(0x35, 0xD0, 0xC8), Color(0x12, 0x45, 0x86)),
        CONFIG("Configuración", Color(0xA3, 0xB3, 0xC2), Color(0x34, 0x40, 0x4E)),
        ESCRITORIO("Escritorio", Color(0x8C, 0x92, 0xFF), Color(0x3A, 0x2F, 0xA0)),
        ASISTENTE("Asistente IA", Color(0xFF, 0x4F, 0xD8), Color(0x22, 0xD3, 0xEE)),
    }

    private val cache = HashMap<Pair<App, Int>, BufferedImage>()

    /** Imagen del ícono (cuadrada, fondo transparente). */
    @Synchronized
    fun image(app: App, size: Int): BufferedImage = cache.getOrPut(app to size) { render(app, size) }

    /** Ícono para botones y etiquetas de Swing. */
    fun icon(app: App, size: Int): Icon = ImageIcon(image(app, size))

    /** Varios tamaños, para el ícono de una ventana (barra de tareas, Alt+Tab). */
    fun windowImages(app: App) = listOf(16, 24, 32, 48, 64, 128).map { image(app, it) }

    private fun render(app: App, size: Int): BufferedImage {
        // Se dibuja al doble y se reduce: los bordes quedan más suaves en tamaños pequeños.
        val k = if (size < 64) 4 else 2
        val big = BufferedImage(size * k, size * k, BufferedImage.TYPE_INT_ARGB)
        val g = big.createGraphics()
        quality(g)
        g.scale(size * k / 100.0, size * k / 100.0)
        if (app == App.ASISTENTE) orbIcon(g) else tile(g, app)
        g.dispose()
        return shrink(big, size)
    }

    private fun quality(g: Graphics2D) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
    }

    /** Reduce a la mitad varias veces (mejor que un solo salto grande). */
    private fun shrink(src: BufferedImage, size: Int): BufferedImage {
        var img = src
        while (img.width > size) {
            val w = maxOf(size, img.width / 2)
            val out = BufferedImage(w, w, BufferedImage.TYPE_INT_ARGB)
            val g = out.createGraphics(); quality(g)
            g.drawImage(img, 0, 0, w, w, null); g.dispose()
            img = out
        }
        return img
    }

    // ---------- Cuadro de cada app (cuadrícula de 100 × 100) ----------

    private fun tile(g: Graphics2D, app: App) {
        val box = RoundRectangle2D.Float(4f, 4f, 92f, 92f, 42f, 42f)
        // Sombra suave debajo del cuadro.
        g.color = Color(0, 0, 0, 40); g.fill(RoundRectangle2D.Float(5f, 7f, 90f, 91f, 42f, 42f))
        g.paint = GradientPaint(15f, 4f, app.top, 85f, 96f, app.bottom)
        g.fill(box)
        // Brillo arriba, para que se vea con volumen.
        val clip = g.clip
        g.clip(box)
        g.paint = GradientPaint(0f, 4f, Color(255, 255, 255, 70), 0f, 52f, Color(255, 255, 255, 0))
        g.fill(Ellipse2D.Float(-10f, -38f, 120f, 88f))
        g.clip = clip
        g.color = Color(255, 255, 255, 55); g.stroke = BasicStroke(1.4f)
        g.draw(RoundRectangle2D.Float(4.7f, 4.7f, 90.6f, 90.6f, 41f, 41f))
        // El símbolo blanco, con una sombra muy leve.
        val shadow = g.create() as Graphics2D
        shadow.translate(0.0, 2.2)
        glyph(shadow, app, shadowPass = true)
        shadow.dispose()
        glyph(g, app, shadowPass = false)
    }

    private val W = Color.WHITE
    private fun stroke(w: Float) = BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)

    private fun path(vararg p: Float, close: Boolean = false) = GeneralPath().apply {
        moveTo(p[0], p[1]); var i = 2
        while (i < p.size) { lineTo(p[i], p[i + 1]); i += 2 }
        if (close) closePath()
    }

    /** Hoja de punta a punta: de (x1,y1) a (x2,y2), con el ancho dado (positivo curva a un lado). */
    private fun leaf(x1: Float, y1: Float, x2: Float, y2: Float, w: Float): Shape {
        val mx = (x1 + x2) / 2; val my = (y1 + y2) / 2
        val dx = x2 - x1; val dy = y2 - y1
        val len = Math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
        val nx = -dy / len * w; val ny = dx / len * w
        return GeneralPath().apply {
            moveTo(x1, y1); quadTo(mx + nx, my + ny, x2, y2); quadTo(mx - nx * 0.35f, my - ny * 0.35f, x1, y1); closePath()
        }
    }

    private fun glyph(g: Graphics2D, app: App, shadowPass: Boolean) {
        val sh = Color(0, 0, 0, 45)
        val white = if (shadowPass) sh else W
        /** Color de los detalles: el del cuadro (o la sombra en la primera pasada, donde no se dibujan). */
        fun detail(c: Color, block: () -> Unit) { if (!shadowPass) { g.color = c; block() } }
        g.color = white
        when (app) {
            App.VIDA -> {
                // Brote que nace: tallo y dos hojas, con un sol detrás.
                detail(Color(0xFF, 0xD8, 0x5A)) { g.fill(Ellipse2D.Float(58f, 16f, 23f, 23f)) }
                g.color = white
                g.stroke = stroke(6.5f)
                g.draw(GeneralPath().apply { moveTo(50f, 79f); curveTo(50f, 68f, 48f, 58f, 50f, 47f) })
                g.fill(leaf(49f, 60f, 17f, 38f, -22f))
                g.fill(leaf(50f, 50f, 80f, 30f, 20f))
                g.fill(RoundRectangle2D.Float(28f, 76f, 44f, 8f, 8f, 8f))
                detail(app.bottom) {
                    g.stroke = stroke(2.2f)
                    g.draw(GeneralPath().apply { moveTo(45f, 57f); quadTo(34f, 49f, 24f, 42f) })
                    g.draw(GeneralPath().apply { moveTo(54f, 47f); quadTo(64f, 39f, 74f, 34f) })
                }
            }
            App.CRECE_TV -> {
                // Pantalla con "reproducir" y un brote como antena.
                g.stroke = stroke(6.5f)
                g.draw(RoundRectangle2D.Float(18f, 33f, 64f, 46f, 18f, 18f))
                g.fill(path(43f, 44f, 61f, 56f, 43f, 68f, close = true).let { p ->
                    Area(p).also { it.add(Area(RoundRectangle2D.Float(41f, 43f, 5f, 26f, 4f, 4f))) }
                })
                g.stroke = stroke(4.5f)
                g.draw(Line2D.Float(50f, 33f, 50f, 25f))
                if (shadowPass) { g.fill(leaf(50f, 26f, 33f, 15f, -8f)); g.fill(leaf(50f, 26f, 67f, 15f, 8f)) }
                else {
                    g.color = Color(0x9A, 0xF5, 0xC9)
                    g.fill(leaf(50f, 26f, 33f, 15f, -8f)); g.fill(leaf(50f, 26f, 67f, 15f, 8f))
                }
            }
            App.NOTAS -> {
                // Hoja con esquina doblada, renglones y un lápiz.
                val page = path(24f, 18f, 62f, 18f, 76f, 32f, 76f, 82f, 24f, 82f, close = true)
                g.fill(page)
                detail(Color(0xF7, 0xC4, 0x8A)) { g.fill(path(62f, 18f, 76f, 32f, 62f, 32f, close = true)) }
                detail(Color(0xF0, 0x93, 0x2E)) {
                    g.stroke = stroke(4f)
                    g.draw(Line2D.Float(33f, 42f, 60f, 42f)); g.draw(Line2D.Float(33f, 53f, 66f, 53f)); g.draw(Line2D.Float(33f, 64f, 52f, 64f))
                }
                // Lápiz en diagonal.
                val pencil = g.create() as Graphics2D
                pencil.rotate(Math.toRadians(-45.0), 70.0, 68.0)
                if (shadowPass) pencil.color = white else pencil.color = Color(0x3B, 0x3F, 0x4A)
                pencil.fill(RoundRectangle2D.Float(58f, 62.5f, 30f, 11f, 3f, 3f))
                if (!shadowPass) { pencil.color = Color(0xFF, 0x8F, 0x8F); pencil.fill(RoundRectangle2D.Float(82f, 62.5f, 7f, 11f, 3f, 3f)) }
                pencil.color = if (shadowPass) white else Color(0xFF, 0xE2, 0xB0)
                pencil.fill(path(58f, 62.5f, 49f, 68f, 58f, 73.5f, close = true))
                pencil.dispose()
            }
            App.AGENDA -> {
                // Calendario con anillas, franja de color y una marca de hecho.
                g.fill(RoundRectangle2D.Float(18f, 24f, 64f, 58f, 16f, 16f))
                detail(Color(0xE2, 0x3F, 0x5E)) {
                    val clip = g.clip
                    g.clip(RoundRectangle2D.Float(18f, 24f, 64f, 58f, 16f, 16f))
                    g.fill(java.awt.geom.Rectangle2D.Float(18f, 24f, 64f, 17f))
                    g.clip = clip
                }
                g.color = white; g.stroke = stroke(6f)
                g.draw(Line2D.Float(35f, 17f, 35f, 29f)); g.draw(Line2D.Float(65f, 17f, 65f, 29f))
                detail(Color(0xE2, 0x3F, 0x5E)) { g.stroke = stroke(6.5f); g.draw(path(35f, 61f, 46f, 71f, 66f, 50f)) }
            }
            App.USO -> {
                // Reloj de arena.
                g.stroke = stroke(6f)
                g.draw(Line2D.Float(28f, 18f, 72f, 18f)); g.draw(Line2D.Float(28f, 82f, 72f, 82f))
                val glass = GeneralPath().apply {
                    moveTo(33f, 21f); lineTo(67f, 21f); curveTo(67f, 38f, 54f, 44f, 54f, 50f); curveTo(54f, 56f, 67f, 62f, 67f, 79f)
                    lineTo(33f, 79f); curveTo(33f, 62f, 46f, 56f, 46f, 50f); curveTo(46f, 44f, 33f, 38f, 33f, 21f); closePath()
                }
                g.stroke = stroke(5f); g.draw(glass)
                detail(Color(0xFF, 0xD8, 0x5A)) {
                    g.fill(GeneralPath().apply { moveTo(39f, 31f); lineTo(61f, 31f); curveTo(59f, 38f, 52f, 42f, 50f, 46f); curveTo(48f, 42f, 41f, 38f, 39f, 31f); closePath() })
                    g.fill(GeneralPath().apply { moveTo(37f, 75f); curveTo(39f, 66f, 46f, 63f, 50f, 62f); curveTo(54f, 63f, 61f, 66f, 63f, 75f); closePath() })
                    g.stroke = stroke(2.4f); g.draw(Line2D.Float(50f, 50f, 50f, 62f))
                }
            }
            App.PROTECCION -> {
                val shield = GeneralPath().apply {
                    moveTo(50f, 14f); lineTo(78f, 24f); lineTo(78f, 47f); curveTo(78f, 66f, 66f, 79f, 50f, 87f)
                    curveTo(34f, 79f, 22f, 66f, 22f, 47f); lineTo(22f, 24f); closePath()
                }
                g.fill(shield)
                detail(Color(0x1B, 0x7F, 0x9E)) { g.stroke = stroke(7f); g.draw(path(37f, 50f, 47f, 60f, 64f, 40f)) }
            }
            App.CONFIG -> {
                val gear = Area(Ellipse2D.Float(25f, 25f, 50f, 50f))
                for (i in 0 until 8) {
                    val t = AffineTransform.getRotateInstance(Math.toRadians(i * 45.0), 50.0, 50.0)
                    gear.add(Area(t.createTransformedShape(RoundRectangle2D.Float(43f, 13f, 14f, 18f, 5f, 5f))))
                }
                gear.subtract(Area(Ellipse2D.Float(39f, 39f, 22f, 22f)))
                g.fill(gear)
            }
            App.ESCRITORIO -> {
                // Pantalla con cuatro cuadritos (las apps) y su base.
                g.stroke = stroke(6f)
                g.draw(RoundRectangle2D.Float(16f, 20f, 68f, 48f, 14f, 14f))
                g.draw(Line2D.Float(50f, 68f, 50f, 79f)); g.draw(Line2D.Float(35f, 81f, 65f, 81f))
                val c = listOf(Color(0xFF, 0xD1, 0x5C), Color(0x9A, 0xF5, 0xC9), Color(0xFF, 0x9C, 0xC2), W)
                listOf(30f to 31f, 52f to 31f, 30f to 47f, 52f to 47f).forEachIndexed { i, (x, y) ->
                    g.color = if (shadowPass) white else c[i]
                    g.fill(RoundRectangle2D.Float(x, y, 18f, 12f, 5f, 5f))
                }
            }
            App.ASISTENTE -> {}
        }
    }

    // ---------- Esfera del asistente ----------

    private fun orbIcon(g: Graphics2D) {
        // Resplandor alrededor.
        g.paint = RadialGradientPaint(Point2D.Float(50f, 50f), 50f, floatArrayOf(0.6f, 1f),
            arrayOf(Color(0xB0, 0x6C, 0xFF, 120), Color(0xB0, 0x6C, 0xFF, 0)))
        g.fill(Ellipse2D.Float(0f, 0f, 100f, 100f))
        orb(g, 50f, 50f, 41f, 0.0)
        sparkle(g, 50f, 51f, 21f, 0.0)
    }

    /** Colores de la esfera: fucsia, violeta, azul eléctrico y menta, girando. */
    private val ORB = listOf(
        Color(0xFF, 0x4F, 0xD8), Color(0x7B, 0x5C, 0xFF), Color(0x22, 0xD3, 0xEE), Color(0x4A, 0xDE, 0x80), Color(0xFF, 0x9F, 0x43),
    )

    /**
     * Esfera de colores tipo aurora: manchas de color que giran con [phase] dentro de un círculo, brillo de vidrio
     * arriba y un aro de luz. La usan el ícono y la esfera flotante (que la anima).
     */
    fun orb(g0: Graphics2D, cx: Float, cy: Float, r: Float, phase: Double) {
        val g = g0.create() as Graphics2D
        quality(g)
        val circle = Ellipse2D.Float(cx - r, cy - r, r * 2, r * 2)
        g.color = Color(0x2A, 0x14, 0x6E)
        g.fill(circle)
        g.clip(circle)
        ORB.forEachIndexed { i, c ->
            val a = phase * (0.7 + i * 0.13) + i * (2 * Math.PI / ORB.size)
            val d = r * (0.42f + 0.12f * Math.sin(phase * 0.9 + i).toFloat())
            val bx = cx + (Math.cos(a) * d).toFloat(); val by = cy + (Math.sin(a) * d).toFloat()
            val br = r * 0.85f
            g.paint = RadialGradientPaint(Point2D.Float(bx, by), br, floatArrayOf(0f, 0.45f, 1f),
                arrayOf(Color(c.red, c.green, c.blue, 255), Color(c.red, c.green, c.blue, 200), Color(c.red, c.green, c.blue, 0)))
            g.fill(Ellipse2D.Float(bx - br, by - br, br * 2, br * 2))
        }
        // Centro más luminoso y borde más oscuro: da volumen.
        g.paint = RadialGradientPaint(Point2D.Float(cx, cy), r, floatArrayOf(0f, 0.75f, 1f),
            arrayOf(Color(255, 255, 255, 25), Color(255, 255, 255, 0), Color(20, 0, 60, 120)))
        g.fill(circle)
        // Brillo de vidrio arriba a la izquierda.
        g.paint = GradientPaint(cx, cy - r, Color(255, 255, 255, 130), cx, cy - r * 0.25f, Color(255, 255, 255, 0))
        g.fill(Ellipse2D.Float(cx - r * 0.72f, cy - r * 0.94f, r * 1.3f, r * 0.85f))
        g.dispose()
        // Aro de luz.
        g0.color = Color(255, 255, 255, 120)
        g0.stroke = BasicStroke(maxOf(1f, r / 22f))
        g0.draw(Ellipse2D.Float(cx - r + r / 40, cy - r + r / 40, r * 2 - r / 20, r * 2 - r / 20))
    }

    /** Destello de cuatro puntas (y uno pequeño al lado): el símbolo de la IA. */
    fun sparkle(g0: Graphics2D, cx: Float, cy: Float, r: Float, phase: Double) {
        val g = g0.create() as Graphics2D
        quality(g)
        g.rotate(phase, cx.toDouble(), cy.toDouble())
        fun star(x: Float, y: Float, s: Float): Shape = GeneralPath().apply {
            val k = s * 0.2f
            moveTo(x, y - s); quadTo(x + k, y - k, x + s, y); quadTo(x + k, y + k, x, y + s)
            quadTo(x - k, y + k, x - s, y); quadTo(x - k, y - k, x, y - s); closePath()
        }
        g.color = Color(40, 0, 80, 70)
        g.fill(star(cx, cy + r * 0.08f, r))
        g.color = Color.WHITE
        g.fill(star(cx, cy, r))
        g.fill(star(cx + r * 0.85f, cy - r * 0.8f, r * 0.36f))
        g.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.85f)
        g.fill(star(cx - r * 0.85f, cy + r * 0.75f, r * 0.22f))
        g.dispose()
    }

    // ---------- Archivos .ico y .png (para el instalador y el .exe) ----------

    /** Archivo .ico con varios tamaños (PNG dentro, como acepta Windows Vista en adelante). */
    fun writeIco(app: App, file: File) {
        val sizes = listOf(16, 20, 24, 32, 40, 48, 64, 128, 256)
        val pngs = sizes.map { s -> ByteArrayOutputStream().also { ImageIO.write(image(app, s), "png", it) }.toByteArray() }
        val out = ByteArrayOutputStream()
        fun u16(v: Int) { out.write(v and 0xFF); out.write((v shr 8) and 0xFF) }
        fun u32(v: Int) { u16(v and 0xFFFF); u16((v shr 16) and 0xFFFF) }
        u16(0); u16(1); u16(sizes.size)
        var offset = 6 + 16 * sizes.size
        sizes.forEachIndexed { i, s ->
            out.write(if (s >= 256) 0 else s); out.write(if (s >= 256) 0 else s)
            out.write(0); out.write(0); u16(1); u16(32); u32(pngs[i].size); u32(offset)
            offset += pngs[i].size
        }
        pngs.forEach { out.write(it) }
        file.parentFile?.mkdirs()
        file.writeBytes(out.toByteArray())
    }

    /**
     * `gradlew :desktop:iconos` → build/iconos con un .ico y un .png por app, y una hoja de muestra.
     * GitHub Actions lo usa para el ícono del .exe y del instalador.
     */
    @JvmStatic
    fun main(args: Array<String>) {
        System.setProperty("java.awt.headless", "true")
        val dir = File(args.firstOrNull() ?: "build/iconos")
        dir.mkdirs()
        for (app in App.values()) {
            val name = app.name.lowercase().replace('_', '-')
            writeIco(app, File(dir, "$name.ico"))
            ImageIO.write(image(app, 256), "png", File(dir, "$name.png"))
        }
        ImageIO.write(sheet(), "png", File(dir, "muestra.png"))
        println("Íconos en ${dir.absolutePath}")
    }

    /** Hoja con todos los íconos y sus nombres, en fondo claro y oscuro. */
    private fun sheet(): BufferedImage {
        val apps = App.values().toList()
        val cell = 200; val w = cell * apps.size; val h = 2 * 230 + 60
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics(); quality(g)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        listOf(Color(0xF3, 0xF6, 0xF4) to Color(0x1F, 0x2D, 0x27), Color(0x14, 0x1B, 0x22) to Color.WHITE).forEachIndexed { row, (bg, fg) ->
            val y0 = row * 260
            g.color = bg; g.fillRect(0, y0, w, 260)
            apps.forEachIndexed { i, a ->
                g.drawImage(image(a, 128), i * cell + 36, y0 + 34, null)
                g.drawImage(image(a, 32), i * cell + 84, y0 + 176, null)
                g.color = fg; g.font = java.awt.Font("SansSerif", java.awt.Font.BOLD, 17)
                val fm = g.fontMetrics
                g.drawString(a.label, i * cell + (cell - fm.stringWidth(a.label)) / 2, y0 + 236)
            }
        }
        g.dispose()
        return img
    }
}
