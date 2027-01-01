package com.hwface.editor.domain

import com.hwface.editor.core.ARGB8888
import com.hwface.editor.core.Element
import com.hwface.editor.core.Picture
import com.hwface.editor.core.Rect
import com.hwface.editor.core.SCREENS
import com.hwface.editor.core.WidgetSpec
import com.hwface.editor.core.addLayer
import com.hwface.editor.core.addWidget
import com.hwface.editor.core.newFace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceCheckTest {

    private fun white(w: Int, h: Int): Picture {
        val raw = ByteArray(w * h * 4) { 255.toByte() }
        return Picture(ARGB8888, w, h, raw)
    }

    private fun ids(items: List<CheckItem>): String = items.joinToString(" | ") { it.title + ": " + it.detail }

    @Test
    fun titlesFollowHuaweiRules() {
        assertTrue(titleProblems("My face").isEmpty())
        assertTrue(titleProblems("A & B").any { it.contains("does not allow") })
        assertTrue(titleProblems("This title is much too long").any { it.contains("at most 19") })
        assertTrue(titleProblems("一二三四五六七八").any { it.contains("at most 7") })
        assertEquals(1, titleProblems("").size)
    }

    @Test
    fun metadataBytesFollowHuaweiModel() {
        val face = newFace("T", "HWHD07")
        val els = com.hwface.editor.core.readElements(face.layout, face.images, face.screen)
        // framework 2092 + one image layer (256 + 196) + one image mapping (20)
        assertEquals(2092 + 256 + 196 + 20 * face.images.size, metaBytes(els, face.images.size))
        val text = addLayer(face.layout, 1, com.hwface.editor.core.LayerSpec(kind = "text", x = 1, y = 1, w = 20, h = 20, source = 12)).layout
        val withText = com.hwface.editor.core.readElements(text, face.images, face.screen)
        assertEquals(2092 + 256 + 196 + 256 + 144 + 20 * face.images.size, metaBytes(withText, face.images.size))
    }

    @Test
    fun checksBlankFacePasses() {
        val face = newFace("My face", "HWHD07")
        val els = com.hwface.editor.core.readElements(face.layout, face.images, face.screen)
        val checks = checkFace(face.screen, face.title, els, face.images, face.layout, FaceMetrics(fileBytes = 1000, payloadBytes = 500))
        assertTrue(ids(checks), checks.isEmpty())
    }

    @Test
    fun checksPictureMemoryAndFileLimits() {
        val screen = SCREENS["HWHD09"]!!
        val big = Picture(ARGB8888, 1000, 1000, ByteArray(1000 * 1000 * 4))
        val checks = checkFace(screen, "My face", emptyList(), listOf(screen.let { big }), ByteArray(0), FaceMetrics(fileBytes = 12_000_000, payloadBytes = 10_000_000))
        val text = ids(checks)
        assertTrue(text, checks.any { it.title == "Picture too large" && it.detail.contains("750 KB") })
        assertTrue(text, checks.any { it.title == "Picture memory over the limit" })
        assertTrue(text, checks.any { it.title == "File too large" })
        assertTrue(text, checks.any { it.title == "Resources too large" })
    }

    @Test
    fun checksBandLayerLimit() {
        val face = newFace("My face", "HWHD07")
        var layout = face.layout
        repeat(26) { i ->
            layout = addLayer(layout, 1, com.hwface.editor.core.LayerSpec(kind = "text", x = 0, y = i, w = 20, h = 10, source = 12)).layout
        }
        val els = com.hwface.editor.core.readElements(layout, face.images, face.screen)
        val checks = checkFace(face.screen, "My face", els, face.images, layout, FaceMetrics())
        assertTrue(ids(checks), checks.any { it.title == "Too many layers" && it.detail.contains("25") })
    }

    @Test
    fun checksBrightBackgroundAndAod() {
        val face = newFace("My face", "HWHD07")
        val images = face.images.toMutableList()
        images[1] = white(194, 368)
        var layout = face.layout
        layout = addLayer(layout, 1, com.hwface.editor.core.LayerSpec(kind = "text", x = 2, y = 2, w = 40, h = 20, source = 9, ambient = 1)).layout
        val els = com.hwface.editor.core.readElements(layout, images, face.screen)
        val checks = checkFace(
            face.screen, face.title, els, images, layout,
            FaceMetrics(aodLit = 30f, aodRegion = 70f, faceBright = 90f),
        )
        val text = ids(checks)
        assertTrue(text, checks.any { it.title == "Face is too bright" && it.detail.contains("100%") })
        assertTrue(text, checks.any { it.title == "AOD has no time" })
        assertTrue(text, checks.any { it.title == "AOD shows values Huawei does not allow" && it.detail.contains("Battery") })
        assertTrue(text, checks.any { it.title == "AOD is too bright" })
        assertTrue(text, checks.any { it.title == "AOD has a dense area" })
    }

    @Test
    fun checksOverlappingContainers() {
        val face = newFace("My face", "HWHD07")
        val layer = com.hwface.editor.core.LayerSpec(kind = "text", x = 5, y = 5, w = 20, h = 10, source = 12)
        var layout = addWidget(face.layout, WidgetSpec(Rect(0, 0, 60, 60), listOf(layer), null, 11)).layout
        layout = addWidget(layout, WidgetSpec(Rect(30, 30, 60, 60), listOf(layer), null, 10)).layout
        val els = com.hwface.editor.core.readElements(layout, face.images, face.screen)
        val checks = checkFace(face.screen, face.title, els, face.images, layout, FaceMetrics())
        assertTrue(ids(checks), checks.any { it.title == "Containers overlap" })
    }

    @Test
    fun officialPreviewDefaults() {
        val pv = PreviewValues()
        assertEquals("328", pv.calories)
        assertEquals("7645", pv.steps)
        assertEquals("97", pv.heart)
        assertEquals("80", pv.battery)
        assertEquals("45", sample(26, pv))
        assertEquals("328", sample(1, pv))
        assertFalse(pv.time.isEmpty())
    }
}
