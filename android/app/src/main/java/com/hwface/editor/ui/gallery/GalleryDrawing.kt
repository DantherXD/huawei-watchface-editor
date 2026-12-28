package com.hwface.editor.ui.gallery

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.ImageBitmap
import com.hwface.editor.core.Picture
import com.hwface.editor.core.Rect as FaceRect
import com.hwface.editor.core.SCREENS
import com.hwface.editor.core.Screen
import com.hwface.editor.domain.PreviewValues
import com.hwface.editor.domain.clampF
import com.hwface.editor.domain.clampInt
import com.hwface.editor.domain.pictureNumber
import com.hwface.editor.domain.sample
import com.hwface.editor.domain.scaleFor
import com.hwface.editor.render.BitmapCache
import com.hwface.editor.render.pictureToBitmap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// Gallery face model and drawing. Port of editor/gallery.js (arrange, background, compose, behind clock).

data class GalleryOpt(
    val code: String = "HWHD07",
    val font: String = "sans-serif",
    val weight: Int = 700,
    val color: String = "#ffffff",
    val date: Boolean = true,
    val stacked: Boolean = false,
    val widget: String = "9",
    val size: Float = 1f,
    val place: String = "middle",
    val cx: Float = 0.5f,
    val cy: Float = 0.5f,
    val quality: String = "balanced",
    val shadow: String = "none",
    val backdrop: String = "none",
    val strength: Float = 0.6f,
)

class Quality(val name: String, val dither: Boolean = false, val flat: Float = 0f, val colours: Int = 0, val passes: Int = 1)

val QUALITY: Map<String, Quality> = linkedMapOf(
    "best" to Quality("Best picture", dither = true),
    "balanced" to Quality("Balanced", flat = 4f),
    "small" to Quality("Smaller", flat = 10f),
    "poster" to Quality("Flat colours", colours = 6, passes = 1),
    "tiny" to Quality("3 colours", colours = 3, passes = 2),
)

val GALLERY_PLACES: Map<Int, Int> = mapOf(0 to 5, 1 to 4, 2 to 3, 9 to 3)
val GALLERY_WIDGETS: List<Pair<String, String>> = listOf(
    "" to "Nothing", "9" to "Battery", "0" to "Steps", "2" to "Heart rate", "1" to "Calories",
)
val GALLERY_TAP: Map<Int, Int> = mapOf(0 to 10, 2 to 11, 9 to 17)

const val GALLERY_SMALLEST = 0.4f

data class Crop(val zoom: Float = 1f, val x: Float = 0.5f, val y: Float = 0.5f)

class GlyphPic(val pic: Picture, val bleed: Int)

class ArtItem(
    val kind: String,
    val source: Int = 0,
    val list: List<GlyphPic> = emptyList(),
    var w: Int = 0,
    var h: Int = 0,
    var bleed: Int = 0,
    var x: Int = 0,
    var y: Int = 0,
    var widget: Boolean = false,
)

class ArtRow(val gap: Int, val items: List<ArtItem>)

class ArtLayout(val items: List<ArtItem>, val box: FaceRect, val bleed: Int, val freeX: Int, val freeY: Int)

class GallerySet(
    var k: Float,
    val stacked: Boolean,
    val widget: Int,
    val time: List<GlyphPic>,
    val colon: GlyphPic,
    val week: List<GlyphPic>? = null,
    val tens: List<GlyphPic>? = null,
    val ones: List<GlyphPic>? = null,
    val number: List<GlyphPic>? = null,
    val icon: GlyphPic? = null,
    var largest: Float = 1f,
)

data class TileData(val image: ImageBitmap, val kb: Int)

val GALLERY_PV = PreviewValues()

fun galleryScreen(opt: GalleryOpt): Screen = SCREENS[opt.code] ?: SCREENS["HWHD07"]!!
fun galleryGrow(opt: GalleryOpt): Double = scaleFor(galleryScreen(opt))

/** Fits the block: smaller k until it clears a round screen or the band's corners. */
fun arrangeGallery(set: GallerySet, opt: GalleryOpt): ArtLayout {
    val sc = galleryScreen(opt)
    val sw = sc.w
    val sh = sc.h
    val round = sc.round
    fun gap(n: Float): Int = Math.round(n * set.k).toInt()
    fun sized(im: GlyphPic): Triple<Int, Int, Int> {
        val b = im.bleed
        return Triple(im.pic.w - 2 * b, im.pic.h - 2 * b, b)
    }
    fun digit(source: Int, list: List<GlyphPic>): ArtItem {
        val (w, h, b) = sized(list.first())
        return ArtItem("digit", source, list, w, h, b)
    }
    fun still(im: GlyphPic): ArtItem {
        val (w, h, b) = sized(im)
        return ArtItem("image", 0, listOf(im), w, h, b)
    }
    fun spacer(w: Int): ArtItem = ArtItem("", 0, emptyList(), max(0, w), 0, 0)

    val rows = ArrayList<ArtRow>()
    set.week?.let { week ->
        val tens = set.tens ?: emptyList()
        val ones = set.ones ?: emptyList()
        rows.add(ArtRow(0, listOf(digit(52, week), spacer(gap(5f)), digit(70, tens), spacer(gap(1f)), digit(71, ones))))
    }
    val t = set.time
    val hours = listOf(digit(59, t.take(3)), digit(60, t))
    val minutes = listOf(digit(61, t.take(6)), digit(62, t))
    if (set.stacked) {
        rows.add(ArtRow(gap(8f), hours))
        rows.add(ArtRow(gap(6f), minutes))
    } else {
        rows.add(ArtRow(gap(8f), hours + listOf(still(set.colon)) + minutes))
    }
    if (set.number != null && set.icon != null) {
        val source = set.widget
        val places = GALLERY_PLACES[source] ?: 2
        rows.add(ArtRow(gap(12f), listOf(still(set.icon))))
        rows.add(
            ArtRow(
                gap(4f),
                listOf(ArtItem("number", source, set.number, places * set.number.first().pic.w, set.number.first().pic.h, 0, widget = true)),
            )
        )
    }
    if (rows.isEmpty()) return ArtLayout(emptyList(), FaceRect((sw / 2 - 1), (sh / 2 - 1), 2, 2), 0, 0, 0)
    val first = rows[0]
    rows[0] = ArtRow(0, first.items)
    val rowInfo = rows.map { r -> Triple(r, r.items.sumOf { it.w }, r.items.maxOf { maxOf(it.h, 0) }) }
    val bw = rowInfo.maxOf { it.second }
    val bh = rowInfo.sumOf { it.third + it.first.gap }
    val bleed = rowInfo.flatMap { it.first.items }.maxOf { it.bleed }
    val margin = min(Math.round(sh * (if (round) 0.12 else 0.05).toDouble()).toInt(), max(0, (sh - bh) / 2))
    val x = clampInt(Math.round((if (opt.place.isNotEmpty()) 0.5f else opt.cx) * sw - bw / 2f).toInt(), bleed, sw - bw - bleed)
    val wanted: Int? = when (opt.place) {
        "top" -> margin
        "middle" -> Math.round((sh - bh) / 2.0).toInt()
        "bottom" -> sh - bh - margin
        else -> null
    }
    val y = clampInt(wanted ?: Math.round(opt.cy * sh - bh / 2f).toInt(), bleed, sh - bh - bleed)
    val items = ArrayList<ArtItem>()
    var top = y
    for ((r, rw, rh) in rowInfo) {
        top += r.gap
        var left = x + Math.round((bw - rw) / 2f)
        for (i in r.items) {
            if (i.kind.isNotEmpty()) {
                i.x = left
                i.y = top
                items.add(i)
            }
            left += i.w
        }
        top += rh
    }
    return ArtLayout(items, FaceRect(x, y, bw, bh), bleed, max(bleed, sw - bw - bleed), max(bleed, sh - bh - bleed))
}

/** How many times bigger the block could be and still fit the screen. */
fun gallerySpare(opt: GalleryOpt, layout: ArtLayout): Float {
    val sc = galleryScreen(opt)
    val w = sc.w.toFloat()
    val h = sc.h.toFloat()
    val b = layout.box
    val bleed = layout.bleed
    if (!sc.round) return min((w - 2 * bleed) / max(1, b.w), (0.93f * h - 2 * bleed) / max(1, b.h))
    var far = 0.0
    for (i in layout.items) {
        for (x in intArrayOf(i.x, i.x + i.w)) {
            for (y in intArrayOf(i.y, i.y + i.h)) {
                far = max(far, hypot((x - b.x - b.w / 2f).toDouble(), (y - b.y - b.h / 2f).toDouble()))
            }
        }
    }
    if (far <= 0.0) return 1f
    return ((0.97f * min(w, h)) / 2f / far).toFloat()
}

// ---------- drawing ----------

class Framing(val s: Float, val cx: Float, val cy: Float, val vw: Float, val vh: Float)

fun galleryFraming(opt: GalleryOpt, crop: Crop, photo: Bitmap): Framing {
    val sc = galleryScreen(opt)
    val s = max(sc.w.toFloat() / photo.width, sc.h.toFloat() / photo.height) * crop.zoom
    val vw = sc.w / s
    val vh = sc.h / s
    val cx = clampF(crop.x * photo.width, vw / 2, photo.width - vw / 2)
    val cy = clampF(crop.y * photo.height, vh / 2, photo.height - vh / 2)
    return Framing(s, cx, cy, vw, vh)
}

private fun drawPhotoBase(canvas: Canvas, opt: GalleryOpt, crop: Crop, photo: Bitmap?) {
    val sc = galleryScreen(opt)
    canvas.drawColor(android.graphics.Color.BLACK)
    if (photo == null) return
    val f = galleryFraming(opt, crop, photo)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    val sx = sc.w / f.vw
    val sy = sc.h / f.vh
    canvas.save()
    canvas.clipRect(0f, 0f, sc.w.toFloat(), sc.h.toFloat())
    canvas.translate(-(f.cx - f.vw / 2) * sx, -(f.cy - f.vh / 2) * sy)
    canvas.scale(sx, sy)
    canvas.drawBitmap(photo, 0f, 0f, paint)
    canvas.restore()
}

private fun drawBackdrop(canvas: Canvas, opt: GalleryOpt, crop: Crop, photo: Bitmap?, set: GallerySet?) {
    if (opt.backdrop == "none" || set == null) return
    val sc = galleryScreen(opt)
    val layout = arrangeGallery(set, opt)
    val box = layout.box
    val bleed = layout.bleed
    val k = galleryGrow(opt).toFloat()
    val s = opt.strength
    val feather = Math.round((if (opt.backdrop == "dim") 30f else 20f) * k)
    val x0 = max(0, box.x - bleed - feather)
    val y0 = max(0, box.y - bleed - feather)
    val x1 = min(sc.w, box.x + box.w + bleed + feather)
    val y1 = min(sc.h, box.y + box.h + bleed + feather)
    val pw = x1 - x0
    val ph = y1 - y0
    if (pw < 4 || ph < 4) return
    if (opt.backdrop == "dim") {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rx = pw / 2f
        val cover = min(1f, ((box.w / 2f + bleed) / rx) * 0.9f)
        val gradient = RadialGradient(
            0f, 0f, rx,
            intArrayOf(
                android.graphics.Color.argb((0.85f * s * 255).roundToInt().coerceIn(0, 255), 0, 0, 0),
                android.graphics.Color.argb((0.7f * s * 255).roundToInt().coerceIn(0, 255), 0, 0, 0),
                android.graphics.Color.argb(0, 0, 0, 0),
            ),
            floatArrayOf(0f, (cover * 0.7f).coerceIn(0f, 0.99f), 1f),
            Shader.TileMode.CLAMP,
        )
        paint.shader = gradient
        canvas.save()
        canvas.translate(x0 + rx, y0 + ph / 2f)
        canvas.scale(1f, ph / pw.toFloat())
        canvas.drawCircle(0f, 0f, rx, paint)
        canvas.restore()
        return
    }
    // blur: shrink the picture several times, stretch it back, darken a little, fade the edges
    val full = Bitmap.createBitmap(sc.w, sc.h, Bitmap.Config.ARGB_8888)
    drawPhotoBase(Canvas(full), opt, crop, photo)
    var from = full
    var sx = x0; var sy = y0; var sw = pw; var sh = ph
    var fw = pw; var fh = ph
    val steps = 2 + Math.round(2 * s)
    for (i in 0 until steps) {
        val tw = max(2, Math.round(fw / 2f))
        val th = max(2, Math.round(fh / 2f))
        val t = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        val tc = Canvas(t)
        tc.drawBitmap(from, Rect(sx, sy, sx + sw, sy + sh), Rect(0, 0, tw, th), Paint(Paint.FILTER_BITMAP_FLAG))
        from = t; fw = tw; fh = th; sx = 0; sy = 0; sw = tw; sh = th
    }
    val patch = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
    val pc = Canvas(patch)
    pc.save()
    pc.scale(pw / from.width.toFloat(), ph / from.height.toFloat())
    pc.drawBitmap(from, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
    pc.restore()
    pc.drawColor(android.graphics.Color.argb((0.25f * s * 255).roundToInt().coerceIn(0, 255), 0, 0, 0))
    val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    maskPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    val radius = max(pw, ph) / 2f
    maskPaint.shader = RadialGradient(
        pw / 2f, ph / 2f, radius,
        intArrayOf(android.graphics.Color.BLACK, android.graphics.Color.BLACK, android.graphics.Color.TRANSPARENT),
        floatArrayOf(0f, 0.72f, 1f), Shader.TileMode.CLAMP,
    )
    pc.drawRect(0f, 0f, pw.toFloat(), ph.toFloat(), maskPaint)
    canvas.drawBitmap(patch, x0.toFloat(), y0.toFloat(), Paint(Paint.FILTER_BITMAP_FLAG))
    full.recycle()
}

/** Matches compose() in gallery.js: drawPhoto or the stored background, then the lettering. */
fun drawGalleryPhoto(
    canvas: Canvas, opt: GalleryOpt, crop: Crop, photo: Bitmap?, set: GallerySet?, cache: BitmapCache,
    bg: Picture? = null, withBackdrop: Boolean = true,
) {
    val sc = galleryScreen(opt)
    canvas.drawColor(android.graphics.Color.BLACK)
    if (bg != null) {
        canvas.drawBitmap(cache.bitmap(bg), 0f, 0f, Paint())
    } else {
        drawPhotoBase(canvas, opt, crop, photo)
        if (withBackdrop) drawBackdrop(canvas, opt, crop, photo, set)
    }
    if (set != null) drawGalleryItems(canvas, arrangeGallery(set, opt), cache)
}

fun drawGalleryItems(canvas: Canvas, layout: ArtLayout, cache: BitmapCache) {
    val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    for (i in layout.items) {
        when (i.kind) {
            "image" -> {
                val im = i.list.firstOrNull() ?: continue
                canvas.drawBitmap(cache.bitmap(im.pic), (i.x - im.bleed).toFloat(), (i.y - im.bleed).toFloat(), paint)
            }
            "digit" -> {
                val idx = pictureNumber(i.source, GALLERY_PV)
                val im = i.list.getOrNull(idx) ?: i.list.firstOrNull() ?: continue
                canvas.drawBitmap(cache.bitmap(im.pic), (i.x - im.bleed).toFloat(), (i.y - im.bleed).toFloat(), paint)
            }
            "number" -> {
                val chars = sample(i.source, GALLERY_PV).replace(Regex("\\D"), "").take(GALLERY_PLACES[i.source] ?: 2)
                val cell = i.list.firstOrNull()?.pic?.w ?: continue
                var left = i.x + Math.round((i.w - chars.length * cell) / 2f)
                for (ch in chars) {
                    val g = i.list.getOrNull(ch - '0') ?: continue
                    canvas.drawBitmap(cache.bitmap(g.pic), left.toFloat(), i.y.toFloat(), paint)
                    left += cell
                }
            }
        }
    }
}
