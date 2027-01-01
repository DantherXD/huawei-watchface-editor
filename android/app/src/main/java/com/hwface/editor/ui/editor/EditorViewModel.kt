package com.hwface.editor.ui.editor

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hwface.editor.core.ARGB8888
import com.hwface.editor.core.AddResult
import com.hwface.editor.core.Element
import com.hwface.editor.core.OpenedFace
import com.hwface.editor.core.Picture
import com.hwface.editor.core.Pt
import com.hwface.editor.core.RGB565
import com.hwface.editor.core.Rect
import com.hwface.editor.core.SCREENS
import com.hwface.editor.core.Screen
import com.hwface.editor.core.WidgetSpec
import com.hwface.editor.core.addLayer
import com.hwface.editor.core.addWidget
import com.hwface.editor.core.anchorFor
import com.hwface.editor.core.compact
import com.hwface.editor.core.fields
import com.hwface.editor.core.fromRGBA
import com.hwface.editor.core.moveTo
import com.hwface.editor.core.newFace
import com.hwface.editor.core.numberFieldInt
import com.hwface.editor.core.openHwt
import com.hwface.editor.core.packedSize
import com.hwface.editor.core.patch
import com.hwface.editor.core.pbImageRef
import com.hwface.editor.core.readZip
import com.hwface.editor.core.readElements
import com.hwface.editor.core.references
import com.hwface.editor.core.replaceBlob
import com.hwface.editor.core.removeAt
import com.hwface.editor.core.saveHwt
import com.hwface.editor.core.setPictures
import com.hwface.editor.core.specOf
import com.hwface.editor.core.toRGBA
import com.hwface.editor.domain.AddItem
import com.hwface.editor.domain.CheckItem
import com.hwface.editor.domain.CheckLevel
import com.hwface.editor.domain.FaceMetrics
import com.hwface.editor.domain.Guide
import com.hwface.editor.domain.MoveGroup
import com.hwface.editor.domain.PreviewValues
import com.hwface.editor.domain.SET_SIZES
import com.hwface.editor.domain.SETS
import com.hwface.editor.domain.boundsOf
import com.hwface.editor.domain.checkFace
import com.hwface.editor.domain.clampInt
import com.hwface.editor.domain.familyOf
import com.hwface.editor.domain.gridStepFor
import com.hwface.editor.domain.labelsFor
import com.hwface.editor.domain.moversOf
import com.hwface.editor.domain.movedLayout
import com.hwface.editor.domain.scaleFor
import com.hwface.editor.domain.snapMove
import com.hwface.editor.domain.timeDigits
import com.hwface.editor.domain.weekIndex
import com.hwface.editor.render.BitmapCache
import com.hwface.editor.render.DefaultFonts
import com.hwface.editor.render.FacePainter
import com.hwface.editor.render.FontResolver
import com.hwface.editor.render.GlyphStyle
import com.hwface.editor.render.barPicture
import com.hwface.editor.render.drawTextPictures
import com.hwface.editor.render.handPicture
import com.hwface.editor.render.ringPicture
import com.hwface.editor.render.parseColor
import com.hwface.editor.render.pictureToBitmap
import com.hwface.editor.render.rgbaFromHex
import com.hwface.editor.data.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class EditorUiState(
    val open: Boolean = false,
    val title: String = "",
    val screen: Screen = SCREENS["HWHD07"]!!,
    val els: List<Element> = emptyList(),
    val images: List<Picture> = emptyList(),
    val selection: Set<String> = emptySet(),
    val hidden: Set<String> = emptySet(),
    val locked: Set<String> = emptySet(),
    val aod: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val dirty: Boolean = false,
    val preview: PreviewValues = PreviewValues(),
    val aodLit: Float = 0f,
    val busy: Boolean = false,
    val checks: List<CheckItem>? = null,
    val checksBusy: Boolean = false,
)

data class UiToast(val id: Long, val text: String, val error: Boolean)


private class Snap(val layout: ByteArray, val images: List<Picture>, val title: String)

class EditorViewModel(application: Application) : AndroidViewModel(application) {

    var state by mutableStateOf(EditorUiState())
        private set

    var toast by mutableStateOf<UiToast?>(null)
        private set

    var guides by mutableStateOf<List<Guide>>(emptyList())
        private set

    var blankPreview by mutableStateOf(false)
    var dither by mutableStateOf(false)
    var fit by mutableStateOf("cover")

    private val settings = SettingsStore(application)
    private var snapOn by mutableStateOf(settings.snapGrid)

    /** Snap to grid: shows the grid, snaps drags to grid lines and guides, and sets the nudge step. Saved between sessions. */
    var snapGrid: Boolean
        get() = snapOn
        set(value) {
            snapOn = value
            settings.snapGrid = value
        }

    /** Grid cell size and nudge step in pixels for the open screen (1 px when Snap to grid is off). */
    val gridStep: Int get() = if (snapOn) gridStepFor(state.screen.w) else 1

    /** Names typed by the user in the Layers sheet. Shown only in the app; the file keeps no layer names. */
    var layerAliases by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    val styles = HashMap<String, GlyphStyle>()
    val customFonts = HashMap<String, Typeface>()
    val fontNames = mutableStateListOf("sans-serif", "serif", "monospace", "cursive", "system-ui")

    var face: OpenedFace? = null
        private set
    private var docLayout: ByteArray = ByteArray(0)
    private var docImages: List<Picture> = emptyList()
    private var docTitle: String = ""
    private val undoStack = ArrayDeque<Snap>()
    private val redoStack = ArrayDeque<Snap>()
    private var dirty = false

    private var dragBase: Snap? = null
    private var dragEls: List<Element> = emptyList()

    private val cache = BitmapCache()
    private var toastCounter = 0L

    val fontResolver: FontResolver = object : FontResolver {
        override fun typeface(family: String, bold: Boolean): Typeface {
            val tf = customFonts[family]
            if (tf != null) return if (bold) Typeface.create(tf, Typeface.BOLD) else tf
            return DefaultFonts.typeface(family, bold)
        }
    }

    private var painterInst: FacePainter? = null
    private var painterScreen: Screen? = null
    private var painterPv: PreviewValues? = null

    fun painter(): FacePainter {
        val cur = painterInst
        if (cur != null && painterScreen === state.screen && painterPv == state.preview) return cur
        val n = FacePainter(state.screen, state.preview, fontResolver, cache)
        painterInst = n; painterScreen = state.screen; painterPv = state.preview
        return n
    }

    // ---------- toasts ----------

    fun showToast(text: String, error: Boolean = false) {
        toast = UiToast(++toastCounter, text, error)
    }

    fun clearToast() {
        toast = null
    }

    // ---------- document ----------

    private fun inMode(els: List<Element>, e: Element, aod: Boolean): Boolean {
        if (e.kind == "widget") {
            val kids = els.filter { it.parent == e.id }
            return if (kids.isEmpty()) !aod else kids.any { inMode(els, it, aod) }
        }
        return if (aod) e.ambient >= 1 else e.ambient != 1
    }

    fun isShown(e: Element): Boolean = inMode(state.els, e, state.aod)

    fun shown(): List<Element> = state.els.filter { inMode(state.els, it, state.aod) }

    fun selected(): List<Element> = state.els.filter { state.selection.contains(it.id) }

    fun hasAod(els: List<Element> = state.els): Boolean = els.any { it.kind != "widget" && it.ambient >= 1 }

    private fun refresh(selectionOverride: Set<String>? = null) {
        val els = readElements(docLayout, docImages, state.screen)
        val byId = els.associateBy { it.id }
        val sel = (selectionOverride ?: state.selection).filter { id ->
            val e = byId[id]
            e != null && inMode(els, e, state.aod)
        }.toSet()
        val aodLit = if (els.any { it.kind != "widget" && it.ambient >= 1 }) {
            FacePainter(state.screen, state.preview, fontResolver, cache).litShare(els, docImages)
        } else 0f
        state = state.copy(
            title = docTitle, els = els, images = docImages, selection = sel,
            canUndo = undoStack.isNotEmpty(), canRedo = redoStack.isNotEmpty(), dirty = dirty, aodLit = aodLit,
            checks = null,
        )
    }

    private fun setDoc(
        layout: ByteArray,
        images: List<Picture> = docImages,
        title: String = docTitle,
        record: Boolean = true,
        selection: Set<String>? = null,
    ) {
        if (record) {
            undoStack.addLast(Snap(docLayout, docImages, docTitle))
            if (undoStack.size > 100) undoStack.removeFirst()
            redoStack.clear()
            dirty = true
        }
        docLayout = layout
        docImages = images
        docTitle = title
        refresh(selection)
    }

    fun load(opened: OpenedFace, title: String = opened.title, layout: ByteArray = opened.layout, images: List<Picture> = opened.images) {
        face = opened
        docLayout = layout
        docImages = images
        docTitle = title
        undoStack.clear()
        redoStack.clear()
        styles.clear()
        layerAliases = emptyMap()
        guides = emptyList()
        dirty = false
        dragBase = null
        val els = readElements(layout, images, opened.screen)
        state = EditorUiState(
            open = true, title = title, screen = opened.screen, els = els,
            images = images, preview = state.preview, locked = els.filter { it.name == "Background" }.map { it.id }.toSet(),
        )
        refresh()
    }

    fun loadBytes(bytes: ByteArray) {
        viewModelScope.launch {
            try {
                val opened = withContext(Dispatchers.Default) { openHwt(bytes) }
                load(opened)
            } catch (e: Exception) {
                showToast("Could not open that file: ${e.message}", true)
            }
        }
    }

    fun newBlank(code: String = "HWHD07") {
        viewModelScope.launch {
            try {
                val opened = withContext(Dispatchers.Default) { newFace("My face", code) }
                load(opened)
                showToast("Blank face ready. Use the add button to put elements on it." + if (code == "HWHD07") "" else " Not tested on this device yet.")
            } catch (e: Exception) {
                showToast("Could not make a new face: ${e.message}", true)
            }
        }
    }

    fun newFromTemplate(code: String, template: String) {
        viewModelScope.launch {
            try {
                val name = if (template == "blank") "My face" else template.replaceFirstChar { it.uppercase() }
                val opened = withContext(Dispatchers.Default) { newFace(name, code) }
                load(opened)
                when (template) {
                    "digital" -> {
                        doAdd(AddItem.FontSet("time"), quiet = true)
                        doAdd(AddItem.FontSet("date"), quiet = true)
                        doAdd(AddItem.Bar(163), quiet = true)
                        clearSelection()
                    }
                    "analog" -> {
                        doAdd(AddItem.Hands(listOf(150, 153, 154)), quiet = true)
                        doAdd(AddItem.Text(17, 2), quiet = true)
                        clearSelection()
                    }
                }
                if (template != "blank") {
                    undoStack.clear()
                    redoStack.clear()
                    dirty = false
                    refresh(emptySet())
                }
                showToast("Template ready." + if (code == "HWHD07") "" else " Not tested on this device yet.")
            } catch (e: Exception) {
                showToast("Could not make that face: ${e.message}", true)
            }
        }
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        redoStack.addLast(Snap(docLayout, docImages, docTitle))
        val s = undoStack.removeLast()
        docLayout = s.layout; docImages = s.images; docTitle = s.title
        dirty = true
        refresh()
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        undoStack.addLast(Snap(docLayout, docImages, docTitle))
        val s = redoStack.removeLast()
        docLayout = s.layout; docImages = s.images; docTitle = s.title
        dirty = true
        refresh()
    }

    fun setTitle(title: String) {
        if (!state.open || title == docTitle) return
        setDoc(docLayout, docImages, title)
    }

    fun setMode(aod: Boolean) {
        if (state.aod == aod) return
        state = state.copy(aod = aod, selection = emptySet())
        guides = emptyList()
        refresh(emptySet())
    }

    fun setPreview(pv: PreviewValues) {
        state = state.copy(preview = pv)
        refresh()
    }

    fun markExported() {
        dirty = false
        state = state.copy(dirty = false)
    }

    // ---------- selection ----------

    fun select(id: String, additive: Boolean = false, toggle: Boolean = false) {
        val sel = state.selection.toMutableSet()
        if (toggle || additive) {
            if (sel.contains(id)) sel.remove(id) else sel.add(id)
        } else {
            if (sel.contains(id) && sel.size == 1) return
            sel.clear(); sel.add(id)
        }
        state = state.copy(selection = sel)
    }

    fun clearSelection() {
        if (state.selection.isEmpty()) return
        state = state.copy(selection = emptySet())
    }

    fun setSelection(sel: Set<String>) {
        if (state.selection != sel) state = state.copy(selection = sel)
    }

    fun selectAll() {
        state = state.copy(selection = shown().filter { it.kind != "widget" && !state.locked.contains(it.id) }.map { it.id }.toSet())
    }

    fun toggleLock(id: String) {
        val s = state.locked.toMutableSet()
        if (s.contains(id)) s.remove(id) else s.add(id)
        state = state.copy(locked = s)
    }

    fun toggleHidden(id: String) {
        val s = state.hidden.toMutableSet()
        if (s.contains(id)) s.remove(id) else s.add(id)
        state = state.copy(hidden = s)
    }

    // ---------- dragging on the canvas ----------

    fun beginDrag() {
        dragBase = Snap(docLayout, docImages, docTitle)
        dragEls = readElements(docLayout, docImages, state.screen)
    }

    private fun dragShown(e: Element): Boolean = inMode(dragEls, e, state.aod)

    fun dragMove(dx: Int, dy: Int, snapEnabled: Boolean, zoom: Float) {
        val base = dragBase ?: return
        val ids = state.selection
        val list = dragEls.filter { ids.contains(it.id) && !state.locked.contains(it.id) }
        val group = moversOf(dragEls, list)
        if (group.items.isEmpty()) return
        var ddx = dx
        var ddy = dy
        if (snapEnabled) {
            val res = snapMove(
                dragEls, state.hidden, { dragShown(it) }, group, dx, dy, state.screen.w, state.screen.h,
                max(1f, 6f / zoom), gridStepFor(state.screen.w),
            )
            ddx = res.first.first; ddy = res.first.second; guides = res.second
        } else {
            guides = emptyList()
        }
        val layout = movedLayout(base.layout, group, ddx, ddy, state.screen.w, state.screen.h)
        if (!layout.contentEquals(docLayout)) {
            docLayout = layout
            state = state.copy(els = readElements(layout, docImages, state.screen))
        }
    }

    fun dragResize(dw: Int, dh: Int) {
        val base = dragBase ?: return
        val list = state.selection
        if (list.size != 1) return
        val e = dragEls.firstOrNull { it.id == list.first() } ?: return
        if (state.locked.contains(e.id)) return
        if (e.kind == "image" && e.image >= 0 && e.wPath == null) {
            // Picture layers have no size in the layout: scale the picture. A picture used by other
            // layers is left alone while dragging; the W and H fields make a copy instead.
            if (pictureUseCount(state.els, e.image) > 1) return
            val old = base.images.getOrNull(e.image) ?: return
            val w = clampInt(e.w + dw, 4, max(4, state.screen.w - e.x))
            val h = clampInt(e.h + dh, 4, max(4, state.screen.h - e.y))
            if (w == old.w && h == old.h) return
            val images = base.images.toMutableList()
            images[e.image] = scaledPicture(old, w, h)
            docImages = images
            state = state.copy(els = readElements(base.layout, docImages, state.screen), images = docImages)
            return
        }
        if (e.wPath == null || e.hPath == null) return
        val w = clampInt(e.w + dw, 4, max(4, state.screen.w - e.x))
        val h = clampInt(e.h + dh, 4, max(4, state.screen.h - e.y))
        var layout = patch(base.layout, e.wPath, w)
        layout = patch(layout, e.hPath, h)
        if (!layout.contentEquals(docLayout)) {
            docLayout = layout
            state = state.copy(els = readElements(layout, docImages, state.screen))
        }
    }

    fun cancelDrag() {
        val base = dragBase ?: return
        dragBase = null
        guides = emptyList()
        docLayout = base.layout
        docImages = base.images
        docTitle = base.title
        refresh()
    }

    fun endDrag() {
        val base = dragBase ?: return
        dragBase = null
        guides = emptyList()
        val imagesChanged = base.images.size != docImages.size || base.images.indices.any { base.images[it] !== docImages[it] }
        if (!base.layout.contentEquals(docLayout) || imagesChanged) {
            val afterLayout = docLayout
            val afterImages = docImages
            docLayout = base.layout; docImages = base.images; docTitle = base.title
            undoStack.addLast(base)
            if (undoStack.size > 100) undoStack.removeFirst()
            redoStack.clear()
            dirty = true
            docLayout = afterLayout; docImages = afterImages
        }
        refresh()
    }

    // ---------- inspector changes ----------

    fun placeSelected(x: Int, y: Int) {
        val list = selected().filter { it.placed }
        if (list.isEmpty()) return
        val group = moversOf(state.els, list.filter { !state.locked.contains(it.id) })
        if (group.items.isEmpty()) return
        val b = boundsOf(group.anchors)
        val layout = movedLayout(docLayout, group, x - b.x, y - b.y, state.screen.w, state.screen.h)
        if (!layout.contentEquals(docLayout)) setDoc(layout)
    }

    fun resizeSelected(w: Int?, h: Int?) {
        val list = selected()
        if (list.size != 1) return
        val e = list[0]
        if (state.locked.contains(e.id)) return
        if (e.kind == "image" && e.image >= 0 && e.wPath == null) {
            // A picture element has no width or height in the layout: the watch draws the picture at its
            // own pixel size. To resize it, redraw the picture at the new size.
            resizeImageFor(e, w?.let { clampInt(it, 4, max(4, state.screen.w - e.x)) }, h?.let { clampInt(it, 4, max(4, state.screen.h - e.y)) })
            return
        }
        if (e.wPath == null || e.hPath == null) return
        var layout = docLayout
        if (w != null) layout = patch(layout, e.wPath, clampInt(w, 4, max(4, state.screen.w - e.x)))
        if (h != null) layout = patch(layout, e.hPath, clampInt(h, 4, max(4, state.screen.h - e.y)))
        if (!layout.contentEquals(docLayout)) setDoc(layout)
    }

    fun align(how: String) {
        val list = selected().filter { it.placed }
        if (list.isEmpty()) return
        val sw = state.screen.w
        val sh = state.screen.h
        val ref = if (list.size > 1) boundsOf(moversOf(state.els, list).anchors) else Rect(0, 0, sw, sh)
        var layout = docLayout
        for (el in list) {
            if (el.parent != null && state.selection.contains(el.parent)) continue
            val group = moversOf(state.els, listOf(el))
            val b = boundsOf(group.anchors)
            var dx = 0
            var dy = 0
            when (how) {
                "left" -> dx = ref.x - b.x
                "hcenter" -> dx = Math.round(ref.x + (ref.w - b.w) / 2.0).toInt() - b.x
                "right" -> dx = ref.x + ref.w - b.w - b.x
                "top" -> dy = ref.y - b.y
                "vcenter" -> dy = Math.round(ref.y + (ref.h - b.h) / 2.0).toInt() - b.y
                "bottom" -> dy = ref.y + ref.h - b.h - b.y
            }
            layout = movedLayout(layout, group, dx, dy, sw, sh)
        }
        if (!layout.contentEquals(docLayout)) setDoc(layout)
    }

    fun nudge(dx: Int, dy: Int) {
        val list = selected().filter { it.placed && !state.locked.contains(it.id) }
        if (list.isEmpty()) return
        val group = moversOf(state.els, list)
        val layout = movedLayout(docLayout, group, dx, dy, state.screen.w, state.screen.h)
        if (!layout.contentEquals(docLayout)) setDoc(layout)
    }

    /** Moves the selection to the middle of the screen in one step. */
    fun centerSelected() {
        val list = selected().filter { it.placed && !state.locked.contains(it.id) }
        if (list.isEmpty()) return
        val group = moversOf(state.els, list)
        if (group.items.isEmpty()) return
        val b = boundsOf(group.anchors)
        val dx = Math.round((state.screen.w - b.w) / 2.0).toInt() - b.x
        val dy = Math.round((state.screen.h - b.h) / 2.0).toInt() - b.y
        val layout = movedLayout(docLayout, group, dx, dy, state.screen.w, state.screen.h)
        if (!layout.contentEquals(docLayout)) setDoc(layout)
    }

    fun patchValue(path: com.hwface.editor.core.Path, value: Int) {
        setDoc(patch(docLayout, path, value))
    }

    fun setNumberAlign(el: Element, align: Int) {
        val a = anchorFor(align, el.w, el.h)
        var layout = patch(docLayout, el.alignPath!!, align)
        layout = patch(layout, el.xPath!!, el.x + a.x)
        layout = patch(layout, el.yPath!!, el.y + a.y)
        setDoc(layout)
    }

    fun setHandPivot(el: Element, pxIn: Int, pyIn: Int) {
        val pp = el.pivotPaths ?: return
        val px = max(0, pxIn)
        val py = max(0, pyIn)
        val side = max(4, 2 * max(px, py))
        val cx = el.x + el.w / 2.0
        val cy = el.y + el.h / 2.0
        var layout = patch(patch(docLayout, pp.first, px), pp.second, py)
        val xp = el.xPath!!
        layout = patch(patch(layout, xp, max(0, Math.round(cx - side / 2.0).toInt())), el.yPath!!, max(0, Math.round(cy - side / 2.0).toInt()))
        layout = patch(patch(layout, com.hwface.editor.core.Path(xp.steps, 3), side), com.hwface.editor.core.Path(xp.steps, 4), side)
        setDoc(layout)
    }

    fun updateTextColor(el: Element, hex: String, alpha: Int) {
        val rgb = rgbaFromHex(hex, alpha)
        var layout = docLayout
        el.colorPaths.forEachIndexed { i, p -> layout = patch(layout, p, rgb[i]) }
        setDoc(layout)
    }

    // ---------- removing, copying, duplicating ----------

    private fun removable(e: Element): Boolean = e.name != "Background" && !state.locked.contains(e.id)

    fun removeSelected() {
        val list = selected().filter { removable(it) && !(it.parent != null && state.selection.contains(it.parent)) }
        if (list.isEmpty()) {
            showToast("Nothing to remove. The background and locked layers stay.", true)
            return
        }
        var layout = docLayout
        val els = state.els
        for (e in list.sortedByDescending { el -> els.indexOfFirst { it.id == el.id } }) layout = removeAt(layout, e.path)
        val oldKeep = state.locked.mapNotNull { id -> els.firstOrNull { it.id == id }?.takeIf { it.name == "Background" }?.id }
        state = state.copy(hidden = emptySet(), locked = emptySet())
        setDoc(layout, selection = emptySet())
        if (oldKeep.isNotEmpty()) {
            val newLocked = state.els.filter { it.name == "Background" }.map { it.id }.toSet()
            state = state.copy(locked = newLocked)
        }
    }

    fun copyTimeToAod() {
        val source = state.els.filter { it.kind == "digit" && it.ambient != 1 && familyOf(it.kind, it.source) == "time" }
        if (source.isEmpty()) {
            showToast("The normal screen has no time digits to copy. Use the add button instead.", true)
            return
        }
        viewModelScope.launch {
            try {
                val f = face ?: return@launch
                val baseImages0 = docImages
                val baseLayout0 = docLayout
                val (layout, images) = withContext(Dispatchers.Default) {
                    val images = baseImages0.toMutableList()
                    var layout = baseLayout0
                    val made = HashMap<Int, Int>()
                    for (e in source) {
                        val missing = e.digits.distinct().filter { !made.containsKey(it) }
                        val copies = missing.map { i ->
                            val im = baseImages0[i]
                            val px = toRGBA(im)
                            var k = 0
                            while (k < px.size) {
                                for (c in 0..2) {
                                    px[k + c] = ((px[k + c].toInt() and 255) * 0.6f).roundToInt().toByte()
                                }
                                k += 4
                            }
                            fromRGBA(ARGB8888, im.w, im.h, px, false)
                        }
                        store(images, layout, copies, f).forEachIndexed { k, n -> made[missing[k]] = n }
                        val label = e.path.firstOrNull()?.nth ?: 1
                        val group = fields(layout).filter { it.f == 1 }.getOrNull(label)
                        val kind = group?.data?.let { g -> fields(g).firstOrNull { it.f == 1 }?.v?.toInt() } ?: 1
                        layout = addLayer(
                            layout, kind,
                            com.hwface.editor.core.LayerSpec(
                                kind = "digit", source = e.source, digits = e.digits.map { made[it] ?: 0 },
                                x = e.x, y = e.y, ambient = 1,
                            )
                        ).layout
                    }
                    layout to images.toList()
                }
                setDoc(layout, images)
            } catch (e: Exception) {
                showToast("Could not copy the time digits: ${e.message}", true)
            }
        }
    }

    fun duplicateSelected() {
        val list = selected().filter { it.placed && it.kind != "widget" && it.kind != "other" && !state.locked.contains(it.id) }
        if (list.isEmpty()) {
            showToast("Select a layer to duplicate.", true)
            return
        }
        var layout = docLayout
        val ids = ArrayList<String>()
        for (el in list) {
            val nx = clampInt(el.x + 8, 0, max(0, state.screen.w - el.w))
            val ny = clampInt(el.y + 8, 0, max(0, state.screen.h - el.h))
            val label = el.path.firstOrNull()?.nth ?: 1
            val r = addLayer(layout, label, specOf(el).copy(x = nx, y = ny))
            layout = r.layout
            ids.add(r.id)
        }
        setDoc(layout, selection = ids.toSet())
    }

    fun layerName(e: Element): String = layerAliases[e.id] ?: e.name

    fun renameLayer(id: String, name: String) {
        val trimmed = name.trim()
        layerAliases = if (trimmed.isEmpty()) layerAliases - id else layerAliases + (id to trimmed)
    }

    /** True when a layer is a top-level layer that can change its place in the draw order. */
    fun canReorder(e: Element): Boolean = e.parent == null && e.placed && e.path.size == 2 && e.path[1].f == 5

    private fun layerSig(e: Element): List<Any?> = listOf(
        e.kind, e.source, e.x, e.y, e.w, e.h, e.image, e.digits, e.hasAmbient, e.ambient, e.font, e.align,
    )

    /**
     * Move a top-level layer to another place among the top-level layers of the same group.
     * toIndex is in screen order: 0 is the top layer. It uses the same remove and add steps as bringToFront,
     * so the file format and the export code stay unchanged.
     */
    fun moveLayer(id: String, toIndex: Int) {
        val els = readElements(docLayout, docImages, state.screen)
        val el = els.firstOrNull { it.id == id } ?: return
        if (!canReorder(el)) {
            showToast("Only top-level layers can be reordered.", true)
            return
        }
        val groupPath = el.path[0]
        val siblings = els.filter { canReorder(it) && it.path[0] == groupPath }
        if (siblings.size < 2) return
        val display = siblings.reversed()
        val from = display.indexOfFirst { it.id == id }
        if (from < 0) return
        val target = toIndex.coerceIn(0, display.size - 1)
        if (from == target) return
        val ordered = display.toMutableList().also { it.add(target, it.removeAt(from)) }
        val groupField = fields(docLayout).filter { it.f == 1 }.getOrNull(groupPath.nth) ?: return
        val label = numberFieldInt(groupField.data ?: ByteArray(0), 1)
        var layout = docLayout
        for (plan in ordered.reversed()) {
            val sig = layerSig(plan)
            val cur = readElements(layout, docImages, state.screen)
                .firstOrNull { canReorder(it) && it.path[0] == groupPath && layerSig(it) == sig } ?: continue
            val removed = removeAt(layout, cur.path)
            layout = addLayer(removed, label, specOf(cur)).layout
        }
        if (!layout.contentEquals(docLayout)) {
            val movedSig = layerSig(el)
            val newId = readElements(layout, docImages, state.screen)
                .firstOrNull { canReorder(it) && it.path[0] == groupPath && layerSig(it) == movedSig }?.id ?: id
            setDoc(layout, selection = setOf(newId))
        }
    }

    fun bringToFront() {
        val el = selected().singleOrNull() ?: return
        if (!el.placed || el.path.size != 2 || el.path[1].f != 5) {
            showToast("Only a single top-level layer can be reordered.", true)
            return
        }
        val label = el.path[0].nth
        val removed = removeAt(docLayout, el.path)
        val r = addLayer(removed, label, specOf(el))
        setDoc(r.layout, selection = setOf(r.id))
        showToast("Layer brought to the top.")
    }

    // ---------- pictures made from fonts ----------

    private fun store(images: MutableList<Picture>, layout: ByteArray, fresh: List<Picture>, f: OpenedFace): List<Int> {
        val used = references(layout)
        val before = references(f.layout)
        val free = ArrayList<Int>()
        for (i in 1 until images.size) {
            if (!used.contains(i) && !(i < f.images.size && !before.contains(i))) free.add(i)
        }
        return fresh.map { im ->
            val i = if (free.isNotEmpty()) free.removeAt(0) else images.size
            check(i <= 998) { "too many pictures in this face" }
            if (i == images.size) images.add(im) else images[i] = im
            i
        }
    }

    private fun styleForCtx(family: String, aod: Boolean, screen: Screen, shownEls: List<Element>, images: List<Picture>): GlyphStyle {
        val key = "${if (aod) "aod" else "normal"}:$family"
        return styles.getOrPut(key) {
            val existing = shownEls.firstOrNull { (it.kind == "digit" || it.kind == "number") && familyOf(it.kind, it.source) == family }
            val sc = scaleFor(screen)
            val base = mapOf("time" to listOf(45, 80), "date" to listOf(18, 28), "week" to listOf(64, 26), "month" to listOf(64, 26), "ampm" to listOf(40, 26))
            val im = existing?.let { images.getOrNull(it.digits.firstOrNull() ?: -1) }
            val dims = if (im != null && im.w > 0) listOf(im.w, im.h)
            else base[family]?.map { Math.round(it * sc).toInt() } ?: listOf(Math.round(20 * sc).toInt(), Math.round(32 * sc).toInt())
            GlyphStyle(
                font = "sans-serif", weight = 700, color = if (aod) "#a0a0a0" else "#ffffff", transparent = true, bg = "#000000",
                shadow = "none", shadowColor = "#000000", w = dims[0], h = dims[1],
            )
        }
    }

    fun digitStyle(family: String): GlyphStyle = styleForCtx(family, state.aod, state.screen, shown(), docImages)

    fun restyle(family: String) {
        viewModelScope.launch {
            try {
                val screen = state.screen
                val aod = state.aod
                val els = state.els
                val shownEls = shown()
                val baseLayout = docLayout
                val baseImages = docImages
                val f = face ?: return@launch
                val result = withContext(Dispatchers.Default) {
                    val targets = shownEls.filter { (it.kind == "digit" || it.kind == "number") && familyOf(it.kind, it.source) == family }
                    if (targets.isEmpty()) return@withContext null
                    var layout = baseLayout
                    for (t in targets) layout = setPictures(layout, t.bodyPath, t.digits.map { 0 })
                    val images = baseImages.toMutableList()
                    val longest = HashMap<String, List<Int>>()
                    val style = styleForCtx(family, aod, screen, shownEls, baseImages)
                    for (t in targets.sortedByDescending { it.digits.size }) {
                        val key = labelsFor(t.source, 3).joinToString(",")
                        if (!longest.containsKey(key)) {
                            val made = drawTextPictures(labelsFor(t.source, t.digits.size), style, fontResolver)
                            longest[key] = store(images, layout, made, f)
                        }
                        layout = setPictures(layout, t.bodyPath, longest[key]!!.take(t.digits.size))
                    }
                    var fitted = layout
                    for (el in readElements(layout, images, screen)) {
                        if (el.kind != "digit" && el.kind != "number") continue
                        val x = clampInt(el.x, 0, max(0, screen.w - el.w))
                        val y = clampInt(el.y, 0, max(0, screen.h - el.h))
                        if (x != el.x || y != el.y) fitted = moveTo(fitted, el, x, y)
                    }
                    fitted to images.toList()
                } ?: return@launch
                setDoc(result.first, result.second)
            } catch (e: Exception) {
                showToast("Could not draw the pictures: ${e.message}", true)
            }
        }
    }

    // ---------- adding elements ----------

    fun addElement(item: AddItem) {
        if (item is AddItem.Picture) return // the UI opens the picture picker
        viewModelScope.launch { doAdd(item) }
    }

    private suspend fun doAdd(item: AddItem, quiet: Boolean = false) {
        try {
            val screen = state.screen
            val aod = state.aod
            val shownEls = shown()
            val els = state.els
            val baseLayout = docLayout
            val baseImages = docImages
            val f = face ?: return
            val res = withContext(Dispatchers.Default) { computeAdd(item, screen, aod, shownEls, els, baseLayout, baseImages, f) }
            if (res == null) return
            setDoc(res.first, res.second, selection = res.third.toSet())
            if (!quiet) {
                val count = readElements(res.first, res.second, screen).count { inMode(readElements(res.first, res.second, screen), it, aod) && it.kind != "widget" }
                if (count > 25) showToast("Huawei allows about 25 elements per screen. The band may refuse this face.", true)
            }
        } catch (e: Exception) {
            showToast("Could not add that: ${e.message}", true)
        }
    }

    private fun spot(shownEls: List<Element>, x: Int, w: Int, ht: Int, near: Int, sh: Int): Int {
        val taken = shownEls.filter { it.kind != "widget" && it.name != "Background" && it.x < x + w && it.x + it.w > x }
        fun free(y: Int) = taken.none { y < it.y + it.h + 2 && y + ht + 2 > it.y }
        for (d in 0 until sh) {
            for (y in intArrayOf(near + d, near - d)) {
                if (y >= 4 && y <= sh - ht - 4 && free(y)) return y
            }
        }
        return clampInt(near, 0, max(0, sh - ht))
    }

    private fun storeCtx(images: MutableList<Picture>, layout: ByteArray, fresh: List<Picture>, f: OpenedFace): List<Int> = store(images, layout, fresh, f)

    private fun computeAdd(
        item: AddItem,
        screen: Screen,
        aod: Boolean,
        shownEls: List<Element>,
        els: List<Element>,
        baseLayout: ByteArray,
        baseImages: List<Picture>,
        f: OpenedFace,
    ): Triple<ByteArray, List<Picture>, List<String>>? {
        val sw = screen.w
        val sh = screen.h
        val sc = scaleFor(screen)
        val ambient: Int? = if (screen.aod != null || aod) (if (aod) 1 else 0) else null
        val images = baseImages.toMutableList()
        var layout = baseLayout
        val ids = ArrayList<String>()
        fun addTo(group: Int, spec: com.hwface.editor.core.LayerSpec) {
            val r = addLayer(layout, group, spec)
            layout = r.layout
            ids.add(r.id)
        }
        fun addWidgetLocal(rect: Rect, spec: com.hwface.editor.core.LayerSpec, value: Int): ByteArray {
            val previewBlank = Picture(ARGB8888, rect.w, rect.h, ByteArray(rect.w * rect.h * 4))
            val previewImage = storeCtx(images, layout, listOf(previewBlank), f)[0]
            val tapApp = mapOf(0 to 10, 161 to 10, 2 to 11, 9 to 17, 163 to 17)[value]
            val r = addWidget(layout, WidgetSpec(rect, listOf(spec), previewImage, tapApp))
            ids.add(r.id + ".l0")
            return r.layout
        }
        when (item) {
            is AddItem.Text -> {
                val wide = Math.round(100 * max(1.0, sc * 0.7)).toInt()
                val left = Math.round((sw - wide) / 2.0).toInt()
                val y = spot(shownEls, left, wide, 36, Math.round(sh * 0.68).toInt(), sh)
                val rect = Rect(left, y, wide, 36)
                val spec = com.hwface.editor.core.LayerSpec(
                    kind = "text", x = rect.x, y = rect.y, w = rect.w, h = rect.h, color = rgbaFromHex(if (aod) "#a0a0a0" else "#ffffff"),
                    font = screen.font, align = 1, source = item.source, ambient = ambient,
                )
                if (item.group != null) addTo(item.group, spec) else layout = addWidgetLocal(rect, spec, item.source)
            }
            is AddItem.FontSet -> {
                val set = SETS[item.set] ?: return null
                val group = set.first
                val parts = set.second
                val style = styleForCtx(item.set, aod, screen, shownEls, baseImages)
                val first = parts.maxByOrNull { it.count }!!
                val made = drawTextPictures(labelsFor(first.source, first.count), style, fontResolver)
                val numbers = storeCtx(images, layout, made, f)
                val cols = parts.maxOf { it.col } + 1
                val rows = parts.maxOf { it.row } + 1
                val x0 = Math.round((sw - cols * style.w - (cols - 1) * 4) / 2.0).toInt()
                val total = rows * style.h + (rows - 1) * 12
                val across = cols * style.w + (cols - 1) * 4
                val near = Math.round(sh * when (item.set) {
                    "date" -> 0.79; "week" -> 0.07; "month" -> 0.88; else -> 0.5
                }).toInt()
                val y0 = if (item.set == "time") Math.round((sh - total) / 2.0).toInt() else spot(shownEls, x0, across, total, near, sh)
                for (p in parts) {
                    addTo(
                        group,
                        com.hwface.editor.core.LayerSpec(
                            kind = "digit", source = p.source, digits = numbers.take(p.count), ambient = ambient,
                            x = clampInt(x0 + p.col * (style.w + 4), 0, max(0, sw - style.w)),
                            y = clampInt(y0 + p.row * (style.h + 12), 0, max(0, sh - style.h)),
                        ),
                    )
                }
            }
            is AddItem.Num -> {
                val style = styleForCtx("n${item.source}", aod, screen, shownEls, baseImages)
                val blank = Picture(ARGB8888, style.w, style.h, ByteArray(style.w * style.h * 4))
                val made = drawTextPictures(labelsFor(0, 10), style, fontResolver) + blank
                val numbers = storeCtx(images, layout, made, f)
                val places = SET_SIZES[item.source] ?: 2
                val w = Math.min(sw, places * style.w)
                val x = Math.round((sw - w) / 2.0).toInt()
                val y = spot(shownEls, Math.round((sw - Math.min(sw, places * style.w)) / 2.0).toInt(), w, style.h, Math.round(sh * 0.8).toInt(), sh)
                val spec = com.hwface.editor.core.LayerSpec(
                    kind = "number", source = item.source, digits = numbers.take(10), defaults = listOf(numbers[10], numbers[10]),
                    align = 1, x = x, y = y, w = places * style.w, h = style.h, ambient = ambient,
                )
                layout = addLayer(layout, 1, spec).layout
                val blankPreview = Picture(ARGB8888, w, style.h, ByteArray(w * style.h * 4))
                val previewImage = storeCtx(images, layout, listOf(blankPreview), f)[0]
                layout = baseLayout
                val r = addWidget(
                    layout,
                    WidgetSpec(Rect(x, y, w, style.h), listOf(spec), previewImage, mapOf(0 to 10, 2 to 11, 9 to 17)[item.source]),
                )
                layout = r.layout
                ids.add(r.id + ".l0")
            }
            is AddItem.Hands -> {
                val reach = Math.min(sw, sh) / 2.0
                for (source in item.sources) {
                    val def = when (source) {
                        150 -> Triple(0.5, 0.07, "#ffffff")
                        153 -> Triple(0.76, 0.045, "#ffffff")
                        else -> Triple(0.86, 0.018, "#ff7a1a")
                    }
                    if (aod && source == 154) continue
                    val made = handPicture(
                        Math.round(reach * def.first).toInt(), max(2, Math.round(reach * def.second).toInt()),
                        parseColor(if (aod) "#909090" else def.third),
                    )
                    val image = storeCtx(images, layout, listOf(made.first), f)[0]
                    val side = 2 * max(made.second.x, made.second.y)
                    addTo(
                        1,
                        com.hwface.editor.core.LayerSpec(
                            kind = "hand", image = image, source = source, pivot = made.second, from = 0, to = 360, ambient = ambient,
                            x = Math.round((sw - side) / 2.0).toInt(), y = Math.round((sh - side) / 2.0).toInt(), w = side, h = side,
                        ),
                    )
                }
            }
            is AddItem.Arc -> {
                val rings = els.count { it.kind == "arc" && inMode(els, it, aod) }
                val d = max(40, (Math.round(Math.min(sw, sh) * (0.94 - 0.14 * rings)).toInt()) and 1.inv())
                val lineWidth = max(6, Math.round(Math.min(sw, sh) * 0.04).toInt())
                val color = if (aod) "#707070" else mapOf(163 to "#35d07f", 161 to "#3aa0ff", 157 to "#ff4d5e", 153 to "#ffb020")[item.source] ?: "#35d07f"
                val image = storeCtx(images, layout, listOf(ringPicture(d, lineWidth, parseColor(color))), f)[0]
                val x = Math.round((sw - d) / 2.0).toInt()
                val y = Math.round((sh - d) / 2.0).toInt()
                val spec = com.hwface.editor.core.LayerSpec(
                    kind = "arc", image = image, source = item.source, x = x, y = y, w = d, h = d,
                    centre = Pt(x + d / 2, y + d / 2), radius = Math.round((d - lineWidth) / 2.0).toInt(), lineWidth = lineWidth,
                    from = 0, to = 360, ambient = ambient,
                )
                if (item.group != null) {
                    addTo(item.group, spec)
                } else {
                    layout = addLayer(layout, 1, spec).layout
                    val previewImage = storeCtx(images, layout, listOf(Picture(ARGB8888, d, d, ByteArray(d * d * 4))), f)[0]
                    layout = baseLayout
                    val r = addWidget(layout, WidgetSpec(Rect(x, y, d, d), listOf(spec), previewImage, mapOf(161 to 10, 157 to 11, 163 to 17)[item.source]))
                    layout = r.layout
                    ids.add(r.id + ".l0")
                }
            }
            is AddItem.Bar -> {
                val w = Math.round(sw * if (screen.round) 0.42 else 0.62).toInt()
                val h = Math.round(8 * sc).toInt()
                val left = Math.round((sw - w) / 2.0).toInt()
                val y = spot(shownEls, left, w, h, Math.round(sh * if (screen.round) 0.83 else 0.92).toInt(), sh)
                val image = storeCtx(images, layout, listOf(barPicture(w, h, parseColor(if (aod) "#606060" else "#35d07f"))), f)[0]
                val spec = com.hwface.editor.core.LayerSpec(kind = "bar", source = item.source, image = image, x = left, y = y, w = w, h = h, ambient = ambient)
                if (item.group != null) {
                    addTo(item.group, spec)
                } else {
                    layout = addLayer(layout, 1, spec).layout
                    val previewImage = storeCtx(images, layout, listOf(Picture(ARGB8888, w, h, ByteArray(w * h * 4))), f)[0]
                    layout = baseLayout
                    val r = addWidget(layout, WidgetSpec(Rect(left, y, w, h), listOf(spec), previewImage, mapOf(161 to 10, 163 to 17)[item.source]))
                    layout = r.layout
                    ids.add(r.id + ".l0")
                }
            }
            else -> return null
        }
        return Triple(layout, images.toList(), ids)
    }

    // ---------- editing pictures ----------

    private fun replaceImages(changes: List<Pair<Int, Picture>>) {
        val images = docImages.toMutableList()
        for ((i, im) in changes) if (i in images.indices) images[i] = im
        setDoc(docLayout, images.toList())
    }

    fun addPictureFromBytes(bytes: ByteArray) {
        viewModelScope.launch {
            try {
                val res = withContext(Dispatchers.Default) {
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: error("not a picture")
                    val s = Math.min(1.0, (Math.min(state.screen.w, state.screen.h) * 0.75) / max(bmp.width, bmp.height))
                    val w = max(1, Math.round(bmp.width * s).toInt())
                    val h = max(1, Math.round(bmp.height * s).toInt())
                    val scaled = Bitmap.createScaledBitmap(bmp, w, h, true)
                    val px = IntArray(w * h)
                    scaled.getPixels(px, 0, w, 0, 0, w, h)
                    val rgba = ByteArray(w * h * 4)
                    for (i in px.indices) {
                        val p = px[i]
                        rgba[i * 4] = ((p shr 16) and 255).toByte()
                        rgba[i * 4 + 1] = ((p shr 8) and 255).toByte()
                        rgba[i * 4 + 2] = (p and 255).toByte()
                        rgba[i * 4 + 3] = ((p ushr 24) and 255).toByte()
                    }
                    fromRGBA(ARGB8888, w, h, rgba, false) to w to h
                }
                val f = face ?: return@launch
                val picture = res.first.first
                val w = res.first.second
                val images = docImages.toMutableList()
                val storeList = store(images, docLayout, listOf(picture), f)
                val ambient = if (state.screen.aod != null || state.aod) (if (state.aod) 1 else 0) else null
                val r = addLayer(
                    docLayout, 1,
                    com.hwface.editor.core.LayerSpec(
                        kind = "image", image = storeList[0], x = Math.round((state.screen.w - w) / 2.0).toInt(),
                        y = Math.round((state.screen.h - res.second) / 2.0).toInt(), ambient = ambient,
                    ),
                )
                setDoc(r.layout, images.toList(), selection = setOf(r.id))
            } catch (e: Exception) {
                showToast("Could not read that picture: ${e.message}", true)
            }
        }
    }

    private fun repaint(index: Int, paintBlock: (Canvas, Int, Int) -> Unit) {
        val old = docImages.getOrNull(index) ?: return
        val w = max(1, old.w)
        val h = max(1, old.h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        paintBlock(c, w, h)
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        val rgba = ByteArray(w * h * 4)
        for (i in px.indices) {
            val p = px[i]
            rgba[i * 4] = ((p shr 16) and 255).toByte()
            rgba[i * 4 + 1] = ((p shr 8) and 255).toByte()
            rgba[i * 4 + 2] = (p and 255).toByte()
            rgba[i * 4 + 3] = ((p ushr 24) and 255).toByte()
        }
        replaceImages(listOf(index to fromRGBA(old.fmt, old.w, old.h, rgba, dither)))
    }

    fun replaceImageWithBytes(index: Int, bytes: ByteArray) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.Default) {
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: error("not a picture")
                    val is565 = docImages.getOrNull(index)?.fmt == RGB565
                    val fitMode = fit
                    repaint(index) { g, w, ht ->
                        if (is565) g.drawColor(android.graphics.Color.BLACK)
                        val s = (if (fitMode == "cover") maxOf(w.toFloat() / bmp.width, ht.toFloat() / bmp.height) else minOf(w.toFloat() / bmp.width, ht.toFloat() / bmp.height))
                        val dw = bmp.width * s
                        val dh = bmp.height * s
                        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
                        g.drawBitmap(bmp, null, RectF((w - dw) / 2f, (ht - dh) / 2f, (w + dw) / 2f, (ht + dh) / 2f), paint)
                    }
                }
            } catch (e: Exception) {
                showToast("Could not read that picture: ${e.message}", true)
            }
        }
    }

    fun fillWithColour(index: Int, hex: String) {
        repaint(index) { g, w, ht -> g.drawColor(parseColor(hex)) }
    }

    fun setPlainBarColour(index: Int, hex: String) {
        val old = docImages.getOrNull(index) ?: return
        replaceImages(listOf(index to barPicture(old.w, old.h, parseColor(hex))))
    }

    fun tintImage(index: Int, hex: String) {
        val im = docImages.getOrNull(index) ?: return
        val rgb = rgbaFromHex(hex, 255)
        val px = toRGBA(im)
        var i = 0
        while (i < px.size) {
            px[i] = (((px[i].toInt() and 255) * rgb[0]) / 255).toByte()
            px[i + 1] = (((px[i + 1].toInt() and 255) * rgb[1]) / 255).toByte()
            px[i + 2] = (((px[i + 2].toInt() and 255) * rgb[2]) / 255).toByte()
            i += 4
        }
        replaceImages(listOf(index to fromRGBA(im.fmt, im.w, im.h, px, false)))
    }

    /** Redraws picture [index] at a new pixel size, so a picture layer becomes bigger or smaller on the watch. */
    fun resizeImage(index: Int, w: Int?, h: Int?) {
        val old = docImages.getOrNull(index) ?: return
        val nw = clampInt(w ?: old.w, 4, state.screen.w)
        val nh = clampInt(h ?: old.h, 4, state.screen.h)
        if (nw == old.w && nh == old.h) return
        replaceImages(listOf(index to scaledPicture(old, nw, nh)))
    }

    /**
     * Resizes an image layer. When another layer uses the same picture, the layer gets its own copy
     * first, so the other layers keep their picture.
     */
    private fun resizeImageFor(e: Element, w: Int?, h: Int?) {
        val idx = e.image
        val old = docImages.getOrNull(idx) ?: return
        val nw = clampInt(w ?: old.w, 4, max(4, state.screen.w - e.x))
        val nh = clampInt(h ?: old.h, 4, max(4, state.screen.h - e.y))
        if (nw == old.w && nh == old.h) return
        val fresh = scaledPicture(old, nw, nh)
        if (pictureUseCount(state.els, idx) <= 1) {
            replaceImages(listOf(idx to fresh))
            return
        }
        val f = face ?: return
        try {
            val images = docImages.toMutableList()
            val newIndex = store(images, docLayout, listOf(fresh), f)[0]
            val layout = replaceBlob(docLayout, e.bodyPath, 1, pbImageRef(1, newIndex))
            setDoc(layout, images.toList())
        } catch (ex: Exception) {
            showToast("Could not resize that picture: ${ex.message}", true)
        }
    }

    /** How many places in [els] use picture [index]. */
    private fun pictureUseCount(els: List<Element>, index: Int): Int {
        var n = 0
        for (el in els) {
            if (el.image == index) n++
            n += el.digits.count { it == index }
            if (el.preview == index) n++
        }
        return n
    }

    /** Redraws a picture at a new size, keeping its format (ARGB8888 or RGB565). */
    private fun scaledPicture(old: Picture, nw: Int, nh: Int): Picture {
        val src = pictureToBitmap(old)
        val scaled = Bitmap.createScaledBitmap(src, nw, nh, true)
        val px = IntArray(nw * nh)
        scaled.getPixels(px, 0, nw, 0, 0, nw, nh)
        val rgba = ByteArray(nw * nh * 4)
        for (i in px.indices) {
            val p = px[i]
            rgba[i * 4] = ((p shr 16) and 255).toByte()
            rgba[i * 4 + 1] = ((p shr 8) and 255).toByte()
            rgba[i * 4 + 2] = (p and 255).toByte()
            rgba[i * 4 + 3] = ((p ushr 24) and 255).toByte()
        }
        return fromRGBA(old.fmt, nw, nh, rgba, dither)
    }

    fun restoreOriginalImage(index: Int) {
        val f = face ?: return
        val im = f.images.getOrNull(index) ?: return
        replaceImages(listOf(index to im))
    }

    fun isPictureChanged(index: Int): Boolean {
        val f = face ?: return false
        val before = references(f.layout)
        return index < f.images.size && before.contains(index) && docImages.getOrNull(index) !== f.images[index]
    }

    // ---------- fonts ----------

    fun loadFontFile(name: String, bytes: ByteArray): Boolean {
        return try {
            val safe = name.replace(Regex("\\.[^.]+$"), "").replace(Regex("[\\\"\\\\]"), "")
            val dir = File(getApplication<Application>().cacheDir, "fonts").apply { mkdirs() }
            val file = File(dir, safe + ".ttf")
            file.writeBytes(bytes)
            val tf = Typeface.createFromFile(file)
            customFonts[safe] = tf
            if (!fontNames.contains(safe)) fontNames.add(safe)
            true
        } catch (e: Exception) {
            showToast("Could not load that font: ${e.message}", true)
            false
        }
    }

    // ---------- export ----------

    private fun previewSize(f: OpenedFace, name: String, usual: List<Int>): Pair<Int, Int> {
        val entry = f.entries.firstOrNull { it.name == name }
        if (entry != null) {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(entry.data, 0, entry.data.size, opts)
            if (opts.outWidth > 0 && opts.outHeight > 0) return opts.outWidth to opts.outHeight
        }
        return if (usual.size >= 2) usual[0] to usual[1] else state.screen.w to state.screen.h
    }

    fun buildExportFile(): ByteArray {
        val f = face ?: error("no face is open")
        val screen = state.screen
        val p = painter()
        val els = state.els
        val changed = blankPreview || docLayout !== f.layout || docImages !== f.images || f.entries.none { it.name == "preview/cover.jpg" }
        var images = docImages
        val previews = LinkedHashMap<String, ByteArray>()
        if (changed) {
            images = compact(images, docLayout, f.layout, f.images.size)
            val old = images[0]
            if (old.w > 1 && abs(old.w.toFloat() / old.h - screen.w.toFloat() / screen.h) < 0.05) {
                val list = images.toMutableList()
                list[0] = p.thumbnail(els, docImages, old, blankPreview)
                images = list
            }
            fun previewJpeg(w: Int, h: Int, ambient: Boolean): ByteArray {
                var data = p.jpeg(w, h, els, docImages, ambient, 92)
                for (q in intArrayOf(84, 76, 68, 60)) {
                    if (data.size <= 200 * 1024) break
                    data = p.jpeg(w, h, els, docImages, ambient, q)
                }
                return data
            }
            val cover = previewSize(f, "preview/cover.jpg", screen.cover)
            previews["preview/cover.jpg"] = previewJpeg(cover.first, cover.second, false)
            val icon = previewSize(f, "preview/icon_small.jpg", screen.icon)
            previews["preview/icon_small.jpg"] = previewJpeg(icon.first, icon.second, false)
            if (hasAod(els)) previews["preview/aod.jpg"] = previewJpeg(cover.first, cover.second, true)
        }
        return saveHwt(f, docTitle, docLayout, images, previews)
    }

    /** Runs the Huawei limit checks on a worker thread and updates the Export tab. */
    fun runChecks() {
        if (!state.open || state.checksBusy) return
        state = state.copy(checksBusy = true)
        viewModelScope.launch {
            try {
                val list = validateNow()
                state = state.copy(checks = list, checksBusy = false)
            } catch (e: Exception) {
                state = state.copy(
                    checks = listOf(CheckItem(CheckLevel.Error, "Check failed", e.message ?: "Unknown error")),
                    checksBusy = false,
                )
            }
        }
    }

    /** Checks the face against Huawei Theme Studio and review limits. */
    suspend fun validateNow(): List<CheckItem> = withContext(Dispatchers.Default) {
        if (face == null) return@withContext emptyList()
        val screen = state.screen
        val els = state.els
        val images = docImages
        val p = FacePainter(screen, state.preview, fontResolver, cache)
        val bytes = buildExportFile()
        val zipped = readZip(bytes).associate { it.name to it.data.size }
        val hasAod = hasAod(els)
        val metrics = FaceMetrics(
            fileBytes = bytes.size,
            payloadBytes = (images.sumOf { packedSize(it).toLong() } + docLayout.size).toInt(),
            aodLit = if (hasAod) p.litShare(els, images) else 0f,
            aodRegion = if (hasAod) p.aodRegionMax(els, images) else 0f,
            faceBright = p.brightShare(els, images, false),
            coverBytes = zipped["preview/cover.jpg"] ?: 0,
            iconBytes = zipped["preview/icon_small.jpg"] ?: 0,
            aodPreviewBytes = zipped["preview/aod.jpg"] ?: 0,
        )
        checkFace(screen, docTitle, els, images, docLayout, metrics)
    }

    fun exportAsync(onReady: (ByteArray) -> Unit) {
        if (!state.open) return
        viewModelScope.launch {
            state = state.copy(busy = true)
            try {
                val bytes = withContext(Dispatchers.Default) { buildExportFile() }
                onReady(bytes)
            } catch (e: Exception) {
                showToast("Export failed: ${e.message}", true)
            } finally {
                state = state.copy(busy = false)
            }
        }
    }
}
