package com.hwface.editor.ui.editor

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import kotlinx.coroutines.Dispatchers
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
    var sheetDrag by remember { mutableStateOf(0f) }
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
            onPreview = onPreview,
            onExport = { startExport() },
        )
        Column(Modifier.fillMaxWidth().weight(1f)) {
            Column(Modifier.fillMaxWidth().weight(1f)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ModePill("Normal", !st.aod) { vm.setMode(false) }
                    val aodEnabled = st.screen.aod != null || vm.hasAod()
                    ModePill("AOD", st.aod, enabled = aodEnabled) { vm.setMode(true) }
                    Spacer(Modifier.weight(1f))
                    if (st.dirty) {
                        Text("Unsaved changes", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    FaceCanvas(vm, Modifier.fillMaxSize(), control)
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
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Surface(shape = PillShape, color = MaterialTheme.colorScheme.surface) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { control.zoomBy(0.8f) }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Default.Remove, contentDescription = "Zoom out")
                            }
                            Box(
                                Modifier.widthIn(min = 60.dp).heightIn(min = 48.dp).clickable(onClickLabel = "Fit to screen") { control.fit() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("${(control.zoom * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 8.dp))
                            }
                            IconButton(onClick = { control.zoomBy(1.25f) }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Default.Add, contentDescription = "Zoom in")
                            }
                        }
                    }
                }
                if (st.selection.isNotEmpty()) {
                    SelectionToolbar(vm)
                } else {
                    Spacer(Modifier.height(8.dp))
                }
            }
            val current = sheet
            if (current == null) {
                EditorBottomBar(onSelect = { sheet = it })
            } else {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1.05f)
                        .offset { IntOffset(0, sheetDrag.roundToInt()) },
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
                                        onVerticalDrag = { change, amount ->
                                            change.consume()
                                            sheetDrag = (sheetDrag + amount).coerceAtLeast(0f)
                                        },
                                        onDragEnd = {
                                            if (sheetDrag > closeDrag) sheet = null
                                            sheetDrag = 0f
                                        },
                                        onDragCancel = { sheetDrag = 0f },
                                    )
                                }
                                .clickable { sheet = null },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier.width(40.dp).height(4.dp).clip(RoundedCornerShape(2.dp))
                                    .background(MaterialTheme.colorScheme.outline),
                            )
                        }
                        when (current) {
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
    onPreview: () -> Unit,
    onExport: () -> Unit,
) {
    val st = vm.state
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
        }
        Column(
            Modifier.weight(1f).clickable(onClick = onRename).padding(horizontal = 4.dp, vertical = 6.dp),
        ) {
            Text(
                vm.state.title.ifEmpty { "Untitled" }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            )
            Text(
                if (st.aod) "Always-on display" else st.screen.name,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val muted = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        IconButton(onClick = { vm.undo() }, enabled = st.canUndo, modifier = Modifier.size(48.dp)) {
            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", tint = if (st.canUndo) MaterialTheme.colorScheme.onSurface else muted)
        }
        IconButton(onClick = { vm.redo() }, enabled = st.canRedo, modifier = Modifier.size(48.dp)) {
            Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo", tint = if (st.canRedo) MaterialTheme.colorScheme.onSurface else muted)
        }
        IconButton(onClick = onPreview, enabled = st.open, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Default.PlayArrow, contentDescription = "Full-screen preview")
        }
        Spacer(Modifier.width(4.dp))
        Button(
            onClick = onExport,
            enabled = st.open,
            shape = PillShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            contentPadding = PaddingValues(horizontal = 20.dp),
            modifier = Modifier.height(48.dp),
        ) {
            Text("Export", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ModePill(label: String, on: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = PillShape,
        color = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        contentColor = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.heightIn(min = 48.dp),
    ) {
        Box(Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            Text(
                label, style = MaterialTheme.typography.labelLarge,
                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                color = if (enabled) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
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
            if (showMove) {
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
    val tint = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
        active -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Column(
        Modifier
            .weight(1f)
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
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
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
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
    Column(
        Modifier.weight(1f).heightIn(min = 64.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
