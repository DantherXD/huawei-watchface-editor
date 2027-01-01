package com.hwface.editor.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Typeface
import com.hwface.editor.core.ARGB8888
import com.hwface.editor.core.Element
import com.hwface.editor.core.FONTS
import com.hwface.editor.core.Picture
import com.hwface.editor.core.RGB565
import com.hwface.editor.core.Screen
import com.hwface.editor.core.flatten
import com.hwface.editor.core.fromRGBA
import com.hwface.editor.core.packedSize
import com.hwface.editor.core.toRGBA
import com.hwface.editor.domain.PreviewValues
import com.hwface.editor.domain.pictureNumber
import com.hwface.editor.domain.ratio
import com.hwface.editor.domain.sample
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.WeakHashMap
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.roundToInt

// Draws a watchface onto an Android Canvas at the device's native size. Port of drawFace, thumbnail,
// jpeg and litShare in editor/editor.js.

class BitmapCache {
    private val map = java.util.Collections.synchronizedMap(WeakHashMap<Picture, Bitmap>())
    @Synchronized
    fun bitmap(im: Picture): Bitmap {
        map[im]?.let { return it }
        val b = pictureToBitmap(im)
        map[im] = b
        return b
    }
}

fun pictureToBitmap(im: Picture): Bitmap {
    val w = maxOf(1, im.w)
    val h = maxOf(1, im.h)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    if (im.w > 0 && im.h > 0) {
        val rgba = toRGBA(im)
        // HWT pictures store straight alpha, but an Android ARGB_8888 bitmap is premultiplied.
        // Without this step, clear pixels that still hold a colour (common in exported hands and
        // shadows) render as solid blocks, and soft edges look too bright.
        if (im.fmt == ARGB8888) {
            var i = 0
            while (i < rgba.size) {
                val a = rgba[i + 3].toInt() and 255
                if (a != 255) {
                    rgba[i] = ((rgba[i].toInt() and 255) * a / 255).toByte()
                    rgba[i + 1] = ((rgba[i + 1].toInt() and 255) * a / 255).toByte()
                    rgba[i + 2] = ((rgba[i + 2].toInt() and 255) * a / 255).toByte()
                }
                i += 4
            }
        }
        bmp.copyPixelsFromBuffer(ByteBuffer.wrap(rgba))
    }
    return bmp
}

class FacePainter(
    val screen: Screen,
    val pv: PreviewValues,
    val fonts: FontResolver = DefaultFonts,
    val cache: BitmapCache = BitmapCache(),
) {
    /** Draw the face in screen units; the caller sets the scale. */
    fun draw(canvas: Canvas, els: List<Element>, images: List<Picture>, skip: Set<String>? = null, ambient: Boolean = false) {
        canvas.save()
        if (screen.round) {
            val clip = Path()
            clip.addCircle(screen.w / 2f, screen.h / 2f, min(screen.w, screen.h) / 2f, Path.Direction.CW)
            canvas.clipPath(clip)
        }
        canvas.drawColor(Color.BLACK)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        for (el in els) {
            if (skip != null && skip.contains(el.id)) continue
            if (if (ambient) !(el.ambient >= 1) else el.ambient == 1) continue
            when (el.kind) {
                "image" -> {
                    val im = images.getOrNull(el.image) ?: continue
                    canvas.drawBitmap(cache.bitmap(im), el.x.toFloat(), el.y.toFloat(), paint)
                }
                "bar" -> {
                    val im = images.getOrNull(el.image) ?: continue
                    val w = (min(el.w, im.w) * ratio(el.source, pv)).roundToInt()
                    if (w > 0) {
                        val src = android.graphics.Rect(0, 0, w, im.h)
                        val dst = android.graphics.Rect(el.x, el.y, el.x + w, el.y + im.h)
                        canvas.drawBitmap(cache.bitmap(im), src, dst, paint)
                    }
                }
                "hand" -> {
                    val im = images.getOrNull(el.image) ?: continue
                    canvas.save()
                    canvas.translate(el.x + el.w / 2f, el.y + el.h / 2f)
                    canvas.rotate(el.from + (el.to - el.from) * ratio(el.source, pv))
                    val pivot = el.pivot ?: com.hwface.editor.core.Pt(0, 0)
                    canvas.drawBitmap(cache.bitmap(im), -pivot.x.toFloat(), -pivot.y.toFloat(), paint)
                    canvas.restore()
                }
                "arc" -> {
                    val im = images.getOrNull(el.image) ?: continue
                    val end = el.from + (el.to - el.from) * ratio(el.source, pv)
                    if (end == el.from.toFloat()) continue
                    val c = el.centre ?: com.hwface.editor.core.Pt(0, 0)
                    val outer = el.radius + el.lineWidth / 2f
                    val inner = maxOf(0f, el.radius - el.lineWidth / 2f)
                    val back = el.to < el.from
                    val sweep = if (back) -(el.from - end) else (end - el.from)
                    val path = Path()
                    val ovalO = RectF(c.x - outer, c.y - outer, c.x + outer, c.y + outer)
                    val ovalI = RectF(c.x - inner, c.y - inner, c.x + inner, c.y + inner)
                    path.arcTo(ovalO, el.from - 90f, sweep, true)
                    path.arcTo(ovalI, end - 90f, -sweep, false)
                    path.close()
                    canvas.save()
                    canvas.clipPath(path)
                    canvas.drawBitmap(cache.bitmap(im), el.x.toFloat(), el.y.toFloat(), paint)
                    canvas.restore()
                }
                "digit" -> {
                    val idx = el.digits.getOrNull(pictureNumber(el.source, pv)) ?: el.digits.firstOrNull() ?: continue
                    val im = images.getOrNull(idx) ?: continue
                    canvas.drawBitmap(cache.bitmap(im), el.x.toFloat(), el.y.toFloat(), paint)
                }
                "number" -> {
                    val chars = sample(el.source, pv).replace(Regex("\\D"), "").take(el.places)
                    if (chars.isEmpty() || el.places <= 0) continue
                    val cell = el.w / el.places.toFloat()
                    val spare = el.w - cell * chars.length
                    var x = el.x + when (el.align) {
                        0 -> 0f
                        2 -> spare
                        else -> spare / 2f
                    }
                    for (ch in chars) {
                        val d = ch - '0'
                        val im = images.getOrNull(el.digits.getOrNull(d) ?: -1) ?: continue
                        canvas.drawBitmap(cache.bitmap(im), x.roundToInt().toFloat(), el.y.toFloat(), paint)
                        x += cell
                    }
                }
                "text" -> {
                    val col = el.color ?: intArrayOf(255, 255, 255, 255)
                    val info = FONTS[el.font]
                    val size = info?.size ?: (el.h * 0.8f).roundToInt()
                    val family = info?.family ?: "Roboto"
                    val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.argb(col[3].coerceIn(0, 255), col[0].coerceIn(0, 255), col[1].coerceIn(0, 255), col[2].coerceIn(0, 255))
                        textSize = size.toFloat()
                        typeface = fonts.typeface(family, false)
                        textAlign = when (el.align) {
                            0 -> Paint.Align.LEFT
                            2 -> Paint.Align.RIGHT
                            else -> Paint.Align.CENTER
                        }
                    }
                    val tx = when (el.align) {
                        0 -> el.x.toFloat()
                        2 -> (el.x + el.w).toFloat()
                        else -> el.x + el.w / 2f
                    }
                    val centerY = el.y + el.h / 2f + 1f
                    val baseline = centerY - (tp.ascent() + tp.descent()) / 2f
                    canvas.save()
                    canvas.clipRect(el.x.toFloat(), el.y.toFloat(), (el.x + el.w).toFloat(), (el.y + el.h).toFloat())
                    canvas.drawText(sample(el.source, pv), tx, baseline, tp)
                    canvas.restore()
                }
            }
        }
        canvas.restore()
    }

    /** The face at the device's real size on a new bitmap (transparent outside a round screen). */
    fun renderBitmap(els: List<Element>, images: List<Picture>, ambient: Boolean = false, w: Int = screen.w, h: Int = screen.h): Bitmap {
        val bmp = Bitmap.createBitmap(maxOf(1, w), maxOf(1, h), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(w / screen.w.toFloat(), h / screen.h.toFloat())
        draw(c, els, images, null, ambient)
        return bmp
    }

    /** Percent of pixels lit on the always-on screen. */
    fun litShare(els: List<Element>, images: List<Picture>): Float {
        val bmp = renderBitmap(els, images, ambient = true)
        val sw = screen.w
        val sh = screen.h
        val px = IntArray(sw * sh)
        bmp.getPixels(px, 0, sw, 0, 0, sw, sh)
        var lit = 0
        for (p in px) if ((p and 0xFFFFFF) != 0) lit++
        val area = if (screen.round) PI * (min(sw, sh) / 2.0) * (min(sw, sh) / 2.0) else (sw * sh).toDouble()
        return (lit * 100.0 / area).toFloat()
    }

    fun jpeg(w: Int, h: Int, els: List<Element>, images: List<Picture>, ambient: Boolean = false, quality: Int = 92): ByteArray {
        val bmp = renderBitmap(els, images, ambient, w, h)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return out.toByteArray()
    }

    /** Percent of pixels that Huawei calls too bright (R > 168, G > 168, B > 128, A > 168). */
    fun brightShare(els: List<Element>, images: List<Picture>, ambient: Boolean = false): Float {
        val sw = screen.w
        val sh = screen.h
        val bmp = renderBitmap(els, images, ambient)
        val px = IntArray(sw * sh)
        bmp.getPixels(px, 0, sw, 0, 0, sw, sh)
        var bright = 0
        for (p in px) {
            val a = (p ushr 24) and 255
            val r = (p shr 16) and 255
            val g = (p shr 8) and 255
            val b = p and 255
            if (r > 168 && g > 168 && b > 128 && a > 168) bright++
        }
        return bright * 100f / px.size
    }

    /** Highest share of lit pixels in any 200 x 200 window of the always-on screen. */
    fun aodRegionMax(els: List<Element>, images: List<Picture>, window: Int = 200): Float {
        val sw = screen.w
        val sh = screen.h
        val bmp = renderBitmap(els, images, ambient = true)
        val px = IntArray(sw * sh)
        bmp.getPixels(px, 0, sw, 0, 0, sw, sh)
        val ww = min(window, sw)
        val wh = min(window, sh)
        val iw = sw + 1
        val sum = IntArray(iw * (sh + 1))
        for (y in 0 until sh) {
            var row = 0
            for (x in 0 until sw) {
                if ((px[y * sw + x] and 0xFFFFFF) != 0) row++
                sum[(y + 1) * iw + x + 1] = sum[y * iw + x + 1] + row
            }
        }
        var best = 0
        for (y in 0..(sh - wh)) {
            for (x in 0..(sw - ww)) {
                val lit = sum[(y + wh) * iw + x + ww] - sum[y * iw + x + ww] - sum[(y + wh) * iw + x] + sum[y * iw + x]
                if (lit > best) best = lit
            }
        }
        return best * 100f / (ww * wh)
    }

    /** The device's small preview (picture 1): the face drawn at SW x SH then shrunk to the old size and packed. */
    fun thumbnail(els: List<Element>, images: List<Picture>, old: Picture, blank: Boolean): Picture {
        if (blank) {
            val rgba = ByteArray(old.w * old.h * 4)
            for (i in 0 until old.w * old.h) rgba[i * 4 + 3] = 255.toByte()
            return fromRGBA(old.fmt, old.w, old.h, rgba, false)
        }
        val drawing = renderBitmap(els, images, ambient = false)
        val small = Bitmap.createBitmap(maxOf(1, old.w), maxOf(1, old.h), Bitmap.Config.ARGB_8888)
        val c = Canvas(small)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        c.drawBitmap(drawing, null, RectF(0f, 0f, old.w.toFloat(), old.h.toFloat()), paint)
        val px = IntArray(old.w * old.h)
        small.getPixels(px, 0, old.w, 0, 0, old.w, old.h)
        val rgba = ByteArray(old.w * old.h * 4)
        for (i in px.indices) {
            val p = px[i]
            rgba[i * 4] = ((p shr 16) and 255).toByte()
            rgba[i * 4 + 1] = ((p shr 8) and 255).toByte()
            rgba[i * 4 + 2] = (p and 255).toByte()
            rgba[i * 4 + 3] = ((p ushr 24) and 255).toByte()
        }
        val flattened = flatten(rgba, old.w, old.h, 14f, if (old.fmt == RGB565) 2 else 1)
        return fromRGBA(old.fmt, old.w, old.h, flattened, false)
    }

    /** Byte size of stored picture plus previews and lettering, for the gallery estimate. */
    fun estimateBytes(extra: List<Picture>, preview: Picture): Int = 1200 + extra.sumOf { packedSize(it) } + packedSize(preview)
}
