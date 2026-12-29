package com.hwface.editor.ui.home

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hwface.editor.core.SCREENS
import com.hwface.editor.core.Screen
import com.hwface.editor.data.RecentItem
import com.hwface.editor.domain.PreviewValues
import com.hwface.editor.ui.theme.CardShape
import com.hwface.editor.ui.theme.PillShape
import com.hwface.editor.ui.theme.ThemeMode
import com.hwface.editor.ui.theme.expressivePress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun displayName(ctx: Context, uri: Uri): String {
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
    return uri.lastPathSegment?.substringAfterLast('/') ?: "face.hwt"
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}

private fun formatWhen(time: Long): String {
    val d = Date(time)
    val cal = Calendar.getInstance().apply { setTime(d) }
    val now = Calendar.getInstance()
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    val sameDay = cal.get(Calendar.YEAR) == now.get(Calendar.YEAR) && cal.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
    val isYesterday = cal.get(Calendar.YEAR) == yesterday.get(Calendar.YEAR) && cal.get(Calendar.DAY_OF_YEAR) == yesterday.get(Calendar.DAY_OF_YEAR)
    val clock = SimpleDateFormat("HH:mm", Locale.getDefault()).format(d)
    return when {
        sameDay -> clock
        isYesterday -> "Yesterday $clock"
        else -> DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(d)
    }
}

@Composable
fun HomeScreen(
    themeMode: ThemeMode,
    onToggleTheme: () -> Unit,
    recents: List<RecentItem>,
    onOpenFile: (String, ByteArray) -> Unit,
    onOpenRecent: (RecentItem) -> Unit,
    onDeleteRecent: (RecentItem) -> Unit,
    onNewFace: (String, String) -> Unit,
    onGallery: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val bytes = withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
                    if (bytes != null) onOpenFile(displayName(ctx, uri), bytes)
                } catch (e: Exception) {
                    // the editor screen shows read errors; ignore here
                }
            }
        }
    }
    val devices = remember { SCREENS.values.filter { !it.xml && !it.untested }.sortedBy { if (it.code == "HWHD07") 0 else 1 } }
    var device by remember { mutableStateOf(devices.first()) }
    var deviceMenu by remember { mutableStateOf(false) }
    var showScreens by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Watchface Editor", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Everything stays on your phone.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val themeSource = remember { MutableInteractionSource() }
            IconButton(onClick = onToggleTheme, interactionSource = themeSource, modifier = Modifier.size(48.dp).expressivePress(themeSource)) {
                AnimatedContent(
                    targetState = themeMode,
                    transitionSpec = {
                        (fadeIn() + scaleIn(initialScale = 0.6f, animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow))) togetherWith
                            (fadeOut() + scaleOut(targetScale = 0.6f))
                    },
                    label = "themeIcon",
                ) { mode ->
                    Icon(
                        when (mode) {
                            ThemeMode.Dark -> Icons.Default.DarkMode
                            ThemeMode.Light -> Icons.Default.LightMode
                            ThemeMode.System -> Icons.Default.Schedule
                        },
                        contentDescription = "Change theme (${themeMode.name})",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.height(18.dp))

        val openSource = remember { MutableInteractionSource() }
        Button(
            onClick = { openLauncher.launch(arrayOf("*/*")) },
            interactionSource = openSource,
            modifier = Modifier.fillMaxWidth().height(68.dp).expressivePress(openSource, pressedScale = 0.97f),
            shape = PillShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
        ) {
            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text("Open .hwt", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))
        val gallerySource = remember { MutableInteractionSource() }
        Surface(
            onClick = onGallery,
            interactionSource = gallerySource,
            shape = PillShape,
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth().height(64.dp).expressivePress(gallerySource, pressedScale = 0.97f),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text("Gallery face: photo + clock", style = MaterialTheme.typography.titleMedium)
            }
        }

        Spacer(Modifier.height(26.dp))
        Text("Recent", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        if (recents.isEmpty()) {
            Surface(shape = CardShape, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("No recent faces yet", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Open a .hwt or make a new face. Faces you open show up here.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                recents.forEach { item -> RecentRow(item, onClick = { onOpenRecent(item) }, onRemove = { onDeleteRecent(item) }) }
            }
        }

        Spacer(Modifier.height(26.dp))
        Text("New face", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        val deviceSource = remember { MutableInteractionSource() }
        Box {
            Surface(
                onClick = { deviceMenu = true },
                interactionSource = deviceSource,
                shape = CardShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).expressivePress(deviceSource, pressedScale = 0.97f),
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Device", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "${device.name} \u00b7 ${device.w}\u00d7${device.h}",
                            style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            DropdownMenu(expanded = deviceMenu, onDismissRequest = { deviceMenu = false }) {
                devices.forEach { sc ->
                    DropdownMenuItem(
                        text = { Text("${sc.name} (${sc.w}\u00d7${sc.h})") },
                        onClick = { device = sc; deviceMenu = false },
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TemplateCard("Blank", Modifier.weight(1f)) { onNewFace(device.code, "blank") }
            TemplateCard("Digital", Modifier.weight(1f)) { onNewFace(device.code, "digital") }
            TemplateCard("Analog", Modifier.weight(1f)) { onNewFace(device.code, "analog") }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { showScreens = true },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Supported screens", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(28.dp))
    }

    if (showScreens) {
        SupportedScreensDialog(onDismiss = { showScreens = false })
    }
}

@Composable
private fun RecentRow(item: RecentItem, onClick: () -> Unit, onRemove: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick, interactionSource = source, shape = CardShape, color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().expressivePress(source, pressedScale = 0.97f),
    ) {
        Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                val thumb = remember(item.thumb) {
                    try {
                        item.thumb?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
                    } catch (e: Exception) {
                        null
                    }
                }
                if (thumb != null) {
                    Image(bitmap = thumb, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(Icons.Default.WatchLater, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text(
                    "${formatSize(item.size)} \u00b7 ${formatWhen(item.time)}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onRemove, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Remove from recent", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun TemplateCard(title: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick, interactionSource = source, shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.expressivePress(source, pressedScale = 0.95f),
    ) {
        Column(
            Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(width = 70.dp, height = 96.dp).clip(RoundedCornerShape(18.dp)).background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                when (title) {
                    "Blank" -> Icon(Icons.Default.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
                    "Digital" -> Text(PreviewValues().time, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    else -> Canvas(Modifier.fillMaxSize()) {
                        val c = center
                        val w = size.width
                        val h = size.height
                        drawLine(Color.White, c, Offset(c.x - w * 0.22f, c.y - h * 0.22f), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
                        drawLine(Color.White, c, Offset(c.x + w * 0.14f, c.y - h * 0.30f), strokeWidth = 2.5.dp.toPx(), cap = StrokeCap.Round)
                        drawCircle(Color.White, 3.5.dp.toPx(), c)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
        }
    }
}

@Composable
private fun SupportedScreensDialog(onDismiss: () -> Unit) {
    val all = SCREENS.values
    val newFaces = all.filter { !it.xml && !it.untested }
    val templates = all.filter { it.xml && it.code == "HWHD09" }
    val unsupported = all.filter { it !in newFaces && it !in templates }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(26.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Supported screens", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("New faces", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                newFaces.forEach { sc ->
                    ScreenRow(sc, if (sc.code == "HWHD07") "Tried on a Band 8" else null)
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    "Built from Theme Studio's output. Not tried on a real device yet, except Band 6\u201310.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Text("Open an existing face as a template", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                templates.forEach { sc -> ScreenRow(sc, null) }
                Spacer(Modifier.height(8.dp))
                Text("Not supported", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                unsupported.forEach { sc -> ScreenRow(sc, null) }
                Spacer(Modifier.height(2.dp))
                Text(
                    "Not supported: kids watches, Watch Fit 3\u20135, Band 11. Graphs and selectable styles are not edited.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun ScreenRow(sc: Screen, note: String?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(sc.name, style = MaterialTheme.typography.bodyMedium)
            if (note != null) Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        Text(
            "${sc.w} \u00d7 ${sc.h}", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp),
        )
    }
}
