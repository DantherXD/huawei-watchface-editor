package com.hwface.editor.core

// Device table, fonts and value codes. Derived from editor/core.js and FORMAT.md.
// This file is pure Kotlin (no Android imports) so it runs in JVM unit tests.

const val RGB565 = 0xF565
const val ARGB8888 = 0x8888

data class AodLimit(val limit: Int, val minor: Int? = null)

data class Screen(
    val code: String = "",
    val w: Int = 194,
    val h: Int = 368,
    val round: Boolean = false,
    val name: String = "",
    val version: String = "",
    val thumb: List<Int> = emptyList(),
    val cover: List<Int> = emptyList(),
    val icon: List<Int> = emptyList(),
    val fonts: String = "",
    val font: Int = 149,
    val rgb565: Boolean = false,
    val xml: Boolean = false,
    val untested: Boolean = false,
    val aod: AodLimit? = null,
    /** Huawei Theme Studio / review limits for this screen. 0 means no published limit. */
    val maxFileBytes: Int = 0,
    val maxPayloadBytes: Int = 0,
    val maxImageBytes: Int = 0,
    val maxCacheBytes: Int = 0,
    val maxMetaBytes: Int = 0,
    val maxLayers: Int = 0,
)

val SCREENS: Map<String, Screen> = linkedMapOf(
    "HWHD01" to Screen("HWHD01", 390, 390, round = true, name = "Watch GT 2 (42 mm)", version = "3.5.1", thumb = listOf(250, 250), cover = listOf(960, 960), icon = listOf(390, 390), fonts = "gt390", font = 54, maxFileBytes = 4_500_000, maxPayloadBytes = 4_000_000),
    "HWHD02" to Screen("HWHD02", 454, 454, round = true, name = "Watch GT 2 (46 mm), GT 2 Pro", version = "2.5.1", thumb = listOf(250, 250), cover = listOf(960, 960), icon = listOf(390, 390), fonts = "gt454", font = 149, maxFileBytes = 4_500_000, maxPayloadBytes = 4_000_000),
    "HWHD06" to Screen("HWHD06", 280, 456, name = "Watch Fit, Watch D", version = "2.1.1", thumb = listOf(157, 255), cover = listOf(589, 960), icon = listOf(239, 390), fonts = "fit", font = 149, aod = AodLimit(10, 7), maxFileBytes = 2_000_000, maxPayloadBytes = 1_500_000),
    "HWHD07" to Screen("HWHD07", 194, 368, name = "Band 6\u201310, Watch Fit mini", version = "2.1.1", thumb = listOf(126, 238), rgb565 = true, cover = listOf(506, 960), icon = listOf(206, 390), fonts = "band", font = 149, aod = AodLimit(20, 2), maxFileBytes = 800_000, maxPayloadBytes = 790_000, maxLayers = 25),
    "HWHD11" to Screen("HWHD11", 336, 480, name = "Watch Fit 2", version = "2.1.1", thumb = listOf(188, 269), cover = listOf(672, 960), icon = listOf(273, 390), fonts = "fit2", font = 129, aod = AodLimit(20), maxFileBytes = 2_000_000, maxPayloadBytes = 1_500_000),
    "HWHD09" to Screen("HWHD09", 466, 466, round = true, name = "Watch GT 3/4, Watch 3/4", version = "2.1.1", thumb = listOf(250, 250), cover = listOf(960, 960), icon = listOf(390, 390), fonts = "gt3", font = 149, xml = true, aod = AodLimit(20), maxFileBytes = 10_000_000, maxPayloadBytes = 9_500_000, maxImageBytes = 768_000, maxCacheBytes = 4_194_304, maxMetaBytes = 25_600),
    "HWHD10" to Screen("HWHD10", 320, 360, name = "Kids watch", xml = true),
    "HWHD12" to Screen("HWHD12", 240, 240, name = "Kids watch (small)", xml = true),
    "HWHD13" to Screen("HWHD13", 408, 480, name = "Watch Fit 3\u20135", untested = true, aod = AodLimit(20), maxFileBytes = 10_000_000, maxPayloadBytes = 9_500_000, maxImageBytes = 768_000, maxCacheBytes = 4_194_304, maxMetaBytes = 25_600),
    "HWHD14" to Screen("HWHD14", 286, 482, name = "Band 11", untested = true, aod = AodLimit(20), maxFileBytes = 2_000_000, maxPayloadBytes = 1_500_000, maxImageBytes = 552_960, maxCacheBytes = 1_536_000, maxMetaBytes = 20_480),
)

data class FontInfo(val size: Int, val family: String)

val FONTS: Map<Int, FontInfo> = linkedMapOf<Int, FontInfo>().apply {
    fun fontList(family: String, pairs: List<Pair<Int, Int>>) {
        pairs.forEach { (code, size) -> put(code, FontInfo(size, family)) }
    }
    fun run(first: Int, sizes: List<Int>): List<Pair<Int, Int>> = sizes.mapIndexed { i, s -> (first + i) to s }
    fontList("HYQiHei", run(33, listOf(18, 20, 22, 24, 26, 32, 36, 42)) + run(127, listOf(20, 23, 26, 28, 30, 38, 48)))
    fontList("Roboto Condensed", run(41, listOf(18, 20, 22, 24, 26, 32, 36, 42)) + run(134, listOf(20, 23, 26, 28, 30, 38, 48)))
    fontList(
        "Roboto",
        listOf(50 to 22, 49 to 24, 51 to 26, 52 to 22) + run(53, listOf(22, 24, 26, 22)) + run(146, listOf(20, 22, 23, 26)) +
            listOf(169 to 30, 150 to 34, 151 to 60, 152 to 82, 143 to 32, 144 to 22, 145 to 38)
    )
    fontList("Expansiva", listOf(141 to 28, 142 to 16))
    fontList("Orbitron", run(153, listOf(13, 15, 18, 22)) + listOf(168 to 34))
    fontList("Days One", run(157, listOf(30, 34, 68)))
    fontList("Oswald", run(160, listOf(20, 26, 30)))
    fontList("Russo One", listOf(163 to 22, 164 to 30))
    fontList("Janus", run(165, listOf(18, 24, 34)))
    fontList("HW Italic", listOf(57 to 22))
    fontList("Roboto", listOf(172 to 36, 173 to 38))
    fontList("Roboto Condensed", listOf(174 to 36))
}

val FONT_SETS: Map<String, List<Int>> = mapOf(
    "band" to listOf(127, 132, 134, 135, 146, 148, 149, 163, 164, 169),
    "gt390" to (33..57).toList(),
    "gt454" to listOf(134, 135, 136, 137, 138, 139, 140, 146, 147, 148, 149, 169, 150, 151, 152, 142, 143, 144, 145, 153, 154, 155, 156, 157, 158, 159, 160, 161, 162, 163, 164, 165, 166, 167, 168),
    "fit" to listOf(127, 129, 131, 133, 134, 135, 136, 138, 140, 142, 145, 146, 148, 149, 169, 151),
    "fit2" to listOf(127, 129, 131, 139, 142, 145),
    "gt3" to listOf(146, 149, 172, 173, 134, 136, 174, 139),
)

const val TAP_APP_STEPS = 10
const val TAP_APP_HEART = 11
const val TAP_APP_BATTERY = 17

val VALUES: Map<Int, String> = mapOf(
    0 to "Steps", 1 to "Calories", 2 to "Heart rate", 9 to "Battery", 12 to "Hour", 13 to "Minute", 17 to "Date", 26 to "Stress",
    50 to "AM/PM", 51 to "Month", 52 to "Weekday", 59 to "Hour tens", 60 to "Hour ones", 61 to "Minute tens", 62 to "Minute ones",
    63 to "Second tens", 64 to "Second ones", 70 to "Date tens", 71 to "Date ones",
    118 to "Date progress", 150 to "Hour hand (12 h)", 151 to "Hour hand (24 h)", 153 to "Minute progress", 154 to "Second progress",
    155 to "Date progress", 156 to "Weekday progress", 157 to "Heart rate progress", 158 to "Calories progress", 161 to "Steps progress",
    163 to "Battery progress", 231 to "Weekday name", 232 to "Month name", 233 to "AM/PM",
)

fun valueName(v: Int): String = VALUES[v] ?: "value $v"

/** A picture as stored in the watchface binary. raw is the un-packed pixel data (BGRA or RGB565). */
class Picture(val fmt: Int, val w: Int, val h: Int, val raw: ByteArray)

data class Pt(val x: Int, val y: Int)

data class Rect(val x: Int, val y: Int, val w: Int, val h: Int)

/** One step of a layout path: field number and which occurrence of that field. */
data class PKey(val f: Int, val nth: Int)

/** A path inside the protobuf layout: steps end on a message, leaf is the number field to patch. */
data class Path(val steps: List<PKey>, val leaf: Int)

data class AddResult(val layout: ByteArray, val id: String)
