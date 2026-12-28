package com.hwface.editor.ui.gallery

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as FaceBounds
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.hwface.editor.core.SCREENS
import com.hwface.editor.core.Screen
import com.hwface.editor.ui.editor.ChoiceChips
import com.hwface.editor.ui.editor.ColourRow
import com.hwface.editor.ui.editor.DropdownField
import com.hwface.editor.ui.editor.EditorViewModel
import com.hwface.editor.ui.editor.Note
import com.hwface.editor.ui.editor.SectionTitle
import com.hwface.editor.ui.editor.TextInputField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private val GALLERY_FONT_NAMES = mapOf(
    "sans-serif" to "Sans", "serif" to "Serif", "monospace" to "Mono", "cursive" to "Handwriting", "system-ui" to "System",
)

private fun galleryNameOf(ctx: Context, uri: Uri): String {
    try {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val n = c.getString(0)
                if (!n.isNullOrBlank()) return n
            }
        }
    } catch (e: Exception) {
        // fall through
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: "photo"
}

private class ViewTransform(val z: Float, val ox: Float, val oy: Float)

private fun transformFor(viewSize: IntSize, sc: Screen): ViewTransform {
    val w = viewSize.width.toFloat().coerceAtLeast(1f)
    val h = viewSize.height.toFloat().coerceAtLeast(1f)
    val z = maxOf(0.1f, min((w - 80f) / sc.w, (h - 80f) / sc.h))
    return ViewTransform(z, (w - sc.w * z) / 2f, (h - sc.h * z) / 2f)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(editor: EditorViewModel, onBack: () -> Unit, onOpenEditor: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val gvm: GalleryViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val ui = gvm.ui
    val density = LocalDensity.current
    var sheetOpen by remember { mutableStateOf(false) }
    var showCompare by remember { mutableStateOf(false) }
    var split by remember { mutableStateOf(0.5f) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var pendingBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingName by remember { mutableStateOf("my-photo.hwt") }
    val snackbarHost = remember { SnackbarHostState() }

    LaunchedEffect(gvm.snack) {
        val s = gvm.snack
        if (s != null) {
            snackbarHost.showSnackbar(s)
            gvm.snack = null
        }
    }

    val photoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = withContext(Dispatchers.IO) {
                    try {
                        ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    } catch (e: Exception) {
                        null
                    }
                }
                if (bytes != null) gvm.setPhoto(bytes, galleryNameOf(ctx, uri)) else gvm.snack = "Could not read that picture."
            }
        }
    }
    val fontLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = withContext(Dispatchers.IO) {
                    try {
                        ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    } catch (e: Exception) {
                        null
                    }
                }
                if (bytes != null) {
                    val name = galleryNameOf(ctx, uri)
                    if (gvm.loadFontFile(name, bytes)) {
                        val safe = name.replace(Regex("\\.[^.]+$"), "").replace(Regex("[\"\\\\]"), "")
                        gvm.updateOpt(gvm.ui.opt.copy(font = safe))
                    }
                } else gvm.snack = "Could not read that font."
            }
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val bytes = pendingBytes
        val name = pendingName
        pendingBytes = null
        if (uri != null && bytes != null) {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } }
                    editor.markExported()
                    editor.showToast("Saved $name (${Math.round(bytes.size / 1024.0)} KB). Open it with Gadgetbridge on your phone.")
                } catch (e: Exception) {
                    gvm.snack = "Export failed: ${e.message}"
                }
            }
        }
    }

    fun startExport() {
        scope.launch {
            val build = gvm.buildFace() ?: return@launch
            editor.load(build.opened, build.name, build.layout, build.images)
            try {
                val bytes = withContext(Dispatchers.Default) { editor.buildExportFile() }
                val name = (build.name.replace(Regex("[^\\p{L}\\p{N}_-]+"), "-").trim('-').ifEmpty { "my-photo" }) + ".hwt"
                pendingBytes = bytes
                pendingName = name
                exportLauncher.launch(name)
            } catch (e: Exception) {
                gvm.snack = "Export failed: ${e.message}"
            }
        }
    }

    BackHandler { if (showCompare) showCompare = false else onBack() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            SnackbarHost(snackbarHost, Modifier.navigationBarsPadding().padding(bottom = 12.dp)) { data ->
                Snackbar(snackbarData = data)
            }
        },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                title = {
                    Column {
                        Text("Gallery face", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (ui.hasPhoto) "Drag the picture or the clock. Pinch to zoom or resize." else "Choose a picture to start.",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showCompare = true }, enabled = ui.hasPhoto && ui.compareFull != null) {
                        Icon(Icons.Default.Compare, contentDescription = "Compare with original")
                    }
                    IconButton(onClick = { startExport() }, enabled = ui.hasPhoto) {
                        Icon(Icons.Default.Save, contentDescription = "Export .hwt", tint = MaterialTheme.colorScheme.primary)
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { sheetOpen = true },
                icon = { Icon(Icons.Default.Tune, contentDescription = null) },
                text = { Text("Adjust") },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            val sc = galleryScreen(ui.opt)
            Canvas(
                Modifier
                    .fillMaxSize()
                    .onSizeChanged { viewSize = it }
                    .pointerInput(Unit) {
                        val touchPx = with(density) { 28.dp.toPx() }
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val tr0 = transformFor(viewSize, galleryScreen(gvm.ui.opt))
                            fun toFace(pos: Offset): Offset = Offset((pos.x - tr0.ox) / tr0.z, (pos.y - tr0.oy) / tr0.z)
                            val layout0 = gvm.arrangeNow()
                            val box0 = layout0?.box
                            fun whatAt(fx: Float, fy: Float): String {
                                if (box0 != null) {
                                    val b = box0
                                    val dist = hypot(fx - (b.x + b.w), fy - (b.y + b.h)) * tr0.z
                                    if (dist < touchPx) return "size"
                                    if (fx >= b.x - 6 && fx <= b.x + b.w + 6 && fy >= b.y - 6 && fy <= b.y + b.h + 6) return "block"
                                }
                                return "photo"
                            }
                            if (gvm.photo == null) {
                                down.consume()
                                // Wait for the finger to lift, then treat it as a tap on the empty preview.
                                var pressed = true
                                while (pressed) pressed = awaitPointerEvent().changes.any { it.pressed }
                                photoLauncher.launch(arrayOf("image/*"))
                                return@awaitEachGesture
                            }
                            var mode = "single"
                            var what = whatAt(toFace(down.position).x, toFace(down.position).y)
                            var last = toFace(down.position)
                            var start = last
                            var blockStart = box0?.let { Pair(it.x.toFloat(), it.y.toFloat()) } ?: Pair(0f, 0f)
                            val centre0 = box0?.let { Offset(it.x + it.w / 2f, it.y + it.h / 2f) }
                            var far0 = if (centre0 != null) hypot(last.x - centre0.x, last.y - centre0.y) else 1f
                            var sizeStart = gvm.ui.currentSize
                            var downTime = System.currentTimeMillis()
                            var moved = false
                            down.consume()
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break
                                if (pressed.size >= 2) {
                                    if (mode != "pinch") {
                                        mode = "pinch"
                                        val tr = transformFor(viewSize, galleryScreen(gvm.ui.opt))
                                        val mid = event.calculateCentroid(useCurrent = true)
                                        val fx = (mid.x - tr.ox) / tr.z
                                        val fy = (mid.y - tr.oy) / tr.z
                                        val b = gvm.arrangeNow()?.box
                                        what = if (b != null && fx >= b.x - 6 && fx <= b.x + b.w + 6 && fy >= b.y - 6 && fy <= b.y + b.h + 6) "pinchSize" else "pinch"
                                    }
                                    val zoomChange = event.calculateZoom()
                                    val panChange = event.calculatePan()
                                    if (zoomChange != 1f) {
                                        if (what == "pinchSize") gvm.setSize(gvm.ui.currentSize * zoomChange)
                                        else if (gvm.photo != null) {
                                            val tr = transformFor(viewSize, galleryScreen(gvm.ui.opt))
                                            val c = event.calculateCentroid(useCurrent = true)
                                            val fx = (c.x - tr.ox) / tr.z
                                            val fy = (c.y - tr.oy) / tr.z
                                            gvm.zoomPhotoTo(gvm.crop.zoom * zoomChange, fx, fy)
                                            gvm.panPhoto(panChange.x / tr.z / 2f, panChange.y / tr.z / 2f)
                                        }
                                    }
                                    event.changes.forEach { it.consume() }
                                    moved = true
                                } else if (mode == "single") {
                                    val ch = pressed.first()
                                    val tr = transformFor(viewSize, galleryScreen(gvm.ui.opt))
                                    val pos = ch.position
                                    val fx = (pos.x - tr.ox) / tr.z
                                    val fy = (pos.y - tr.oy) / tr.z
                                    if (!moved && hypot(pos.x - down.position.x, pos.y - down.position.y) > 4f) moved = true
                                    if (moved) {
                                        when (what) {
                                            "photo" -> gvm.panPhoto((fx - last.x), (fy - last.y))
                                            "block" -> gvm.moveBlock(blockStart.first + (fx - start.x), blockStart.second + (fy - start.y))
                                            "size" -> {
                                                val centre = centre0
                                                if (centre != null && far0 > 1f) {
                                                    val far = hypot(fx - centre.x, fy - centre.y)
                                                    gvm.setSize(sizeStart * (far / far0))
                                                }
                                            }
                                        }
                                    }
                                    last = Offset(fx, fy)
                                    ch.consume()
                                } else {
                                    event.changes.forEach { it.consume() }
                                }
                            }
                            if (mode == "single" && !moved && System.currentTimeMillis() - downTime < 350 && what == "photo" && gvm.photo == null) {
                                photoLauncher.launch(arrayOf("image/*"))
                            }
                        }
                    }
            ) {
                val av = gvm.artVersion
                val optNow = gvm.ui.opt
                val scNow = galleryScreen(optNow)
                val tr = transformFor(viewSize, scNow)
                // The face itself, at its real pixel size then scaled (pixelated look on purpose).
                drawIntoCanvas { c ->
                    val nc = c.nativeCanvas
                    val p = Path()
                    if (scNow.round) {
                        val rad = min(scNow.w, scNow.h) * tr.z / 2f
                        val cx = scNow.w * tr.z / 2f + tr.ox
                        val cy = scNow.h * tr.z / 2f + tr.oy
                        p.addOval(FaceBounds(cx - rad, cy - rad, cx + rad, cy + rad), Path.Direction.CW)
                    } else {
                        val r = min(scNow.w, scNow.h) * tr.z * 0.12f
                        p.addRoundRect(RoundRect(FaceBounds(tr.ox, tr.oy, tr.ox + scNow.w * tr.z, tr.oy + scNow.h * tr.z), CornerRadius(r, r)), Path.Direction.CW)
                    }
                    nc.save()
                    nc.clipPath(p)
                    gvm.drawPreview(nc, tr.ox, tr.oy, tr.z)
                    nc.restore()
                }
                // frame
                if (scNow.round) {
                    drawCircle(Color(0xFF5B6675), radius = min(scNow.w, scNow.h) * tr.z / 2f, center = Offset(tr.ox + scNow.w * tr.z / 2f, tr.oy + scNow.h * tr.z / 2f), style = Stroke(1.5.dp.toPx()))
                } else {
                    val r = min(scNow.w, scNow.h) * tr.z * 0.12f
                    val w = scNow.w * tr.z
                    val h = scNow.h * tr.z
                    drawRoundRect(Color(0xFF5B6675), topLeft = Offset(tr.ox, tr.oy), size = Size(w, h), cornerRadius = CornerRadius(r, r), style = Stroke(1.5.dp.toPx()))
                }
                // block outline and resize handle
                val layout = gvm.arrangeNow()
                if (layout != null) {
                    val b = layout.box
                    val left = tr.ox + b.x * tr.z
                    val top = tr.oy + b.y * tr.z
                    val bw = b.w * tr.z
                    val bh = b.h * tr.z
                    val primary = Color(0xFF0D99FF)
                    drawRect(primary.copy(alpha = 0.85f), topLeft = Offset(left, top), size = Size(bw, bh), style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
                    val corner = Offset(left + bw, top + bh)
                    drawCircle(Color.White, 11.dp.toPx(), corner)
                    drawCircle(primary, 11.dp.toPx(), corner, style = Stroke(2.5.dp.toPx()))
                    drawCircle(primary, 3.5.dp.toPx(), corner)
                }
                // pixel grid when the face is drawn big
                if (tr.z >= 3f) {
                    // subtle pixel grid on top of the photo block, helps judging sharpness
                }
            }

            if (!ui.hasPhoto) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    Button(onClick = { photoLauncher.launch(arrayOf("image/*")) }, shape = RoundedCornerShape(16.dp), modifier = Modifier.height(56.dp)) {
                        Icon(Icons.Default.PhotoCamera, contentDescription = null)
                        Spacer(Modifier.width(10.dp))
                        Text("Choose picture")
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Tap the preview to choose a photo", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (ui.building || ui.tiles.isEmpty() && ui.hasPhoto) {
                Text("Drawing\u2026", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.align(Alignment.TopCenter).padding(10.dp))
            }
        }
    }

    if (sheetOpen) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { sheetOpen = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            GallerySheet(
                gvm = gvm,
                onChoosePicture = { photoLauncher.launch(arrayOf("image/*")) },
                onLoadFont = { fontLauncher.launch(arrayOf("*/*")) },
                onCompare = { sheetOpen = false; showCompare = true },
                onExport = { sheetOpen = false; startExport() },
                onEdit = {
                    scope.launch {
                        val build = gvm.buildFace() ?: return@launch
                        editor.load(build.opened, build.name, build.layout, build.images)
                        sheetOpen = false
                        onOpenEditor()
                    }
                },
            )
        }
    }

    if (showCompare && ui.compareFull != null && ui.compareKept != null) {
        GalleryCompare(
            gvm = gvm,
            split = split,
            onSplit = { split = it.coerceIn(0f, 1f) },
            onDone = { showCompare = false },
        )
    }
}

@Composable
private fun GallerySlider(label: String, value: Float, min: Float, max: Float, enabled: Boolean = true, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
        }
        Slider(
            value = value.coerceIn(min, maxOf(min + 0.0001f, max)),
            onValueChange = onChange,
            valueRange = min..maxOf(min + 0.0001f, max),
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().height(40.dp),
        )
    }
}

@Composable
private fun GallerySheet(
    gvm: GalleryViewModel,
    onChoosePicture: () -> Unit,
    onLoadFont: () -> Unit,
    onCompare: () -> Unit,
    onExport: () -> Unit,
    onEdit: () -> Unit,
) {
    val ui = gvm.ui
    val opt = ui.opt
    val devices = remember { SCREENS.values.filter { !it.xml && !it.untested }.sortedBy { if (it.code == "HWHD07") 0 else 1 } }
    val layout = gvm.arrangeNow()
    val sliders = gvm.photoSliders()
    Column(
        Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SectionTitle("Picture")
        Button(onClick = onChoosePicture, modifier = Modifier.fillMaxWidth()) { Text(if (ui.hasPhoto) "Choose another picture" else "Choose picture") }
        GallerySlider("Zoom", gvm.crop.zoom, 1f, 5f, enabled = ui.hasPhoto) { gvm.zoomPhotoTo(it) }
        GallerySlider("Left\u2013right", sliders.first, 0f, 1f, enabled = ui.hasPhoto) { gvm.slidePhoto(it, null) }
        GallerySlider("Up\u2013down", sliders.second, 0f, 1f, enabled = ui.hasPhoto) { gvm.slidePhoto(null, it) }

        SectionTitle("Clock, date and widget")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Size", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { gvm.setSize(gvm.ui.currentSize - 0.05f) }, modifier = Modifier.size(48.dp)) { Icon(Icons.Default.Remove, contentDescription = "Smaller") }
            Text("${Math.round(ui.currentSize * 100)}%", style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(52.dp))
            IconButton(onClick = { gvm.setSize(gvm.ui.currentSize + 0.05f) }, modifier = Modifier.size(48.dp)) { Icon(Icons.Default.Add, contentDescription = "Bigger") }
        }
        GallerySlider("Size slider", ui.currentSize, GALLERY_SMALLEST, maxOf(GALLERY_SMALLEST + 0.01f, ui.largest)) { gvm.setSize(it) }
        ChoiceChips(listOf("Top", "Middle", "Bottom"), listOf("top", "middle", "bottom").indexOf(opt.place), { gvm.setPlace(listOf("top", "middle", "bottom")[it]) })
        if (layout != null) {
            GallerySlider("Left\u2013right (clock)", layout.box.x.toFloat(), layout.bleed.toFloat(), maxOf(layout.bleed + 0.01f, layout.freeX.toFloat())) { gvm.slideX(it) }
            GallerySlider("Up\u2013down (clock)", layout.box.y.toFloat(), layout.bleed.toFloat(), maxOf(layout.bleed + 0.01f, layout.freeY.toFloat())) { gvm.moveBlock(layout.box.x.toFloat(), it) }
        }
        ColourRow("Colour", opt.color) { gvm.updateOpt(gvm.ui.opt.copy(color = it)) }
        DropdownField(
            "Font",
            gvm.fontNames.map { it to (GALLERY_FONT_NAMES[it] ?: it) },
            opt.font,
            { gvm.updateOpt(gvm.ui.opt.copy(font = it)) },
            Modifier.fillMaxWidth(),
        )
        Text("Weight", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ChoiceChips(
            listOf("Light", "Regular", "Bold", "Black"),
            listOf(300, 400, 700, 900).indexOf(opt.weight).coerceAtLeast(0),
            { gvm.updateOpt(gvm.ui.opt.copy(weight = listOf(300, 400, 700, 900)[it])) },
        )
        OutlinedButton(onClick = onLoadFont, modifier = Modifier.fillMaxWidth()) { Text("Load a font file\u2026") }
        SwitchRow("Show date", opt.date) { gvm.updateOpt(gvm.ui.opt.copy(date = it)) }
        SwitchRow("Clock on two lines (can be bigger)", opt.stacked) { gvm.updateOpt(gvm.ui.opt.copy(stacked = it)) }
        Text("Shadow", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ChoiceChips(
            listOf("None", "Soft", "Hard"),
            listOf("none", "soft", "hard").indexOf(opt.shadow).coerceAtLeast(0),
            { gvm.updateOpt(gvm.ui.opt.copy(shadow = listOf("none", "soft", "hard")[it])) },
        )
        Text("Behind it", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ChoiceChips(
            listOf("Nothing", "Gradient shadow", "Blur"),
            listOf("none", "dim", "blur").indexOf(opt.backdrop).coerceAtLeast(0),
            { gvm.updateOpt(gvm.ui.opt.copy(backdrop = listOf("none", "dim", "blur")[it])) },
        )
        GallerySlider("Strength", opt.strength, 0f, 1f, enabled = opt.backdrop != "none") { gvm.updateOpt(gvm.ui.opt.copy(strength = it)) }
        DropdownField("Under the clock", GALLERY_WIDGETS, opt.widget, { gvm.updateOpt(gvm.ui.opt.copy(widget = it)) }, Modifier.fillMaxWidth())

        SectionTitle("File size")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QUALITY.keys.forEach { q ->
                val tile = ui.tiles[q]
                val on = q == opt.quality
                Card(
                    onClick = { gvm.updateOpt(gvm.ui.opt.copy(quality = q)) },
                    modifier = Modifier.width(108.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    border = if (on) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                ) {
                    Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.size(width = 88.dp, height = 110.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (tile != null) {
                                Image(bitmap = tile.image, contentDescription = QUALITY[q]?.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                            } else {
                                Text("\u2026", color = Color.White)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(QUALITY[q]?.name ?: q, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        Text(if (tile != null) "${tile.kb} KB" else "\u2026", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        OutlinedButton(onClick = onCompare, enabled = ui.hasPhoto && ui.compareFull != null, modifier = Modifier.fillMaxWidth()) { Text("Compare with original") }
        SwitchRow("Blank preview in the watch\u2019s list (saves space)", ui.blankPreview) { gvm.setBlankPreview(it) }
        Text(if (!ui.hasPhoto) "" else if (ui.chosenKb == null) "Working out the size\u2026" else "About ${ui.chosenKb} KB goes to the watch.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        SectionTitle("Device and name")
        DropdownField("For", devices.map { it.code to "${it.name} (${it.w}\u00d7${it.h})" }, opt.code, { gvm.updateOpt(gvm.ui.opt.copy(code = it)) }, Modifier.fillMaxWidth())
        TextInputField("Name", ui.name, { gvm.setName(it) }, Modifier.fillMaxWidth())
        Button(onClick = onExport, enabled = ui.hasPhoto, modifier = Modifier.fillMaxWidth()) { Text("Export .hwt") }
        FilledTonalButton(onClick = onEdit, enabled = ui.hasPhoto, modifier = Modifier.fillMaxWidth()) { Text("Fine-tune in the editor") }
        Note("Everything is computed on this phone. The photo is packed in the watch's own formats; the size above is what the watch receives.")
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun GalleryCompare(gvm: GalleryViewModel, split: Float, onSplit: (Float) -> Unit, onDone: () -> Unit) {
    BackHandler { onDone() }
    val ui = gvm.ui
    val opt = ui.opt
    val full = ui.compareFull
    val kept = ui.compareKept
    if (full == null || kept == null) return
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${QUALITY[opt.quality]?.name ?: ""} \u00b7 ${ui.chosenKb ?: 0} KB", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Left: your photo in full colour. Right: what the watch gets.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onDone) { Text("Done") }
            }
            var viewSize by remember { mutableStateOf(IntSize.Zero) }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .onSizeChanged { viewSize = it }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                fun update(x: Float) {
                                    val tr = transformFor(viewSize, galleryScreen(opt))
                                    onSplit((x - tr.ox) / tr.z / galleryScreen(opt).w)
                                }
                                update(down.position.x)
                                down.consume()
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pressed = event.changes.filter { it.pressed }
                                    if (pressed.isEmpty()) break
                                    update(pressed.first().position.x)
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        },
                ) {
                    val sc = galleryScreen(opt)
                    val tr = transformFor(viewSize, sc)
                    val z = tr.z
                    val clip = Path()
                    if (sc.round) {
                        val rad = min(sc.w, sc.h) * z / 2f
                        val cx = tr.ox + sc.w * z / 2f
                        val cy = tr.oy + sc.h * z / 2f
                        clip.addOval(FaceBounds(cx - rad, cy - rad, cx + rad, cy + rad), Path.Direction.CW)
                    } else {
                        val r = min(sc.w, sc.h) * z * 0.12f
                        clip.addRoundRect(RoundRect(FaceBounds(tr.ox, tr.oy, tr.ox + sc.w * z, tr.oy + sc.h * z), CornerRadius(r, r)), Path.Direction.CW)
                    }
                    clipPath(clip) {
                        val fullBmp = full.asAndroidBitmap()
                        val keptBmp = kept.asAndroidBitmap()
                        drawIntoCanvas { c ->
                            val nc = c.nativeCanvas
                            nc.save()
                            nc.translate(tr.ox, tr.oy)
                            nc.scale(z, z)
                            val p = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
                            p.isFilterBitmap = false
                            nc.drawBitmap(fullBmp, 0f, 0f, p)
                            val at = Math.round(split * sc.w)
                            val src = android.graphics.Rect(at, 0, sc.w, sc.h)
                            val dst = android.graphics.Rect(at, 0, sc.w, sc.h)
                            nc.drawBitmap(keptBmp, src, dst, p)
                            nc.restore()
                        }
                    }
                    val lx = tr.ox + split * sc.w * z
                    drawLine(Color(0xFF0D99FF), Offset(lx, tr.oy), Offset(lx, tr.oy + sc.h * z), 2.5.dp.toPx())
                    val grip = 18.dp.toPx()
                    drawCircle(Color(0xFF0D99FF), grip / 2, Offset(lx, tr.oy + sc.h * z / 2f))
                    drawCircle(Color.White, grip / 4, Offset(lx, tr.oy + sc.h * z / 2f))
                }
            }
            Slider(value = split, onValueChange = onSplit, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QUALITY.keys.forEach { q ->
                    val on = q == opt.quality
                    Surface(
                        onClick = { gvm.updateOpt(gvm.ui.opt.copy(quality = q)) },
                        shape = RoundedCornerShape(20.dp),
                        color = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Box(Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                            Text(QUALITY[q]?.name ?: q, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}
