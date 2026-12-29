package com.hwface.editor.ui.editor

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.hwface.editor.ui.theme.CardShape
import com.hwface.editor.ui.theme.PillShape
import com.hwface.editor.ui.theme.SheetShape
import com.hwface.editor.ui.theme.expressivePress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private enum class SheetKind { Layers, Add, Inspector }

private fun nameOf(ctx: Context, uri: Uri): String {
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
    return uri.lastPathSegment?.substringAfterLast('/') ?: "file"
}

private suspend fun readUri(ctx: Context, uri: Uri): ByteArray? =
    withContext(Dispatchers.IO) {
        try {
            ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        } catch (e: Exception) {
            null
        }
    }

@Composable
fun EditorScreen(vm: EditorViewModel, onBack: () -> Unit, onPreview: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val st = vm.state
    var sheet by remember { mutableStateOf<SheetKind?>(null) }
    var showRename by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }
    var replaceIndex by remember { mutableStateOf(-1) }
    var pendingFontFamily by remember { mutableStateOf("time") }
    var pendingBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingName by remember { mutableStateOf("my-face.hwt") }
    var sheetShown by remember { mutableStateOf<SheetKind?>(null) }
    var sheetDrag by remember { mutableStateOf(0f) }
    var sheetDragging by remember { mutableStateOf(false) }
    val closeDrag = with(LocalDensity.current) { 72.dp.toPx() }
    val control = remember { CanvasControl() }

    val replaceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && replaceIndex >= 0) {
            scope.launch {
                val bytes = readUri(ctx, uri)
                if (bytes != null) vm.replaceImageWithBytes(replaceIndex, bytes)
                else vm.showToast("Could not read that picture.", true)
            }
        }
    }
    val addPictureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = readUri(ctx, uri)
                if (bytes != null) vm.addPictureFromBytes(bytes) else vm.showToast("Could not read that picture.", true)
            }
        }
    }
    val fontLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = readUri(ctx, uri)
                if (bytes == null) {
                    vm.showToast("Could not read that font.", true)
                } else {
                    val name = nameOf(ctx, uri)
                    if (vm.loadFontFile(name, bytes)) {
                        val safe = name.replace(Regex("\\.[^.]+$"), "").replace(Regex("[\"\\\\]"), "")
                        val family = pendingFontFamily
                        val style = vm.digitStyle(family)
                        style.font = safe
                        vm.restyle(family)
                    }
                }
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
                    vm.markExported()
                    val size = Math.round(bytes.size / 1024.0).toInt()
                    val base = "Saved $name ($size KB). Open it with Gadgetbridge on your phone." + if (vm.state.screen.code == "HWHD07") "" else " Not tested on this device yet."
                    val lit = if (vm.hasAod()) vm.state.aodLit else 0f
                    val limit = vm.state.screen.aod?.limit ?: 20
                    if (lit > limit) vm.showToast("$base Warning: the AOD lights ${"%.0f".format(lit)}% of the screen; Huawei's limit is $limit%.", true)
                    else vm.showToast(base)
                } catch (e: Exception) {
                    vm.showToast("Export failed: ${e.message}", true)
                }
            }
        }
    }

    fun startExport() {
        if (!vm.state.open) return
        pendingName = (vm.state.title.replace(Regex("[^\\p{L}\\p{N}_-]+"), "-").trim('-').ifEmpty { "my-face" }) + ".hwt"
        vm.exportAsync { bytes ->
            pendingBytes = bytes
            exportLauncher.launch(pendingName)
        }
    }

    fun requestBack() {
        if (vm.state.dirty) showDiscard = true else onBack()
    }
    BackHandler {
        if (sheet != null) sheet = null else requestBack()
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        EditorTopBar(
            vm = vm,
            onBack = { requestBack() },
            onRename = { showRename = true },
            onExport = { startExport() },
        )
        Column(Modifier.fillMaxWidth().weight(1f)) {
            Column(Modifier.fillMaxWidth().weight(1f)) {
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    FaceCanvas(vm, Modifier.fillMaxSize(), control, refitKey = (sheet ?: sheetShown) != null)
                    if (st.open && st.els.none { it.kind != "widget" && it.name != "Background" }) {
                        Surface(
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp),
                            shape = PillShape,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                        ) {
                            Text(
                                "Tap Add to place your first element",
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            )
                        }
                    }
                    if (st.busy) {
                        Text(
                            "Working\u2026", style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                val playSource = remember { MutableInteractionSource() }
                val zoomOutSource = remember { MutableInteractionSource() }
                val zoomFitSource = remember { MutableInteractionSource() }
                val zoomInSource = remember { MutableInteractionSource() }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onPreview, enabled = st.open, interactionSource = playSource,
                        modifier = Modifier.size(48.dp).expressivePress(playSource, st.open),
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Full-screen preview")
                    }
                    Spacer(Modifier.weight(1f))
                    Surface(shape = PillShape, color = MaterialTheme.colorScheme.surface) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { control.zoomBy(0.8f) }, interactionSource = zoomOutSource,
                                modifier = Modifier.size(48.dp).expressivePress(zoomOutSource),
                            ) {
                                Icon(Icons.Default.Remove, contentDescription = "Zoom out")
                            }
                            Box(
                                Modifier.widthIn(min = 60.dp).heightIn(min = 48.dp)
                                    .clickable(
                                        interactionSource = zoomFitSource,
                                        indication = LocalIndication.current,
                                        onClickLabel = "Fit to screen",
                                    ) { control.fit() }
                                    .expressivePress(zoomFitSource, pressedScale = 0.9f),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("${(control.zoom * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 8.dp))
                            }
                            IconButton(
                                onClick = { control.zoomBy(1.25f) }, interactionSource = zoomInSource,
                                modifier = Modifier.size(48.dp).expressivePress(zoomInSource),
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Zoom in")
                            }
                        }
                    }
                }
                if (st.selection.isEmpty()) Spacer(Modifier.height(8.dp))
                AnimatedVisibility(
                    visible = st.selection.isNotEmpty(),
                    enter = expandVertically(spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow), expandFrom = Alignment.Bottom) + fadeIn(tween(160)),
                    exit = shrinkVertically(tween(160), shrinkTowards = Alignment.Bottom) + fadeOut(tween(120)),
                ) {
                    SelectionToolbar(vm)
                }
            }
            LaunchedEffect(sheet) {
                if (sheet != null) sheetShown = sheet
                else if (sheetShown != null) {
                    delay(160)
                    sheetShown = null
                }
            }
            val current = sheet ?: sheetShown
            val sheetProgress by animateFloatAsState(
                targetValue = if (sheet != null) 1f else 0f,
                animationSpec = if (sheet != null) spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow) else tween(150),
                label = "sheetProgress",
            )
            val sheetRest by animateFloatAsState(
                targetValue = if (sheetDragging) sheetDrag else 0f,
                animationSpec = if (sheetDragging) snap() else spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
                label = "sheetRest",
            )
            if (current == null) {
                EditorBottomBar(onSelect = { sheet = it })
            } else {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1.05f)
                        .graphicsLayer {
                            translationY = (1f - sheetProgress) * size.height * 0.4f + sheetRest
                            alpha = sheetProgress.coerceIn(0f, 1f)
                        },
                    shape = SheetShape,
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .pointerInput(current) {
                                    detectVerticalDragGestures(
                                        onDragStart = {
                                            sheetDragging = true
                                            sheetDrag = 0f
                                        },
                                        onVerticalDrag = { change, amount ->
                                            change.consume()
                                            sheetDrag = (sheetDrag + amount).coerceAtLeast(0f)
                                        },
                                        onDragEnd = {
                                            sheetDragging = false
                                            if (sheetDrag > closeDrag) sheet = null
                                        },
                                        onDragCancel = { sheetDragging = false },
                                    )
                                }
                                .clickable { sheet = null }
                                .semantics { contentDescription = "Close panel" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier.width(40.dp).height(4.dp).clip(RoundedCornerShape(2.dp))
                                    .background(MaterialTheme.colorScheme.outline),
                            )
                        }
                        AnimatedContent(
                            targetState = current,
                            modifier = Modifier.weight(1f, fill = false),
                            transitionSpec = {
                                (fadeIn(tween(200)) + slideInVertically(spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)) { it / 20 }) togetherWith
                                    (fadeOut(tween(110)) + slideOutVertically(tween(140)) { -it / 24 })
                            },
                            label = "sheetContent",
                        ) { kind ->
                            when (kind) {
                                SheetKind.Layers -> LayersContent(vm)
                                SheetKind.Add -> AddContent(
                                    vm,
                                    onPickPicture = { addPictureLauncher.launch(arrayOf("image/*")) },
                                    onDone = { sheet = null },
                                )
                                SheetKind.Inspector -> InspectorContent(
                                    vm,
                                    onReplaceImage = { index -> replaceIndex = index; replaceLauncher.launch(arrayOf("image/*")) },
                                    onPickFont = { family -> pendingFontFamily = family; fontLauncher.launch(arrayOf("*/*")) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRename) {
        var text by remember(vm.state.title) { mutableStateOf(vm.state.title) }
        AlertDialog(
            onDismissRequest = { showRename = false },
            title = { Text("Face name") },
            text = { OutlinedTextField(value = text, onValueChange = { text = it.take(40) }, singleLine = true, label = { Text("Name") }) },
            confirmButton = {
                TextButton(onClick = { vm.setTitle(text.trim().ifEmpty { "My face" }); showRename = false }) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { showRename = false }) { Text("Cancel") } },
        )
    }

    if (showDiscard) {
        AlertDialog(
            onDismissRequest = { showDiscard = false },
            title = { Text("Discard changes?") },
            text = { Text("The changes to this face are not saved.") },
            confirmButton = { TextButton(onClick = { showDiscard = false; onBack() }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { showDiscard = false }) { Text("Keep editing") } },
        )
    }
}

@Composable
private fun EditorTopBar(
    vm: EditorViewModel,
    onBack: () -> Unit,
    onRename: () -> Unit,
    onExport: () -> Unit,
) {
    val st = vm.state
    val aodEnabled = st.screen.aod != null || vm.hasAod()
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val backSource = remember { MutableInteractionSource() }
        IconButton(onClick = onBack, interactionSource = backSource, modifier = Modifier.size(48.dp).expressivePress(backSource)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
        }
        Column(
            Modifier.weight(1f).clickable(onClick = onRename).padding(horizontal = 4.dp, vertical = 6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    vm.state.title.ifEmpty { "Untitled" }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (st.dirty) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                            .semantics { contentDescription = "Unsaved changes" },
                    )
                }
            }
            Text(
                if (st.aod) "Always-on display" else st.screen.name,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (aodEnabled) {
            ModeSwitchButton(aod = st.aod, enabled = st.open, onToggle = { vm.setMode(!st.aod) })
        }
        val muted = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        val undoSource = remember { MutableInteractionSource() }
        val redoSource = remember { MutableInteractionSource() }
        IconButton(
            onClick = { vm.undo() }, enabled = st.canUndo, interactionSource = undoSource,
            modifier = Modifier.size(48.dp).expressivePress(undoSource, st.canUndo),
        ) {
            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", tint = if (st.canUndo) MaterialTheme.colorScheme.onSurface else muted)
        }
        IconButton(
            onClick = { vm.redo() }, enabled = st.canRedo, interactionSource = redoSource,
            modifier = Modifier.size(48.dp).expressivePress(redoSource, st.canRedo),
        ) {
            Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo", tint = if (st.canRedo) MaterialTheme.colorScheme.onSurface else muted)
        }
        Spacer(Modifier.width(2.dp))
        ExportSplitButton(
            enabled = st.open,
            blankPreview = vm.blankPreview,
            onToggleBlank = { vm.blankPreview = !vm.blankPreview },
            onExport = onExport,
        )
    }
}

/** One button switch for Normal / AOD, with a sliding thumb, in the title bar. */
@Composable
private fun ModeSwitchButton(aod: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val track by animateColorAsState(
        targetValue = if (aod) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        animationSpec = tween(220), label = "modeTrack",
    )
    val thumb by animateColorAsState(
        targetValue = if (aod) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(220), label = "modeThumb",
    )
    val thumbPos by animateFloatAsState(
        targetValue = if (aod) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "modeThumbPos",
    )
    val travel = with(LocalDensity.current) { 16.dp.toPx() }
    Box(
        Modifier
            .size(width = 48.dp, height = 48.dp)
            .clip(PillShape)
            .clickable(
                interactionSource = source,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Switch,
                onClick = onToggle,
            )
            .expressivePress(source, enabled)
            .semantics {
                contentDescription = if (aod) "Always-on display. Switch to the normal screen" else "Normal screen. Switch to always-on display"
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(width = 40.dp, height = 24.dp).clip(PillShape).background(track).padding(3.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier.size(18.dp)
                    .graphicsLayer { translationX = thumbPos * travel }
                    .clip(CircleShape).background(thumb),
            )
        }
    }
}

/** Export button with an arrow on the right that opens the export options. */
@Composable
private fun ExportSplitButton(
    enabled: Boolean,
    blankPreview: Boolean,
    onToggleBlank: () -> Unit,
    onExport: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val mainSource = remember { MutableInteractionSource() }
    val arrowSource = remember { MutableInteractionSource() }
    val arrowTurn by animateFloatAsState(
        targetValue = if (menu) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "exportArrow",
    )
    Box {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(
                onClick = onExport,
                enabled = enabled,
                interactionSource = mainSource,
                shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp, topEnd = 10.dp, bottomEnd = 10.dp),
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.height(48.dp).expressivePress(mainSource, enabled, pressedScale = 0.96f),
            ) {
                Box(Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                    Text("Export", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
            }
            Surface(
                onClick = { menu = true },
                enabled = enabled,
                interactionSource = arrowSource,
                shape = RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp, topEnd = 24.dp, bottomEnd = 24.dp),
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(width = 44.dp, height = 48.dp).expressivePress(arrowSource, enabled, pressedScale = 0.92f),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.KeyboardArrowDown, contentDescription = "Export options",
                        modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = arrowTurn },
                    )
                }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("Export .hwt") },
                leadingIcon = { Icon(Icons.Default.FileDownload, contentDescription = null) },
                onClick = { menu = false; onExport() },
            )
            DropdownMenuItem(
                text = { Text("Blank preview in watch list") },
                leadingIcon = {
                    Icon(
                        if (blankPreview) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                        contentDescription = null,
                    )
                },
                onClick = { onToggleBlank() },
            )
        }
    }
}

@Composable
private fun SelectionToolbar(vm: EditorViewModel) {
    val st = vm.state
    val sel = vm.selected()
    val single = sel.singleOrNull()
    var showMove by remember { mutableStateOf(false) }
    val title = single?.let { vm.layerName(it) } ?: "${sel.size} layers"
    val anyUnlocked = sel.any { !st.locked.contains(it.id) }
    val anyHidden = sel.any { st.hidden.contains(it.id) }
    val allLocked = sel.isNotEmpty() && sel.all { st.locked.contains(it.id) }
    val canDuplicate = sel.any { it.placed && it.kind != "widget" && it.kind != "other" && !st.locked.contains(it.id) }
    val canHide = sel.any { it.kind != "widget" }
    val canDelete = sel.any { it.kind != "widget" && it.kind != "other" && !st.locked.contains(it.id) }

    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        shape = CardShape,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 10.dp)) {
            Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(8.dp))
                Text("selected", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                ToolAction(Icons.Default.OpenWith, "Move", enabled = anyUnlocked, active = showMove) { showMove = !showMove }
                ToolAction(Icons.Default.ContentCopy, "Duplicate", enabled = canDuplicate) { vm.duplicateSelected() }
                ToolAction(if (allLocked) Icons.Default.Lock else Icons.Default.LockOpen, "Lock", enabled = sel.isNotEmpty(), active = allLocked) {
                    if (single != null) {
                        vm.toggleLock(single.id)
                    } else {
                        sel.forEach { e -> if (st.locked.contains(e.id) == allLocked) vm.toggleLock(e.id) }
                    }
                }
                ToolAction(if (anyHidden) Icons.Default.VisibilityOff else Icons.Default.Visibility, "Hide", enabled = canHide, active = anyHidden) {
                    if (single != null) {
                        vm.toggleHidden(single.id)
                    } else {
                        val allHidden = sel.filter { it.kind != "widget" }.all { st.hidden.contains(it.id) }
                        sel.filter { it.kind != "widget" }.forEach { e -> if (st.hidden.contains(e.id) == allHidden) vm.toggleHidden(e.id) }
                    }
                }
                ToolAction(Icons.Default.Delete, "Delete", enabled = canDelete) { vm.removeSelected() }
            }
            AnimatedVisibility(
                visible = showMove,
                enter = expandVertically(spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(160)),
                exit = shrinkVertically(tween(160)) + fadeOut(tween(120)),
            ) {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center) {
                    NudgeButton(Icons.Default.KeyboardArrowLeft, "Left") { vm.nudge(-1, 0) }
                    NudgeButton(Icons.Default.KeyboardArrowUp, "Up") { vm.nudge(0, -1) }
                    NudgeButton(Icons.Default.KeyboardArrowDown, "Down") { vm.nudge(0, 1) }
                    NudgeButton(Icons.Default.KeyboardArrowRight, "Right") { vm.nudge(1, 0) }
                    Text(
                        "1 px steps. Drag on the canvas to move freely.",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterVertically).padding(start = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun RowScope.ToolAction(icon: ImageVector, label: String, enabled: Boolean, active: Boolean = false, onClick: () -> Unit) {
    val tint by animateColorAsState(
        targetValue = when {
            !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
            active -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurface
        },
        animationSpec = tween(200), label = "toolTint",
    )
    val source = remember { MutableInteractionSource() }
    Column(
        Modifier
            .weight(1f)
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = source, indication = LocalIndication.current,
                enabled = enabled, role = Role.Button, onClick = onClick,
            )
            .expressivePress(source, enabled)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
    }
}

@Composable
private fun NudgeButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    IconButton(onClick = onClick, interactionSource = source, modifier = Modifier.size(48.dp).expressivePress(source)) {
        Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun EditorBottomBar(onSelect: (SheetKind) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BottomItem(Icons.Default.Layers, "Layers") { onSelect(SheetKind.Layers) }
            BottomItem(Icons.Default.Add, "Add") { onSelect(SheetKind.Add) }
            BottomItem(Icons.Default.Tune, "Properties") { onSelect(SheetKind.Inspector) }
        }
    }
}

@Composable
private fun RowScope.BottomItem(icon: ImageVector, label: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Column(
        Modifier.weight(1f).heightIn(min = 64.dp).clip(RoundedCornerShape(14.dp))
            .clickable(interactionSource = source, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
            .expressivePress(source, pressedScale = 0.96f)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
