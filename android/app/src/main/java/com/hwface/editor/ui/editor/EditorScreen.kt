package com.hwface.editor.ui.editor

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FilterCenterFocus
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.hwface.editor.domain.CheckItem
import com.hwface.editor.domain.CheckLevel
import com.hwface.editor.ui.theme.AppHandle
import com.hwface.editor.ui.theme.ExpressiveSpring
import com.hwface.editor.ui.theme.PillShape
import com.hwface.editor.ui.theme.SheetCloseTween
import com.hwface.editor.ui.theme.SheetOpenSpring
import com.hwface.editor.ui.theme.SheetShape
import com.hwface.editor.ui.theme.expressivePress
import com.hwface.editor.ui.theme.staggerItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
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
    var multi by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }
    var replaceIndex by remember { mutableStateOf(-1) }
    var pendingFontFamily by remember { mutableStateOf("time") }
    var pendingBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingName by remember { mutableStateOf("my-face.hwt") }
    var exportErrors by remember { mutableStateOf<List<CheckItem>?>(null) }
    var exportAnyway by remember { mutableStateOf<(() -> Unit)?>(null) }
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

    fun exportFileName(): String =
        (vm.state.title.replace(Regex("[^\\p{L}\\p{N}_-]+"), "-").trim('-').ifEmpty { "my-face" }) + ".hwt"

    fun runWithChecks(action: () -> Unit) {
        if (!vm.state.open) return
        scope.launch {
            val errors = vm.validateNow().filter { it.level == CheckLevel.Error }
            if (errors.isNotEmpty()) {
                exportAnyway = action
                exportErrors = errors
            } else {
                action()
            }
        }
    }

    fun startExport() {
        if (!vm.state.open) return
        val name = exportFileName()
        runWithChecks {
            pendingName = name
            vm.exportAsync { bytes ->
                pendingBytes = bytes
                exportLauncher.launch(name)
            }
        }
    }

    fun startShare() {
        if (!vm.state.open) return
        val name = exportFileName()
        runWithChecks {
            vm.exportAsync { bytes ->
                scope.launch {
                    try {
                        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
                        val file = File(dir, name)
                        withContext(Dispatchers.IO) { file.writeBytes(bytes) }
                        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "application/octet-stream"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            putExtra(Intent.EXTRA_SUBJECT, name)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        ctx.startActivity(Intent.createChooser(send, "Share watchface"))
                    } catch (e: Exception) {
                        vm.showToast("Share failed: ${e.message}", true)
                    }
                }
            }
        }
    }

    fun requestBack() {
        if (vm.state.dirty) showDiscard = true else onBack()
    }
    BackHandler {
        if (sheet != null) sheet = null else requestBack()
    }

    val panelOpen = sheet != null
    val panel by animateFloatAsState(
        targetValue = if (panelOpen) 1f else 0f,
        animationSpec = if (panelOpen) SheetOpenSpring else SheetCloseTween,
        label = "panel",
    )
    val shrinkPx = with(LocalDensity.current) { 16.dp.toPx() }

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
            onShare = { startShare() },
        )
        SizeRow(vm)
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val sheetHeight = minOf(444.dp, maxHeight)
            // The face and the two bars below it. When a sheet opens they shrink and slide up.
            Column(
                Modifier.fillMaxSize().graphicsLayer {
                    val s = 1f - 0.54f * panel
                    scaleX = s
                    scaleY = s
                    translationY = -shrinkPx * panel
                    transformOrigin = TransformOrigin(0.5f, 0f)
                },
            ) {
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
                AnimatedVisibility(
                    visible = st.selection.isNotEmpty(),
                    enter = expandVertically(spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow), expandFrom = Alignment.Bottom) + fadeIn(tween(160)),
                    exit = shrinkVertically(tween(160), shrinkTowards = Alignment.Bottom) + fadeOut(tween(120)),
                ) {
                    SelectedLayerBar(vm)
                }
                ActionRow(vm, control, onPreview)
            }

            // Scrim: tap the face area to close the sheet.
            if (panelOpen) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClickLabel = "Close panel",
                        ) { sheet = null },
                )
            }

            LaunchedEffect(sheet) {
                if (sheet != null) sheetShown = sheet
                else if (sheetShown != null) {
                    delay(320)
                    sheetShown = null
                }
            }
            val current = sheet ?: sheetShown
            val sheetProgress by animateFloatAsState(
                targetValue = if (sheet != null) 1f else 0f,
                animationSpec = if (sheet != null) SheetOpenSpring else SheetCloseTween,
                label = "sheetProgress",
            )
            val sheetRest by animateFloatAsState(
                targetValue = if (sheetDragging) sheetDrag else 0f,
                animationSpec = if (sheetDragging) snap() else spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
                label = "sheetRest",
            )
            if (current != null) {
                SheetPanel(
                    kind = current,
                    opening = panelOpen,
                    height = sheetHeight,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(sheetHeight)
                        .graphicsLayer {
                            translationY = (1f - sheetProgress) * size.height + sheetRest
                            alpha = sheetProgress.coerceIn(0f, 1f)
                        },
                    onClose = { sheet = null },
                    handleModifier = Modifier.pointerInput(current) {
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
                    },
                    action = if (current == SheetKind.Layers) {
                        {
                            val on = multi
                            Surface(
                                onClick = { multi = !on },
                                shape = if (on) RoundedCornerShape(14.dp) else PillShape,
                                color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.height(44.dp),
                            ) {
                                Box(Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                                    Text("Multi-select", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    } else null,
                    content = { kind ->
                        when (kind) {
                            SheetKind.Layers -> LayersContent(vm, multi)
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
                    },
                )
            }
        }
        BottomNav(active = sheet, onSelect = { kind -> sheet = if (sheet == kind) null else kind })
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

    exportErrors?.let { errs ->
        AlertDialog(
            onDismissRequest = { exportErrors = null; exportAnyway = null },
            title = { Text("Huawei checks found problems") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    errs.forEach { e ->
                        Column {
                            Text(e.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = MaterialTheme.colorScheme.error)
                            Text(e.detail, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("Fix these first, or export anyway. Huawei review can reject the face.", fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val act = exportAnyway
                    exportErrors = null
                    exportAnyway = null
                    act?.invoke()
                }) { Text("Export anyway") }
            },
            dismissButton = {
                TextButton(onClick = { exportErrors = null; exportAnyway = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun EditorTopBar(
    vm: EditorViewModel,
    onBack: () -> Unit,
    onRename: () -> Unit,
    onExport: () -> Unit,
    onShare: () -> Unit,
) {
    val st = vm.state
    val aodEnabled = st.screen.aod != null || vm.hasAod()
    Row(
        Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val backSource = remember { MutableInteractionSource() }
        Surface(
            onClick = onBack,
            interactionSource = backSource,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(48.dp).expressivePress(backSource),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", modifier = Modifier.size(24.dp))
            }
        }
        Column(
            Modifier.weight(1f).clickable(onClick = onRename).padding(start = 4.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    st.title.ifEmpty { "Untitled" }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, fontSize = 18.sp,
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
                if (st.aod) "Always-on display \u00b7 ${st.screen.name}" else st.screen.name,
                style = MaterialTheme.typography.bodySmall, fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        ExportSplitButton(
            enabled = st.open,
            aod = st.aod,
            aodEnabled = aodEnabled,
            onToggleMode = { vm.setMode(!st.aod) },
            blankPreview = vm.blankPreview,
            onToggleBlank = { vm.blankPreview = !vm.blankPreview },
            onExport = onExport,
            onShare = onShare,
        )
    }
}

/** Export button with an arrow on the right that opens the export options, the Normal/AOD switch and the blank preview switch. */
@Composable
private fun ExportSplitButton(
    enabled: Boolean,
    aod: Boolean,
    aodEnabled: Boolean,
    onToggleMode: () -> Unit,
    blankPreview: Boolean,
    onToggleBlank: () -> Unit,
    onExport: () -> Unit,
    onShare: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val mainSource = remember { MutableInteractionSource() }
    val arrowSource = remember { MutableInteractionSource() }
    Box {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(
                onClick = onExport,
                enabled = enabled,
                interactionSource = mainSource,
                shape = RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp, topEnd = 6.dp, bottomEnd = 6.dp),
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.height(44.dp).expressivePress(mainSource, enabled, pressedScale = 0.96f),
            ) {
                Box(Modifier.padding(start = 20.dp, end = 18.dp), contentAlignment = Alignment.Center) {
                    Text("Export", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
            Surface(
                onClick = { menu = true },
                enabled = enabled,
                interactionSource = arrowSource,
                shape = RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 22.dp, bottomEnd = 22.dp),
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(width = 44.dp, height = 44.dp).expressivePress(arrowSource, enabled, pressedScale = 0.92f),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.MoreVert, contentDescription = "More export options", modifier = Modifier.size(22.dp))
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
                text = { Text("Share .hwt") },
                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                onClick = { menu = false; onShare() },
            )
            if (aodEnabled) {
                DropdownMenuItem(
                    text = { Text(if (aod) "Normal screen" else "Always-on display (AOD)") },
                    leadingIcon = { Icon(if (aod) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank, contentDescription = null) },
                    onClick = { menu = false; onToggleMode() },
                )
            }
            DropdownMenuItem(
                text = { Text("Blank preview in watch list") },
                leadingIcon = {
                    Icon(
                        if (blankPreview) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                        contentDescription = null,
                    )
                },
                onClick = { menu = false; onToggleBlank() },
            )
        }
    }
}

/** Screen size, the AOD lit-pixel meter, the Normal/AOD chip and the Snap to grid switch. */
@Composable
private fun SizeRow(vm: EditorViewModel) {
    val st = vm.state
    val aodEnabled = st.screen.aod != null || vm.hasAod()
    Row(
        Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "${st.screen.w} \u00d7 ${st.screen.h}",
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (st.aod) {
                val limit = st.screen.aod?.limit ?: 20
                val lit = if (vm.hasAod()) st.aodLit else 0f
                val over = lit > limit
                Text(
                    "AOD lit ${"%.1f".format(lit)}% of $limit%" + if (over) " \u00b7 over limit" else "",
                    fontSize = 11.sp,
                    color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (aodEnabled) {
                val modeSource = remember { MutableInteractionSource() }
                Surface(
                    onClick = { vm.setMode(!st.aod) },
                    enabled = st.open,
                    interactionSource = modeSource,
                    shape = if (st.aod) RoundedCornerShape(14.dp) else PillShape,
                    color = if (st.aod) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (st.aod) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.height(44.dp).expressivePress(modeSource, st.open, pressedScale = 0.95f)
                        .semantics {
                            contentDescription = if (st.aod) "Always-on display. Switch to the normal screen" else "Normal screen. Switch to always-on display"
                        },
                ) {
                    Box(Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                        Text(if (st.aod) "AOD" else "Normal", fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    }
                }
            }
            val on = vm.snapGrid
            val source = remember { MutableInteractionSource() }
            Surface(
                onClick = { vm.snapGrid = !on },
                interactionSource = source,
                shape = if (on) RoundedCornerShape(14.dp) else PillShape,
                color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.height(44.dp).expressivePress(source, pressedScale = 0.95f)
                    .semantics { contentDescription = if (on) "Snap to grid on" else "Snap to grid off" },
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Default.GridView, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Snap to grid", fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun SelectedLayerBar(vm: EditorViewModel) {
    val st = vm.state
    val sel = vm.selected()
    if (sel.isEmpty()) return
    val step = vm.gridStep
    val anyUnlocked = sel.any { !st.locked.contains(it.id) }
    val canDuplicate = sel.any { it.placed && it.kind != "widget" && it.kind != "other" && !st.locked.contains(it.id) }
    val canDelete = sel.any { it.kind != "widget" && it.kind != "other" && !st.locked.contains(it.id) }

    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BarButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Nudge left", enabled = anyUnlocked) { vm.nudge(-step, 0) }
            BarButton(Icons.Default.KeyboardArrowUp, "Nudge up", enabled = anyUnlocked) { vm.nudge(0, -step) }
            BarButton(Icons.Default.KeyboardArrowDown, "Nudge down", enabled = anyUnlocked) { vm.nudge(0, step) }
            BarButton(Icons.Default.KeyboardArrowRight, "Nudge right", enabled = anyUnlocked) { vm.nudge(step, 0) }
            BarButton(
                Icons.Default.FilterCenterFocus, "Center on face", enabled = anyUnlocked,
                highlighted = true, width = 48, height = 44, radius = 16,
            ) { vm.centerSelected() }
            BarButton(Icons.Default.ContentCopy, "Duplicate layer", enabled = canDuplicate) { vm.duplicateSelected() }
            BarButton(
                Icons.Default.Delete, "Delete layer", enabled = canDelete,
                background = MaterialTheme.colorScheme.errorContainer,
                tint = MaterialTheme.colorScheme.onErrorContainer,
            ) { vm.removeSelected() }
        }
    }
}

@Composable
private fun BarButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    highlighted: Boolean = false,
    width: Int = 44,
    height: Int = 44,
    radius: Int = 22,
    background: Color = Color.Transparent,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val fill = when {
        !enabled -> background.copy(alpha = 0.35f)
        highlighted -> MaterialTheme.colorScheme.primaryContainer
        else -> background
    }
    val ink = when {
        !enabled -> tint.copy(alpha = 0.35f)
        highlighted -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> tint
    }
    Box(
        Modifier
            .size(width = width.dp, height = height.dp)
            .clip(RoundedCornerShape(radius.dp))
            .background(fill)
            .clickable(
                interactionSource = source, indication = LocalIndication.current,
                enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick,
            )
            .expressivePress(source, enabled, pressedScale = 0.9f),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = ink, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun ActionRow(vm: EditorViewModel, control: CanvasControl, onPreview: () -> Unit) {
    val st = vm.state
    val muted = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    val isFit = abs(control.zoom - control.fitZoom) < 0.005f
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            ActionButton(
                Icons.AutoMirrored.Filled.Undo, "Undo", 48, 48,
                shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp, topEnd = 8.dp, bottomEnd = 8.dp),
                enabled = st.canUndo, tint = if (st.canUndo) MaterialTheme.colorScheme.onSurface else muted,
            ) { vm.undo() }
            ActionButton(
                Icons.AutoMirrored.Filled.Redo, "Redo", 48, 48,
                shape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 24.dp, bottomEnd = 24.dp),
                enabled = st.canRedo, tint = if (st.canRedo) MaterialTheme.colorScheme.onSurface else muted,
            ) { vm.redo() }
        }
        val playSource = remember { MutableInteractionSource() }
        Surface(
            onClick = onPreview,
            enabled = st.open,
            interactionSource = playSource,
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.tertiary,
            contentColor = MaterialTheme.colorScheme.onTertiary,
            modifier = Modifier.size(width = 64.dp, height = 48.dp).expressivePress(playSource, st.open, pressedScale = 0.92f),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.PlayArrow, contentDescription = "Play preview", modifier = Modifier.size(22.dp))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionButton(
                null, "Zoom out", 44, 48,
                shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp, topEnd = 8.dp, bottomEnd = 8.dp),
                text = "\u2212", labelSize = 22,
            ) { control.zoomBy(0.8f) }
            ActionButton(
                null, "Fit to screen", 48, 48,
                shape = RoundedCornerShape(8.dp),
                text = if (isFit) "Fit" else "${(control.zoom * 100).roundToInt()}%",
                labelSize = if (isFit) 14 else 12, labelBold = true,
            ) { control.fit() }
            ActionButton(
                null, "Zoom in", 44, 48,
                shape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 24.dp, bottomEnd = 24.dp),
                text = "+", labelSize = 22,
            ) { control.zoomBy(1.25f) }
        }
    }
}

@Composable
private fun ActionButton(
    icon: ImageVector?,
    label: String,
    width: Int,
    height: Int,
    shape: RoundedCornerShape,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    text: String? = null,
    labelSize: Int = 14,
    labelBold: Boolean = false,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = source,
        shape = shape,
        color = MaterialTheme.colorScheme.surface,
        contentColor = tint,
        modifier = Modifier.size(width = width.dp, height = height.dp).expressivePress(source, enabled, pressedScale = 0.93f),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (icon != null) {
                Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
            } else {
                Text(
                    text ?: label, fontSize = labelSize.sp,
                    fontWeight = if (labelBold) FontWeight.Bold else FontWeight.Normal,
                    color = tint, maxLines = 1,
                    modifier = Modifier.semantics { contentDescription = label },
                )
            }
        }
    }
}

@Composable
private fun SheetPanel(
    kind: SheetKind,
    opening: Boolean,
    height: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    onClose: () -> Unit,
    handleModifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
    content: @Composable (SheetKind) -> Unit,
) {
    val title = when (kind) {
        SheetKind.Layers -> "Layers"
        SheetKind.Add -> "Add element"
        SheetKind.Inspector -> "Properties"
    }
    Surface(modifier = modifier, shape = SheetShape, color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().imePadding()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(24.dp)
                    .then(handleModifier)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = "Close panel",
                        onClick = onClose,
                    )
                    .semantics { contentDescription = "Close panel" },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(width = 32.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(AppHandle))
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp).padding(bottom = 10.dp).staggerItem(0, opening),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    title, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                action?.invoke()
                val closeSource = remember { MutableInteractionSource() }
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(interactionSource = closeSource, indication = LocalIndication.current, role = Role.Button, onClick = onClose)
                        .expressivePress(closeSource, pressedScale = 0.9f),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close", modifier = Modifier.size(22.dp))
                }
            }
            AnimatedContent(
                targetState = kind,
                modifier = Modifier.weight(1f).staggerItem(1, opening),
                transitionSpec = {
                    (fadeIn(tween(200)) + slideInVertically(spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)) { it / 20 }) togetherWith
                        (fadeOut(tween(110)) + slideOutVertically(tween(140)) { -it / 24 })
                },
                label = "sheetContent",
            ) { k -> content(k) }
        }
    }
}

@Composable
private fun BottomNav(active: SheetKind?, onSelect: (SheetKind) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().height(80.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NavItem(Icons.Default.Layers, "Layers", active == SheetKind.Layers) { onSelect(SheetKind.Layers) }
            NavItem(Icons.Default.Add, "Add", active == SheetKind.Add) { onSelect(SheetKind.Add) }
            NavItem(Icons.Default.Tune, "Properties", active == SheetKind.Inspector) { onSelect(SheetKind.Inspector) }
        }
    }
}

@Composable
private fun RowScope.NavItem(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pillWidth by animateDpAsState(
        targetValue = if (active) 64.dp else 32.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "navPill",
    )
    Column(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .clickable(interactionSource = source, indication = LocalIndication.current, role = Role.Tab, onClick = onClick)
            .expressivePress(source, pressedScale = 0.94f)
            .semantics { contentDescription = "$label tab" },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(width = pillWidth, height = 32.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(if (active) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
    }
}
