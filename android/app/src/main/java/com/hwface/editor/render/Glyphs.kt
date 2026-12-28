package com.hwface.editor.render

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.hwface.editor.core.ARGB8888
import com.hwface.editor.core.Picture
import com.hwface.editor.core.Pt
import com.hwface.editor.core.fromRGBA
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// Drawing pictures from fonts and simple shapes with Android's Canvas. Used for digit pictures,
// clock hands, rings and bars (the web editor draws these with a browser canvas).

interface FontResolver {
    fun typeface(family: String, bold: Boolean): Typeface
}

object DefaultFonts : FontResolver {
    override fun typeface(family: String, bold: Boolean): Typeface {
        val style = if (bold) Typeface.BOLD else Typeface.NORMAL
        return when (family.lowercase()) {
            "sans-serif", "system-ui", "" -> Typeface.create(Typeface.SANS_SERIF, style)
            "serif" -> Typeface.create(Typeface.SERIF, style)
            "monospace" -> Typeface.create(Typeface.MONOSPACE, style)
            "cursive" -> Typeface.create("cursive", style)
            else -> Typeface.create(family, style)
        }
    }
}

data class ShadowSpec(val blur: Float, val dx: Float, val dy: Float, val opacity: Float)

/** Shadows for generated pictures: "soft" fades out, "hard" is a plain offset copy. Sizes follow height. */
fun shadowFor(kind: String, height: Int): ShadowSpec? {
    if (kind != "soft" && kind != "hard") return null
    return if (kind == "soft") {
        ShadowSpec(
            blur = max(2, (height * 0.07).roundToInt()).toFloat(),
            dx = max(1, (height * 0.02).roundToInt()).toFloat(),
            dy = max(1, (height * 0.04).roundToInt()).toFloat(),
            opacity = 0.8f,
        )
    } else {
        ShadowSpec(0f, max(1, (height * 0.03).roundToInt()).toFloat(), max(1, (height * 0.05).roundToInt()).toFloat(), 0.9f)
    }
}

/** How far a shadow reaches beyond the letters, in pixels. */
fun shadowReach(s: ShadowSpec?): Int = if (s == null) 0 else ceil(s.blur * 1.5f).toInt() + max(s.dx, s.dy).toInt()

fun parseColor(hex: String): Int = try {
    Color.parseColor(hex)
} catch (e: Exception) {
    Color.WHITE
}

data class GlyphStyle(
    var font: String = "sans-serif",
    var weight: Int = 700,
    var color: String = "#ffffff",
    var transparent: Boolean = true,
    var bg: String = "#000000",
    var shadow: String = "none",
    var shadowColor: String = "#000000",
    var w: Int = 20,
    var h: Int = 32,
)

fun bitmapToPicture(bmp: Bitmap): Picture {
    val w = bmp.width
    val h = bmp.height
    val px = IntArray(w * h)
    bmp.getPixels(px, 0, w, 0, 0, w, h)
    val rgba = ByteArray(w * h * 4)
    for (i in px.indices) {
        val p = px[i]
        rgba[i * 4] = ((p shr 16) and 255).toByte()
        rgba[i * 4 + 1] = ((p shr 8) and 255).toByte()
        rgba[i * 4 + 2] = (p and 255).toByte()
        rgba[i * 4 + 3] = ((p ushr 24) and 255).toByte()
    }
    return fromRGBA(ARGB8888, w, h, rgba, false)
}

private fun withAlpha(color: Int, alpha: Float): Int {
    val a = (((color ushr 24) and 255) * alpha).roundToInt().coerceIn(0, 255)
    return (color and 0x00FFFFFF) or (a shl 24)
}

private fun drawWithShadow(canvas: Canvas, shadow: ShadowSpec?, shadowColor: Int, draw: (Paint) -> Unit, paint: Paint) {
    if (shadow != null) {
        val sp = Paint(paint)
        sp.color = withAlpha(shadowColor, shadow.opacity)
        if (shadow.blur > 0.5f) sp.maskFilter = BlurMaskFilter(shadow.blur, BlurMaskFilter.Blur.NORMAL)
        canvas.save()
        canvas.translate(shadow.dx, shadow.dy)
        draw(sp)
        canvas.restore()
    }
    draw(paint)
}

/** Pictures of these labels, all at one size, drawn into exactly style.w x style.h pictures. */
fun drawTextPictures(labels: List<String>, style: GlyphStyle, resolver: FontResolver = DefaultFonts): List<Picture> {
    val shadow = shadowFor(style.shadow, style.h)
    val pad = shadowReach(shadow)
    return drawTextPictures(
        labels, style, resolver, max(1, style.w - 2 * pad), max(1, style.h - 2 * pad),
        null, pad, false, shadow, parseColor(style.shadowColor),
    )
}

/**
 * Shared text-picture drawing. Text is fit into a boxW x boxH box; canvasPad adds a margin around it (gallery
 * shadow), so each picture is (boxW + 2*canvasPad) x (boxH + 2*canvasPad). align (null center, 0 left, 2 right)
 * chooses where narrow labels sit inside the box.
 */
fun drawTextPictures(
    labels: List<String>,
    style: GlyphStyle,
    resolver: FontResolver,
    boxW: Int,
    boxH: Int,
    align: Int?,
    canvasPad: Int,
    slimShadow: Boolean,
    shadowOverride: ShadowSpec?,
    shadowColor: Int,
): List<Picture> {
    val bold = style.weight >= 600
    val typeface = resolver.typeface(style.font, bold)
    val measure = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 100f
        this.typeface = typeface
    }
    val fm = measure.fontMetrics
    val up = -fm.ascent
    val down = fm.descent
    val sizes = labels.map { measure.measureText(it) }
    val wide = sizes.maxOrNull() ?: 1f
    val shadow = shadowOverride ?: if (slimShadow) {
        if (style.shadow == "none") null else ShadowSpec(0f, 1f, 1f, 0.85f)
    } else shadowFor(style.shadow, boxH)
    val k = min(boxW / max(1f, wide), boxH / max(1f, up + down))
    val textSize = 100f * k
    val color = parseColor(style.color)
    val out = ArrayList<Picture>()
    for ((idx, label) in labels.withIndex()) {
        val bmp = Bitmap.createBitmap(boxW + 2 * canvasPad, boxH + 2 * canvasPad, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (!style.transparent) c.drawColor(parseColor(style.bg))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            this.textSize = textSize
            this.color = color
            textAlign = Paint.Align.LEFT
        }
        val tw = sizes[idx] * k
        val spare = boxW - tw
        val left = canvasPad + when (align) {
            null -> spare / 2f
            0 -> 0f
            2 -> spare
            else -> spare / 2f
        }
        val baseline = canvasPad + (boxH - (up + down) * k) / 2f + up * k
        drawWithShadow(c, shadow, shadowColor, { p -> c.drawText(label, left, baseline, p) }, paint)
        out.add(bitmapToPicture(bmp))
    }
    return out
}

/** A clock hand pointing up, turning around a point near its lower end. */
fun handPicture(length: Int, width: Int, color: Int): Pair<Picture, Pt> {
    val w = width + 2
    val h = (length * 1.15f).roundToInt()
    val bmp = Bitmap.createBitmap(max(1, w), max(1, h), Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL }
    c.drawRoundRect(RectF(1f, 0f, 1f + width, h.toFloat()), width / 2f, width / 2f, p)
    return bitmapToPicture(bmp) to Pt((w / 2f).roundToInt(), length)
}

fun ringPicture(d: Int, lineWidth: Int, color: Int): Picture {
    val bmp = Bitmap.createBitmap(max(1, d), max(1, d), Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        this.style = Paint.Style.STROKE
        this.strokeWidth = lineWidth.toFloat()
    }
    val r = (d - lineWidth) / 2f
    c.drawCircle(d / 2f, d / 2f, r, p)
    return bitmapToPicture(bmp)
}

fun barPicture(w: Int, h: Int, color: Int): Picture {
    val bmp = Bitmap.createBitmap(max(1, w), max(1, h), Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL }
    c.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), h / 2f, h / 2f, p)
    return bitmapToPicture(bmp)
}

/** 0..255 RGBA list from a #rrggbb colour. */
fun rgbaFromHex(hex: String, alpha: Int = 255): List<Int> {
    val c = parseColor(hex)
    return listOf(Color.red(c), Color.green(c), Color.blue(c), alpha)
}

fun hexOfRgb(rgb: List<Int>): String = "#" + rgb.take(3).joinToString("") { (it and 0xFF).toString(16).padStart(2, '0') }

/** A plain filled arc, used for the fallback background colour picker etc. */
fun solidPicture(w: Int, h: Int, color: Int): Picture {
    val bmp = Bitmap.createBitmap(max(1, w), max(1, h), Bitmap.Config.ARGB_8888)
    if (color != Color.TRANSPARENT) Canvas(bmp).drawColor(color)
    return bitmapToPicture(bmp)
}

fun roundedPath(r: RectF, radius: Float): Path = Path().apply { addRoundRect(r, radius, radius, Path.Direction.CW) }
