package com.hwface.editor.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hwface.editor.core.Element
import com.hwface.editor.domain.boundsOf
import com.hwface.editor.domain.gridStepFor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val MODE_NONE = 0
private const val MODE_MOVE = 1
private const val MODE_RESIZE = 2
private const val MODE_MARQUEE = 3
private const val MODE_PINCH = 4

/** Zoom controls shared with the editor screen, so the zoom pill can sit under the canvas. */
class CanvasControl {
    var zoom by mutableStateOf(1f)
    var fitZoom by mutableStateOf(1f)
    var fit: () -> Unit = {}
    var zoomBy: (Float) -> Unit = {}
}

/**
 * The editing canvas: a pixel-accurate drawing of the face with drag to move, corner handle to resize,
 * marquee selection on empty space, two-finger pinch to zoom and pan, and snapping to guides.
 */
@Composable
fun FaceCanvas(vm: EditorViewModel, modifier: Modifier = Modifier, control: CanvasControl = remember { CanvasControl() }, refitKey: Any? = null) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val measurer = rememberTextMeasurer()
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableStateOf(1f) }
    var fitZoom by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var marquee by remember { mutableStateOf<Pair<Offset, Offset>?>(null) }

    fun facePoint(pos: Offset): Offset = Offset((pos.x - offset.x) / zoom, (pos.y - offset.y) / zoom)
    fun screenPoint(fx: Float, fy: Float): Offset = Offset(offset.x + fx * zoom, offset.y + fy * zoom)

    fun fit() {
        if (viewSize.width <= 0 || viewSize.height <= 0) return
        val st = vm.state
        val sw = st.screen.w.toFloat()
        val sh = st.screen.h.toFloat()
        val mx = with(density) { 16.dp.toPx() }
        val my = with(density) { 20.dp.toPx() }
        val z = max(0.25f, min((viewSize.width - 2 * mx) / sw, (viewSize.height - 2 * my) / sh))
        zoom = z
        offset = Offset((viewSize.width - sw * z) / 2f, (viewSize.height - sh * z) / 2f)
        fitZoom = z
        control.zoom = z
        control.fitZoom = z
    }

    fun zoomBy(factor: Float) {
        val z = (zoom * factor).coerceIn(0.25f, 32f)
        val cx = viewSize.width / 2f
        val cy = viewSize.height / 2f
        offset = Offset(cx - (cx - offset.x) * z / zoom, cy - (cy - offset.y) * z / zoom)
        zoom = z
        control.zoom = z
    }

    // Fit when a face is opened, the device changes, or the panel opens or closes. The selection bar
    // also changes the canvas size, but must not reset the zoom the user set.
    var fittedKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(viewSize, vm.state.screen.code, refitKey) {
        val key = "${vm.state.screen.code}|$refitKey"
        if (viewSize != IntSize.Zero && fittedKey != key) {
            fittedKey = key
            fit()
        }
    }

    SideEffect {
        control.zoom = zoom
        control.fitZoom = fitZoom
        control.fit = { fit() }
        control.zoomBy = { f -> zoomBy(f) }
    }

    fun currentHit(p: Offset): Element? {
        val st = vm.state
        val visible = vm.shown().filter { !st.hidden.contains(it.id) && !st.locked.contains(it.id) }
        val inside = visible.reversed().filter { p.x >= it.x && p.x < it.x + it.w && p.y >= it.y && p.y < it.y + it.h }
        val sorted = inside.sortedBy { it.w.toLong() * it.h }
        return sorted.firstOrNull { it.kind != "widget" } ?: sorted.firstOrNull()
    }

    val colors = MaterialTheme.colorScheme
    val frame by animateColorAsState(
        targetValue = if (vm.state.aod) colors.tertiary else colors.outline,
        animationSpec = tween(260),
        label = "faceFrame",
    )
    Box(modifier.fillMaxSize()) {
        Canvas(
            Modifier
                .fillMaxSize()
                .clipToBounds()
                .onSizeChanged { viewSize = it }
                .pointerInput(Unit) {
                    val touchRadius = with(density) { 30.dp.toPx() }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val st = vm.state
                        if (!st.open) return@awaitEachGesture
                        val zoom0 = zoom
                        val off0 = offset
                        val startFace = Offset((down.position.x - off0.x) / zoom0, (down.position.y - off0.y) / zoom0)
                        var mode = MODE_NONE
                        var moved = false
                        var snapped = false
                        var marqueeBase: Set<String> = st.selection

                        val single = st.selection.singleOrNull()?.let { id -> st.els.firstOrNull { it.id == id } }
                        val handlePos: Offset? = single?.takeIf {
                            it.placed && !st.locked.contains(it.id) && (it.wPath != null || (it.kind == "image" && it.image >= 0))
                        }
                            ?.let { Offset(off0.x + (it.x + it.w) * zoom0, off0.y + (it.y + it.h) * zoom0) }

                        if (handlePos != null && (down.position - handlePos).getDistance() < touchRadius) {
                            mode = MODE_RESIZE
                            vm.beginDrag()
                        } else {
                            val target = currentHit(startFace)
                            if (target == null) {
                                if (vm.state.selection.isNotEmpty()) vm.clearSelection()
                                mode = MODE_MARQUEE
                                marqueeBase = vm.state.selection
                            } else {
                                if (!vm.state.selection.contains(target.id)) vm.select(target.id)
                                val movable = vm.selected().filter { !vm.state.locked.contains(it.id) }
                                if (movable.isNotEmpty()) {
                                    mode = MODE_MOVE
                                    vm.beginDrag()
                                }
                            }
                        }
                        down.consume()
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break
                                if (pressed.size >= 2) {
                                    if (mode != MODE_PINCH) {
                                        if (mode == MODE_MOVE || mode == MODE_RESIZE) vm.cancelDrag()
                                        mode = MODE_PINCH
                                        marquee = null
                                    }
                                    val zoomChange = event.calculateZoom()
                                    val panChange = event.calculatePan()
                                    val centroid = event.calculateCentroid(useCurrent = false)
                                    if (zoomChange != 1f || panChange != Offset.Zero) {
                                        val newZoom = (zoom * zoomChange).coerceIn(0.25f, 32f)
                                        val ratio = newZoom / zoom
                                        offset = if (centroid != Offset.Unspecified) {
                                            Offset(
                                                centroid.x - (centroid.x - offset.x) * ratio + panChange.x,
                                                centroid.y - (centroid.y - offset.y) * ratio + panChange.y,
                                            )
                                        } else offset + panChange
                                        zoom = newZoom
                                        control.zoom = newZoom
                                        event.changes.forEach { it.consume() }
                                    }
                                } else if (mode != MODE_PINCH) {
                                    val ch = pressed.first()
                                    val p = facePoint(ch.position)
                                    when (mode) {
                                        MODE_MOVE -> {
                                            if (!moved && (ch.position - down.position).getDistance() > 3f) moved = true
                                            if (moved) {
                                                vm.dragMove((p.x - startFace.x).roundToInt(), (p.y - startFace.y).roundToInt(), vm.snapGrid, zoom0)
                                                val nowSnap = vm.guides.isNotEmpty()
                                                if (nowSnap && !snapped) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                snapped = nowSnap
                                            }
                                            ch.consume()
                                        }
                                        MODE_RESIZE -> {
                                            vm.dragResize((p.x - startFace.x).roundToInt(), (p.y - startFace.y).roundToInt())
                                            ch.consume()
                                        }
                                        MODE_MARQUEE -> {
                                            marquee = startFace to p
                                            val x0 = min(startFace.x, p.x); val x1 = max(startFace.x, p.x)
                                            val y0 = min(startFace.y, p.y); val y1 = max(startFace.y, p.y)
                                            val vis = vm.shown().filter {
                                                it.kind != "widget" && it.placed && it.w > 0 && !vm.state.locked.contains(it.id) && !vm.state.hidden.contains(it.id)
                                            }
                                            val sel = vis.filter { it.x < x1 && it.x + it.w > x0 && it.y < y1 && it.y + it.h > y0 }.map { it.id }.toSet()
                                            vm.setSelection(marqueeBase + sel)
                                            ch.consume()
                                        }
                                        else -> {}
                                    }
                                } else {
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } finally {
                            marquee = null
                            if (mode == MODE_MOVE || mode == MODE_RESIZE) vm.endDrag()
                        }
                    }
                }
        ) {
            val st = vm.state
            if (!st.open) return@Canvas
            val sw = st.screen.w
            val sh = st.screen.h
            val painter = vm.painter()
            // The painter clears its canvas with drawColor. Clip it to the face box only, so the
            // stage around the face follows the app theme and the top bar stays untouched.
            clipRect(offset.x, offset.y, offset.x + sw * zoom, offset.y + sh * zoom) {
                drawIntoCanvas { c ->
                    val nc = c.nativeCanvas
                    nc.save()
                    nc.translate(offset.x, offset.y)
                    nc.scale(zoom, zoom)
                    painter.draw(nc, st.els, st.images, st.hidden, st.aod)
                    nc.restore()
                }
            }
            // grid and centre lines while Snap to grid is on
            if (vm.snapGrid) {
                val gridColor = Color(0xFF5FB4FF)
                val left = offset.x
                val top = offset.y
                val right = left + sw * zoom
                val bottom = top + sh * zoom
                val lineW = 1.dp.toPx()
                val step = gridStepFor(sw).coerceAtLeast(2)
                var i = step
                while (i < sw) {
                    val x = left + sw * zoom * i / sw
                    drawLine(gridColor.copy(alpha = 0.12f), Offset(x, top), Offset(x, bottom), lineW)
                    i += step
                }
                var j = step
                while (j < sh) {
                    val y = top + sh * zoom * j / sh
                    drawLine(gridColor.copy(alpha = 0.12f), Offset(left, y), Offset(right, y), lineW)
                    j += step
                }
                val centreDash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                val cx = left + sw * zoom / 2f
                val cy = top + sh * zoom / 2f
                drawLine(gridColor.copy(alpha = 0.45f), Offset(cx, top), Offset(cx, bottom), lineW, pathEffect = centreDash)
                drawLine(gridColor.copy(alpha = 0.45f), Offset(left, cy), Offset(right, cy), lineW, pathEffect = centreDash)
            }
            // frame
            if (st.screen.round) {
                drawCircle(frame, radius = min(sw, sh) / 2f * zoom, center = screenPoint(sw / 2f, sh / 2f), style = Stroke(1.5.dp.toPx()))
            } else {
                drawRect(frame, topLeft = screenPoint(0f, 0f), size = Size(sw * zoom, sh * zoom), style = Stroke(1.5.dp.toPx()))
            }
            // pixel grid when zoomed in
            if (zoom >= 8f) {
                val grid = Color.White.copy(alpha = 0.07f)
                val topLeft = screenPoint(0f, 0f)
                for (x in 1 until sw) {
                    val px = topLeft.x + x * zoom
                    drawLine(grid, Offset(px, topLeft.y), Offset(px, topLeft.y + sh * zoom), 1f)
                }
                for (y in 1 until sh) {
                    val py = topLeft.y + y * zoom
                    drawLine(grid, Offset(topLeft.x, py), Offset(topLeft.x + sw * zoom, py), 1f)
                }
            }
            // label
            val labelStyle = TextStyle(color = if (st.aod) colors.tertiary else colors.onSurfaceVariant, fontSize = 11.sp)
            val label = if (st.aod) "Always-on display (AOD)" else "${st.screen.name} \u00b7 $sw \u00d7 $sh"
            val labelTop = Offset(offset.x, max(4f, offset.y - 18.dp.toPx()))
            drawText(measurer, label, topLeft = labelTop, style = labelStyle)

            // selection outlines
            val primary = colors.primary
            val dashed = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
            val sel = st.els.filter { st.selection.contains(it.id) && it.placed && vm.shown().any { s -> s.id == it.id } }
            for (e in sel) {
                val tl = screenPoint(e.x.toFloat(), e.y.toFloat())
                drawRect(
                    primary, topLeft = tl, size = Size(e.w * zoom, e.h * zoom),
                    style = Stroke(width = 1.5.dp.toPx(), pathEffect = if (e.kind == "widget") dashed else null),
                )
            }
            if (sel.isNotEmpty()) {
                val b = boundsOf(sel)
                if (sel.size > 1) {
                    drawRect(primary, topLeft = screenPoint(b.x.toFloat(), b.y.toFloat()), size = Size(b.w * zoom, b.h * zoom), style = Stroke(1.5.dp.toPx(), pathEffect = dashed))
                }
                // resize handle: text boxes, widgets and picture layers
                val single = sel.singleOrNull()
                val canResize = single != null && !st.locked.contains(single.id) && (single.wPath != null || (single.kind == "image" && single.image >= 0))
                if (canResize && single != null) {
                    val corner = screenPoint((single.x + single.w).toFloat(), (single.y + single.h).toFloat())
                    val r = 11.dp.toPx()
                    drawCircle(Color.White, r, corner)
                    drawCircle(primary, r, corner, style = Stroke(2.5.dp.toPx()))
                    drawCircle(primary, 3.5.dp.toPx(), corner)
                }
                // size badge
                val badgeText = "${b.w} \u00d7 ${b.h}  at  ${b.x}, ${b.y}"
                val badgeStyle = TextStyle(color = colors.onPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                val layout = measurer.measure(AnnotatedString(badgeText), badgeStyle)
                val pad = 8.dp.toPx()
                val w = layout.size.width + pad * 2
                val h = layout.size.height + pad
                val cx = screenPoint(b.x + b.w / 2f, 0f).x
                val cy = offset.y + (b.y + b.h) * zoom + 16.dp.toPx()
                val left = (cx - w / 2f).coerceIn(4f, max(4f, size.width - w - 4f))
                drawRoundRect(primary, topLeft = Offset(left, cy), size = Size(w, h), cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()))
                drawText(layout, topLeft = Offset(left + pad, cy + pad / 2))
            }
            // snap guides
            val guideColor = Color(0xFFFF3B6B)
            for (g in vm.guides) {
                if (g.axis == "x") {
                    val x = offset.x + g.at * zoom
                    drawLine(guideColor, Offset(x, offset.y - 24.dp.toPx()), Offset(x, offset.y + sh * zoom + 24.dp.toPx()), 1.5.dp.toPx())
                } else {
                    val y = offset.y + g.at * zoom
                    drawLine(guideColor, Offset(offset.x - 24.dp.toPx(), y), Offset(offset.x + sw * zoom + 24.dp.toPx(), y), 1.5.dp.toPx())
                }
            }
            // marquee
            marquee?.let { (a, b) ->
                val tl = screenPoint(min(a.x, b.x), min(a.y, b.y))
                val sz = Size(kotlin.math.abs(b.x - a.x) * zoom, kotlin.math.abs(b.y - a.y) * zoom)
                drawRect(primary.copy(alpha = 0.15f), topLeft = tl, size = sz)
                drawRect(primary, topLeft = tl, size = sz, style = Stroke(1.5.dp.toPx()))
            }
        }
    }
}

