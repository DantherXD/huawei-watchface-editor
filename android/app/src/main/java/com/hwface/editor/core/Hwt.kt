package com.hwface.editor.core

// Whole .hwt handling: open, save and create a blank face. Port of the "whole .hwt" section of editor/core.js.

class XmlFace(val config: String, val extras: Map<String, XmlExtra>, val images: List<Picture>)

class OpenedFace(
    val entries: List<ZipFileEntry>,
    val inner: List<ZipFileEntry>?,
    val xmlFace: XmlFace?,
    val title: String,
    val originalBin: ByteArray,
    val screen: Screen,
    val layout: ByteArray,
    val preamble: ByteArray,
    val images: List<Picture>,
)

fun xmlEscape(s: String): String {
    val out = StringBuilder()
    for (c in s) {
        when (c) {
            '&' -> out.append("&#38;")
            '<' -> out.append("&#60;")
            '>' -> out.append("&#62;")
            '"' -> out.append("&#34;")
            '\'' -> out.append("&#39;")
            else -> out.append(c)
        }
    }
    return out.toString()
}

fun xmlUnescape(s: String): String {
    var r = Regex("&#(\\d+);").replace(s) { m -> m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: "" }
    r = r.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
    return r
}

fun retitle(xml: String, title: String): String =
    Regex("<(title|title-cn)>[\\s\\S]*?</\\1>").replace(xml) { m ->
        val tag = m.groupValues[1]
        "<$tag>${xmlEscape(title)}</$tag>"
    }

fun openHwt(u8: ByteArray): OpenedFace {
    val entries = readZip(u8)
    fun get(name: String): ByteArray? = entries.firstOrNull { it.name == name }?.data
    var bin = get("com.huawei.watchface")
    val xml = get("description.xml")
    check(bin != null && xml != null, "this zip is not a Huawei watchface (.hwt)")
    val text = String(xml!!, Charsets.UTF_8)
    val code = Regex("<screen>\\s*([^<\\s]+)\\s*</screen>").find(text)?.groupValues?.get(1) ?: ""
    var inner: List<ZipFileEntry>? = null
    var config: ZipFileEntry? = null
    val binBytes = bin!!
    if (binBytes.size >= 2 && binBytes[0] == 0x50.toByte() && binBytes[1] == 0x4B.toByte()) {
        inner = readZip(binBytes)
        config = inner.firstOrNull { it.name.endsWith("watch_face_config.xml") }
        bin = inner.firstOrNull { it.name == "watchface.bin" }?.data
        check(bin != null || config == null, "this face is XML only (${SCREENS[code]?.name ?: code.ifEmpty { "unknown screen" }}), which is not supported")
        check(bin != null, "watchface.bin is missing")
        check(config == null || inner.none { it.name == "aod.bin" }, "this face has a separate aod.bin, which is not supported")
    }
    val title = xmlUnescape(Regex("<title>([\\s\\S]*?)</title>").find(text)?.groupValues?.get(1) ?: "")
    val parsed = parseBin(bin!!)
    var screen: Screen = SCREENS[code] ?: run {
        val used = readElements(parsed.layout, parsed.images).filter { it.kind == "image" }.sortedByDescending { it.w.toLong() * it.h }.firstOrNull()
            ?: throw IllegalArgumentException("unknown screen type \"$code\"")
        Screen(code = code, w = used.w, h = used.h, name = code.ifEmpty { "Unknown screen" }, untested = true)
    }
    if (screen.code.isEmpty()) screen = screen.copy(code = code)
    var xmlFace: XmlFace? = null
    if (config != null) {
        val original = parseXml(String(config.data, Charsets.UTF_8))
        val extras = xmlExtras(original)
        val difference = xmlDifference(original, parseXml(writeXml(parsed.layout, extras)))
        check(difference.isEmpty(), "this face uses XML features the editor cannot write back ($difference)")
        xmlFace = XmlFace(config.name, extras, parsed.images)
    }
    return OpenedFace(entries, inner, xmlFace, title, bin, screen, parsed.layout, parsed.preamble, parsed.images)
}

/**
 * Build the .hwt for the edited layout/images. title is the face's name.
 * The binary layout and picture data are byte-identical to the web editor's output; the zip container is
 * written with java.util.zip.Deflater, so compressed streams can differ byte-wise but parse the same.
 */
fun saveHwt(
    face: OpenedFace,
    title: String,
    layout: ByteArray = face.layout,
    images: List<Picture> = face.images,
    previews: Map<String, ByteArray> = emptyMap(),
): ByteArray {
    val files = LinkedHashMap<String, ByteArray>()
    face.entries.forEach { files[it.name] = it.data }
    val changed = LinkedHashMap<String, ByteArray>()
    val bin = buildBin(layout, face.preamble, images)
    if (!sameBytes(bin, face.originalBin) || (face.xmlFace != null && title != face.title)) {
        if (face.inner != null) {
            val parts = LinkedHashMap<String, ByteArray>()
            face.inner.forEach { parts[it.name] = it.data }
            parts["watchface.bin"] = bin
            val xf = face.xmlFace
            if (xf != null) {
                val folder = xf.config.substring(0, xf.config.lastIndexOf('/') + 1)
                parts[xf.config] = writeXml(layout, xf.extras).toByteArray(Charsets.UTF_8)
                val info = "${folder}watch_face_info.xml"
                if (title != face.title && parts.containsKey(info)) {
                    parts[info] = retitle(String(parts[info]!!, Charsets.UTF_8), title).toByteArray(Charsets.UTF_8)
                }
                images.forEachIndexed { i, im ->
                    val name = "${folder}res/${pictureFile(imageName(i))}"
                    if (i >= xf.images.size || im !== xf.images[i] || !parts.containsKey(name)) {
                        parts[name] = png(im.w, im.h, toRGBA(im))
                    }
                }
            }
            changed["com.huawei.watchface"] = writeZip(parts.map { ZipFileEntry(it.key, it.value) })
        } else {
            changed["com.huawei.watchface"] = bin
        }
    }
    if (title != face.title) {
        changed["description.xml"] = retitle(String(files["description.xml"]!!, Charsets.UTF_8), title).toByteArray(Charsets.UTF_8)
    }
    val needs = face.screen.aod?.minor
    if (needs != null && readElements(layout, images, face.screen).any { it.ambient > 0 }) {
        // Theme Studio gives faces with an always-on screen a higher version number on some devices
        val xml = String(changed["description.xml"] ?: files["description.xml"]!!, Charsets.UTF_8)
        val raised = Regex("<version>\\s*(\\d+)\\.(\\d+)\\.(\\d+)\\s*</version>").replace(xml) { m ->
            val a = m.groupValues[1].toInt()
            val b = m.groupValues[2].toInt()
            val c = m.groupValues[3]
            if (a < 2 || (a == 2 && b < needs)) "<version>2.$needs.$c</version>" else m.value
        }
        if (raised != xml) changed["description.xml"] = raised.toByteArray(Charsets.UTF_8)
    }
    for ((name, data) in previews) changed[name] = data
    if (files.containsKey("hashCode")) {
        var hashes = String(files["hashCode"]!!, Charsets.UTF_8)
        for ((name, data) in changed) {
            val old = files[name] ?: continue
            hashes = hashes.replace(sha256Hex(old), sha256Hex(data))
        }
        changed["hashCode"] = hashes.toByteArray(Charsets.UTF_8)
    }
    val added = changed.keys.filter { !files.containsKey(it) }
    return writeZip(
        face.entries.map { ZipFileEntry(it.name, changed[it.name] ?: it.data) } + added.map { ZipFileEntry(it, changed[it]!!) }
    )
}

/** A black face with nothing on it, as a starting point without any template. */
fun newFace(title: String = "My face", code: String = "HWHD07"): OpenedFace {
    val screen = SCREENS[code]
    check(screen != null && !screen.xml && !screen.untested, "new faces cannot be made for this screen yet: open an existing face as a template")
    val fmt = if (screen!!.rgb565) RGB565 else ARGB8888
    fun black(w: Int, h: Int): Picture {
        val raw = ByteArray(paddedSize(fmt, w, h))
        if (fmt == ARGB8888) {
            var i = 3
            while (i < raw.size) {
                raw[i] = 255.toByte()
                i += 4
            }
        }
        return Picture(fmt, w, h, raw)
    }
    val base = pbMessage(
        pbBlob(2, title.toByteArray(Charsets.UTF_8)),
        pbBlob(3, title.toByteArray(Charsets.UTF_8)),
    )
    val added = addLayer(base, 0, LayerSpec(kind = "image", image = 1, x = 0, y = 0))
    val images = listOf(black(screen.thumb[0], screen.thumb[1]), black(screen.w, screen.h))
    val bin = buildBin(added.layout, byteArrayOf(85, 85, 85, 85, 1, 0, 0, 1), images)
    val t = xmlEscape(title)
    val xml = ("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<HwTheme>\n  <title>$t</title>\n  <title-cn>$t</title-cn>\n" +
        "  <author>me</author>\n  <designer>me</designer>\n  <screen>$code</screen>\n  <version>${screen.version}</version>\n" +
        "  <font>Default</font>\n</HwTheme>\n").toByteArray(Charsets.UTF_8)
    val hashes = (sha256Hex(xml) + "," + sha256Hex(bin)).toByteArray(Charsets.UTF_8)
    return openHwt(
        writeZip(
            listOf(
                ZipFileEntry("description.xml", xml),
                ZipFileEntry("com.huawei.watchface", bin),
                ZipFileEntry("hashCode", hashes),
            )
        )
    )
}
