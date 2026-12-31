package com.hwface.editor.domain

import com.hwface.editor.core.Element
import com.hwface.editor.core.Path
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeometryGridTest {

    @Test
    fun gridStepScalesWithScreenWidth() {
        assertEquals(12, gridStepFor(408))
        assertEquals(14, gridStepFor(466))
        assertEquals(6, gridStepFor(194))
        assertEquals(2, gridStepFor(40))
    }

    private fun el(id: String, x: Int, y: Int, w: Int = 20, h: Int = 20) =
        Element(id, null, emptyList(), emptyList(), 0, Path(emptyList(), 0), "image", id, x = x, y = y, w = w, h = h)

    @Test
    fun dragSnapsToGridLines() {
        val e = el("a", x = 17, y = 31)
        val group = MoveGroup(listOf(e), listOf(e))
        // With a 12 px grid, the top-left at (17 + 5, 31 + 1) = (22, 32) snaps to (24, 36): deltas 7 and 5.
        val (delta, guides) = snapMove(listOf(e), emptySet(), { true }, group, 5, 1, 408, 480, 6f, 12)
        assertEquals(7, delta.first)
        assertEquals(5, delta.second)
        assertTrue(guides.any { it.axis == "x" && it.at == 24 })
        assertTrue(guides.any { it.axis == "y" && it.at == 36 })
    }

    @Test
    fun noGridSnapWhenGridIsOff() {
        val e = el("a", x = 17, y = 31)
        val group = MoveGroup(listOf(e), listOf(e))
        val (delta, guides) = snapMove(listOf(e), emptySet(), { true }, group, 5, 1, 408, 480, 1f, 0)
        assertEquals(5, delta.first)
        assertEquals(1, delta.second)
        assertTrue(guides.isEmpty())
    }
}
