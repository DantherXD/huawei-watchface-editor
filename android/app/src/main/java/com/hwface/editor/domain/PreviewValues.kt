package com.hwface.editor.domain

import com.hwface.editor.core.Screen
import kotlin.math.sqrt

// Sample values the editor shows while you work, and how a value code maps to numbers or ratios.
// Port of the sample / pictureNumber / ratio helpers in editor/editor.js.

val WEEK = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")
val MONTHS = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")

/** Values Huawei's band specification allows on the always-on screen. */
val AOD_VALUES = setOf(4, 9, 12, 13, 17, 50, 51, 52, 53, 54, 59, 60, 61, 62, 70, 71, 73, 92, 93, 94, 150, 151, 153, 155, 156, 163, 231, 232, 233)

data class PreviewValues(
    val time: String = "10:08",
    val day: String = "18",
    val month: String = "10",
    val weekday: String = "FRI",
    val battery: String = "80",
    val steps: String = "7645",
    val heart: String = "97",
    val calories: String = "328",
    val stress: String = "45",
    val second: Int = 36,
)

fun clampInt(v: Int, lo: Int, hi: Int): Int = minOf(maxOf(v, lo), maxOf(lo, hi))
fun clampF(v: Float, lo: Float, hi: Float): Float = minOf(maxOf(v, lo), maxOf(lo, hi))

fun timeDigits(pv: PreviewValues): String = pv.time.replace(Regex("\\D"), "").padStart(4, '0')

fun pad2(v: String): String {
    val n = v.trim().toDoubleOrNull() ?: 0.0
    val s = if (n == 0.0) "0" else n.toLong().toString()
    return s.padStart(2, '0').takeLast(2)
}

fun monthIndex(pv: PreviewValues): Int = clampInt((pv.month.trim().toDoubleOrNull() ?: 1.0).toInt() - 1, 0, 11)
fun weekIndex(pv: PreviewValues): Int = maxOf(0, WEEK.indexOf(pv.weekday.uppercase()))

fun sample(source: Int, pv: PreviewValues): String {
    val t = timeDigits(pv)
    return when (source) {
        0 -> pv.steps
        1 -> pv.calories
        2 -> pv.heart
        9 -> pv.battery
        12 -> t.substring(0, 2)
        13 -> t.substring(2, 4)
        17 -> pv.day
        26 -> pv.stress
        50 -> "AM"
        51 -> (monthIndex(pv) + 1).toString()
        52 -> WEEK[weekIndex(pv)]
        231 -> WEEK[weekIndex(pv)]
        232 -> MONTHS[monthIndex(pv)]
        233 -> "AM"
        else -> "123"
    }
}

/** Which picture of a picture list is on show. */
fun pictureNumber(source: Int, pv: PreviewValues): Int {
    if (source in 59..62) return timeDigits(pv)[source - 59] - '0'
    if (source == 63 || source == 64) return if (source == 63) 3 else 6
    if (source == 70 || source == 71) return pad2(pv.day)[source - 70] - '0'
    if (source == 52) return weekIndex(pv)
    if (source == 51) return monthIndex(pv)
    return 0
}

/** How far along a bar, arc or hand is, from the preview values (0 to 1). */
fun ratio(source: Int, pv: PreviewValues): Float {
    val t = timeDigits(pv)
    val hour = t.substring(0, 2).toDoubleOrNull() ?: 0.0
    val minute = t.substring(2, 4).toDoubleOrNull() ?: 0.0
    val second = pv.second.toDouble()
    val day = pv.day.trim().toDoubleOrNull() ?: 0.0
    val battery = pv.battery.trim().toDoubleOrNull() ?: 0.0
    val steps = pv.steps.trim().toDoubleOrNull() ?: 0.0
    val heart = pv.heart.trim().toDoubleOrNull() ?: 0.0
    val calories = pv.calories.trim().toDoubleOrNull() ?: 0.0
    val r: Double = when (source) {
        163 -> battery / 100
        161 -> steps / 10000
        157 -> heart / 200
        158 -> calories / 800
        150 -> ((hour % 12) + minute / 60) / 12
        151 -> (hour + minute / 60) / 24
        153 -> minute / 60
        154 -> second / 60
        118 -> day / 31
        155 -> day / 31
        156 -> (weekIndex(pv) + 1) / 7.0
        else -> return 1f
    }
    if (r.isNaN() || r.isInfinite()) return 1f
    return clampF(r.toFloat(), 0f, 1f)
}

/** 0 degrees is twelve o'clock. */
fun radians(degrees: Float): Float = ((degrees - 90f) * Math.PI / 180.0).toFloat()

/** New elements grow with the screen. */
fun scaleFor(screen: Screen): Double = maxOf(1.0, sqrt((screen.w / 194.0) * (screen.h / 368.0)))
