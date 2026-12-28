package com.hwface.editor.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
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
import com.hwface.editor.domain.AddItem
import com.hwface.editor.domain.FAMILY_NAMES
import com.hwface.editor.domain.PreviewValues
import com.hwface.editor.domain.aodAllows
import com.hwface.editor.domain.familyOf
import com.hwface.editor.render.parseColor
import kotlin.math.max

// Bottom sheet contents: layers, add element, and the property inspector.

private val HEX_RE = Regex("^#[0-9a-fA-F]{6}$")

@Composable
fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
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
                shape = RoundedCornerShape(24.dp),
                color = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Box(Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                    Text(label, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
fun NumberField(label: String, value: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    fun commit() {
        val v = text.toIntOrNull()
        if (v != null && v != value) onChange(v)
    }
    OutlinedTextField(
        value = text,
        onValueChange = { s -> text = s.filter { it.isDigit() || it == '-' }.take(5) },
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        modifier = modifier.onFocusChanged { if (!it.isFocused) commit() },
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
        modifier = modifier,
        textStyle = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
fun <T> DropdownField(label: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(
            onClick = { open = true },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    options.firstOrNull { it.first == selected }?.second ?: selected.toString(),
                    style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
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
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(Color(parseColor(hex)))
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(hex.lowercase(), style = MaterialTheme.typography.bodyMedium)
            }
            Text("Change", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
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
                    )
                }
                val swatches = listOf(
                    "#ffffff", "#000000", "#a0a0a0", "#ff4d5e", "#ff7a1a", "#ffb020", "#35d07f", "#3aa0ff",
                    "#b48cff", "#8a6f4d", "#ff7ad9", "#2dd4bf", "#f5f5dc", "#e11d48", "#1d4ed8", "#111827",
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    swatches.chunked(8).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { c ->
                                val on = hex.equals(c, ignoreCase = true)
                                Box(
                                    Modifier.size(34.dp).clip(CircleShape).background(Color(parseColor(c)))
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

private fun kindIcon(kind: String): String = when (kind) {
    "digit" -> "#"; "number" -> "\u2116"; "widget" -> "\u25A2"; "text" -> "T"; "bar" -> "\u25AC"
    "image" -> "\u25A3"; "hand" -> "\u2197"; "arc" -> "\u25D4"; else -> "?"
}

@Composable
fun LayersContent(vm: EditorViewModel) {
    var multi by remember { mutableStateOf(false) }
    val visible = vm.shown()
    val rows = ArrayList<Element>()
    for (e in visible.filter { it.parent == null }.reversed()) {
        rows.add(e)
        visible.filter { it.parent == e.id }.reversed().forEach { rows.add(it) }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(if (vm.state.aod) "AOD layers" else "Layers")
            Spacer(Modifier.weight(1f))
            Surface(
                onClick = { multi = !multi },
                shape = RoundedCornerShape(20.dp),
                color = if (multi) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.heightIn(min = 40.dp),
            ) {
                Text(
                    "Multi-select", style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        if (rows.isEmpty()) {
            Note("Nothing here yet. Use Add to put a layer on the face.")
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                rows.forEach { e ->
                    val selected = vm.state.selection.contains(e.id)
                    val hidden = vm.state.hidden.contains(e.id)
                    val locked = vm.state.locked.contains(e.id)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .clickable { vm.select(e.id, toggle = multi) }
                            .padding(start = if (e.parent != null) 28.dp else 10.dp, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(kindIcon(e.kind), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(24.dp))
                        Text(
                            e.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = if (hidden) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                            else if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        if (e.kind != "widget") {
                            IconButton(onClick = { vm.toggleHidden(e.id) }, modifier = Modifier.size(48.dp)) {
                                Icon(
                                    if (hidden) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (hidden) "Show in editor" else "Hide in editor only",
                                    tint = if (hidden) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                )
                            }
                        }
                        IconButton(onClick = { vm.toggleLock(e.id) }, modifier = Modifier.size(48.dp)) {
                            Icon(
                                if (locked) Icons.Default.Lock else Icons.Default.LockOpen,
                                contentDescription = if (locked) "Unlock on canvas" else "Lock on canvas",
                                tint = if (locked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------- add ----------

@Composable
fun AddContent(vm: EditorViewModel, onPickPicture: () -> Unit, onDone: () -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        SectionTitle(if (vm.state.aod) "Add to the AOD" else "Add element")
        Spacer(Modifier.height(6.dp))
        for ((group, entries) in ADD_MENU) {
            val allowed = entries.filter { aodAllows(it.item, vm.state.aod) }
            if (allowed.isEmpty()) continue
            Spacer(Modifier.height(10.dp))
            Text(group, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(4.dp))
            allowed.forEach { entry ->
                Surface(
                    onClick = {
                        if (entry.item is AddItem.Picture) onPickPicture()
                        else vm.addElement(entry.item)
                        onDone()
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = Color.Transparent,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) {
                    Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                        Text(entry.label, style = MaterialTheme.typography.bodyLarge)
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
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
        if (sel.isEmpty()) {
            if (st.aod) {
                AodPanel(vm)
                Spacer(Modifier.height(16.dp))
            }
            SectionTitle("Preview values")
            Spacer(Modifier.height(6.dp))
            val pv = st.preview
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextInputField("Time", pv.time, { vm.setPreview(pv.copy(time = it)) }, Modifier.weight(1.4f))
                TextInputField("Day", pv.day, { vm.setPreview(pv.copy(day = it)) }, Modifier.weight(1f))
                TextInputField("Month", pv.month, { vm.setPreview(pv.copy(month = it)) }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            TextInputField("Weekday (MON\u2026SUN)", pv.weekday, { vm.setPreview(pv.copy(weekday = it)) }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextInputField("Battery", pv.battery, { vm.setPreview(pv.copy(battery = it)) }, Modifier.weight(1f))
                TextInputField("Heart", pv.heart, { vm.setPreview(pv.copy(heart = it)) }, Modifier.weight(1f))
                TextInputField("Steps", pv.steps, { vm.setPreview(pv.copy(steps = it)) }, Modifier.weight(1f))
                TextInputField("Cal", pv.calories, { vm.setPreview(pv.copy(calories = it)) }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            Note("Only for looking at in the editor. The band shows real values.")
            val families = vm.shown().filter { it.kind == "digit" || it.kind == "number" }.map { familyOf(it.kind, it.source) }.distinct()
            if (!st.aod && families.contains("time")) {
                Spacer(Modifier.height(16.dp))
                HorizontalDivider()
                Spacer(Modifier.height(12.dp))
                DigitStylePanel(vm, "time", onPickFont)
            }
            if (!st.aod) {
                val bg = st.els.firstOrNull { it.name == "Background" }
                if (bg != null) {
                    Spacer(Modifier.height(16.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(12.dp))
                    PicturePanel(vm, bg, "Background", onReplaceImage)
                }
            }
            Spacer(Modifier.height(16.dp))
            HorizontalDivider()
            Spacer(Modifier.height(12.dp))
            SectionTitle("Export")
            Spacer(Modifier.height(6.dp))
            SwitchRow("Blank preview in the watch\u2019s list (saves space)", vm.blankPreview) { vm.blankPreview = it }
            return@Column
        }

        val single = sel.singleOrNull()
        val placed = sel.filter { it.placed }
        if (placed.isNotEmpty()) {
            val b = com.hwface.editor.domain.boundsOf(placed)
            SectionTitle(single?.name ?: "${sel.size} layers")
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField("X", b.x, { vm.placeSelected(it, b.y) }, Modifier.weight(1f))
                NumberField("Y", b.y, { vm.placeSelected(b.x, it) }, Modifier.weight(1f))
                val sizable = single != null && single.wPath != null && !st.locked.contains(single.id)
                NumberField("W", b.w, { if (it > 0) vm.resizeSelected(it, null) }, Modifier.weight(1f), enabled = sizable)
                NumberField("H", b.h, { if (it > 0) vm.resizeSelected(null, it) }, Modifier.weight(1f), enabled = sizable)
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
                FilledTonalButton(onClick = { vm.duplicateSelected() }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(8.dp)) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Duplicate", maxLines = 1)
                }
                FilledTonalButton(onClick = { vm.bringToFront() }, enabled = single != null && single.path.size == 2 && single.kind != "widget", modifier = Modifier.weight(1f), contentPadding = PaddingValues(8.dp)) {
                    Icon(Icons.Default.ArrowUpward, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("To front", maxLines = 1)
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { vm.removeSelected() },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Default.Delete, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Delete layer")
            }
        }
        if (single == null) {
            val family = sel.firstOrNull { it.kind == "digit" || it.kind == "number" }
            if (family != null) {
                Spacer(Modifier.height(16.dp)); HorizontalDivider(); Spacer(Modifier.height(12.dp))
                DigitStylePanel(vm, familyOf(family.kind, family.source), onPickFont)
            }
            return@Column
        }
        Spacer(Modifier.height(12.dp))
        HorizontalDivider()
        Spacer(Modifier.height(12.dp))
        if (single.kind == "widget") {
            SectionTitle("Widget")
            Spacer(Modifier.height(4.dp))
            Note("The dashed box is the tap area. Moving it also moves what is inside.")
            return@Column
        }
        if (single.name != "Background") {
            val ambientOpts = listOf(0 to "Normal screen", 1 to "AOD only", 2 to "Both")
            DropdownField("Show on", ambientOpts, single.ambient, { vm.patchValue(single.ambientPath, it) }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
        }
        when (single.kind) {
            "text" -> {
                TextPanel(vm, single)
                Spacer(Modifier.height(12.dp)); HorizontalDivider(); Spacer(Modifier.height(12.dp))
            }
            "number" -> {
                SectionTitle("Number")
                Spacer(Modifier.height(6.dp))
                ChoiceChips(listOf("Left", "Centre", "Right"), single.align, { vm.setNumberAlign(single, it) })
                Spacer(Modifier.height(4.dp))
                Note("The preview of picture numbers is approximate. Right alignment has not been checked on a device.")
                Spacer(Modifier.height(12.dp)); HorizontalDivider(); Spacer(Modifier.height(12.dp))
            }
        }
        if (single.kind == "digit" || single.kind == "number") {
            DigitStylePanel(vm, familyOf(single.kind, single.source), onPickFont)
            Spacer(Modifier.height(12.dp)); HorizontalDivider(); Spacer(Modifier.height(12.dp))
        }
        if (single.kind == "hand" || single.kind == "arc") {
            MovingPanel(vm, single)
            Spacer(Modifier.height(12.dp)); HorizontalDivider(); Spacer(Modifier.height(12.dp))
        }
        if (single.kind == "image" || single.kind == "bar" || single.kind == "hand" || single.kind == "arc") {
            PicturePanel(vm, single, if (single.name == "Background") "Background" else "Picture", onReplaceImage)
        }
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
        color = if (lit > limit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
    )
    Spacer(Modifier.height(10.dp))
    FilledTonalButton(onClick = { vm.copyTimeToAod() }, modifier = Modifier.fillMaxWidth()) { Text("Copy time from normal screen") }
    Spacer(Modifier.height(8.dp))
    OutlinedButton(
        onClick = {
            vm.setSelection(vm.state.els.filter { it.kind != "widget" && it.ambient == 1 }.map { it.id }.toSet())
            vm.removeSelected()
        },
        enabled = vm.hasAod(),
        modifier = Modifier.fillMaxWidth(),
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
        OutlinedButton(onClick = { onPickFont(family) }, modifier = Modifier.fillMaxWidth()) { Text("Load a font file\u2026") }
        Text("Weight", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ChoiceChips(
            listOf("Light", "Regular", "Bold", "Black"),
            listOf(300, 400, 700, 900).indexOf(style.weight).coerceAtLeast(0),
            { style.weight = listOf(300, 400, 700, 900)[it]; vm.restyle(family) },
        )
        ColourRow("Colour", style.color) { style.color = it; vm.restyle(family) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("W", style.w, { style.w = it.coerceIn(4, max(4, sw / 2)); vm.restyle(family) }, Modifier.weight(1f))
            NumberField("H", style.h, { style.h = it.coerceIn(4, max(4, sh / 2)); vm.restyle(family) }, Modifier.weight(1f))
        }
        Text("Shadow", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ChoiceChips(
            listOf("None", "Soft", "Hard"),
            listOf("none", "soft", "hard").indexOf(style.shadow).coerceAtLeast(0),
            { style.shadow = listOf("none", "soft", "hard")[it]; vm.restyle(family) },
        )
        ColourRow("Shadow colour", style.shadowColor, disabled = style.shadow == "none") { style.shadowColor = it; vm.restyle(family) }
        SwitchRow("Transparent", style.transparent) { style.transparent = it; vm.restyle(family) }
        ColourRow("Behind", style.bg, disabled = style.transparent) { style.bg = it; vm.restyle(family) }
        FilledTonalButton(onClick = { vm.restyle(family) }, modifier = Modifier.fillMaxWidth()) { Text("Redraw with these settings") }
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
        Button(onClick = { onReplaceImage(el.image) }, modifier = Modifier.fillMaxWidth()) { Text("Replace with an image\u2026") }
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
            OutlinedButton(onClick = { vm.restoreOriginalImage(el.image) }, modifier = Modifier.fillMaxWidth()) { Text("Restore original picture") }
        }
        if (isBg) Note("Lines and icons painted on the old background go away when you replace it. Pick fit and smoothing before choosing the image.")
    }
}
