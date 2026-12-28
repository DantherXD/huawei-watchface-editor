package com.hwface.editor.ui.gallery

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hwface.editor.core.ARGB8888
import com.hwface.editor.core.Picture
import com.hwface.editor.core.RGB565
import com.hwface.editor.core.Rect as FaceRect
import com.hwface.editor.core.WidgetSpec
import com.hwface.editor.core.addLayer
import com.hwface.editor.core.addWidget
import com.hwface.editor.core.fewColours
import com.hwface.editor.core.flatten
import com.hwface.editor.core.fromRGBA
import com.hwface.editor.core.newFace
import com.hwface.editor.core.packedSize
import com.hwface.editor.domain.WEEK
import com.hwface.editor.domain.clampF
import com.hwface.editor.domain.clampInt
import com.hwface.editor.render.BitmapCache
import com.hwface.editor.render.DefaultFonts
import com.hwface.editor.render.FontResolver
import com.hwface.editor.render.GlyphStyle
import com.hwface.editor.render.ShadowSpec
import com.hwface.editor.render.drawTextPictures
import com.hwface.editor.render.parseColor
import com.hwface.editor.render.shadowFor
import com.hwface.editor.render.shadowReach
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class GalleryUi(
    val opt: GalleryOpt = GalleryOpt(),
    val hasPhoto: Boolean = false,
    val photoVersion: Int = 0,
    val name: String = "My photo",
    val artReady: Boolean = false,
    val largest: Float = 1f,
    val currentSize: Float = 1f,
    val tiles: Map<String, TileData> = emptyMap(),
    val bytesText: String = "",
    val chosenKb: Int? = null,
    val compareFull: ImageBitmap? = null,
    val compareKept: ImageBitmap? = null,
    val blankPreview: Boolean = false,
    val building: Boolean = false,
)

data class FaceBuild(val opened: com.hwface.editor.core.OpenedFace, val name: String, val layout: ByteArray, val images: List<Picture>)

private class DerivedResult(
    val tiles: Map<String, TileData>,
    val faces: Map<String, Bitmap>,
    val full: Bitmap?,
    val chosenKb: Int?,
)

/** State and logic for the "Gallery face" flow: a photo with a clock, date and one widget on top. */
class GalleryViewModel(application: Application) : AndroidViewModel(application) {
    private val cache = BitmapCache()
    var ui by mutableStateOf(GalleryUi())
        private set
    var crop by mutableStateOf(Crop())
        private set
    var photo by mutableStateOf<Bitmap?>(null)
        private set
    var artVersion by mutableStateOf(0)
        private set
    var snack by mutableStateOf<String?>(null)

    private var art: GallerySet? = null
    private var photoNumber = 0
    private val bgCache = HashMap<String, Picture>()
    private var cacheKey = ""
    private var rebuildJob: Job? = null
    private var derivedJob: Job? = null

    val fontNames = mutableStateListOf("sans-serif", "serif", "monospace", "cursive", "system-ui")
    val customFonts = HashMap<String, Typeface>()
    val fontResolver: FontResolver = object : FontResolver {
        override fun typeface(family: String, bold: Boolean): Typeface {
            val tf = customFonts[family]
            if (tf != null) return if (bold) Typeface.create(tf, Typeface.BOLD) else tf
            return DefaultFonts.typeface(family, bold)
        }
    }

    init {
        scheduleRebuild(0)
    }

    fun arrangeNow(): ArtLayout? = art?.let { arrangeGallery(it, ui.opt) }

    /** Draws the face into a native canvas already translated and scaled for [x]/[y] face pixel [z]. */
    fun drawPreview(native: android.graphics.Canvas, ox: Float, oy: Float, z: Float) {
        artVersion // read the state so Compose redraws when the art changes
        native.save()
        native.translate(ox, oy)
        native.scale(z, z)
        val p = photo
        if (p == null) {
            native.drawColor(Color.rgb(14, 16, 24))
            val cell = 24f
            val paint = Paint().apply { color = Color.rgb(22, 25, 36) }
            val sc = galleryScreen(ui.opt)
            var yy = 0f
            var row = 0
            while (yy < sc.h) {
                var xx = 0f
                var col = 0
                while (xx < sc.w) {
                    if ((row + col) % 2 == 0) native.drawRect(xx, yy, xx + cell, yy + cell, paint)
                    xx += cell
                    col++
                }
                yy += cell
                row++
            }
        } else {
            drawGalleryPhoto(native, ui.opt, crop, p, art, cache)
        }
        native.restore()
    }

    // ---------- photo ----------

    fun setPhoto(bytes: ByteArray, fileName: String) {
        viewModelScope.launch {
            try {
                val bmp = withContext(Dispatchers.IO) { decodePhoto(bytes) }
                photo = bmp
                photoNumber++
                crop = Crop()
                val nm = fileName.replace(Regex("\\.[^.]+$"), "").take(30).ifEmpty { "My photo" }
                ui = ui.copy(hasPhoto = true, photoVersion = ui.photoVersion + 1, name = nm)
                invalidateBg()
                scheduleDerived(0)
            } catch (e: Exception) {
                snack = "Could not read that picture. Use a JPG or PNG."
            }
        }
    }

    private fun decodePhoto(bytes: ByteArray): Bitmap {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) error("not a picture")
        var sample = 1
        while (max(opts.outWidth, opts.outHeight) / sample > 2048) sample *= 2
        val o2 = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o2) ?: error("not a picture")
    }

    // ---------- options ----------

    private fun styleOf(opt: GalleryOpt): GlyphStyle = GlyphStyle(
        font = opt.font, weight = opt.weight, color = opt.color, transparent = true, bg = "#000000",
        shadow = opt.shadow, shadowColor = "#000000", w = 1, h = 1,
    )

    fun updateOpt(newOpt: GalleryOpt) {
        val old = ui.opt
        val artChanged = old.font != newOpt.font || old.weight != newOpt.weight || old.color != newOpt.color || old.date != newOpt.date ||
            old.stacked != newOpt.stacked || old.widget != newOpt.widget || old.shadow != newOpt.shadow || old.code != newOpt.code
        if (newOpt.size != old.size) {
            setSize(newOpt.size)
            return
        }
        val clampedSize = clampF(newOpt.size, GALLERY_SMALLEST, max(GALLERY_SMALLEST, ui.largest))
        ui = ui.copy(opt = newOpt.copy(size = clampedSize))
        invalidateBg()
        if (artChanged) scheduleRebuild(0) else scheduleDerived(200)
    }

    fun setSize(size: Float) {
        val s = clampF(size, GALLERY_SMALLEST, max(GALLERY_SMALLEST, ui.largest))
        ui = ui.copy(opt = ui.opt.copy(size = s), currentSize = s)
        invalidateBg()
        scheduleRebuild(70)
    }

    fun setBlankPreview(on: Boolean) {
        ui = ui.copy(blankPreview = on)
        invalidateBg()
        scheduleDerived(80)
    }

    fun setName(name: String) {
        ui = ui.copy(name = name.take(40))
    }

    private fun invalidateBg() {
        cacheKey = ""
    }

    // ---------- lettering ----------

    private fun measureBox(opt: GalleryOpt, labels: List<String>, maxW: Float, maxH: Float): Pair<Int, Float> {
        val style = styleOf(opt)
        val tf = fontResolver.typeface(style.font, style.weight >= 600)
        val m = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 100f; typeface = tf }
        val fm = m.fontMetrics
        val up = -fm.ascent
        val down = fm.descent
        val wide = labels.maxOf { m.measureText(it) }
        val k = min(maxW / max(1f, wide), maxH / max(1f, up + down))
        return (ceil(wide * k).toInt() + 2) to k
    }

    private fun lettering(opt: GalleryOpt, labels: List<String>, maxW: Float, maxH: Float, align: Int?, slim: Boolean = false): List<GlyphPic> {
        val style = styleOf(opt)
        val shadow: ShadowSpec? = if (slim) {
            if (opt.shadow == "none") null else ShadowSpec(0f, 1f, 1f, 0.85f)
        } else shadowFor(opt.shadow, maxH.toInt())
        val bleed = shadowReach(shadow)
        val (innerW, k) = measureBox(opt, labels, maxW, maxH)
        val innerH = ceil((measureBoxUpDown(opt) * k)).toInt() + 2
        val pics = drawTextPictures(labels, style, fontResolver, max(1, innerW), max(1, innerH), align, bleed, slim, shadow, Color.BLACK)
        return pics.map { GlyphPic(it, bleed) }
    }

    private fun measureBoxUpDown(opt: GalleryOpt): Float {
        val style = styleOf(opt)
        val tf = fontResolver.typeface(style.font, style.weight >= 600)
        val m = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 100f; typeface = tf }
        val fm = m.fontMetrics
        return -fm.ascent + fm.descent
    }

    /** Cut a colon to its dots and put them at the middle of the digits' height. */
    private fun narrow(im: GlyphPic, margin: Int): GlyphPic {
        val pic = im.pic
        val px = com.hwface.editor.core.toRGBA(pic)
        val b = im.bleed
        var x0 = pic.w
        var x1 = -1
        var y0 = pic.h
        var y1 = -1
        for (y in 0 until pic.h) for (x in 0 until pic.w) {
            if ((px[(y * pic.w + x) * 4 + 3].toInt() and 255) > 120) {
                x0 = min(x0, x); x1 = max(x1, x); y0 = min(y0, y); y1 = max(y1, y)
            }
        }
        if (x1 < 0) return im
        val innerH = pic.h - 2 * b
        val w = x1 - x0 + 1 + 2 * margin + 2 * b
        val cut = ByteArray(w * pic.h * 4)
        val top = Math.round((innerH - (y1 - y0 + 1)) / 2.0).toInt()
        for (sy in max(0, y0 - b)..min(pic.h - 1, y1 + b)) {
            for (sx in max(0, x0 - b)..min(pic.w - 1, x1 + b)) {
                val dx = sx - x0 + margin + b
                val dy = sy - y0 + top + b
                if (dx < 0 || dx >= w || dy < 0 || dy >= pic.h) continue
                System.arraycopy(px, (sy * pic.w + sx) * 4, cut, (dy * w + dx) * 4, 4)
            }
        }
        return GlyphPic(fromRGBA(ARGB8888, w, pic.h, cut, false), b)
    }

    private fun quantize(rgba: ByteArray): ByteArray {
        val out = rgba.copyOf()
        val levels = 7
        var i = 0
        while (i < out.size) {
            if ((out[i + 3].toInt() and 255) != 0) {
                for (c in 0..3) {
                    val v = out[i + c].toInt() and 255
                    out[i + c] = (Math.round((v * levels) / 255.0) * (255.0 / levels)).toInt().coerceIn(0, 255).toByte()
                }
            }
            i += 4
        }
        return out
    }

    private fun icon(opt: GalleryOpt, value: Int, d: Int): GlyphPic {
        val shadow = shadowFor(opt.shadow, d)
        val bleed = shadowReach(shadow)
        val shape = Bitmap.createBitmap(max(1, d), max(1, d), Bitmap.Config.ARGB_8888)
        val c = Canvas(shape)
        c.scale(d / 24f, d / 24f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = parseColor(opt.color); style = Paint.Style.FILL }
        val stroke = Paint(paint).apply { style = Paint.Style.STROKE; strokeWidth = 2f }
        when (value) {
            9 -> {
                c.drawRect(2f, 7f, 19f, 17f, stroke)
                c.drawRect(20f, 10f, 23f, 14f, paint)
                c.drawRect(4.5f, 9.5f, 13.5f, 14.5f, paint)
            }
            2 -> {
                val p = Path()
                p.moveTo(12f, 21f)
                p.cubicTo(-4f, 11f, 4f, -1f, 12f, 7f)
                p.cubicTo(20f, -1f, 28f, 11f, 12f, 21f)
                c.drawPath(p, paint)
            }
            0 -> {
                for ((x, y) in listOf(7.5f to 9f, 16.5f to 6f)) {
                    c.drawOval(RectF(x - 3.2f, y - 5.5f, x + 3.2f, y + 5.5f), paint)
                    c.drawCircle(x, y + 9f, 2.4f, paint)
                }
            }
            else -> {
                val p = Path()
                p.moveTo(13f, 1f)
                p.cubicTo(14f, 8f, 21f, 9f, 20f, 16f)
                p.cubicTo(19f, 25f, 5f, 25f, 4f, 16f)
                p.cubicTo(4f, 11f, 8f, 10f, 9f, 6f)
                p.cubicTo(11f, 8f, 11f, 10f, 12f, 11f)
                p.cubicTo(14f, 8f, 14f, 5f, 13f, 1f)
                c.drawPath(p, paint)
            }
        }
        val out = Bitmap.createBitmap(max(1, d + 2 * bleed), max(1, d + 2 * bleed), Bitmap.Config.ARGB_8888)
        val oc = Canvas(out)
        if (shadow != null) {
            val sp = Paint(Paint.FILTER_BITMAP_FLAG)
            sp.alpha = Color.alpha(Color.BLACK)
            val alphaPaint = Paint(sp).apply { alpha = (shadow.opacity * 255).roundToInt().coerceIn(0, 255) }
            if (shadow.blur > 0.5f) alphaPaint.maskFilter = BlurMaskFilter(shadow.blur, BlurMaskFilter.Blur.NORMAL)
            // draw the shape as a black silhouette: use its alpha through a colour filter
            alphaPaint.colorFilter = android.graphics.PorterDuffColorFilter(Color.BLACK, android.graphics.PorterDuff.Mode.SRC_IN)
            oc.drawBitmap(shape, (bleed + shadow.dx), (bleed + shadow.dy), alphaPaint)
        }
        oc.drawBitmap(shape, bleed.toFloat(), bleed.toFloat(), Paint(Paint.FILTER_BITMAP_FLAG))
        val px = IntArray(out.width * out.height)
        out.getPixels(px, 0, out.width, 0, 0, out.width, out.height)
        val rgba = argbToRgba(px)
        val fin = if (shadow != null) quantize(rgba) else rgba
        return GlyphPic(fromRGBA(ARGB8888, out.width, out.height, fin, false), bleed)
    }

    private fun pictures(opt: GalleryOpt, k: Float): GallerySet {
        fun size(n: Float): Int = max(1, Math.round(n * k).toInt())
        val digits = "0123456789".map { it.toString() }
        val clock = lettering(opt, digits + ":", size(36f).toFloat(), size(60f).toFloat(), null)
        val widgetValue = opt.widget.toIntOrNull() ?: 0
        var week: List<GlyphPic>? = null
        var tens: List<GlyphPic>? = null
        var ones: List<GlyphPic>? = null
        if (opt.date) {
            week = lettering(opt, WEEK, size(50f).toFloat(), size(18f).toFloat(), 2)
            val wk = week.first()
            val dateH = max(1, wk.pic.h - 2 * wk.bleed - 2)
            tens = lettering(opt, digits, size(40f).toFloat(), dateH.toFloat(), 2).take(4)
            ones = lettering(opt, digits, size(40f).toFloat(), dateH.toFloat(), 0)
        }
        var number: List<GlyphPic>? = null
        var icon: GlyphPic? = null
        if (opt.widget.isNotEmpty()) {
            number = lettering(opt, digits, size(17f).toFloat(), size(24f).toFloat(), null, slim = true)
            icon = icon(opt, widgetValue, size(22f))
        }
        return GallerySet(k, opt.stacked, widgetValue, clock.take(10), narrow(clock[10], size(2f)), week, tens, ones, number, icon)
    }

    private fun fitted(opt: GalleryOpt): GallerySet {
        val grow = galleryGrow(opt).toFloat()
        var set = pictures(opt, grow * opt.size)
        for (i in 0 until 4) {
            val sp = gallerySpare(opt, arrangeGallery(set, opt))
            if (sp >= 1f) break
            set = pictures(opt, set.k * sp * 0.995f)
        }
        set.largest = clampF(set.k * gallerySpare(opt, arrangeGallery(set, opt)) / grow, GALLERY_SMALLEST, 3f)
        return set
    }

    // ---------- scheduling ----------

    private fun scheduleRebuild(waitMs: Long) {
        rebuildJob?.cancel()
        val opt = ui.opt
        rebuildJob = viewModelScope.launch {
            if (waitMs > 0) delay(waitMs)
            ui = ui.copy(building = true)
            try {
                val next = withContext(Dispatchers.Default) { fitted(opt) }
                art = next
                artVersion++
                val size = min(ui.opt.size, next.largest)
                ui = ui.copy(artReady = true, largest = next.largest, currentSize = size, building = false, opt = ui.opt.copy(size = size))
            } catch (e: Exception) {
                ui = ui.copy(building = false)
                snack = "Could not draw the lettering: ${e.message}"
            }
            scheduleDerived(0)
        }
    }

    private fun scheduleDerived(waitMs: Long) {
        derivedJob?.cancel()
        derivedJob = viewModelScope.launch {
            if (waitMs > 0) delay(waitMs)
            derive()
        }
    }

    private fun photoKey(opt: GalleryOpt, c: Crop, set: GallerySet): String {
        val backdrop = if (opt.backdrop != "none") {
            val l = arrangeGallery(set, opt)
            "${l.box.x}.${l.box.y}.${l.box.w}.${l.box.h}.${l.bleed}"
        } else ""
        return "$photoNumber|${opt.code}|${c.zoom}|${c.x}|${c.y}|${opt.backdrop}|${opt.strength}|$backdrop"
    }

    private fun background(opt: GalleryOpt, c: Crop, p: Bitmap, set: GallerySet, q: String): Picture {
        val sc = galleryScreen(opt)
        val w = sc.w
        val h = sc.h
        val qual = QUALITY[q] ?: QUALITY["balanced"]!!
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        drawGalleryPhoto(Canvas(bmp), opt, c, p, set, cache)
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        val rgba = argbToRgba(px)
        val out = if (qual.colours > 0) fewColours(rgba, w, h, qual.colours, qual.passes)
        else flatten(rgba, w, h, qual.flat, if (sc.rgb565) 2 else 1)
        return fromRGBA(if (sc.rgb565) RGB565 else ARGB8888, w, h, out, qual.dither)
    }

    private fun composeBitmap(opt: GalleryOpt, c: Crop, p: Bitmap, set: GallerySet, bg: Picture?): Bitmap {
        val sc = galleryScreen(opt)
        val bmp = Bitmap.createBitmap(sc.w, sc.h, Bitmap.Config.ARGB_8888)
        drawGalleryPhoto(Canvas(bmp), opt, c, p, set, cache, bg = bg, withBackdrop = bg == null)
        return bmp
    }

    private fun previewBytes(opt: GalleryOpt, face: Bitmap, blank: Boolean): Int {
        val sc = galleryScreen(opt)
        val tw = max(1, sc.thumb.getOrElse(0) { sc.w })
        val th = max(1, sc.thumb.getOrElse(1) { sc.h })
        val small = Bitmap.createScaledBitmap(face, tw, th, true)
        val px = IntArray(tw * th)
        small.getPixels(px, 0, tw, 0, 0, tw, th)
        val rgba = argbToRgba(px)
        val fmt = if (sc.rgb565) RGB565 else ARGB8888
        val packed = if (blank) {
            val black = ByteArray(tw * th * 4)
            for (i in 0 until tw * th) black[i * 4 + 3] = 255.toByte()
            fromRGBA(fmt, tw, th, black, false)
        } else {
            fromRGBA(fmt, tw, th, flatten(rgba, tw, th, 14f, if (sc.rgb565) 2 else 1), false)
        }
        return packedSize(packed)
    }

    private fun letteringBytes(set: GallerySet): Int {
        val seen = java.util.IdentityHashMap<Picture, Boolean>()
        fun add(list: List<GlyphPic>?) { list?.forEach { seen[it.pic] = true } }
        add(set.time); seen[set.colon.pic] = true; add(set.week); add(set.tens); add(set.ones); add(set.number)
        set.icon?.let { seen[it.pic] = true }
        return seen.keys.sumOf { packedSize(it) }
    }

    private suspend fun derive() {
        val opt = ui.opt
        val c = crop
        val p = photo
        val set = art ?: return
        if (p == null) {
            ui = ui.copy(tiles = emptyMap(), bytesText = "", chosenKb = null, compareFull = null, compareKept = null)
            return
        }
        val key = photoKey(opt, c, set)
        if (key != cacheKey) {
            cacheKey = key
            bgCache.clear()
        }
        val sc = galleryScreen(opt)
        val order = listOf(opt.quality) + QUALITY.keys.filter { it != opt.quality }
        val blank = ui.blankPreview
        val result = withContext(Dispatchers.Default) {
            val letteringSize = letteringBytes(set)
            val faceBitmaps = HashMap<String, Bitmap>()
            val tileOut = LinkedHashMap<String, TileData>()
            var chosenKb: Int? = null
            for (q in order) {
                val bg = bgCache[q] ?: background(opt, c, p, set, q).also { bgCache[q] = it }
                val face = composeBitmap(opt, c, p, set, bg)
                faceBitmaps[q] = face
                val kb = (1200 + packedSize(bg) + previewBytes(opt, face, blank) + letteringSize) / 1024
                if (q == opt.quality) chosenKb = kb
                val tw = 132f
                val th = 132f * sc.h / sc.w
                val tile = Bitmap.createScaledBitmap(face, max(8, Math.round(tw)), max(8, Math.round(th)), true)
                tileOut[q] = TileData(tile.asImageBitmap(), kb)
            }
            val full = composeBitmap(opt, c, p, set, null)
            DerivedResult(tileOut, faceBitmaps, full, chosenKb)
        }
        ui = ui.copy(
            tiles = result.tiles, chosenKb = result.chosenKb,
            bytesText = if (result.chosenKb != null) "About ${result.chosenKb} KB goes to the watch." else "",
            compareFull = result.full?.asImageBitmap(), compareKept = result.faces[opt.quality]?.asImageBitmap(),
            blankPreview = blank,
        )
    }

    // ---------- crop and layout gestures ----------

    private fun keepCrop(cxIn: Float, cyIn: Float) {
        val p = photo ?: return
        val tmp = crop.copy(x = cxIn / p.width, y = cyIn / p.height)
        val f = galleryFraming(ui.opt, tmp, p)
        crop = crop.copy(x = f.cx / p.width, y = f.cy / p.height)
        onCropChanged()
    }

    private fun onCropChanged() {
        invalidateBg()
        scheduleDerived(160)
    }

    fun panPhoto(dx: Float, dy: Float) {
        val p = photo ?: return
        val f = galleryFraming(ui.opt, crop, p)
        keepCrop(f.cx - dx / f.s, f.cy - dy / f.s)
    }

    fun zoomPhotoTo(zoomIn: Float, x: Float? = null, y: Float? = null) {
        val p = photo ?: return
        val sc = galleryScreen(ui.opt)
        val px = x ?: sc.w / 2f
        val py = y ?: sc.h / 2f
        val a = galleryFraming(ui.opt, crop, p)
        val ix = a.cx + (px - sc.w / 2f) / a.s
        val iy = a.cy + (py - sc.h / 2f) / a.s
        val nz = clampF(zoomIn, 1f, 5f)
        val b = galleryFraming(ui.opt, crop.copy(zoom = nz), p)
        val curX = b.cx + (px - sc.w / 2f) / b.s
        val curY = b.cy + (py - sc.h / 2f) / b.s
        crop = crop.copy(zoom = nz)
        keepCrop(crop.x * p.width + (ix - curX), crop.y * p.height + (iy - curY))
    }

    fun slidePhoto(fx: Float?, fy: Float?) {
        val p = photo ?: return
        val f = galleryFraming(ui.opt, crop, p)
        val cx = if (fx == null) f.cx else f.vw / 2 + fx * (p.width - f.vw)
        val cy = if (fy == null) f.cy else f.vh / 2 + fy * (p.height - f.vh)
        keepCrop(cx, cy)
    }

    /** Photo pan sliders: 0..1 across the free range, 0.5 when there is none. */
    fun photoSliders(): Pair<Float, Float> {
        val p = photo ?: return 0.5f to 0.5f
        val f = galleryFraming(ui.opt, crop, p)
        val across = p.width - f.vw
        val down = p.height - f.vh
        val sx = if (across > 0.5f) ((f.cx - f.vw / 2) / across).coerceIn(0f, 1f) else 0.5f
        val sy = if (down > 0.5f) ((f.cy - f.vh / 2) / down).coerceIn(0f, 1f) else 0.5f
        return sx to sy
    }

    private fun moveBlockWith(base: GalleryOpt, x: Float, y: Float) {
        val set = art ?: return
        val sc = galleryScreen(base)
        val a = arrangeGallery(set, base)
        var nx = clampF(x, a.bleed.toFloat(), a.freeX.toFloat())
        var ny = clampF(y, a.bleed.toFloat(), a.freeY.toFloat())
        if (kotlin.math.abs(nx + a.box.w / 2f - sc.w / 2f) < 4f) nx = sc.w / 2f - a.box.w / 2f
        ui = ui.copy(opt = base.copy(place = "", cx = (nx + a.box.w / 2f) / sc.w, cy = (ny + a.box.h / 2f) / sc.h))
        invalidateBg()
        scheduleDerived(180)
    }

    fun moveBlock(x: Float, y: Float) = moveBlockWith(ui.opt, x, y)

    fun slideX(x: Float) {
        val set = art ?: return
        val sc = galleryScreen(ui.opt)
        val a = arrangeGallery(set, ui.opt)
        val base = if (ui.opt.place.isNotEmpty()) ui.opt.copy(cy = (a.box.y + a.box.h / 2f) / sc.h) else ui.opt
        moveBlockWith(base, x, a.box.y.toFloat())
    }

    fun nudge(dx: Float, dy: Float) {
        val a = arrangeNow() ?: return
        moveBlock(a.box.x + dx, a.box.y + dy)
    }

    fun setPlace(place: String) {
        ui = ui.copy(opt = ui.opt.copy(place = place))
        invalidateBg()
        scheduleDerived(120)
    }

    // ---------- fonts ----------

    fun loadFontFile(name: String, bytes: ByteArray): Boolean {
        return try {
            val safe = name.replace(Regex("\\.[^.]+$"), "").replace(Regex("[\"\\\\]"), "")
            val target = File(getApplication<Application>().cacheDir, "fonts").apply { mkdirs() }
            val file = File(target, safe + ".ttf")
            file.writeBytes(bytes)
            // Typeface.createFromFile works with any readable file path
            val tf = Typeface.createFromFile(file)
            customFonts[safe] = tf
            if (!fontNames.contains(safe)) fontNames.add(safe)
            true
        } catch (e: Exception) {
            snack = "Could not load that font: ${e.message}"
            false
        }
    }

    // ---------- building the face ----------

    suspend fun buildFace(): FaceBuild? {
        val p = photo ?: run { snack = "Choose a picture first."; return null }
        val set = art ?: return null
        val opt = ui.opt
        val c = crop
        val name = ui.name.trim().ifEmpty { "My photo" }
        val blankPreviewNow = ui.blankPreview
        return withContext(Dispatchers.Default) {
            val opened = newFace(name, opt.code)
            val sc = opened.screen
            val images = opened.images.toMutableList()
            val bgPic = bgCache[opt.quality] ?: background(opt, c, p, set, opt.quality)
            images[1] = bgPic
            val numbers = java.util.IdentityHashMap<Picture, Int>()
            fun ref(im: Picture): Int {
                numbers[im]?.let { return it }
                images.add(im)
                val idx = images.size - 1
                numbers[im] = idx
                return idx
            }
            val ambient: Int? = if (sc.aod != null) 0 else null
            val layout = arrangeGallery(set, opt)
            fun spec(i: ArtItem): com.hwface.editor.core.LayerSpec {
                val x = i.x - i.bleed
                val y = i.y - i.bleed
                return when (i.kind) {
                    "image" -> com.hwface.editor.core.LayerSpec(kind = "image", x = x, y = y, ambient = ambient, image = ref(i.list.first().pic))
                    "digit" -> com.hwface.editor.core.LayerSpec(
                        kind = "digit", x = x, y = y, ambient = ambient, source = i.source, digits = i.list.map { ref(it.pic) },
                    )
                    else -> {
                        val cw = i.list.first().pic.w
                        val ch = i.list.first().pic.h
                        val none = ref(Picture(ARGB8888, cw, ch, ByteArray(cw * ch * 4)))
                        com.hwface.editor.core.LayerSpec(
                            kind = "number", x = x, y = y, ambient = ambient, source = i.source,
                            digits = i.list.map { ref(it.pic) }, defaults = listOf(none, none), align = 1, w = i.w, h = i.h,
                        )
                    }
                }
            }
            var lay = opened.layout
            for (i in layout.items.filter { !it.widget }) {
                val label = if (i.source == 52 || i.source >= 70) 2 else 1
                lay = addLayer(lay, label, spec(i)).layout
            }
            val inWidget = layout.items.filter { it.widget }
            if (inWidget.isNotEmpty()) {
                val x = inWidget.minOf { it.x }
                val y = inWidget.minOf { it.y }
                val rect = FaceRect(x, y, inWidget.maxOf { it.x + it.w } - x, inWidget.maxOf { it.y + it.h } - y)
                val blank = ref(Picture(ARGB8888, rect.w, rect.h, ByteArray(rect.w * rect.h * 4)))
                lay = addWidget(
                    lay,
                    WidgetSpec(rect, inWidget.map { spec(it) }, blank, GALLERY_TAP[opt.widget.toIntOrNull() ?: 0]),
                ).layout
            }
            FaceBuild(opened, name, lay, images.toList())
        }
    }
}

fun argbToRgba(px: IntArray): ByteArray {
    val rgba = ByteArray(px.size * 4)
    for (i in px.indices) {
        val p = px[i]
        rgba[i * 4] = ((p shr 16) and 255).toByte()
        rgba[i * 4 + 1] = ((p shr 8) and 255).toByte()
        rgba[i * 4 + 2] = (p and 255).toByte()
        rgba[i * 4 + 3] = ((p ushr 24) and 255).toByte()
    }
    return rgba
}
