package com.hwface.editor.ui.editor

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

@OptIn(ExperimentalMaterial3Api::class)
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
                    val base = "Saved $name ($size KB). Open it with Gadgetbridge on your phone." + if (st.screen.code == "HWHD07") "" else " Not tested on this device yet."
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
    BackHandler { requestBack() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                navigationIcon = {
                    IconButton(onClick = { requestBack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                title = {
                    Column(Modifier.padding(end = 4.dp)) {
                        Text(
                            vm.state.title.ifEmpty { "Untitled" }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickableNoIndication { showRename = true },
                        )
                        Text(
                            if (vm.state.aod) "Always-on display" else vm.state.screen.name,
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { vm.undo() }, enabled = vm.state.canUndo) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                    }
                    IconButton(onClick = { vm.redo() }, enabled = vm.state.canRedo) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
                    }
                    IconButton(onClick = onPreview, enabled = vm.state.open) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Full-screen preview")
                    }
                    IconButton(onClick = { startExport() }, enabled = vm.state.open) {
                        Icon(Icons.Default.Save, contentDescription = "Export .hwt", tint = MaterialTheme.colorScheme.primary)
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                NavigationBarItem(
                    selected = sheet == SheetKind.Layers, onClick = { sheet = SheetKind.Layers },
                    icon = { Icon(Icons.Default.Layers, contentDescription = null) }, label = { Text("Layers") },
                )
                NavigationBarItem(
                    selected = sheet == SheetKind.Add, onClick = { sheet = SheetKind.Add },
                    icon = { Icon(Icons.Default.Add, contentDescription = null) }, label = { Text("Add") },
                )
                NavigationBarItem(
                    selected = sheet == SheetKind.Inspector, onClick = { sheet = SheetKind.Inspector },
                    icon = { Icon(Icons.Default.Tune, contentDescription = null) },
                    label = { Text(if (vm.state.selection.isEmpty()) "Properties" else "Properties (${vm.state.selection.size})") },
                )
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ModePill("Normal", !vm.state.aod) { vm.setMode(false) }
                val aodEnabled = vm.state.screen.aod != null || vm.hasAod()
                ModePill("AOD", vm.state.aod, enabled = aodEnabled) { vm.setMode(true) }
                Spacer(Modifier.weight(1f))
                if (vm.state.dirty) Text("Unsaved changes", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
            }
            Box(Modifier.fillMaxSize()) {
                FaceCanvas(vm, Modifier.fillMaxSize())
                if (vm.state.open && vm.state.els.none { it.kind != "widget" && it.name != "Background" }) {
                    Surface(
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                        tonalElevation = 2.dp,
                    ) {
                        Text(
                            "Tap Add to place your first element",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
                if (vm.state.busy) {
                    Text(
                        "Working\u2026", style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                        color = MaterialTheme.colorScheme.primary,
                    )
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

    val current = sheet
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    if (current != null) {
        ModalBottomSheet(
            onDismissRequest = { sheet = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            dragHandle = null,
        ) {
            Column(Modifier.navigationBarsPadding().padding(top = 12.dp)) {
                Box(Modifier.fillMaxWidth().padding(bottom = 4.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.width(40.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.outline))
                }
                when (current) {
                    SheetKind.Layers -> LayersContent(vm)
                    SheetKind.Add -> AddContent(vm, onPickPicture = { addPictureLauncher.launch(arrayOf("image/*")) }, onDone = { sheet = null })
                    SheetKind.Inspector -> InspectorContent(
                        vm,
                        onReplaceImage = { index -> replaceIndex = index; replaceLauncher.launch(arrayOf("image/*")) },
                        onPickFont = { family -> pendingFontFamily = family; fontLauncher.launch(arrayOf("*/*")) },
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun ModePill(label: String, on: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(20.dp),
        color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Text(
            label, style = MaterialTheme.typography.labelLarge, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            color = if (enabled) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
        )
    }
}

private fun Modifier.clickableNoIndication(onClick: () -> Unit): Modifier =
    this.clickable(onClick = onClick)
