package com.hwface.editor.core

import java.io.ByteArrayOutputStream

// Reading, creating and removing layout elements. Port of the "elements" and "creating and removing
// elements" sections of editor/core.js. Field names follow Huawei's template_watch2.proto.

val DRAW: Map<String, Int> = mapOf("text" to 0, "image" to 1, "digit" to 2, "number" to 3, "hand" to 5, "bar" to 6, "arc" to 7)
val BODY: Map<String, Int> = mapOf("text" to 3, "image" to 4, "digit" to 5, "number" to 6, "hand" to 8, "bar" to 9, "arc" to 10)
val KIND_BY_BODY: Map<Int, String> = BODY.entries.associate { (k, v) -> v to k }
val AMBIENT_FIELD: Map<Int, Int> = mapOf(3 to 7, 4 to 5, 5 to 6, 6 to 13, 7 to 4, 8 to 9, 9 to 6, 10 to 12, 11 to 9, 12 to 13, 13 to 13)

fun imageIndex(name: String): Int {
    val m = Regex("^\\s*([+-]?\\d+)").find(name) ?: return -1
    return (m.groupValues[1].toIntOrNull() ?: 0) - 1
}

fun imageName(index: Int): String = (index + 1).toString().padStart(3, '0')

fun anchorFor(align: Int, w: Int, h: Int): Pt = if (align == 1) Pt(w / 2, h / 2) else Pt(0, 0)

/**
 * One layout element as the editor sees it. x/y are always the box's top-left corner (a centred number's
 * stored point is converted on read and on write).
 */
class Element(
    val id: String,
    val parent: String?,
    val path: List<PKey>,
    val bodyPath: List<PKey>,
    val ambient: Int,
    val ambientPath: Path,
    val kind: String,
    var name: String,
    var x: Int = 0,
    var y: Int = 0,
    var w: Int = 0,
    var h: Int = 0,
    val xPath: Path? = null,
    val yPath: Path? = null,
    val wPath: Path? = null,
    val hPath: Path? = null,
    val image: Int = -1,
    val digits: List<Int> = emptyList(),
    val defaults: List<Int> = emptyList(),
    val source: Int = 0,
    val sourcePath: Path? = null,
    val font: Int = 0,
    val fontPath: Path? = null,
    val align: Int = 0,
    val alignPath: Path? = null,
    val color: IntArray? = null,
    val colorPaths: List<Path> = emptyList(),
    val pivot: Pt? = null,
    val pivotPaths: Pair<Path, Path>? = null,
    val from: Int = 0,
    val fromPath: Path? = null,
    val to: Int = 0,
    val toPath: Path? = null,
    val radius: Int = 0,
    val radiusPath: Path? = null,
    val lineWidth: Int = 0,
    val lineWidthPath: Path? = null,
    val centre: Pt? = null,
    val centrePath: Path? = null,
    val places: Int = 0,
    val anchor: Pt = Pt(0, 0),
    val linked: List<LinkedPoint> = emptyList(),
    val preview: Int? = null,
    val tapApp: Int? = null,
) {
    val placed: Boolean get() = xPath != null
    /** True when the layer actually stores an ambient field (a 0 that was left out stays left out). */
    var hasAmbient: Boolean = false
}

class LinkedPoint(val x: Path, val y: Path, val dx: Int, val dy: Int)

data class LayerSpec(
    val kind: String,
    val x: Int,
    val y: Int,
    val w: Int = 0,
    val h: Int = 0,
    val ambient: Int? = null,
    val source: Int = 0,
    val color: List<Int>? = null,
    val font: Int = 0,
    val align: Int = 0,
    val image: Int = 0,
    val digits: List<Int> = emptyList(),
    val defaults: List<Int> = emptyList(),
    val pivot: Pt = Pt(0, 0),
    val centre: Pt = Pt(0, 0),
    val radius: Int = 0,
    val lineWidth: Int = 0,
    val from: Int = 0,
    val to: Int = 0,
)

/** Turn an element back into the description makeLayer takes (used by duplicate and bring-to-front). */
fun specOf(e: Element): LayerSpec = LayerSpec(
    kind = e.kind, x = e.x, y = e.y, w = e.w, h = e.h, ambient = if (e.hasAmbient) e.ambient else null, source = e.source,
    color = e.color?.toList(), font = e.font, align = e.align, image = e.image, digits = e.digits,
    defaults = e.defaults, pivot = e.pivot ?: Pt(0, 0), centre = e.centre ?: Pt(0, 0),
    radius = e.radius, lineWidth = e.lineWidth, from = e.from, to = e.to,
)

private class Buf {
    val out = ByteArrayOutputStream()
    fun write(b: ByteArray) = out.write(b)
    fun bytes(parts: List<ByteArray>): ByteArray = concatBytes(parts)
}

fun readElements(layout: ByteArray, images: List<Picture>, screen: Screen = SCREENS["HWHD07"]!!): List<Element> {
    val els = ArrayList<Element>()
    fun rectPaths(base: List<PKey>, size: Boolean): List<Path> {
        val r = arrayListOf(Path(base, 1), Path(base, 2))
        if (size) {
            r.add(Path(base, 3))
            r.add(Path(base, 4))
        }
        return r
    }
    fun readRect(buf: ByteArray?, size: Boolean): Rect {
        val b = buf ?: ByteArray(0)
        return Rect(numberFieldInt(b, 1), numberFieldInt(b, 2), if (size) numberFieldInt(b, 3) else 0, if (size) numberFieldInt(b, 4) else 0)
    }
    fun sizeOf(index: Int): Pt {
        val im = images.getOrNull(index) ?: return Pt(1, 1)
        return Pt(im.w, im.h)
    }

    fun readLayer(layer: ByteArray, path: List<PKey>, id: String, parent: String?) {
        val content = fields(layer).firstOrNull { it.w == 2 && it.f >= 3 } ?: return
        val f = content.f
        val body = content.data ?: ByteArray(0)
        val base = path + PKey(f, 0)
        val af = AMBIENT_FIELD[f] ?: 0
        val commonAmbient = numberFieldInt(body, af)
        val commonAmbientPath = Path(base, af)
        fun names(): List<Int> = allFields(body, 1).map { imageIndex(String(it.data ?: ByteArray(0), Charsets.UTF_8)) }
        fun src(field: Int): Pair<Int, Path> = numberFieldInt(body, field) to Path(base, field)

        fun push(e: Element) {
            els.add(
                Element(
                    id = e.id, parent = e.parent, path = e.path, bodyPath = e.bodyPath, ambient = e.ambient,
                    ambientPath = e.ambientPath, kind = e.kind, name = e.name, x = e.x, y = e.y, w = e.w, h = e.h,
                    xPath = e.xPath, yPath = e.yPath, wPath = e.wPath, hPath = e.hPath, image = e.image, digits = e.digits,
                    defaults = e.defaults, source = e.source, sourcePath = e.sourcePath, font = e.font, fontPath = e.fontPath,
                    align = e.align, alignPath = e.alignPath, color = e.color, colorPaths = e.colorPaths, pivot = e.pivot,
                    pivotPaths = e.pivotPaths, from = e.from, fromPath = e.fromPath, to = e.to, toPath = e.toPath,
                    radius = e.radius, radiusPath = e.radiusPath, lineWidth = e.lineWidth, lineWidthPath = e.lineWidthPath,
                    centre = e.centre, centrePath = e.centrePath, places = e.places, anchor = e.anchor, linked = e.linked,
                    preview = e.preview, tapApp = e.tapApp,
                )
            )
        }

        val kind = KIND_BY_BODY[f]
        val sub1 = subField(body, 1)
        val sub2 = subField(body, 2)
        val sub3 = subField(body, 3)
        val el: Element = when {
            f == BODY["text"] && sub1 != null -> {
                val color = sub2
                val rect = readRect(sub1, true)
                val paths = rectPaths(base + PKey(1, 0), true)
                val s = src(5)
                val source = s.first
                Element(
                    id = id, parent = parent, path = path, bodyPath = base, ambient = commonAmbient, ambientPath = commonAmbientPath,
                    kind = "text", name = valueName(source) + " text", x = rect.x, y = rect.y, w = rect.w, h = rect.h,
                    xPath = paths[0], yPath = paths[1], wPath = paths[2], hPath = paths[3],
                    source = source, sourcePath = s.second, font = numberFieldInt(body, 3), fontPath = Path(base, 3),
                    align = numberFieldInt(body, 4), alignPath = Path(base, 4),
                    color = if (color != null) IntArray(4) { numberFieldInt(color, it + 1) } else null,
                    colorPaths = (1..4).map { Path(base + PKey(2, 0), it) },
                )
            }
            f == BODY["image"] && sub2 != null -> {
                val img = imageIndex(stringField(body, 1))
                val rect = readRect(sub2, false)
                val paths = rectPaths(base + PKey(2, 0), false)
                val sz = sizeOf(img)
                Element(
                    id = id, parent = parent, path = path, bodyPath = base, ambient = commonAmbient, ambientPath = commonAmbientPath,
                    kind = "image", name = if (sz.x == screen.w && sz.y == screen.h) "Background" else "Picture " + stringField(body, 1),
                    x = rect.x, y = rect.y, w = sz.x, h = sz.y, xPath = paths[0], yPath = paths[1], image = img,
                )
            }
            f == BODY["digit"] && sub2 != null -> {
                val digits = names()
                val img = digits.firstOrNull() ?: -1
                val rect = readRect(sub2, false)
                val paths = rectPaths(base + PKey(2, 0), false)
                val sz = sizeOf(img)
                val s = src(3)
                Element(
                    id = id, parent = parent, path = path, bodyPath = base, ambient = commonAmbient, ambientPath = commonAmbientPath,
                    kind = "digit", name = valueName(s.first), x = rect.x, y = rect.y, w = sz.x, h = sz.y,
                    xPath = paths[0], yPath = paths[1], image = img, digits = digits, source = s.first, sourcePath = s.second,
                )
            }
            f == BODY["number"] && sub3 != null -> {
                val digits = names()
                val img = digits.firstOrNull() ?: -1
                val rect = readRect(sub3, false)
                val paths = rectPaths(base + PKey(3, 0), false)
                val sz = sizeOf(img)
                val s = src(5)
                val align = numberFieldInt(body, 4)
                val places = mapOf(0 to 5, 1 to 4, 2 to 3, 9 to 3)[s.first] ?: 2
                val w = sz.x * places
                val h = sz.y
                val anchor = anchorFor(align, w, h)
                Element(
                    id = id, parent = parent, path = path, bodyPath = base, ambient = commonAmbient, ambientPath = commonAmbientPath,
                    kind = "number", name = valueName(s.first) + " number", x = rect.x - anchor.x, y = rect.y - anchor.y,
                    w = w, h = h, xPath = paths[0], yPath = paths[1], image = img, digits = digits, source = s.first,
                    sourcePath = s.second, align = align, alignPath = Path(base, 4), anchor = anchor, places = places,
                    defaults = allFields(body, 2).map { imageIndex(String(it.data ?: ByteArray(0), Charsets.UTF_8)) },
                )
            }
            f == BODY["bar"] && sub2 != null -> {
                val img = imageIndex(stringField(body, 1))
                val rect = readRect(sub2, true)
                val paths = rectPaths(base + PKey(2, 0), false)
                val s = src(3)
                Element(
                    id = id, parent = parent, path = path, bodyPath = base, ambient = commonAmbient, ambientPath = commonAmbientPath,
                    kind = "bar", name = valueName(s.first) + " bar", x = rect.x, y = rect.y, w = rect.w, h = rect.h,
                    xPath = paths[0], yPath = paths[1], image = img, source = s.first, sourcePath = s.second,
                )
            }
            f == BODY["hand"] && sub2 != null -> {
                val img = imageIndex(stringField(body, 1))
                val rect = readRect(sub2, true)
                val paths = rectPaths(base + PKey(2, 0), false)
                val pivotBuf = sub3
                val pivot = if (pivotBuf != null) readRect(pivotBuf, false) else Rect(0, 0, 0, 0)
                val pp = rectPaths(base + PKey(3, 0), false)
                val s = src(6)
                val fromV = numberFieldInt(body, 4)
                val toV = numberFieldInt(body, 5)
                val nm = if (s.first in 150..154) valueName(s.first).replace("progress", "hand") else valueName(s.first) + " hand"
                Element(
                    id = id, parent = parent, path = path, bodyPath = base, ambient = commonAmbient, ambientPath = commonAmbientPath,
                    kind = "hand", name = nm, x = rect.x, y = rect.y, w = rect.w, h = rect.h,
                    xPath = paths[0], yPath = paths[1], image = img, source = s.first,
                    sourcePath = s.second, pivot = Pt(pivot.x, pivot.y), pivotPaths = pp[0] to pp[1],
                    from = fromV, fromPath = Path(base, 4), to = toV, toPath = Path(base, 5),
                )
            }
            f == BODY["arc"] && sub2 != null -> {
                val img = imageIndex(stringField(body, 1))
                val rect = readRect(sub2, true)
                val paths = rectPaths(base + PKey(2, 0), false)
                val centreBuf = sub3
                val c = if (centreBuf != null) readRect(centreBuf, false) else Rect(0, 0, 0, 0)
                val cp = rectPaths(base + PKey(3, 0), false)
                val s = src(8)
                val fromV = numberFieldInt(body, 6)
                val toV = numberFieldInt(body, 7)
                Element(
                    id = id, parent = parent, path = path, bodyPath = base, ambient = commonAmbient, ambientPath = commonAmbientPath,
                    kind = "arc", name = valueName(s.first).replace(" progress", "") + " arc", x = rect.x, y = rect.y, w = rect.w, h = rect.h,
                    xPath = paths[0], yPath = paths[1], image = img, source = s.first,
                    sourcePath = s.second, centre = Pt(c.x, c.y), centrePath = if (centreBuf != null) cp[0] else null,
                    radius = numberFieldInt(body, 4), radiusPath = Path(base, 4),
                    lineWidth = numberFieldInt(body, 5), lineWidthPath = Path(base, 5),
                    from = fromV, fromPath = Path(base, 6), to = toV, toPath = Path(base, 7),
                    linked = if (centreBuf != null) listOf(LinkedPoint(cp[0], cp[1], c.x - rect.x, c.y - rect.y)) else emptyList(),
                )
            }
            else -> Element(
                id = id, parent = parent, path = path, bodyPath = base, ambient = commonAmbient, ambientPath = commonAmbientPath,
                kind = "other", name = "Other element (kept as it is)",
            )
        }
        el.hasAmbient = allFields(body, af).isNotEmpty()
        els.add(el)
    }

    allFields(layout, 1).forEachIndexed { gi, group ->
        val g = group.data ?: ByteArray(0)
        allFields(g, 5).forEachIndexed { li, e ->
            readLayer(e.data ?: ByteArray(0), listOf(PKey(1, gi), PKey(5, li)), "g$gi.l$li", null)
        }
        val options = allFields(g, 7)
        if (options.isNotEmpty()) {
            val wanted = numberFieldInt(g, 3)
            var oi = options.indexOfFirst { numberFieldInt(it.data ?: ByteArray(0), 1) == wanted }
            if (oi < 0) oi = 0
            allFields(options[oi].data ?: ByteArray(0), 2).forEachIndexed { li, e ->
                readLayer(e.data ?: ByteArray(0), listOf(PKey(1, gi), PKey(7, oi), PKey(2, li)), "g$gi.o$oi.l$li", null)
            }
        }
        allFields(g, 8).forEachIndexed { ci, c ->
            val cdata = c.data ?: ByteArray(0)
            val box = subField(cdata, 5) ?: return@forEachIndexed
            val id = "g$gi.c$ci"
            val wpath = listOf(PKey(1, gi), PKey(8, ci))
            val rect = readRect(box, true)
            val paths = rectPaths(wpath + PKey(5, 0), true)
            val previewName = stringField(cdata, 7)
            val tap = allFields(cdata, 8).firstOrNull()?.v?.toInt()
            els.add(
                Element(
                    id = id, parent = null, path = wpath, bodyPath = emptyList(), ambient = 0, ambientPath = Path(emptyList(), 0),
                    kind = "widget", name = "Widget ${ci + 1}", x = rect.x, y = rect.y, w = rect.w, h = rect.h,
                    xPath = paths[0], yPath = paths[1], wPath = paths[2], hPath = paths[3],
                    preview = if (previewName.isNotEmpty()) imageIndex(previewName) else null, tapApp = tap,
                )
            )
            allFields(cdata, 6).forEachIndexed { li, e ->
                readLayer(e.data ?: ByteArray(0), wpath + PKey(6, li), "$id.l$li", id)
            }
            val barOf = mapOf(157 to 2, 161 to 0, 163 to 9)
            val kids = els.filter { it.parent == id }
            val main = kids.firstOrNull { (it.kind == "text" || it.kind == "number") && VALUES.containsKey(it.source) }
                ?: kids.firstOrNull { barOf.containsKey(it.source) }
            if (main != null) {
                for (i in els.indices) if (els[i].id == id) els[i].name = valueName(barOf[main.source] ?: main.source) + " widget"
            }
        }
    }
    return els
}

// ---------- creating and removing elements ----------

fun pbInt(f: Int, v: Int): ByteArray = concatBytes(writeVarint(f * 8L), writeVarint(v.toLong()))

fun pbBlob(f: Int, d: ByteArray): ByteArray = concatBytes(writeVarint(f * 8L + 2), writeVarint(d.size.toLong()), d)

fun pbMessage(vararg parts: ByteArray?): ByteArray = concatBytes(parts.filterNotNull())

fun pbPoint(p: Pt): ByteArray = pbMessage(pbInt(1, p.x), pbInt(2, p.y))
fun pbRect(r: Rect): ByteArray = pbMessage(pbInt(1, r.x), pbInt(2, r.y), pbInt(3, r.w), pbInt(4, r.h))
fun pbImageRef(f: Int, index: Int): ByteArray = pbBlob(f, imageName(index).toByteArray(Charsets.UTF_8))

fun storedPoint(s: LayerSpec): Pt {
    check(s.align != 1 || (s.w > 0 && s.h > 0), "a centred number needs the size of its box")
    val a = anchorFor(s.align, s.w, s.h)
    return Pt(s.x + a.x, s.y + a.y)
}

fun makeLayer(index: Int, s: LayerSpec): ByteArray {
    fun ambient(f: Int): ByteArray? = if (s.ambient != null) pbInt(f, s.ambient) else null
    val body: ByteArray = when (s.kind) {
        "text" -> pbMessage(
            pbBlob(1, pbRect(Rect(s.x, s.y, s.w, s.h))),
            pbBlob(2, pbMessage(*(s.color ?: listOf(255, 255, 255, 255)).mapIndexed { i, c -> pbInt(i + 1, c) }.toTypedArray())),
            pbInt(3, s.font), pbInt(4, s.align), pbInt(5, s.source), ambient(7),
        )
        "image" -> pbMessage(pbImageRef(1, s.image), pbBlob(2, pbPoint(Pt(s.x, s.y))), ambient(5))
        "digit" -> pbMessage(
            *s.digits.map { pbImageRef(1, it) }.toTypedArray(),
            pbBlob(2, pbPoint(Pt(s.x, s.y))), pbInt(3, s.source), ambient(6),
        )
        "number" -> pbMessage(
            *s.digits.map { pbImageRef(1, it) }.toTypedArray(),
            *s.defaults.map { pbImageRef(2, it) }.toTypedArray(),
            pbBlob(3, pbPoint(storedPoint(s))), pbInt(4, s.align), pbInt(5, s.source), pbBlob(6, ByteArray(0)), ambient(13),
        )
        "bar" -> pbMessage(pbImageRef(1, s.image), pbBlob(2, pbRect(Rect(s.x, s.y, s.w, s.h))), pbInt(3, s.source), ambient(6))
        "hand" -> pbMessage(
            pbImageRef(1, s.image), pbBlob(2, pbRect(Rect(s.x, s.y, s.w, s.h))), pbBlob(3, pbPoint(s.pivot)),
            pbInt(4, s.from), pbInt(5, s.to), pbInt(6, s.source), ambient(9),
        )
        "arc" -> pbMessage(
            pbImageRef(1, s.image), pbBlob(2, pbRect(Rect(s.x, s.y, s.w, s.h))), pbBlob(3, pbPoint(s.centre)),
            pbInt(4, s.radius), pbInt(5, s.lineWidth), pbInt(6, s.from), pbInt(7, s.to), pbInt(8, s.source), ambient(12),
        )
        else -> throw IllegalArgumentException("unknown element kind ${s.kind}")
    }
    return pbMessage(pbInt(1, index), pbInt(2, DRAW[s.kind] ?: error("unknown element kind")), pbBlob(BODY[s.kind]!!, body))
}

data class WidgetSpec(val rect: Rect, val layers: List<LayerSpec>, val preview: Int?, val tapApp: Int?)

fun makeContainer(index: Int, w: WidgetSpec): ByteArray = pbMessage(
    pbInt(1, index), pbInt(2, 0), pbBlob(5, pbRect(w.rect)),
    *w.layers.mapIndexed { i, s -> pbBlob(6, makeLayer(i, s)) }.toTypedArray(),
    w.preview?.let { pbImageRef(7, it) },
    w.tapApp?.let { pbInt(8, it) },
)

/** Append to the element group with this label (0 background, 1 time, 2 date, 3 widget), creating it if needed. */
fun addToGroup(layout: ByteArray, label: Int, field: Int, build: (Int) -> ByteArray): AddResult {
    val top = fields(layout)
    val groups = top.filter { it.f == 1 }
    var gi = groups.indexOfFirst { numberFieldInt(it.data ?: ByteArray(0), 1) == label }
    val parts = top.map { it.raw }.toMutableList()
    val data: ByteArray
    val count: Int
    if (gi < 0) {
        data = if (label == 3) pbMessage(pbInt(1, label), pbInt(2, 0), pbBlob(4, ByteArray(0)))
        else pbMessage(pbInt(1, label), pbInt(2, 0), pbInt(3, 0), pbBlob(4, ByteArray(0)))
        count = 0
        gi = if (label == 0) 0 else groups.size
        val where = if (label == 0 || groups.isEmpty()) 0 else top.indexOf(groups.last()) + 1
        parts.add(where, pbBlob(1, concatBytes(data, pbBlob(field, build(0)))))
    } else {
        data = groups[gi].data ?: ByteArray(0)
        count = allFields(data, field).size
        parts[top.indexOf(groups[gi])] = pbBlob(1, concatBytes(data, pbBlob(field, build(count))))
    }
    return AddResult(concatBytes(parts), "g$gi.${if (field == 8) "c" else "l"}$count")
}

fun addLayer(layout: ByteArray, label: Int, spec: LayerSpec): AddResult = addToGroup(layout, label, 5) { i -> makeLayer(i, spec) }

fun addWidget(layout: ByteArray, widget: WidgetSpec): AddResult = addToGroup(layout, 3, 8) { i -> makeContainer(i, widget) }

/** Move an element's top-left corner (and anything stored relative to the screen that belongs to it). */
fun moveTo(layoutIn: ByteArray, el: Element, x: Int, y: Int): ByteArray {
    var layout = layoutIn
    val a = el.anchor
    layout = patch(patch(layout, el.xPath!!, x + a.x), el.yPath!!, y + a.y)
    for (l in el.linked) layout = patch(patch(layout, l.x, x + l.dx), l.y, y + l.dy)
    return layout
}

/** Remove one element; empty widgets and groups go with it, and the remaining ones are renumbered. */
fun removeAt(buf: ByteArray, path: List<PKey>): ByteArray {
    val first = path[0]
    val rest = path.drop(1)
    val list = fields(buf)
    val targetIdx = list.withIndex().filter { it.value.f == first.f }.getOrNull(first.nth)?.index
        ?: throw IllegalArgumentException("element not found")
    val target = list[targetIdx]
    var replacement: ByteArray? = null
    if (rest.isNotEmpty()) {
        val inner = removeAt(target.data ?: ByteArray(0), rest)
        val empty = (first.f == 8 && allFields(inner, 6).isEmpty()) ||
            (first.f == 1 && allFields(inner, 5).isEmpty() && allFields(inner, 8).isEmpty())
        if (!empty) replacement = pbBlob(first.f, inner)
    }
    val out = ByteArrayOutputStream()
    var seen = 0
    list.forEachIndexed { idx, x ->
        if (idx == targetIdx) {
            if (replacement != null) seen++
            if (replacement != null) out.write(replacement!!)
            return@forEachIndexed
        }
        if (x.f != first.f) {
            out.write(x.raw)
            return@forEachIndexed
        }
        val index = seen++
        if (replacement == null && first.f != 1) {
            out.write(pbBlob(first.f, patch(x.data ?: ByteArray(0), Path(emptyList(), 1), index)))
        } else {
            out.write(x.raw)
        }
    }
    return out.toByteArray()
}

/** Point a digit or number element at a different list of pictures. */
fun setPictures(buf: ByteArray, path: List<PKey>, indexes: List<Int>): ByteArray {
    val list = fields(buf)
    if (path.isEmpty()) {
        return concatBytes(indexes.map { pbImageRef(1, it) } + list.filter { it.f != 1 }.map { it.raw })
    }
    val step = path[0]
    val rest = path.drop(1)
    val target = list.withIndex().filter { it.value.f == step.f }.getOrNull(step.nth)?.value
        ?: throw IllegalArgumentException("element not found")
    return concatBytes(list.map { x -> if (x === target) pbBlob(step.f, setPictures(x.data ?: ByteArray(0), rest, indexes)) else x.raw })
}

/**
 * Replaces the first field [field] blob in the message at [path] with [blob].
 * Used to point an image element at a different picture after the picture is copied.
 */
fun replaceBlob(buf: ByteArray, path: List<PKey>, field: Int, blob: ByteArray): ByteArray {
    val list = fields(buf)
    if (path.isEmpty()) {
        var replaced = false
        val parts = list.map { x ->
            if (!replaced && x.f == field) {
                replaced = true
                blob
            } else x.raw
        }
        return concatBytes(if (replaced) parts else parts + blob)
    }
    val step = path[0]
    val rest = path.drop(1)
    val target = list.withIndex().filter { it.value.f == step.f }.getOrNull(step.nth)?.value
        ?: throw IllegalArgumentException("element not found")
    return concatBytes(list.map { x -> if (x === target) pbBlob(step.f, replaceBlob(x.data ?: ByteArray(0), rest, field, blob)) else x.raw })
}

/** Every picture the layout mentions: a text field of exactly three digits is a picture name. */
fun references(layout: ByteArray): Set<Int> {
    val found = HashSet<Int>()
    fun scan(u8: ByteArray) {
        val list = try {
            fields(u8)
        } catch (e: Exception) {
            return
        }
        for (x in list) {
            if (x.w != 2) continue
            val d = x.data ?: continue
            if (d.size == 3 && d.all { it.toInt() in 48..57 }) {
                found.add(imageIndex(String(d, Charsets.US_ASCII)))
            } else {
                scan(d)
            }
        }
    }
    scan(layout)
    return found
}

/** Pictures nothing uses any more become 1x1, so numbering stays and the file stays small. */
fun compact(images: List<Picture>, layout: ByteArray, originalLayout: ByteArray, originalImageCount: Int): List<Picture> {
    val used = references(layout)
    val before = references(originalLayout)
    return images.mapIndexed { i, im ->
        val keep = i == 0 || used.contains(i) || (i < originalImageCount && !before.contains(i))
        if (keep || (im.w == 1 && im.h == 1)) im else blankImage()
    }
}
