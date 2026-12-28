package com.hwface.editor.core

// watch_face_config.xml for 466x466 faces. Port of the XML section of editor/core.js.

class XmlNode(val tag: String, val attrs: LinkedHashMap<String, String>, val children: MutableList<XmlNode>)

class XmlExtra(val resSecondary: String?, val lineCap: String?)

val XML_FONTS: Map<Int, Pair<Int, Int>> = mapOf(
    146 to (110 to 20), 149 to (110 to 26), 172 to (110 to 36), 173 to (110 to 38),
    134 to (100 to 20), 136 to (100 to 26), 174 to (100 to 36), 139 to (100 to 38),
)
val XML_LABELS: List<String> = listOf("background", "time", "date", "widget")

fun pictureFile(name: String): String = "A100_$name.png"

fun parseXml(text: String): XmlNode {
    val root = XmlNode("", LinkedHashMap(), ArrayList())
    val open = ArrayList<XmlNode>()
    open.add(root)
    val clean = Regex("<\\?[\\s\\S]*?\\?>|<!--[\\s\\S]*?-->").replace(text, "")
    val tagRe = Regex("<(/?)([\\w-]+)((?:\\s+[\\w-]+=\"[^\"]*\")*)\\s*(/?)>")
    val attrRe = Regex("([\\w-]+)=\"([^\"]*)\"")
    for (m in tagRe.findAll(clean)) {
        if (m.groupValues[1].isNotEmpty()) {
            check(open.size > 1, "damaged XML")
            open.removeAt(open.size - 1)
            continue
        }
        val attrs = LinkedHashMap<String, String>()
        for (a in attrRe.findAll(m.groupValues[3])) attrs[a.groupValues[1]] = a.groupValues[2]
        val node = XmlNode(m.groupValues[2], attrs, ArrayList())
        check(open.isNotEmpty(), "damaged XML")
        open[open.size - 1].children.add(node)
        if (m.groupValues[4].isEmpty()) open.add(node)
    }
    return root
}

/** Settings the binary does not store (track picture, line ends), remembered per picture. */
fun xmlExtras(root: XmlNode): Map<String, XmlExtra> {
    val extras = LinkedHashMap<String, XmlExtra>()
    fun scan(node: XmlNode) {
        val a = node.attrs
        val primary = a["res_primary"]
        if (primary != null) extras["${a["draw_type"]}:$primary"] = XmlExtra(a["res_secondary"], a["line_cap"])
        node.children.forEach { scan(it) }
    }
    scan(root)
    return extras
}

fun writeXml(layout: ByteArray, extras: Map<String, XmlExtra> = emptyMap()): String {
    fun names(buf: ByteArray, f: Int): String =
        allFields(buf, f).joinToString(",") { pictureFile(String(it.data ?: ByteArray(0), Charsets.UTF_8)) }
    fun pair(buf: ByteArray?): String = "${numberFieldInt(buf ?: ByteArray(0), 1)},${numberFieldInt(buf ?: ByteArray(0), 2)}"
    fun box(buf: ByteArray?): String {
        val b = buf ?: ByteArray(0)
        return "${numberFieldInt(b, 1)},${numberFieldInt(b, 2)},${numberFieldInt(b, 3)},${numberFieldInt(b, 4)}"
    }
    fun alignName(v: Int): String = listOf("left", "center", "right").getOrElse(v) { "left" }
    fun tag(name: String, attrs: Map<String, String?>, close: Boolean): String {
        val a = attrs.entries.filter { it.value != null }.joinToString(" ") { "${it.key}=\"${it.value}\"" }
        return "<$name $a${if (close) "/" else ""}>"
    }
    fun layerTag(buf: ByteArray, index: Int): String {
        val content = fields(buf).firstOrNull { it.w == 2 && it.f >= 3 } ?: error("empty layer")
        val f = content.f
        val b = content.data ?: ByteArray(0)
        val a = LinkedHashMap<String, String?>()
        a["index"] = index.toString()
        a["draw_type"] = ""
        a["ambient_mode"] = numberFieldInt(b, AMBIENT_FIELD[f] ?: 0).toString()
        when (f) {
            BODY["text"] -> {
                val c = subField(b, 2) ?: ByteArray(0)
                val font = XML_FONTS[numberFieldInt(b, 3)] ?: error("font ${numberFieldInt(b, 3)} has no XML name")
                val argb = listOf(4, 1, 2, 3).joinToString("") { k -> numberFieldInt(c, k).toString(16).padStart(2, '0') }.uppercase()
                a["draw_type"] = "text"
                a["text_color"] = "#$argb"
                a["text_font"] = font.first.toString()
                a["text_size"] = font.second.toString()
                a["text_align"] = alignName(numberFieldInt(b, 4))
                a["value_type"] = numberFieldInt(b, 5).toString()
                a["text_rect"] = box(subField(b, 1))
            }
            BODY["image"] -> {
                a["draw_type"] = "single_res"
                a["res_name"] = names(b, 1)
                a["res_position"] = pair(subField(b, 2))
            }
            BODY["digit"] -> {
                a["draw_type"] = "selected_res"
                a["value_type"] = numberFieldInt(b, 3).toString()
                a["res_name"] = names(b, 1)
                a["res_position"] = pair(subField(b, 2))
            }
            BODY["number"] -> {
                val spare = allFields(b, 2).map { pictureFile(String(it.data ?: ByteArray(0), Charsets.UTF_8)) }
                a["draw_type"] = "combined_res"
                a["res_align"] = alignName(numberFieldInt(b, 4))
                a["value_type"] = numberFieldInt(b, 5).toString()
                a["res_name"] = names(b, 1)
                a["res_invalid"] = if (spare.size > 1) spare[0] else null
                a["res_default"] = spare.lastOrNull()
                a["res_sign"] = stringField(b, 6).let { if (it.isEmpty()) "" else pictureFile(it) }
                a["res_position"] = pair(subField(b, 3))
            }
            BODY["hand"] -> {
                a["draw_type"] = "hand_res"
                a["value_type"] = numberFieldInt(b, 6).toString()
                a["res_left"] = names(b, 1)
                a["rotate_start_angel"] = numberFieldInt(b, 4).toString()
                a["rotate_end_angel"] = numberFieldInt(b, 5).toString()
                a["rotate_point_hand"] = pair(subField(b, 3))
                a["rotate_rect"] = box(subField(b, 2))
            }
            BODY["bar"], BODY["arc"] -> {
                val type = if (f == BODY["bar"]) "line_res" else "arc_res"
                val primary = names(b, 1)
                val more = extras["$type:$primary"]
                val lineCap = more?.lineCap ?: "square"
                val resSecondary = more?.resSecondary
                a["draw_type"] = type
                a["res_primary"] = primary
                if (resSecondary != null) a["res_secondary"] = resSecondary
                if (f == BODY["bar"]) {
                    a["value_type"] = numberFieldInt(b, 3).toString()
                    a["rect"] = box(subField(b, 2))
                    a["line_cap"] = lineCap
                } else {
                    a["radius"] = numberFieldInt(b, 4).toString()
                    a["line_width"] = numberFieldInt(b, 5).toString()
                    a["value_type"] = numberFieldInt(b, 8).toString()
                    a["version"] = "1"
                    a["rect"] = box(subField(b, 2))
                    a["center_point"] = pair(subField(b, 3))
                    a["start_angle"] = numberFieldInt(b, 6).toString()
                    a["end_angle"] = numberFieldInt(b, 7).toString()
                    a["line_cap"] = lineCap
                }
            }
            else -> error("an element type the editor cannot write as XML")
        }
        return tag("layer", a, true)
    }

    val lines = ArrayList<String>()
    lines.add("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
    lines.add("<watchface>")
    for (group in allFields(layout, 1)) {
        val g = group.data ?: ByteArray(0)
        val label = XML_LABELS.getOrNull(numberFieldInt(g, 1))
        check(label != null && allFields(g, 7).isEmpty() && numberFieldInt(g, 2) == 0, "selectable styles or complications cannot be written as XML")
        val preview = stringField(g, 4)
        lines.add("    " + tag("element", linkedMapOf("label" to label, "is_support_option" to "false", "res_preview" to if (preview.isEmpty()) "" else pictureFile(preview)), false))
        allFields(g, 5).forEachIndexed { i, l -> lines.add("        " + layerTag(l.data ?: ByteArray(0), i + 1)) }
        allFields(g, 8).forEachIndexed { i, c ->
            val cdata = c.data ?: ByteArray(0)
            val box5 = subField(cdata, 5)
            val previewName = stringField(cdata, 7)
            val dataType = allFields(cdata, 8).firstOrNull()?.v?.toString()
            lines.add(
                "        " + tag(
                    "container",
                    linkedMapOf(
                        "index" to (i + 1).toString(), "data_type" to dataType,
                        "res_preview" to if (previewName.isEmpty()) "" else pictureFile(previewName),
                        "rect" to box(box5), "is_support_option" to "false",
                    ), false
                )
            )
            allFields(cdata, 6).forEachIndexed { k, l -> lines.add("            " + layerTag(l.data ?: ByteArray(0), k + 1)) }
            lines.add("        </container>")
        }
        lines.add("    </element>")
    }
    return lines.joinToString("\n") + "\n</watchface>\n"
}

/** Where two XML layouts differ ("" when they mean the same). */
fun xmlDifference(a: XmlNode, b: XmlNode, where: String = "watchface"): String {
    if (a.tag != b.tag) return "$where: <${a.tag}> / <${b.tag}>"
    val keys = LinkedHashSet<String>().apply { addAll(a.attrs.keys); addAll(b.attrs.keys) }
    for (k in keys) {
        if (a.attrs[k] != b.attrs[k]) return "$where: $k=\"${a.attrs[k] ?: ""}\" would become \"${b.attrs[k] ?: ""}\""
    }
    if (a.children.size != b.children.size) return "$where: ${a.children.size} entries would become ${b.children.size}"
    for (i in a.children.indices) {
        val d = xmlDifference(a.children[i], b.children[i], "$where/${a.children[i].tag}${i + 1}")
        if (d.isNotEmpty()) return d
    }
    return ""
}
