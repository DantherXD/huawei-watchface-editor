package com.hwface.editor.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.zip.CRC32
import java.util.zip.Inflater

/**
 * Format tests against reference files made by the web editor's core.js (android/scripts/make-ref.js).
 * If these pass, the Kotlin code reads and writes the same bytes as the JavaScript code.
 */
class CoreTest {
    private fun res(name: String): ByteArray = javaClass.getResourceAsStream("/ref/$name")!!.use { it.readBytes() }

    private fun entriesData(face: OpenedFace): Map<String, ByteArray> = face.entries.associate { it.name to it.data }

    private fun entriesData(zip: ByteArray): Map<String, ByteArray> = readZip(zip).associate { it.name to it.data }

    private fun nodeAt(buf: ByteArray, path: List<PKey>): ByteArray {
        var cur = buf
        for (p in path) cur = allFields(cur, p.f)[p.nth].data!!
        return cur
    }

    @Test
    fun blankFaceOpensAndRebuildsIdentical() {
        val face = openHwt(res("blank.hwt"))
        assertEquals("Blank", face.title)
        assertEquals("HWHD07", face.screen.code)
        assertEquals(194, face.screen.w)
        assertEquals(368, face.screen.h)
        assertEquals(2, face.images.size)
        assertArrayEquals(face.originalBin, buildBin(face.layout, face.preamble, face.images))
        val saved = openHwt(saveHwt(face, face.title))
        val before = entriesData(face)
        val after = entriesData(saved)
        assertEquals(before.keys, after.keys)
        for (k in before.keys) assertArrayEquals(k, before[k], after[k])
    }

    @Test
    fun newFaceMatchesJavaScript() {
        val js = openHwt(res("blank.hwt"))
        val mine = newFace("Blank", "HWHD07")
        assertArrayEquals(js.originalBin, buildBin(mine.layout, mine.preamble, mine.images))
        assertEquals(listOf("Background"), readElements(mine.layout, mine.images).map { it.name })
        val jsXml = String(js.entries.first { it.name == "description.xml" }.data, Charsets.UTF_8)
        val myXml = String(mine.entries.first { it.name == "description.xml" }.data, Charsets.UTF_8)
        assertEquals(jsXml, myXml)
    }

    @Test
    fun unicodeTitleSurvives() {
        val title = "标题 ☺ & <face> \"q\" 'a'"
        val face = newFace(title)
        assertEquals(title, face.title)
        val reopened = openHwt(saveHwt(face, title))
        assertEquals(title, reopened.title)
    }

    @Test
    fun retitleMatchesJavaScript() {
        val blank = openHwt(res("blank.hwt"))
        val saved = openHwt(saveHwt(blank, "A & <B>"))
        val js = entriesData(res("retitled.hwt"))
        val mine = entriesData(saved)
        for (k in js.keys) assertArrayEquals(k, js[k], mine[k])
        assertEquals("A & <B>", saved.title)
    }

    @Test
    fun sampleFaceReadsBackAndRebuildsLayers() {
        val face = openHwt(res("sample.hwt"))
        assertEquals("Sample", face.title)
        val els = readElements(face.layout, face.images, face.screen)
        val kinds = els.map { it.kind }
        assertTrue(kinds.containsAll(listOf("text", "image", "digit", "number", "bar", "widget")))
        assertArrayEquals(face.originalBin, buildBin(face.layout, face.preamble, face.images))
        // every layer and the widget container rebuild byte for byte like the JavaScript code
        for (el in els.filter { it.kind != "widget" }) {
            val original = nodeAt(face.layout, el.path)
            val index = numberFieldInt(original, 1)
            val made = makeLayer(index, specOf(el))
            assertArrayEquals("${el.id} ${el.kind}", original, made)
        }
        val widget = els.first { it.kind == "widget" }
        val original = nodeAt(face.layout, widget.path)
        val children = els.filter { it.parent == widget.id }
        val made = makeContainer(
            numberFieldInt(original, 1),
            WidgetSpec(
                rect = Rect(widget.x, widget.y, widget.w, widget.h),
                layers = children.map { specOf(it) },
                preview = widget.preview,
                tapApp = widget.tapApp,
            ),
        )
        assertArrayEquals(original, made)
        assertEquals(11, widget.tapApp)
        assertEquals("g3.c0", widget.id)
        val nums = els.filter { it.kind == "number" }
        assertTrue(nums.any { it.parent != null && it.source == 2 && it.defaults.size == 2 })
        val addedIds = els.filter { it.kind != "widget" && it.name != "Background" && it.parent == null }.map { it.id }
        assertEquals(listOf("g1.l0", "g2.l0", "g2.l1", "g2.l2", "g1.l1"), addedIds)
    }

    @Test
    fun addElementsFromScratchMatchesJavaScript() {
        val js = openHwt(res("sample.hwt"))
        val base = newFace("Sample", "HWHD07")
        val images = base.images.toMutableList()
        fun pic(w: Int, h: Int, v: Int): Int {
            val raw = ByteArray(w * h * 4)
            var i = 0
            while (i < raw.size) {
                raw[i] = v.toByte()
                raw[i + 1] = (255 - v).toByte()
                raw[i + 2] = ((v * 3) and 255).toByte()
                raw[i + 3] = 255.toByte()
                i += 4
            }
            images.add(Picture(ARGB8888, w, h, raw))
            return images.size - 1
        }
        val p10 = pic(10, 20, 40)
        val p12 = pic(12, 12, 120)
        var layout = base.layout
        val digits = List(10) { p12 }
        layout = addLayer(layout, 2, LayerSpec(kind = "text", x = 1, y = 2, w = 60, h = 30, color = listOf(1, 2, 3, 255), font = 149, align = 1, source = 231, ambient = 0)).layout
        layout = addLayer(layout, 1, LayerSpec(kind = "image", x = 3, y = 4, image = p10, ambient = 1)).layout
        layout = addLayer(layout, 1, LayerSpec(kind = "digit", x = 5, y = 6, digits = digits, source = 62, ambient = 1)).layout
        layout = addLayer(layout, 1, LayerSpec(kind = "bar", x = 7, y = 8, w = 10, h = 20, image = p10, source = 163)).layout
        layout = addLayer(layout, 2, LayerSpec(kind = "number", x = 60, y = 130, w = 72, h = 20, digits = digits, defaults = listOf(p12, p12), align = 1, source = 2)).layout
        layout = addWidget(layout, WidgetSpec(
            rect = Rect(0, 0, 50, 40), preview = p12, tapApp = 11,
            layers = listOf(LayerSpec(kind = "number", x = 9, y = 10, w = 30, h = 20, digits = digits, defaults = listOf(p12, p12), align = 1, source = 2)),
        )).layout
        assertArrayEquals(js.layout, layout)
        val saved = openHwt(saveHwt(base, "Sample", layout, images))
        val jsEntries = entriesData(js)
        val mine = entriesData(saved)
        assertArrayEquals(jsEntries["com.huawei.watchface"], mine["com.huawei.watchface"])
        assertArrayEquals(jsEntries["description.xml"], mine["description.xml"])
    }

    @Test
    fun patchAndMoveChangeOnlyOneElement() {
        val face = openHwt(res("sample.hwt"))
        val els = readElements(face.layout, face.images, face.screen)
        for (el in els.filter { it.xPath != null && it.yPath != null }) {
            val patched = patch(face.layout, el.xPath!!, 151)
            val moved = readElements(patched, face.images, face.screen)
            for (other in moved) {
                val before = els.first { it.id == other.id }
                assertEquals(if (other.id == el.id) 151 - el.anchor.x else before.x, other.x)
                assertEquals(before.y, other.y)
            }
            val moved2 = moveTo(face.layout, el, 11, 22)
            val after = readElements(moved2, face.images, face.screen).first { it.id == el.id }
            assertEquals(11, after.x)
            assertEquals(22, after.y)
        }
    }

    @Test
    fun removeAndCompact() {
        val face = openHwt(res("sample.hwt"))
        val els = readElements(face.layout, face.images, face.screen)
        var layout = face.layout
        val widget = els.first { it.kind == "widget" }
        layout = removeAt(layout, widget.path)
        val ids = readElements(layout, face.images, face.screen).map { it.id }
        assertFalse(ids.contains(widget.id))
        while (true) {
            val now = readElements(layout, face.images, face.screen)
            val target = now.firstOrNull { it.parent == null && it.kind != "widget" && it.name != "Background" } ?: break
            layout = removeAt(layout, target.path)
        }
        assertEquals(listOf("Background"), readElements(layout, face.images, face.screen).map { it.name })
        val withSpare = face.images + Picture(ARGB8888, 8, 8, ByteArray(8 * 8 * 4) { 255.toByte() })
        val small = compact(withSpare, layout, face.originalLayoutForTest(), face.images.size)
        assertEquals(face.images.size + 1, withSpare.size)
        assertEquals(1, small.last().w)
        assertEquals(1, small.last().h)
        assertEquals(194, small[1].w)
    }

    private fun OpenedFace.originalLayoutForTest(): ByteArray = parseBin(originalBin).layout

    @Test
    fun setPicturesRepointsDigit() {
        val face = openHwt(res("sample.hwt"))
        val els = readElements(face.layout, face.images, face.screen)
        val digit = els.first { it.kind == "digit" }
        val swapped = setPictures(face.layout, digit.bodyPath, List(digit.digits.size) { 1 })
        val again = readElements(swapped, face.images, face.screen).first { it.id == digit.id }
        assertTrue(again.digits.all { it == 1 })
        assertEquals(digit.x, again.x)
        assertEquals(digit.source, again.source)
    }

    @Test
    fun xmlWritesAndParses() {
        val face = openHwt(res("sample.hwt"))
        val xml = writeXml(face.layout)
        assertTrue(xml.startsWith("<?xml version=\"1.0\" encoding=\"utf-8\"?>"))
        assertTrue(xml.contains("res_preview=\"\""))
        assertTrue(xml.contains("draw_type=\"single_res\""))
        val diff = xmlDifference(parseXml(xml), parseXml(xml))
        assertEquals("", diff)
        assertFalse(xmlDifference(parseXml(xml), parseXml(xml.replace("single_res", "hand_res"))).isEmpty())
        // the sample has a number layer with a centred anchor and defaults: parsed extras survive a second write
        val again = writeXml(face.layout, xmlExtras(parseXml(xml)))
        assertEquals(xml, again)
    }

    @Test
    fun hashesMatchKnownVector() {
        val sha = String(res("sha.txt")).trim()
        assertEquals(sha, sha256Hex("watchface test vector".toByteArray(Charsets.UTF_8)))
        assertEquals(64, sha.length)
        assertTrue(sha.all { it in '0'..'9' || it in 'A'..'F' })
    }

    @Test
    fun pixelConversionsRoundTrip() {
        val px = IntArray(12 * 7) { i -> (0xFF shl 24) or ((i * 99991) and 0xFFFFFF) }
        val rgba = ByteArray(px.size * 4)
        for (i in px.indices) {
            rgba[i * 4] = ((px[i] shr 16) and 255).toByte()
            rgba[i * 4 + 1] = ((px[i] shr 8) and 255).toByte()
            rgba[i * 4 + 2] = (px[i] and 255).toByte()
            rgba[i * 4 + 3] = ((px[i] ushr 24) and 255).toByte()
        }
        for (fmt in listOf(RGB565, ARGB8888)) {
            val im = fromRGBA(fmt, 12, 7, rgba, false)
            val back = fromRGBA(fmt, 12, 7, toRGBA(im), false)
            if (fmt == RGB565) assertArrayEquals(im.raw, back.raw) else assertArrayEquals(toRGBA(im), toRGBA(back))
        }
        val dithered = fromRGBA(RGB565, 12, 7, rgba, true)
        assertEquals(paddedSize(RGB565, 12, 7), dithered.raw.size)
    }

    @Test
    fun flattenFewColoursAndSpeckleMatchJavaScript() {
        val w = 64
        val h = 40
        val sky = res("sky.bin")
        assertEquals(w * h * 4, sky.size)
        assertArrayEquals(res("sky-flat.bin"), flatten(sky, w, h, 6f, 2))
        assertArrayEquals(res("sky-few.bin"), fewColours(sky, w, h, 3, 1))
        assertArrayEquals(res("speck-mid.bin"), despeckle(res("speck.bin"), 40, 30))
        val info = String(res("sky-flat-info.json"))
        val packed = Regex("\"packed\":(\\d+)").find(info)!!.groupValues[1].toInt()
        val packedDither = Regex("\"packedDither\":(\\d+)").find(info)!!.groupValues[1].toInt()
        assertEquals(packed, packedSize(fromRGBA(RGB565, w, h, res("sky-flat.bin"), false)))
        assertEquals(packedDither, packedSize(fromRGBA(RGB565, w, h, sky, true)))
        assertTrue(packed < packedDither)
    }

    @Test
    fun pngDecodesWithStandardDecoder() {
        val raw = ByteArray(6 * 4 * 4)
        for (i in 0 until 24) {
            raw[i * 4] = (i * 10).toByte()
            raw[i * 4 + 1] = 200.toByte()
            raw[i * 4 + 2] = 5
            raw[i * 4 + 3] = 255.toByte()
        }
        val bytes = png(6, 4, raw)
        assertArrayEquals(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10), bytes.copyOfRange(0, 8))
        // walk the chunks, check every CRC, inflate IDAT and compare the scanlines
        var p = 8
        var idat = ByteArray(0)
        var sawEnd = false
        while (p + 8 <= bytes.size) {
            val len = ((bytes[p].toInt() and 255) shl 24) or ((bytes[p + 1].toInt() and 255) shl 16) or ((bytes[p + 2].toInt() and 255) shl 8) or (bytes[p + 3].toInt() and 255)
            val type = String(bytes, p + 4, 4, Charsets.US_ASCII)
            val data = bytes.copyOfRange(p + 8, p + 8 + len)
            val crc = CRC32().apply { update(bytes, p + 4, 4 + len) }.value.toInt()
            val stored = ((bytes[p + 8 + len].toInt() and 255) shl 24) or ((bytes[p + 9 + len].toInt() and 255) shl 16) or ((bytes[p + 10 + len].toInt() and 255) shl 8) or (bytes[p + 11 + len].toInt() and 255)
            assertEquals("crc $type", crc, stored)
            when (type) {
                "IHDR" -> {
                    val w = ((data[0].toInt() and 255) shl 24) or ((data[1].toInt() and 255) shl 16) or ((data[2].toInt() and 255) shl 8) or (data[3].toInt() and 255)
                    val h = ((data[4].toInt() and 255) shl 24) or ((data[5].toInt() and 255) shl 16) or ((data[6].toInt() and 255) shl 8) or (data[7].toInt() and 255)
                    assertEquals(6, w)
                    assertEquals(4, h)
                    assertEquals(8, data[8].toInt())
                    assertEquals(6, data[9].toInt())
                }
                "IDAT" -> idat = idat + data
                "IEND" -> sawEnd = true
            }
            p += 12 + len
        }
        assertTrue(sawEnd)
        val inf = Inflater()
        inf.setInput(idat)
        val rows = ByteArray((6 * 4 + 1) * 4)
        var got = 0
        while (got < rows.size && !inf.finished()) got += inf.inflate(rows, got, rows.size - got)
        inf.end()
        assertEquals(rows.size, got)
        for (y in 0 until 4) {
            assertEquals(0, rows[y * 25].toInt())
            assertArrayEquals(raw.copyOfRange(y * 24, y * 24 + 24), rows.copyOfRange(y * 25 + 1, y * 25 + 25))
        }
    }

    @Test
    fun zipRoundTripsAndDeflates() {
        val entries = listOf(
            ZipFileEntry("a.txt", "hello hello hello hello hello".toByteArray()),
            ZipFileEntry("dir/b.bin", ByteArray(2000) { (it % 7).toByte() }),
        )
        val zip = writeZip(entries)
        val back = readZip(zip)
        assertEquals(entries.map { it.name }, back.map { it.name })
        for (i in entries.indices) assertArrayEquals(entries[i].data, back[i].data)
        // zip written by JavaScript is read by us (blank.hwt is a real zip from core.js)
        assertTrue(readZip(res("sample.hwt")).isNotEmpty())
    }

    @Test
    fun rejectBadInput() {
        try {
            openHwt(byteArrayOf(1, 2, 3, 4))
            throw AssertionError("expected an error")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.isNotEmpty())
        }
    }
}
