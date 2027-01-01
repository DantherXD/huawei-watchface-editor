package com.hwface.editor.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hwface.editor.core.Element
import com.hwface.editor.core.FONTS
import com.hwface.editor.core.FONT_SETS
import com.hwface.editor.core.RGB565
import com.hwface.editor.core.VALUES
import com.hwface.editor.domain.ADD_MENU
import com.hwface.editor.domain.AOD_VALUES
import com.hwface.editor.domain.AddEntry
import com.hwface.editor.domain.AddItem
import com.hwface.editor.domain.CheckLevel
import com.hwface.editor.domain.FAMILY_NAMES
import com.hwface.editor.domain.MONTHS
import com.hwface.editor.domain.PreviewValues
import com.hwface.editor.domain.WEEK
import com.hwface.editor.domain.aodAllows
import com.hwface.editor.domain.familyOf
import com.hwface.editor.domain.monthIndex
import com.hwface.editor.domain.sample
import com.hwface.editor.domain.timeDigits
import com.hwface.editor.domain.weekIndex
import com.hwface.editor.render.parseColor
import com.hwface.editor.render.pictureToBitmap
import com.hwface.editor.ui.theme.CardShape
import com.hwface.editor.ui.theme.PillShape
import com.hwface.editor.ui.theme.TileShape
import com.hwface.editor.ui.theme.expressivePress
import java.util.Calendar
import kotlin.math.max
import kotlin.math.roundToInt

// Bottom sheet contents: layers, add element, and the property inspector.

private val HEX_RE = Regex("^#[0-9a-fA-F]{6}$")

@Composable
fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun ChoiceChips(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Surface(
                onClick = { onSelect(i) },
                shape = PillShape,
                color = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Box(Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                    Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
    }
}

/** Connected segments with 2 dp gaps, as in the mockup: the active one is a light pill, the others join into a bar. */
@Composable
fun Segmented(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    fontSize: Int = 13,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            val shape = when {
                on || options.size == 1 -> RoundedCornerShape(22.dp)
                i == 0 -> RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp, topEnd = 8.dp, bottomEnd = 8.dp)
                i == options.lastIndex -> RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 22.dp, bottomEnd = 22.dp)
                else -> RoundedCornerShape(8.dp)
            }
            val source = remember { MutableInteractionSource() }
            Surface(
                onClick = { onSelect(i) },
                interactionSource = source,
                shape = shape,
                color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f).height(44.dp).expressivePress(source, pressedScale = 0.95f),
            ) {
                Box(Modifier.padding(horizontal = 2.dp), contentAlignment = Alignment.Center) {
                    Text(label, fontSize = fontSize.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun cardFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = MaterialTheme.colorScheme.onSurface,
    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
    disabledTextColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
    cursorColor = MaterialTheme.colorScheme.primary,
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
    disabledBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
    disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
    focusedLabelColor = MaterialTheme.colorScheme.primary,
    unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
)

@Composable
fun NumberField(label: String, value: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    var focused by remember { mutableStateOf(false) }
    fun commit() {
        val v = text.toIntOrNull()
        if (v != null && v != value) onChange(v) else text = value.toString()
    }
    OutlinedTextField(
        value = text,
        onValueChange = { s -> text = s.filter { it.isDigit() || it == '-' }.take(5) },
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        colors = cardFieldColors(),
        // Apply the number when the field loses focus too, so tapping another field or closing the
        // keyboard keeps the change. The keyboard Done key applies it as well.
        modifier = modifier.onFocusChanged { state ->
            if (focused && !state.isFocused) commit()
            focused = state.isFocused
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        keyboardActions = KeyboardActions(onDone = { commit() }),
        textStyle = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
fun TextInputField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        colors = cardFieldColors(),
        modifier = modifier,
        textStyle = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
fun <T> DropdownField(label: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Surface(
            onClick = { open = true },
            shape = CardShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        options.firstOrNull { it.first == selected }?.second ?: selected.toString(),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (v, name) ->
                DropdownMenuItem(text = { Text(name, maxLines = 1) }, onClick = { open = false; onSelect(v) })
            }
        }
    }
}

@Composable
fun ColourRow(label: String, hex: String, modifier: Modifier = Modifier, disabled: Boolean = false, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Surface(
        onClick = { if (!disabled) open = true },
        enabled = !disabled,
        shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(30.dp).clip(RoundedCornerShape(8.dp))
                    .background(if (disabled) MaterialTheme.colorScheme.outlineVariant else Color(parseColor(hex)))
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(hex.lowercase(), style = MaterialTheme.typography.bodyMedium)
            }
            if (!disabled) Text("Change", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
    if (open) {
        ColorPickerDialog(title = label, initial = hex, onDismiss = { open = false }, onPick = { open = false; onPick(it) })
    }
}

@Composable
fun ColorPickerDialog(title: String, initial: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var hex by remember { mutableStateOf(initial.lowercase()) }
    val valid = HEX_RE.matches(hex)
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(26.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(if (valid) Color(parseColor(hex)) else Color.Gray)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)),
                    )
                    Spacer(Modifier.width(12.dp))
                    OutlinedTextField(
                        value = hex, onValueChange = { hex = it.trim().take(7) }, singleLine = true,
                        label = { Text("Hex") }, isError = !valid, modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp), colors = cardFieldColors(),
                    )
                }
                val swatches = listOf(
                    "#ffffff", "#000000", "#a0a0a0", "#ff4d5e", "#ff7a1a", "#ffb020", "#35d07f", "#3aa0ff",
                    "#b48cff", "#8a6f4d", "#ff7ad9", "#2dd4bf", "#f5f5dc", "#e11d48", "#1d4ed8", "#111827",
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    swatches.chunked(4).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { c ->
                                val on = hex.equals(c, ignoreCase = true)
                                Box(
                                    Modifier.size(48.dp).clip(CircleShape).background(Color(parseColor(c)))
                                        .then(if (on) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier)
                                        .clickable { hex = c },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onPick(hex.lowercase()) }, enabled = valid) { Text("Use colour") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ---------- layers ----------

private fun kindGlyph(kind: String): String = when (kind) {
    "digit" -> "#"; "number" -> "\u2116"; "widget" -> "\u25A2"; "text" -> "T"; "bar" -> "\u25AC"
    "image" -> "\u25A3"; "hand" -> "\u2197"; "arc" -> "\u25D4"; else -> "?"
}

private fun kindLabel(kind: String): String = when (kind) {
    "digit" -> "Digits"; "number" -> "Number"; "widget" -> "Widget"; "text" -> "Text"; "bar" -> "Bar"
    "image" -> "Image"; "hand" -> "Hand"; "arc" -> "Arc"; else -> "Layer"
}

private fun layerDetail(e: Element): String {
    val parts = ArrayList<String>()
    parts.add(kindLabel(e.kind))
    val extra = when (e.kind) {
        "hand" -> when (e.source) { 150 -> "12 h"; 151 -> "24 h"; else -> "" }
        "arc", "bar" -> (VALUES[e.source] ?: "").removeSuffix(" progress")
        "text" -> VALUES[e.source] ?: ""
        else -> ""
    }
    if (extra.isNotEmpty()) parts.add(extra)
    return parts.joinToString(" \u00b7 ")
}

@Composable
private fun LayerThumb(vm: EditorViewModel, e: Element) {
    val im = when {
        e.kind == "widget" -> e.preview?.let { vm.state.images.getOrNull(it) }
        e.kind == "digit" || e.kind == "number" -> e.digits.firstOrNull()?.let { vm.state.images.getOrNull(it) }
        e.image >= 0 -> vm.state.images.getOrNull(e.image)
        else -> null
    }
    Box(
        Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        if (im != null && im.w > 0 && im.h > 1) {
            val bmp = remember(im, e.digits, e.image) { pictureToBitmap(im) }
            Image(
                bitmap = bmp.asImageBitmap(), contentDescription = null,
                contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(4.dp),
            )
        } else {
            Text(kindGlyph(e.kind), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SmallButton(label: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = source,
        shape = PillShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.height(40.dp).expressivePress(source, pressedScale = 0.95f),
    ) {
        Box(Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun LayersContent(vm: EditorViewModel, multi: Boolean) {
    var renameId by remember { mutableStateOf<String?>(null) }
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(0f) }
    val density = LocalDensity.current
    val rowStepPx = with(density) { 70.dp.toPx() }
    val visible = vm.shown()
    val rows = ArrayList<Element>()
    for (e in visible.filter { it.parent == null }.reversed()) {
        rows.add(e)
        visible.filter { it.parent == e.id }.reversed().forEach { rows.add(it) }
    }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
    ) {
        Text("Top layer first \u00b7 tap a name to rename", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (multi) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallButton("Select all") { vm.selectAll() }
                SmallButton("Clear") { vm.clearSelection() }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (rows.isEmpty()) {
            Note("Nothing here yet. Use Add to put a layer on the face.")
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                rows.forEachIndexed { rowIndex, e ->
                    val selected = vm.state.selection.contains(e.id)
                    val hidden = vm.state.hidden.contains(e.id)
                    val locked = vm.state.locked.contains(e.id)
                    val reorderable = vm.canReorder(e)
                    val canDrag = reorderable && !multi && rows.count { vm.canReorder(it) && it.path[0] == e.path[0] } > 1
                    val nameColor = when {
                        hidden -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                        selected -> MaterialTheme.colorScheme.onPrimaryContainer
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                    val subColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                    val detail = layerDetail(e) + (if (locked) " \u00b7 locked" else "") + (if (hidden) " \u00b7 hidden" else "")
                    val rowShape = when {
                        selected -> RoundedCornerShape(24.dp)
                        rows.size == 1 -> RoundedCornerShape(20.dp)
                        rowIndex == 0 -> RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
                        rowIndex == rows.lastIndex -> RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
                        else -> RoundedCornerShape(6.dp)
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(68.dp)
                            .alpha(if (draggingId == e.id) 0.55f else 1f)
                            .clip(rowShape)
                            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { vm.select(e.id, toggle = multi) }
                            .padding(start = if (e.parent != null) 32.dp else 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Box(
                            Modifier
                                .size(36.dp)
                                .then(
                                    if (canDrag) Modifier.pointerInput(e.id, rows.map { it.id }) {
                                        detectDragGestures(
                                            onDragStart = { draggingId = e.id; dragOffset = 0f },
                                            onDrag = { change, amount -> change.consume(); dragOffset += amount.y },
                                            onDragEnd = {
                                                val id = draggingId
                                                if (id != null) {
                                                    val gRows = rows.filter { vm.canReorder(it) && it.path[0] == e.path[0] }
                                                    val from = gRows.indexOfFirst { it.id == id }
                                                    if (from >= 0) {
                                                        val shift = (dragOffset / rowStepPx).roundToInt()
                                                        val to = (from + shift).coerceIn(0, gRows.size - 1)
                                                        if (to != from) vm.moveLayer(id, to)
                                                    }
                                                }
                                                draggingId = null; dragOffset = 0f
                                            },
                                            onDragCancel = { draggingId = null; dragOffset = 0f },
                                        )
                                    } else Modifier,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Default.DragHandle,
                                contentDescription = if (canDrag) "Drag to reorder" else null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (canDrag) 0.9f else 0.25f),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        LayerThumb(vm, e)
                        Spacer(Modifier.width(8.dp))
                        Column(
                            Modifier
                                .weight(1f)
                                .then(if (!multi) Modifier.clickable { renameId = e.id } else Modifier)
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                        ) {
                            Text(vm.layerName(e), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = nameColor)
                            Spacer(Modifier.height(2.dp))
                            Text(detail, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = subColor)
                        }
                        if (e.kind != "widget") {
                            val visTint = when {
                                selected -> MaterialTheme.colorScheme.onPrimaryContainer
                                hidden -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                            IconButton(onClick = { vm.toggleHidden(e.id) }, modifier = Modifier.size(44.dp)) {
                                Icon(
                                    if (hidden) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (hidden) "Show in editor" else "Hide in editor only",
                                    tint = visTint.copy(alpha = if (hidden) 0.55f else 1f),
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                        val lockTint = when {
                            selected -> MaterialTheme.colorScheme.onPrimaryContainer
                            locked -> MaterialTheme.colorScheme.onTertiaryContainer
                            else -> MaterialTheme.colorScheme.onSurface
                        }
                        val lockSource = remember { MutableInteractionSource() }
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(if (locked) 14.dp else 22.dp))
                                .background(if (locked) MaterialTheme.colorScheme.tertiaryContainer else Color.Transparent)
                                .clickable(
                                    interactionSource = lockSource, indication = LocalIndication.current,
                                    role = Role.Button, onClick = { vm.toggleLock(e.id) },
                                )
                                .expressivePress(lockSource, pressedScale = 0.9f),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (locked) Icons.Default.Lock else Icons.Default.LockOpen,
                                contentDescription = if (locked) "Unlock on canvas" else "Lock on canvas",
                                tint = lockTint,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
    val currentRename = renameId
    if (currentRename != null) {
        val el = rows.firstOrNull { it.id == currentRename }
        if (el == null) {
            renameId = null
        } else {
            var text by remember(currentRename) { mutableStateOf(vm.layerName(el)) }
            AlertDialog(
                onDismissRequest = { renameId = null },
                shape = RoundedCornerShape(26.dp),
                containerColor = MaterialTheme.colorScheme.surface,
                title = { Text("Layer name") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = text, onValueChange = { text = it.take(40) }, singleLine = true,
                            label = { Text("Name") }, shape = RoundedCornerShape(14.dp), colors = cardFieldColors(),
                        )
                        Note("This name stays in the app. The .hwt file has no layer names.")
                    }
                },
                confirmButton = { TextButton(onClick = { vm.renameLayer(currentRename, text); renameId = null }) { Text("Rename") } },
                dismissButton = { TextButton(onClick = { renameId = null }) { Text("Cancel") } },
            )
        }
    }
}

// ---------- add ----------

private data class AddTile(val entry: AddEntry, val category: String, val style: String?, val label: String)

private fun addTileFor(entry: AddEntry): AddTile {
    val item = entry.item
    return when (item) {
        is AddItem.Text -> {
            val (cat, label) = when (item.source) {
                12 -> "time" to "Hour"
                13 -> "time" to "Minute"
                17 -> "time" to "Date"
                231 -> "time" to "Weekday"
                232 -> "time" to "Month"
                233 -> "time" to "AM/PM"
                0 -> "health" to "Steps"
                2 -> "health" to "Heart rate"
                1 -> "health" to "Calories"
                9 -> "battery" to "Battery"
                else -> "time" to entry.label
            }
            AddTile(entry, cat, "band", label)
        }
        is AddItem.FontSet -> {
            val label = when (item.set) {
                "time" -> "Time"; "date" -> "Date"; "week" -> "Weekday"; "month" -> "Month"; else -> entry.label
            }
            AddTile(entry, "time", "font", label)
        }
        is AddItem.Num -> {
            val (cat, label) = when (item.source) {
                9 -> "battery" to "Battery number"
                0 -> "health" to "Steps number"
                2 -> "health" to "Heart rate number"
                else -> "health" to entry.label
            }
            AddTile(entry, cat, "font", label)
        }
        is AddItem.Hands -> AddTile(entry, "images", null, "Hands")
        is AddItem.Arc -> AddTile(
            entry, "images", null,
            when (item.source) { 163 -> "Battery arc"; 161 -> "Steps arc"; 157 -> "Heart rate arc"; 153 -> "Minute arc"; else -> entry.label },
        )
        is AddItem.Bar -> AddTile(
            entry, "images", null,
            when (item.source) { 163 -> "Battery bar"; 161 -> "Steps bar"; 153 -> "Minute bar"; else -> entry.label },
        )
        AddItem.Picture -> AddTile(entry, "images", null, "Picture")
    }
}

private fun arcColour(source: Int): Color = when (source) {
    163 -> Color(0xFF35D07F)
    161 -> Color(0xFF3AA0FF)
    157 -> Color(0xFFFF5C6C)
    153 -> Color(0xFFFFB020)
    else -> Color(0xFF35D07F)
}

@Composable
private fun TilePreview(tile: AddTile, pv: PreviewValues) {
    val big = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
    val t = timeDigits(pv)
    when (val item = tile.entry.item) {
        is AddItem.Text -> Text(
            sample(item.source, pv).let { if (item.source == 9) "$it%" else it },
            style = big, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        is AddItem.FontSet -> Text(
            when (item.set) {
                "time" -> t.take(2) + ":" + t.takeLast(2)
                "date" -> pv.day
                "week" -> pv.weekday
                "month" -> MONTHS[monthIndex(pv)]
                else -> "0"
            },
            style = big, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        is AddItem.Num -> Text(
            when (item.source) { 9 -> pv.battery; 0 -> pv.steps; 2 -> pv.heart; else -> "0" },
            style = big, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        is AddItem.Hands -> Canvas(Modifier.size(40.dp)) {
            val c = center
            val r = size.minDimension / 2f
            drawLine(Color(0xFFE8ECF2), c, Offset(c.x - r * 0.55f, c.y - r * 0.45f), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
            drawLine(Color(0xFFE8ECF2), c, Offset(c.x + r * 0.78f, c.y - r * 0.68f), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(Color(0xFFFF7A1A), 2.5.dp.toPx(), c)
        }
        is AddItem.Arc -> Canvas(Modifier.size(40.dp)) {
            val sw = 4.dp.toPx()
            drawArc(
                color = arcColour(item.source), startAngle = -90f, sweepAngle = 250f, useCenter = false,
                topLeft = Offset(sw / 2f, sw / 2f), size = Size(size.width - sw, size.height - sw),
                style = Stroke(sw, cap = StrokeCap.Round),
            )
        }
        is AddItem.Bar -> Canvas(Modifier.size(width = 44.dp, height = 14.dp)) {
            drawRoundRect(
                color = arcColour(item.source), topLeft = Offset.Zero, size = size,
                cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
            )
        }
        AddItem.Picture -> Icon(Icons.Default.Photo, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(30.dp))
    }
}

@Composable
fun AddContent(vm: EditorViewModel, onPickPicture: () -> Unit, onDone: () -> Unit) {
    var tab by remember { mutableStateOf("time") }
    var style by remember { mutableStateOf("band") }
    val pv = vm.state.preview
    val aod = vm.state.aod
    val tiles = remember { ADD_MENU.flatMap { it.second }.map { addTileFor(it) } }
    val tabs = listOf("time" to "Time & date", "health" to "Health", "battery" to "Battery", "images" to "Images")
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
    ) {
        if (aod) {
            Text("These items are allowed on the always-on screen.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
        }
        Segmented(tabs.map { it.second }, tabs.indexOfFirst { it.first == tab }, { tab = tabs[it].first }, fontSize = 12)
        Spacer(Modifier.height(8.dp))
        if (tab != "images") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Style", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp))
                Segmented(listOf("Band font", "Your font"), if (style == "band") 0 else 1, { style = if (it == 0) "band" else "font" }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
        } else {
            Spacer(Modifier.height(2.dp))
        }
        val shown = tiles.filter { it.category == tab && (it.style == null || it.style == style) && aodAllows(it.entry.item, aod) }
        if (shown.isEmpty()) {
            Note(if (aod) "Nothing here is allowed on the always-on screen." else "Nothing here for this style.")
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                shown.chunked(3).forEach { rowItems ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowItems.forEach { tile ->
                            Surface(
                                onClick = {
                                    if (tile.entry.item is AddItem.Picture) onPickPicture() else vm.addElement(tile.entry.item)
                                    onDone()
                                },
                                shape = TileShape,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.weight(1f),
                            ) {
                                Column(
                                    Modifier.heightIn(min = 104.dp).padding(horizontal = 8.dp, vertical = 12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                                ) {
                                    Box(Modifier.height(56.dp), contentAlignment = Alignment.Center) { TilePreview(tile, pv) }
                                    Spacer(Modifier.height(6.dp))
                                    Text(tile.label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

// ---------- inspector ----------

@Composable
fun InspectorContent(vm: EditorViewModel, onReplaceImage: (Int) -> Unit, onPickFont: (String) -> Unit) {
    val st = vm.state
    val sel = vm.selected()
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
    ) {
        if (sel.isEmpty()) OverviewContent(vm, onReplaceImage, onPickFont) else SelectedContent(vm, sel, onReplaceImage, onPickFont)
    }
}

@Composable
private fun OverviewContent(vm: EditorViewModel, onReplaceImage: (Int) -> Unit, onPickFont: (String) -> Unit) {
    val st = vm.state
    var tab by remember { mutableStateOf(1) }
    Segmented(listOf("Background", "Preview data", "Export"), tab, { tab = it })
    Spacer(Modifier.height(12.dp))
    when (tab) {
        0 -> {
            val bg = st.els.firstOrNull { it.name == "Background" }
            if (st.aod) Note("The always-on screen has no background picture. Pick a background on the normal screen.")
            else if (bg != null) PicturePanel(vm, bg, "Background", onReplaceImage)
            else Note("This face has no background picture.")
        }
        1 -> PreviewDataTab(vm, onPickFont)
        2 -> {
            ValidationPanel(vm)
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(12.dp))
            SwitchRow("Blank preview in the watch\u2019s list (saves space)", vm.blankPreview) { vm.blankPreview = it }
            Spacer(Modifier.height(6.dp))
            Note("The watch shows a blank picture in its face list instead of a preview. This makes the file smaller.")
        }
    }
}

@Composable
private fun ValidationPanel(vm: EditorViewModel) {
    val st = vm.state
    LaunchedEffect(st.title, st.screen.code, st.els, st.images, vm.blankPreview) { vm.runChecks() }
    SectionTitle("Huawei checks")
    Spacer(Modifier.height(8.dp))
    val checks = st.checks
    if (st.checksBusy || checks == null) {
        Note("Checking the face against Huawei\u2019s limits\u2026")
    } else if (checks.isEmpty()) {
        Text(
            "All checks pass. The face fits Huawei\u2019s limits.",
            fontSize = 14.sp, color = MaterialTheme.colorScheme.primary,
        )
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val errors = checks.count { it.level == CheckLevel.Error }
            val warnings = checks.size - errors
            val summary = buildString {
                if (errors > 0) append("$errors ${if (errors == 1) "issue" else "issues"} to fix")
                if (errors > 0 && warnings > 0) append(", ")
                if (warnings > 0) append("$warnings ${if (warnings == 1) "warning" else "warnings"}")
            }
            Text(
                summary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                color = if (errors > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
            )
            checks.forEach { c ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        (if (c.level == CheckLevel.Error) "Error: " else "Warning: ") + c.title,
                        fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        color = if (c.level == CheckLevel.Error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
                    )
                    Text(c.detail, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Note("Errors also show a warning before export. You can still export anyway.")
        }
    }
}

private fun monthShort(pv: PreviewValues): String =
    MONTHS[monthIndex(pv)].lowercase().replaceFirstChar { it.uppercase() }

@Composable
private fun PreviewDataTab(vm: EditorViewModel, onPickFont: (String) -> Unit) {
    val st = vm.state
    val pv = st.preview
    var showTime by remember { mutableStateOf(false) }
    var showDate by remember { mutableStateOf(false) }
    if (st.aod) {
        AodPanel(vm)
        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(12.dp))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PreviewCard("Time", pv.time, Modifier.weight(1f)) { showTime = true }
        PreviewCard("Date", "${pv.day} ${monthShort(pv)}", Modifier.weight(1f)) { showDate = true }
    }
    Spacer(Modifier.height(10.dp))
    Segmented(
        WEEK.map { day -> day.lowercase().replaceFirstChar { c -> c.uppercase() } },
        weekIndex(pv),
        { i -> vm.setPreview(vm.state.preview.copy(weekday = WEEK[i])) },
        fontSize = 12,
    )
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ValueCard("Battery %", pv.battery, Modifier.weight(1f)) { vm.setPreview(vm.state.preview.copy(battery = it)) }
        ValueCard("Heart rate", pv.heart, Modifier.weight(1f)) { vm.setPreview(vm.state.preview.copy(heart = it)) }
    }
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ValueCard("Steps", pv.steps, Modifier.weight(1f)) { vm.setPreview(vm.state.preview.copy(steps = it)) }
        ValueCard("Calories", pv.calories, Modifier.weight(1f)) { vm.setPreview(vm.state.preview.copy(calories = it)) }
    }
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ValueCard("Stress", pv.stress, Modifier.weight(1f)) { vm.setPreview(vm.state.preview.copy(stress = it)) }
        Spacer(Modifier.weight(1f))
    }
    Spacer(Modifier.height(8.dp))
    Note("Preview only. The watch shows real values.")
    val families = vm.shown().filter { it.kind == "digit" || it.kind == "number" }.map { familyOf(it.kind, it.source) }.distinct()
    if (!st.aod && families.contains("time")) {
        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(12.dp))
        DigitStylePanel(vm, "time", onPickFont)
    }
    if (showTime) {
        val digits = timeDigits(pv)
        TimePickerDialogContent(
            initialHour = digits.take(2).toIntOrNull() ?: 10,
            initialMinute = digits.takeLast(2).toIntOrNull() ?: 8,
            onDismiss = { showTime = false },
            onPick = { h, m -> vm.setPreview(vm.state.preview.copy(time = "%02d:%02d".format(h, m))) },
        )
    }
    if (showDate) {
        DatePickerDialogContent(
            initialYear = Calendar.getInstance().get(Calendar.YEAR),
            initialMonth = monthIndex(pv),
            initialDay = pv.day.trim().toIntOrNull() ?: 1,
            onDismiss = { showDate = false },
            onPick = { day, month ->
                vm.setPreview(vm.state.preview.copy(day = "%02d".format(day), month = "%02d".format(month)))
            },
        )
    }
}

@Composable
private fun PreviewCard(label: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = modifier.heightIn(min = 76.dp)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(2.dp))
            Text(value, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ValueCard(label: String, value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = modifier) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(2.dp))
            BasicTextField(
                value = value,
                onValueChange = { s -> onChange(s.filter { it.isDigit() }.take(7)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                textStyle = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            )
        }
    }
}

@Composable
private fun WeekdayChip(label: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick, shape = PillShape,
        color = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.heightIn(min = 48.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
        }
    }
}

@Composable
private fun TimePickerDialogContent(initialHour: Int, initialMinute: Int, onDismiss: () -> Unit, onPick: (Int, Int) -> Unit) {
    val ctx = LocalContext.current
    DisposableEffect(Unit) {
        val d = android.app.TimePickerDialog(
            ctx,
            { _, h, m -> onPick(h, m); onDismiss() },
            initialHour.coerceIn(0, 23), initialMinute.coerceIn(0, 59), true,
        )
        d.setOnCancelListener { onDismiss() }
        d.show()
        onDispose { d.dismiss() }
    }
}

@Composable
private fun DatePickerDialogContent(initialYear: Int, initialMonth: Int, initialDay: Int, onDismiss: () -> Unit, onPick: (Int, Int) -> Unit) {
    val ctx = LocalContext.current
    DisposableEffect(Unit) {
        val cal = Calendar.getInstance()
        cal.set(initialYear, initialMonth.coerceIn(0, 11), initialDay.coerceIn(1, 31))
        val d = android.app.DatePickerDialog(
            ctx,
            { _, y, m, dom -> cal.set(y, m, dom); onPick(dom, m + 1); onDismiss() },
            cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH),
        )
        d.setOnCancelListener { onDismiss() }
        d.show()
        onDispose { d.dismiss() }
    }
}

@Composable
private fun SelectedContent(vm: EditorViewModel, sel: List<Element>, onReplaceImage: (Int) -> Unit, onPickFont: (String) -> Unit) {
    val st = vm.state
    val single = sel.singleOrNull()
    val placed = sel.filter { it.placed }
    if (placed.isNotEmpty()) {
        val b = com.hwface.editor.domain.boundsOf(placed)
        Text(single?.let { vm.layerName(it) } ?: "${sel.size} layers", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        val canMove = sel.any { !st.locked.contains(it.id) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("X", b.x, { vm.placeSelected(it, b.y) }, Modifier.weight(1f), enabled = canMove)
            NumberField("Y", b.y, { vm.placeSelected(b.x, it) }, Modifier.weight(1f), enabled = canMove)
            val sizable = single != null && (single.wPath != null || (single.kind == "image" && single.image >= 0)) && !st.locked.contains(single.id)
            NumberField("W", b.w, { if (it > 0) vm.resizeSelected(it, null) }, Modifier.weight(1f), enabled = sizable)
            NumberField("H", b.h, { if (it > 0) vm.resizeSelected(null, it) }, Modifier.weight(1f), enabled = sizable)
        }
        if (single?.kind == "image") {
            Spacer(Modifier.height(6.dp))
            Note("The face file has no size for a picture, so W and H redraw this picture at the new size. If other layers use the same picture, this layer gets its own copy. Undo brings the old picture back.")
        }
        Spacer(Modifier.height(10.dp))
        Text("Align", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        ChoiceChips(
            listOf("\u21E4 Left", "\u2194 Centre", "\u21E5 Right", "\u2912 Top", "\u2195 Middle", "\u2913 Bottom"),
            -1, { how ->
                vm.align(listOf("left", "hcenter", "right", "top", "vcenter", "bottom")[how])
            },
        )
        Spacer(Modifier.height(4.dp))
        Note(if (sel.size > 1) "Align lines them up with each other." else "Align is relative to the screen.")
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(onClick = { vm.duplicateSelected() }, modifier = Modifier.weight(1f).heightIn(min = 48.dp), contentPadding = PaddingValues(8.dp)) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Duplicate", maxLines = 1)
            }
            FilledTonalButton(
                onClick = { vm.bringToFront() },
                enabled = single != null && single.path.size == 2 && single.kind != "widget",
                modifier = Modifier.weight(1f).heightIn(min = 48.dp), contentPadding = PaddingValues(8.dp),
            ) {
                Icon(Icons.Default.ArrowUpward, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("To front", maxLines = 1)
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { vm.removeSelected() },
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = CardShape,
        ) {
            Icon(Icons.Default.Delete, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Delete layer")
        }
    }
    if (single == null) {
        val family = sel.firstOrNull { it.kind == "digit" || it.kind == "number" }
        if (family != null) {
            Spacer(Modifier.height(16.dp)); HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant); Spacer(Modifier.height(12.dp))
            DigitStylePanel(vm, familyOf(family.kind, family.source), onPickFont)
        }
        return
    }
    Spacer(Modifier.height(12.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Spacer(Modifier.height(12.dp))
    if (single.kind == "widget") {
        SectionTitle("Widget")
        Spacer(Modifier.height(4.dp))
        Note("The dashed box is the tap area. Moving it also moves what is inside.")
        return
    }
    if (single.name != "Background") {
        val ambientOpts = listOf(0 to "Normal screen", 1 to "AOD only", 2 to "Both")
        DropdownField("Show on", ambientOpts, single.ambient, { vm.patchValue(single.ambientPath, it) }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
    }
    when (single.kind) {
        "text" -> {
            TextPanel(vm, single)
            Spacer(Modifier.height(12.dp)); HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant); Spacer(Modifier.height(12.dp))
        }
        "number" -> {
            SectionTitle("Number")
            Spacer(Modifier.height(6.dp))
            ChoiceChips(listOf("Left", "Centre", "Right"), single.align, { vm.setNumberAlign(single, it) })
            Spacer(Modifier.height(4.dp))
            Note("The preview of picture numbers is approximate. Right alignment has not been checked on a device.")
            Spacer(Modifier.height(12.dp)); HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant); Spacer(Modifier.height(12.dp))
        }
    }
    if (single.kind == "digit" || single.kind == "number") {
        DigitStylePanel(vm, familyOf(single.kind, single.source), onPickFont)
        Spacer(Modifier.height(12.dp)); HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant); Spacer(Modifier.height(12.dp))
    }
    if (single.kind == "hand" || single.kind == "arc") {
        MovingPanel(vm, single)
        Spacer(Modifier.height(12.dp)); HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant); Spacer(Modifier.height(12.dp))
    }
    if (single.kind == "image" || single.kind == "bar" || single.kind == "hand" || single.kind == "arc") {
        PicturePanel(vm, single, if (single.name == "Background") "Background" else "Picture", onReplaceImage)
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
private fun AodPanel(vm: EditorViewModel) {
    val st = vm.state
    val limit = st.screen.aod?.limit ?: 20
    val lit = st.aodLit
    SectionTitle("Always-on display")
    Spacer(Modifier.height(6.dp))
    Text("${"%.1f".format(lit)}% of pixels lit (limit $limit%)", style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(6.dp))
    LinearProgressIndicator(
        progress = { (lit / limit).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
        color = if (lit > limit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.surfaceVariant,
    )
    Spacer(Modifier.height(10.dp))
    FilledTonalButton(onClick = { vm.copyTimeToAod() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = CardShape) { Text("Copy time from normal screen") }
    Spacer(Modifier.height(8.dp))
    OutlinedButton(
        onClick = {
            vm.setSelection(vm.state.els.filter { it.kind != "widget" && it.ambient == 1 }.map { it.id }.toSet())
            vm.removeSelected()
        },
        enabled = vm.hasAod(),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = CardShape,
    ) { Text("Remove the whole AOD") }
    Spacer(Modifier.height(6.dp))
    Note("Shown while the screen is idle." + if (st.screen.aod?.minor != null) " A face with an AOD is saved as version 2.${st.screen.aod.minor}." else "")
}

@Composable
private fun TextPanel(vm: EditorViewModel, el: Element) {
    val aod = vm.state.aod
    val codes = listOf(0, 1, 2, 9, 12, 13, 17, 26, 231, 232, 233).filter { !aod || AOD_VALUES.contains(it) }.toMutableList()
    if (!codes.contains(el.source)) codes.add(el.source)
    val offered = FONT_SETS[vm.state.screen.fonts] ?: FONTS.keys.toList()
    val fontOpts = offered.map { it to (FONTS[it]?.let { f -> "${f.family} ${f.size}" } ?: "Font $it") }.toMutableList()
    if (!offered.contains(el.font)) fontOpts.add(el.font to (FONTS[el.font]?.let { f -> "${f.family} ${f.size}" } ?: "Font ${el.font}"))
    SectionTitle("Text")
    Spacer(Modifier.height(8.dp))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DropdownField("Shows", codes.map { it to (VALUES[it] ?: "value $it") }, el.source, { vm.patchValue(el.sourcePath!!, it) }, Modifier.fillMaxWidth())
        DropdownField("Font", fontOpts, el.font, { vm.patchValue(el.fontPath!!, it) }, Modifier.fillMaxWidth())
        Text("Align", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ChoiceChips(listOf("Left", "Centre", "Right"), el.align, { vm.patchValue(el.alignPath!!, it) })
        val col = el.color
        if (col != null) {
            val hex = "#" + col.take(3).joinToString("") { (it and 0xFF).toString(16).padStart(2, '0') }
            ColourRow("Colour", hex) { vm.updateTextColor(el, it, col[3]) }
            NumberField("Opacity %", Math.round(col[3] / 2.55).toInt(), { v ->
                vm.updateTextColor(el, hex, Math.round(v.coerceIn(0, 100) * 2.55).toInt())
            }, Modifier.fillMaxWidth())
        }
        Note("The band draws this with its built-in font, so the preview is approximate. Make the box bigger if the band cuts the text off.")
    }
}

@Composable
private fun MovingPanel(vm: EditorViewModel, el: Element) {
    val aod = vm.state.aod
    val codes = listOf(150, 151, 153, 154, 118, 155, 156, 157, 158, 161, 163).filter { !aod || AOD_VALUES.contains(it) }.toMutableList()
    if (!codes.contains(el.source)) codes.add(el.source)
    SectionTitle(if (el.kind == "arc") "Arc" else "Clock hand")
    Spacer(Modifier.height(8.dp))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DropdownField("Follows", codes.map { it to (VALUES[it] ?: "value $it") }, el.source, { vm.patchValue(el.sourcePath!!, it) }, Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("From \u00b0", el.from, { vm.patchValue(el.fromPath!!, it) }, Modifier.weight(1f))
            NumberField("To \u00b0", el.to, { vm.patchValue(el.toPath!!, it) }, Modifier.weight(1f))
        }
        if (el.kind == "arc") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField("Radius", el.radius, { vm.patchValue(el.radiusPath!!, max(0, it)) }, Modifier.weight(1f))
                NumberField("Width", el.lineWidth, { vm.patchValue(el.lineWidthPath!!, max(0, it)) }, Modifier.weight(1f))
            }
            Note("The picture is revealed along the ring as the value rises. 0\u00b0 is twelve o\u2019clock.")
        } else {
            val pivot = el.pivot ?: com.hwface.editor.core.Pt(0, 0)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField("Pivot X", pivot.x, { vm.setHandPivot(el, it, pivot.y) }, Modifier.weight(1f))
                NumberField("Pivot Y", pivot.y, { vm.setHandPivot(el, pivot.x, it) }, Modifier.weight(1f))
            }
            Note("The pivot is the point of the hand picture it turns around. The picture should point straight up.")
        }
    }
}

@Composable
private fun DigitStylePanel(vm: EditorViewModel, family: String, onPickFont: (String) -> Unit) {
    val style = vm.digitStyle(family)
    val sw = vm.state.screen.w
    val sh = vm.state.screen.h
    SectionTitle((FAMILY_NAMES[family] ?: "Pictures") + if (vm.state.aod) " (AOD)" else "")
    Spacer(Modifier.height(8.dp))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DropdownField("Font", vm.fontNames.map { it to it }, style.font, { style.font = it; vm.restyle(family) }, Modifier.fillMaxWidth())
        OutlinedButton(onClick = { onPickFont(family) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = CardShape) { Text("Load a font file\u2026") }
        Text("Weight", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Segmented(
            listOf("Light", "Regular", "Bold", "Black"),
            listOf(300, 400, 700, 900).indexOf(style.weight).coerceAtLeast(0),
            { style.weight = listOf(300, 400, 700, 900)[it]; vm.restyle(family) },
        )
        ColourRow("Colour", style.color) { style.color = it; vm.restyle(family) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("W", style.w, { style.w = it.coerceIn(4, max(4, sw / 2)); vm.restyle(family) }, Modifier.weight(1f))
            NumberField("H", style.h, { style.h = it.coerceIn(4, max(4, sh / 2)); vm.restyle(family) }, Modifier.weight(1f))
        }
        Text("Shadow", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Segmented(
            listOf("None", "Soft", "Hard"),
            listOf("none", "soft", "hard").indexOf(style.shadow).coerceAtLeast(0),
            { style.shadow = listOf("none", "soft", "hard")[it]; vm.restyle(family) },
        )
        ColourRow("Shadow colour", style.shadowColor, disabled = style.shadow == "none") { style.shadowColor = it; vm.restyle(family) }
        SwitchRow("Transparent", style.transparent) { style.transparent = it; vm.restyle(family) }
        ColourRow("Behind", style.bg, disabled = style.transparent) { style.bg = it; vm.restyle(family) }
        FilledTonalButton(onClick = { vm.restyle(family) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = CardShape) { Text("Redraw with these settings") }
        Note("Changing a setting redraws these pictures. W and H are the size of one picture. Undo brings the old ones back.")
    }
}

@Composable
private fun PicturePanel(vm: EditorViewModel, el: Element, title: String, onReplaceImage: (Int) -> Unit) {
    val isBg = el.name == "Background"
    val im = vm.state.images.getOrNull(el.image)
    SectionTitle(title)
    Spacer(Modifier.height(8.dp))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { onReplaceImage(el.image) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = CardShape) { Text("Replace with an image\u2026") }
        Text("Fit", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ChoiceChips(listOf("Fill (crop edges)", "Show all of it"), if (vm.fit == "cover") 0 else 1, { vm.fit = if (it == 0) "cover" else "contain" })
        if (isBg) {
            ColourRow("Solid colour", "#000000") { vm.fillWithColour(el.image, it) }
        } else {
            ColourRow("Tint", "#ffffff") { vm.tintImage(el.image, it) }
        }
        if (el.kind == "bar") {
            ColourRow("Plain bar colour", "#35d07f") { vm.setPlainBarColour(el.image, it) }
        }
        if (im != null && im.fmt == RGB565) {
            SwitchRow("Smooth gradients (bigger file)", vm.dither) { vm.dither = it }
        }
        if (vm.isPictureChanged(el.image)) {
            OutlinedButton(onClick = { vm.restoreOriginalImage(el.image) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = CardShape) { Text("Restore original picture") }
        }
        if (isBg) Note("Lines and icons painted on the old background go away when you replace it. Pick fit and smoothing before choosing the image.")
    }
}
