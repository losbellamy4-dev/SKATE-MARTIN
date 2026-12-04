package com.skatemartin.app.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.skatemartin.app.ui.theme.ThemeSpec
import com.skatemartin.engine.game.BoardLoadout
import com.skatemartin.engine.game.CustomizationCatalog
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * All board and scene textures are drawn in code (original art, no external assets).
 * Sizes are powers of two (GLES 2.0 repeat + mipmaps).
 */
object TextureFactory {
    private fun col(id: String, index: Int, fallback: Int): Int =
        CustomizationCatalog.item(id)?.colors?.getOrNull(index)?.toInt() ?: fallback

    /** Bottom of the deck: base color + procedural graphic. u = along the board (nose at the right). */
    fun deckBottom(l: BoardLoadout): Bitmap {
        val w = 512; val h = 128
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val base = col(l.deckColor, 0, 0xFFC6FF3D.toInt())
        val ink = col(l.graphic, 0, Color.BLACK)
        val hi = col(l.graphic, 1, Color.WHITE)
        c.drawColor(base)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val pattern = CustomizationCatalog.item(l.graphic)?.pattern ?: "stripes"
        when (pattern) {
            "stripes" -> {
                p.color = ink
                var x = -h.toFloat()
                while (x < w + h) {
                    val path = Path().apply { moveTo(x, 0f); lineTo(x + 26f, 0f); lineTo(x + 26f + h, h.toFloat()); lineTo(x + h, h.toFloat()); close() }
                    c.drawPath(path, p)
                    x += 70f
                }
                p.color = hi
                c.drawRect(0f, h * 0.44f, w.toFloat(), h * 0.56f, p)
            }
            "split" -> {
                p.color = ink; c.drawRect(0f, 0f, w / 2f, h.toFloat(), p)
                p.color = hi; c.drawCircle(w / 2f, h / 2f, h * 0.32f, p)
                p.color = base; c.drawCircle(w / 2f, h / 2f, h * 0.18f, p)
            }
            "dots" -> {
                p.color = ink
                for (yy in 0..4) for (xx in 0..20) {
                    val ox = if (yy % 2 == 0) 0f else 12f
                    c.drawCircle(12f + xx * 24f + ox, 12f + yy * 26f, 7f, p)
                }
                p.color = hi
                c.drawCircle(w * 0.5f, h * 0.5f, 30f, p)
            }
            "chevron" -> {
                p.color = ink; p.style = Paint.Style.STROKE; p.strokeWidth = 14f
                var x = 30f
                while (x < w) {
                    val path = Path().apply { moveTo(x, 8f); lineTo(x + 30f, h / 2f); lineTo(x, h - 8f) }
                    c.drawPath(path, p); x += 56f
                }
                p.style = Paint.Style.FILL; p.color = hi
                c.drawRect(0f, h - 10f, w.toFloat(), h.toFloat(), p); c.drawRect(0f, 0f, w.toFloat(), 10f, p)
            }
            "wave" -> {
                for (band in 0 until 5) {
                    p.color = if (band % 2 == 0) ink else hi
                    val path = Path()
                    val y0 = band * h / 5f
                    path.moveTo(0f, y0)
                    for (x in 0..w step 8) path.lineTo(x.toFloat(), y0 + 10f * sin(x / 40f + band).toFloat())
                    path.lineTo(w.toFloat(), y0 + h / 5f + 2f)
                    for (x in w downTo 0 step 8) path.lineTo(x.toFloat(), y0 + h / 5f + 10f * sin(x / 40f + band + 1).toFloat())
                    path.close()
                    c.drawPath(path, p)
                }
            }
            "grid" -> {
                p.color = ink; p.strokeWidth = 4f
                for (x in 0..w step 32) c.drawLine(x.toFloat(), 0f, x.toFloat(), h.toFloat(), p)
                for (y in 0..h step 32) c.drawLine(0f, y.toFloat(), w.toFloat(), y.toFloat(), p)
                p.color = hi
                c.drawRect(w * 0.5f - 48f, h * 0.5f - 24f, w * 0.5f + 48f, h * 0.5f + 24f, p)
            }
            "sunburst" -> {
                p.color = ink
                val cx = w / 2f; val cy = h / 2f
                for (k in 0 until 24 step 2) {
                    val a0 = 2 * PI * k / 24; val a1 = 2 * PI * (k + 1) / 24
                    val path = Path().apply {
                        moveTo(cx, cy)
                        lineTo(cx + 600f * cos(a0).toFloat(), cy + 600f * sin(a0).toFloat())
                        lineTo(cx + 600f * cos(a1).toFloat(), cy + 600f * sin(a1).toFloat())
                        close()
                    }
                    c.drawPath(path, p)
                }
                p.color = hi; c.drawCircle(cx, cy, 34f, p)
            }
            "mono" -> {
                p.color = ink
                c.drawRoundRect(RectF(w * 0.30f, 14f, w * 0.70f, h - 14f), 40f, 40f, p)
                p.color = hi
                p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
                p.textSize = 78f; p.textAlign = Paint.Align.CENTER
                c.drawText("SM", w / 2f, h / 2f + 28f, p)
            }
        }
        // Subtle wood-grain lines to give the deck some material.
        val grain = Paint().apply { color = 0x14000000; strokeWidth = 1f }
        val rnd = Random(l.deckColor.hashCode())
        repeat(26) { val y = rnd.nextFloat() * h; c.drawLine(0f, y, w.toFloat(), y + rnd.nextFloat() * 6f - 3f, grain) }
        return bmp
    }

    /** Grip tape on top: dark sandpaper with optional cuts, a nose marker and the sticker accessory. */
    fun gripTop(l: BoardLoadout): Bitmap {
        val w = 512; val h = 128
        val clear = CustomizationCatalog.item(l.grip)?.pattern == "clear"
        val bmp = if (clear) {
            val b = deckBottom(l).copy(Bitmap.Config.ARGB_8888, true)
            Canvas(b).drawColor(0x99000000.toInt())
            b
        } else {
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Canvas(it).drawColor(col(l.grip, 0, 0xFF15161A.toInt())) }
        }
        val c = Canvas(bmp)
        val rnd = Random(7)
        val dot = Paint()
        repeat(6000) {
            val g = 30 + rnd.nextInt(40)
            dot.color = Color.argb(70, g, g, g)
            c.drawPoint(rnd.nextFloat() * w, rnd.nextFloat() * h, dot)
        }
        if (CustomizationCatalog.item(l.grip)?.pattern == "cuts") {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col(l.grip, 1, 0xFF2C2F36.toInt()); strokeWidth = 5f }
            var x = 60f
            while (x < w - 40) { c.drawLine(x, 0f, x + 40f, h.toFloat(), p); x += 64f }
        }
        // Nose marker (nose is at +X = right edge of the texture): helps to read the stance.
        val accent = 0xFFC6FF3D.toInt()
        val m = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent; alpha = 200 }
        val path = Path().apply { moveTo(w - 70f, h / 2f - 14f); lineTo(w - 46f, h / 2f); lineTo(w - 70f, h / 2f + 14f); close() }
        c.drawPath(path, m)
        if (l.accessory == "acc_sticker") {
            val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col("acc_sticker", 0, accent) }
            c.drawRoundRect(RectF(70f, h / 2f - 22f, 150f, h / 2f + 22f), 12f, 12f, sp)
            sp.color = Color.BLACK; sp.textSize = 30f; sp.textAlign = Paint.Align.CENTER
            sp.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            c.drawText("SM", 110f, h / 2f + 11f, sp)
        }
        return bmp
    }

    /** Concrete/asphalt ground tile with expansion joints (tiles seamlessly). */
    fun ground(t: ThemeSpec): Bitmap {
        val s = 256
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(t.ground)
        val rnd = Random(3)
        val p = Paint()
        repeat(9000) {
            val d = rnd.nextInt(28) - 14
            p.color = Color.rgb(
                (Color.red(t.ground) + d).coerceIn(0, 255),
                (Color.green(t.ground) + d).coerceIn(0, 255),
                (Color.blue(t.ground) + d).coerceIn(0, 255),
            )
            val x = rnd.nextInt(s).toFloat(); val y = rnd.nextInt(s).toFloat()
            c.drawRect(x, y, x + 1.6f, y + 1.6f, p)
        }
        val line = Paint().apply { color = t.groundLine; strokeWidth = 3f }
        c.drawLine(0f, 1.5f, s.toFloat(), 1.5f, line)
        c.drawLine(1.5f, 0f, 1.5f, s.toFloat(), line)
        return bmp
    }

    /** Soft round contact shadow (white = opaque; tinted in the shader). */
    fun shadow(): Bitmap {
        val s = 64
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(s / 2f, s / 2f, s / 2f, intArrayOf(0xFFFFFFFF.toInt(), 0x88FFFFFF.toInt(), 0x00FFFFFF), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(s / 2f, s / 2f, s / 2f, p)
        return bmp
    }

    /** Vertical sky gradient (top → horizon). */
    fun sky(t: ThemeSpec): Bitmap {
        val bmp = Bitmap.createBitmap(4, 256, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint()
        p.shader = LinearGradient(0f, 0f, 0f, 256f, intArrayOf(t.skyTop, t.horizon, t.horizon), floatArrayOf(0f, 0.7f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 4f, 256f, p)
        return bmp
    }
}
