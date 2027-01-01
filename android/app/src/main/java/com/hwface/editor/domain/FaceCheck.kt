package com.hwface.editor.domain

import com.hwface.editor.core.Element
import com.hwface.editor.core.Picture
import com.hwface.editor.core.Screen
import com.hwface.editor.core.packedSize
import com.hwface.editor.core.toRGBA
import com.hwface.editor.core.valueName
import kotlin.math.max

// Checks that follow Huawei Theme Studio and review rules. Pure Kotlin so the limits are unit tested.

enum class CheckLevel { Warning, Error }

data class CheckItem(val level: CheckLevel, val title: String, val detail: String)

data class FaceMetrics(
    val fileBytes: Int = 0,
    val payloadBytes: Int = 0,
    val aodLit: Float = 0f,
    val aodRegion: Float = 0f,
    val faceBright: Float = 0f,
    val coverBytes: Int = 0,
    val iconBytes: Int = 0,
    val aodPreviewBytes: Int = 0,
)

const val MAX_TITLE_LATIN = 19
const val MAX_TITLE_CJK = 7
const val BG_LIMIT_KB = 150
const val PREVIEW_LIMIT_KB = 200
const val MAX_AOD_LAYERS = 30
const val AOD_REGION_LIMIT = 60f
const val BRIGHT_LIMIT = 50f
const val MAX_CONTAINERS = 15
const val MAX_WIDGETS = 25
const val TITLE_FORBIDDEN = "'=#\"&/?\$^*:()\\<>,|%+"

private fun isCjk(c: Char): Boolean = c in '\u4e00'..'\u9fff' || c in '\u3400'..'\u4dbf'

/** What Huawei's review rules say about a face title. */
fun titleProblems(title: String): List<String> {
    val out = ArrayList<String>()
    val t = title.trim()
    if (t.isEmpty()) {
        out.add("The title is empty.")
        return out
    }
    val bad = t.toList().filter { TITLE_FORBIDDEN.contains(it) }.distinct()
    if (bad.isNotEmpty()) out.add("The title has characters Huawei does not allow: ${bad.joinToString(" ")}")
    if (t.any { isCjk(it) }) {
        if (t.length > MAX_TITLE_CJK) out.add("Chinese titles can have at most $MAX_TITLE_CJK characters (this has ${t.length}).")
    } else if (t.length > MAX_TITLE_LATIN) {
        out.add("English titles can have at most $MAX_TITLE_LATIN characters (this has ${t.length}).")
    }
    return out
}

/** Memory cost of one picture in KB: width x height x 4 / 1024. */
fun pictureMemoryKB(im: Picture): Int = (im.w.toLong() * im.h * 4 / 1024).toInt()

/**
 * Huawei's layer metadata byte model: framework 2092, text 144, image 196, selected image 268,
 * combination image 1252, each layer 256, normal container 268, image mapping 20 per picture.
 */
fun metaBytes(els: List<Element>, imageCount: Int): Int {
    var n = 2092
    for (e in els) {
        when (e.kind) {
            "widget" -> n += 268
            "text" -> n += 256 + 144
            "image" -> n += 256 + 196
            "digit" -> n += 256 + 268
            "number" -> n += 256 + 1252
            else -> n += 256
        }
    }
    return n + max(0, imageCount) * 20
}

private fun brightPercent(im: Picture): Float {
    if (im.w <= 0 || im.h <= 0) return 0f
    val rgba = toRGBA(im)
    var bright = 0
    var i = 0
    while (i < rgba.size) {
        val r = rgba[i].toInt() and 255
        val g = rgba[i + 1].toInt() and 255
        val b = rgba[i + 2].toInt() and 255
        val a = rgba[i + 3].toInt() and 255
        if (r > 168 && g > 168 && b > 128 && a > 168) bright++
        i += 4
    }
    return bright * 100f / (im.w * im.h)
}

private fun kb(bytes: Int): String = "%.1f KB".format(bytes / 1024.0)

/** Mistakes that stop a face from meeting Huawei's limits, and warnings from Huawei's review rules. */
fun checkFace(
    screen: Screen,
    title: String,
    els: List<Element>,
    images: List<Picture>,
    layout: ByteArray,
    metrics: FaceMetrics,
): List<CheckItem> {
    val out = ArrayList<CheckItem>()
    fun err(t: String, d: String) = out.add(CheckItem(CheckLevel.Error, t, d))
    fun warn(t: String, d: String) = out.add(CheckItem(CheckLevel.Warning, t, d))

    for (p in titleProblems(title)) err("Title", p)

    val layers = els.filter { it.kind != "widget" }
    if (screen.maxLayers > 0 && layers.size > screen.maxLayers) {
        err("Too many layers", "${screen.name} allows ${screen.maxLayers} layers; this face has ${layers.size}.")
    }

    if (screen.maxImageBytes > 0) {
        val limitKb = screen.maxImageBytes / 1024
        val big = images.filter { it.w > 1 || it.h > 1 }.filter { pictureMemoryKB(it) > limitKb }
            .sortedByDescending { pictureMemoryKB(it) }
        if (big.isNotEmpty()) {
            val names = images.indices.filter { images[it] in big }.take(3).joinToString(", ") { "picture ${it + 1}" }
            err("Picture too large", "One picture may use at most $limitKb KB of memory. $names are bigger (biggest ${pictureMemoryKB(big.first())} KB).")
        }
    }
    if (screen.maxCacheBytes > 0) {
        val total = images.filter { it.w > 1 || it.h > 1 }.sumOf { pictureMemoryKB(it).toLong() }.toInt()
        if (total > screen.maxCacheBytes / 1024) {
            err("Picture memory over the limit", "All pictures may use at most ${screen.maxCacheBytes / 1024} KB; this face uses $total KB.")
        }
    }
    if (screen.maxMetaBytes > 0) {
        val meta = metaBytes(els, images.size)
        if (meta > screen.maxMetaBytes) {
            err("Layout metadata over the limit", "The layout may use ${screen.maxMetaBytes} bytes; this face uses $meta bytes.")
        }
    }
    if (screen.maxFileBytes > 0 && metrics.fileBytes > screen.maxFileBytes) {
        err("File too large", "${screen.name} allows files up to ${kb(screen.maxFileBytes)}; this export is ${kb(metrics.fileBytes)}.")
    }
    if (screen.maxPayloadBytes > 0 && metrics.payloadBytes > screen.maxPayloadBytes) {
        err("Resources too large", "The pictures and layout may use ${kb(screen.maxPayloadBytes)}; this face uses ${kb(metrics.payloadBytes)}.")
    }

    val widgets = els.filter { it.kind == "widget" }
    if (widgets.size > MAX_WIDGETS) warn("Many widgets", "Some GT 1 watches stop working with more than $MAX_WIDGETS widgets; this face has ${widgets.size}.")
    if (widgets.size > MAX_CONTAINERS) warn("Many data containers", "Huawei tools allow about $MAX_CONTAINERS containers and custom widgets; this face has ${widgets.size}.")
    for (i in widgets.indices) {
        for (j in i + 1 until widgets.size) {
            val a = widgets[i]
            val b = widgets[j]
            if (a.w > 0 && a.h > 0 && b.w > 0 && b.h > 0 &&
                a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h
            ) {
                err("Containers overlap", "${a.name} and ${b.name} overlap. Tap areas for data containers must not overlap.")
            }
        }
    }

    val aod = els.filter { it.kind != "widget" && it.ambient >= 1 }
    if (aod.isNotEmpty()) {
        if (screen.aod == null) err("AOD not supported", "${screen.name} has no always-on display; remove the AOD layers or use another screen.")
        if (aod.size > MAX_AOD_LAYERS) err("Too many AOD layers", "The always-on screen allows $MAX_AOD_LAYERS layers; this face has ${aod.size}.")
        val timeSources = setOf(12, 13, 59, 60, 61, 62, 63, 64, 150, 151, 153)
        if (aod.none { it.kind != "image" && it.source in timeSources }) {
            err("AOD has no time", "Huawei requires the always-on screen to show the time.")
        }
        val disallowed = aod.filter {
            it.kind in setOf("text", "digit", "number", "bar", "arc", "hand") && it.source !in AOD_VALUES
        }.map { it.source }.distinct()
        if (disallowed.isNotEmpty()) {
            warn("AOD shows values Huawei does not allow", disallowed.joinToString(", ") { valueName(it) } + " should not be on the always-on screen.")
        }
        val limit = screen.aod?.limit ?: 20
        if (metrics.aodLit > limit) {
            err("AOD is too bright", "The always-on screen lights %.1f%% of the screen; the limit is %d%%.".format(metrics.aodLit, limit))
        }
        if (metrics.aodRegion > AOD_REGION_LIMIT) {
            warn("AOD has a dense area", "A 200 x 200 area of the always-on screen lights %.0f%% of its pixels; Huawei asks for at most %.0f%%.".format(metrics.aodRegion, AOD_REGION_LIMIT))
        }
    }

    val bgElement = els.firstOrNull { it.name == "Background" && it.image >= 0 }
    val bg = bgElement?.let { images.getOrNull(it.image) }
    val bright = if (bg != null) brightPercent(bg) else metrics.faceBright
    if (bright > BRIGHT_LIMIT) {
        err("Face is too bright", "%.0f%% of the pixels are too bright (R > 168, G > 168, B > 128, A > 168). Huawei blocks or flags faces above %.0f%%.".format(bright, BRIGHT_LIMIT))
    }
    if (bg != null && bg.w > 1 && bg.h > 1) {
        val bytes = packedSize(bg)
        if (bytes > BG_LIMIT_KB * 1024) {
            warn("Background is big", "Huawei's review asks for backgrounds up to $BG_LIMIT_KB KB; this background is ${kb(bytes)}.")
        }
    }
    val previews = listOf(
        "cover preview" to metrics.coverBytes,
        "icon preview" to metrics.iconBytes,
        "AOD preview" to metrics.aodPreviewBytes,
    ).filter { it.second > PREVIEW_LIMIT_KB * 1024 }
    if (previews.isNotEmpty()) {
        warn("Preview too large", previews.joinToString(", ") { "${it.first} ${kb(it.second)}" } + " (Huawei asks for at most $PREVIEW_LIMIT_KB KB).")
    }
    return out
}
