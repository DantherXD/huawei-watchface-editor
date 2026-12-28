package com.hwface.editor.domain

// "Add element" menu, port of ADD / aodAllows in editor/editor.js.

sealed interface AddItem {
    data class Text(val source: Int, val group: Int? = null) : AddItem
    data class FontSet(val set: String) : AddItem
    data class Num(val source: Int) : AddItem
    data class Hands(val sources: List<Int>) : AddItem
    data class Arc(val source: Int, val group: Int? = null) : AddItem
    data class Bar(val source: Int, val group: Int? = null) : AddItem
    data object Picture : AddItem
}

data class AddEntry(val label: String, val item: AddItem)

val ADD_MENU: List<Pair<String, List<AddEntry>>> = listOf(
    "Text (band\u2019s own font)" to listOf(
        AddEntry("Date", AddItem.Text(17, 2)), AddEntry("Weekday name", AddItem.Text(231, 2)), AddEntry("Month name", AddItem.Text(232, 2)),
        AddEntry("AM/PM", AddItem.Text(233, 1)), AddEntry("Hour", AddItem.Text(12, 1)), AddEntry("Minute", AddItem.Text(13, 1)),
        AddEntry("Battery %", AddItem.Text(9)), AddEntry("Steps", AddItem.Text(0)), AddEntry("Heart rate", AddItem.Text(2)), AddEntry("Calories", AddItem.Text(1)),
    ),
    "Pictures from your font" to listOf(
        AddEntry("Time (hours and minutes)", AddItem.FontSet("time")), AddEntry("Date number", AddItem.FontSet("date")),
        AddEntry("Weekday", AddItem.FontSet("week")), AddEntry("Month", AddItem.FontSet("month")),
        AddEntry("Battery number", AddItem.Num(9)), AddEntry("Steps number", AddItem.Num(0)), AddEntry("Heart rate number", AddItem.Num(2)),
    ),
    "Analog and rings" to listOf(
        AddEntry("Clock hands (hour, minute, second)", AddItem.Hands(listOf(150, 153, 154))), AddEntry("Battery arc", AddItem.Arc(163)),
        AddEntry("Steps arc", AddItem.Arc(161)), AddEntry("Heart rate arc", AddItem.Arc(157)), AddEntry("Minute arc", AddItem.Arc(153, 1)),
    ),
    "Bars and pictures" to listOf(
        AddEntry("Battery bar", AddItem.Bar(163)), AddEntry("Steps bar", AddItem.Bar(161)), AddEntry("Minute bar", AddItem.Bar(153, 1)),
        AddEntry("Picture from a file\u2026", AddItem.Picture),
    ),
)

val SETS: Map<String, Pair<Int, List<Part>>> = mapOf(
    "time" to (1 to listOf(Part(59, 3, 0, 0), Part(60, 10, 1, 0), Part(61, 6, 0, 1), Part(62, 10, 1, 1))),
    "date" to (2 to listOf(Part(70, 4, 0, 0), Part(71, 10, 1, 0))),
    "week" to (2 to listOf(Part(52, 7, 0, 0))),
    "month" to (2 to listOf(Part(51, 12, 0, 0))),
)

data class Part(val source: Int, val count: Int, val col: Int, val row: Int)

/** How many digits a number element shows for these value codes. */
val SET_SIZES: Map<Int, Int> = mapOf(0 to 5, 2 to 3, 9 to 3)

val FAMILY_NAMES: Map<String, String> = mapOf(
    "time" to "Time digits", "date" to "Date digits", "week" to "Weekday pictures", "month" to "Month pictures",
    "ampm" to "AM/PM pictures", "n0" to "Steps number", "n2" to "Heart rate number", "n9" to "Battery number",
)

fun familyOf(kind: String, source: Int): String {
    if (kind == "number") return "n$source"
    if (source in 59..64) return "time"
    if (source == 70 || source == 71) return "date"
    return when (source) {
        52 -> "week"
        51 -> "month"
        50 -> "ampm"
        else -> "time"
    }
}

fun labelsFor(source: Int, count: Int): List<String> {
    val all: List<String> = when (source) {
        52 -> WEEK
        51 -> MONTHS
        50 -> listOf("AM", "PM")
        else -> "0123456789".toList().map { it.toString() }
    }
    return all.take(count)
}

fun aodAllows(item: AddItem, aod: Boolean): Boolean {
    if (!aod) return true
    return when (item) {
        is AddItem.Picture -> true
        is AddItem.FontSet -> item.set != "ampm"
        is AddItem.Hands -> true
        is AddItem.Text -> AOD_VALUES.contains(item.source)
        is AddItem.Num -> AOD_VALUES.contains(item.source)
        is AddItem.Bar -> AOD_VALUES.contains(item.source)
        is AddItem.Arc -> AOD_VALUES.contains(item.source)
    }
}
