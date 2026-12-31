package com.hwface.editor.domain

import com.hwface.editor.core.Element
import com.hwface.editor.core.Rect
import com.hwface.editor.core.moveTo
import kotlin.math.abs
import kotlin.math.max

// Bounds, moving, aligning and snapping of selected elements. Pure logic, port of editor.js geometry.

/** Grid cell size in pixels for a screen width: 408 -> 12, 466 -> 14, 194 -> 6, 240 -> 7. */
fun gridStepFor(screenWidth: Int): Int = max(2, Math.round(screenWidth / 34f))

class MoveGroup(val items: List<Element>, val anchors: List<Element>)

data class Guide(val axis: String, val at: Int)

fun boundsOf(list: List<Element>): Rect {
    if (list.isEmpty()) return Rect(0, 0, 0, 0)
    val x = list.minOf { it.x }
    val y = list.minOf { it.y }
    val right = list.maxOf { it.x + it.w }
    val bottom = list.maxOf { it.y + it.h }
    return Rect(x, y, right - x, bottom - y)
}

/** The selected elements plus the contents of selected widgets. */
fun moversOf(els: List<Element>, list: List<Element>): MoveGroup {
    val ids = list.map { it.id }.toSet()
    val items = els.filter { it.placed && (ids.contains(it.id) || ids.contains(it.parent)) }
    val anchors = items.filter { it.kind != "widget" }
    return MoveGroup(items, if (anchors.isNotEmpty()) anchors else items)
}

fun movedLayout(layout: ByteArray, group: MoveGroup, dxIn: Int, dyIn: Int, sw: Int, sh: Int): ByteArray {
    if (group.items.isEmpty()) return layout
    val b = boundsOf(group.anchors)
    val dx = clampInt(dxIn, minOf(0, -b.x), maxOf(0, sw - b.x - b.w))
    val dy = clampInt(dyIn, minOf(0, -b.y), maxOf(0, sh - b.y - b.h))
    var l = layout
    for (e in group.items) {
        var x = e.x + dx
        var y = e.y + dy
        // a widget's tap area may be nearly as wide as the screen: keep it on screen without blocking its contents
        if (e.kind == "widget") {
            x = clampInt(x, 0, sw - e.w)
            y = clampInt(y, 0, sh - e.h)
        }
        if (x != e.x || y != e.y) l = moveTo(l, e, x, y)
    }
    return l
}

/**
 * Snap a drag move to screen edges, centres, other visible elements and (when [grid] > 1) grid lines.
 * Returns the snapped delta and guides.
 */
fun snapMove(
    els: List<Element>,
    hidden: Set<String>,
    isShown: (Element) -> Boolean,
    group: MoveGroup,
    dxIn: Int,
    dyIn: Int,
    sw: Int,
    sh: Int,
    limit: Float,
    grid: Int = 0,
): Pair<Pair<Int, Int>, List<Guide>> {
    val b = boundsOf(group.anchors)
    val moving = group.items.map { it.id }.toSet()
    val others = els.filter {
        isShown(it) && !moving.contains(it.id) && !hidden.contains(it.id) && it.kind != "widget" && it.name != "Background" && it.w != 0
    }
    val found = ArrayList<Guide>()
    fun axis(pos: Int, size: Int, deltaIn: Int, key: String, dim: String, total: Int): Int {
        val targets = ArrayList<Int>()
        targets.add(0); targets.add(total / 2); targets.add(total)
        if (grid > 1) {
            var g = 0
            while (g <= total) {
                targets.add(g)
                g += grid
            }
        }
        for (o in others) {
            val p = if (key == "x") o.x else o.y
            val s = if (dim == "w") o.w else o.h
            targets.add(p); targets.add(p + s / 2); targets.add(p + s)
        }
        var bestD: Int? = null
        var bestT = 0
        var bestAbs = Int.MAX_VALUE
        for (t in targets) for (off in intArrayOf(0, size / 2, size)) {
            val d = t - (pos + deltaIn + off)
            if (abs(d) <= limit && abs(d) < bestAbs) {
                bestAbs = abs(d); bestD = d; bestT = t
            }
        }
        val bd = bestD ?: return deltaIn
        found.add(Guide(key, bestT))
        return Math.round((deltaIn + bd).toDouble()).toInt()
    }
    val dx = axis(b.x, b.w, dxIn, "x", "w", sw)
    val dy = axis(b.y, b.h, dyIn, "y", "h", sh)
    return (dx to dy) to found
}
