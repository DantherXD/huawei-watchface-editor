package com.hwface.editor.core

import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.Inflater

// Low-level .hwt pieces: bytes, zip, watchface binary, RLE, pixels, PNG, SHA-256.
// Port of editor/core.js. Pure Kotlin, no Android imports.

const val BIN_VERSION = 2
const val RLE_MARKER = 0x23456789
const val MAX_FILE_BYTES = 30_000_000

fun u16le(b: ByteArray, o: Int): Int = (b[o].toInt() and 255) or ((b[o + 1].toInt() and 255) shl 8)
fun u32le(b: ByteArray, o: Int): Long =
    (b[o].toLong() and 255) or ((b[o + 1].toLong() and 255) shl 8) or
        ((b[o + 2].toLong() and 255) shl 16) or ((b[o + 3].toLong() and 255) shl 24)

fun concatBytes(parts: List<ByteArray>): ByteArray {
    var n = 0
    for (p in parts) n += p.size
    val out = ByteArray(n)
    var o = 0
    for (p in parts) {
        System.arraycopy(p, 0, out, o, p.size)
        o += p.size
    }
    return out
}

fun concatBytes(vararg parts: ByteArray): ByteArray = concatBytes(parts.toList())

fun sameBytes(a: ByteArray, b: ByteArray): Boolean = a.contentEquals(b)

fun check(ok: Boolean, msg: String) {
    if (!ok) throw IllegalArgumentException(msg)
}

private fun putU16(out: ByteArrayOutputStream, v: Int) {
    out.write(v and 255)
    out.write((v ushr 8) and 255)
}

private fun putU32(out: ByteArrayOutputStream, v: Long) {
    out.write((v and 255).toInt())
    out.write(((v ushr 8) and 255).toInt())
    out.write(((v ushr 16) and 255).toInt())
    out.write(((v ushr 24) and 255).toInt())
}

// ---------- varient / protobuf ----------

fun writeVarint(value: Long): ByteArray {
    val out = ByteArrayOutputStream()
    if (value < 0) {
        var big = value
        for (k in 0..9) {
            val c = (big and 127).toInt()
            out.write(if (k < 9) c or 128 else c)
            big = big ushr 7
        }
    } else {
        var x = value
        do {
            val c = (x and 127).toInt()
            x = x ushr 7
            out.write(if (x != 0L) c or 128 else c)
        } while (x != 0L)
    }
    return out.toByteArray()
}

fun readVarint(u8: ByteArray, start: Int): Pair<Long, Int> {
    var i = start
    var shift = 0
    var big = 0L
    while (true) {
        check(i < u8.size && shift < 70, "damaged layout")
        val c = u8[i++].toInt() and 255
        if (shift < 64) big = big or ((c and 127).toLong() shl shift)
        shift += 7
        if (c and 128 == 0) break
    }
    return big to i
}

class PField(val f: Int, val w: Int, val v: Long, val data: ByteArray?, val raw: ByteArray)

fun fields(u8: ByteArray): List<PField> {
    val out = ArrayList<PField>()
    var i = 0
    while (i < u8.size) {
        val start = i
        var key: Long
        val r = readVarint(u8, i)
        key = r.first
        i = r.second
        val f = (key / 8).toInt()
        val w = (key % 8).toInt()
        var v = 0L
        var data: ByteArray? = null
        if (w == 0) {
            val rv = readVarint(u8, i)
            v = rv.first
            i = rv.second
        } else if (w == 5 || w == 1) {
            val len = if (w == 5) 4 else 8
            check(i + len <= u8.size, "damaged layout")
            i += len
        } else {
            check(w == 2, "unknown layout field type")
            val rl = readVarint(u8, i)
            val len = rl.first
            i = rl.second
            check(len >= 0 && i + len <= u8.size, "damaged layout")
            data = u8.copyOfRange(i, i + len.toInt())
            i += len.toInt()
        }
        out.add(PField(f, w, v, data, u8.copyOfRange(start, i)))
    }
    return out
}

fun allFields(u8: ByteArray, f: Int): List<PField> = fields(u8).filter { it.f == f }
fun subField(u8: ByteArray, f: Int, n: Int = 0): ByteArray? = allFields(u8, f).getOrNull(n)?.data
fun numberField(u8: ByteArray, f: Int): Long = allFields(u8, f).firstOrNull()?.v ?: 0L
fun numberFieldInt(u8: ByteArray, f: Int): Int = numberField(u8, f).toInt()
fun stringField(u8: ByteArray, f: Int): String = subField(u8, f)?.let { String(it, Charsets.UTF_8) } ?: ""

/** Replace the number at path with value, keeping every other byte as it was. */
fun patch(u8: ByteArray, path: Path, value: Int): ByteArray {
    val list = fields(u8)
    val out = ByteArrayOutputStream()
    val leafBytes = concatBytes(writeVarint(path.leaf * 8L), writeVarint(value.toLong()))
    if (path.steps.isEmpty()) {
        var seen = 0
        var done = false
        for (x in list) {
            if (x.f == path.leaf && seen++ == 0) {
                done = true
                out.write(leafBytes)
            } else {
                out.write(x.raw)
            }
        }
        if (!done) out.write(leafBytes)
        return out.toByteArray()
    }
    val step = path.steps[0]
    val rest = Path(path.steps.drop(1), path.leaf)
    var seen = 0
    var done = false
    for (x in list) {
        if (x.f != step.f || seen++ != step.nth) {
            out.write(x.raw)
            continue
        }
        done = true
        val inner = patch(x.data ?: ByteArray(0), rest, value)
        out.write(concatBytes(writeVarint(step.f * 8L + 2), writeVarint(inner.size.toLong()), inner))
    }
    check(done, "layout path not found")
    return out.toByteArray()
}

// ---------- watchface binary ----------

fun bytesPerPixel(fmt: Int): Int = if (fmt == ARGB8888) 4 else 2
fun paddedSize(fmt: Int, w: Int, h: Int): Int = ((w.toLong() * h * bytesPerPixel(fmt) + 3) / 4 * 4).toInt()

fun unrle(u8: ByteArray, expected: Int): ByteArray {
    val out = ByteArray(expected)
    val words = u8.size ushr 2
    var n = 0
    fun put(w: Long) {
        check(n * 4 < expected, "picture data too long")
        val o = n * 4
        out[o] = (w and 255).toByte()
        out[o + 1] = ((w ushr 8) and 255).toByte()
        out[o + 2] = ((w ushr 16) and 255).toByte()
        out[o + 3] = ((w ushr 24) and 255).toByte()
        n++
    }
    var i = 0
    while (i < words) {
        val w = u32le(u8, i * 4)
        if (w == RLE_MARKER.toLong()) {
            check(i * 4 + 8 < u8.size, "picture data too short")
            val value = u32le(u8, i * 4 + 4)
            val count = u32le(u8, i * 4 + 8)
            check(count <= expected.toLong(), "picture data too long")
            for (k in 0 until count.toInt()) put(value)
            i += 3
        } else {
            put(w)
            i++
        }
    }
    check(n * 4 == expected, "picture data too short")
    return out
}

fun rle(raw: ByteArray): ByteArray {
    val out = ByteArrayOutputStream()
    val words = raw.size ushr 2
    var i = 0
    while (i < words) {
        val w = u32le(raw, i * 4)
        var j = i
        while (j < words && u32le(raw, j * 4) == w) j++
        val n = j - i
        if (n >= 4 || w == RLE_MARKER.toLong()) {
            putU32(out, RLE_MARKER.toLong())
            putU32(out, w)
            putU32(out, n.toLong())
        } else {
            for (k in 0 until n) putU32(out, w)
        }
        i = j
    }
    return out.toByteArray()
}

class BinData(val layout: ByteArray, val preamble: ByteArray, val images: List<Picture>)

fun parseBin(u8: ByteArray): BinData {
    check(u8.size > 16 && u16le(u8, 0) == BIN_VERSION, "this watchface binary has an unknown format")
    val tableLen = u32le(u8, 4).toInt()
    val dataLen = u32le(u8, 8).toInt()
    val layoutEnd = u8.size - tableLen - dataLen
    check(layoutEnd >= 16 && tableLen % 8 == 0 && layoutEnd - 16 == u16le(u8, 2), "damaged watchface header")
    val layout = u8.copyOfRange(16, layoutEnd)
    val data = u8.copyOfRange(u8.size - dataLen, u8.size)
    val images = ArrayList<Picture>()
    val count = tableLen / 8
    for (i in 0 until count) {
        val off = u32le(u8, layoutEnd + i * 8).toInt()
        val size = u32le(u8, layoutEnd + i * 8 + 4).toInt()
        check(off >= 0 && size >= 8 && off + size <= data.size, "damaged picture ${i + 1}")
        val b = data.copyOfRange(off, off + size)
        check(u16le(b, 0) == 0x2345, "damaged picture ${i + 1}")
        val fmt = u16le(b, 2)
        val w = u16le(b, 4)
        val h = u16le(b, 6)
        check((fmt == RGB565 || fmt == ARGB8888) && w <= 1024 && h <= 1024, "unknown picture type ${i + 1}")
        images.add(Picture(fmt, w, h, unrle(b.copyOfRange(8, b.size), paddedSize(fmt, w, h))))
    }
    val preamble = if (data.size >= 8) data.copyOfRange(0, 8) else ByteArray(8)
    return BinData(layout, preamble, images)
}

fun buildBin(layout: ByteArray, preamble: ByteArray, images: List<Picture>): ByteArray {
    val out = ByteArrayOutputStream()
    out.write(preamble)
    val table = ByteArray(images.size * 8)
    var off = preamble.size.toLong()
    images.forEachIndexed { i, im ->
        val head = ByteArray(8)
        head[0] = 0x45; head[1] = 0x23
        head[2] = (im.fmt and 255).toByte(); head[3] = ((im.fmt ushr 8) and 255).toByte()
        head[4] = (im.w and 255).toByte(); head[5] = ((im.w ushr 8) and 255).toByte()
        head[6] = (im.h and 255).toByte(); head[7] = ((im.h ushr 8) and 255).toByte()
        val body = rle(im.raw)
        val to = i * 8
        table[to] = (off and 255).toByte(); table[to + 1] = ((off ushr 8) and 255).toByte()
        table[to + 2] = ((off ushr 16) and 255).toByte(); table[to + 3] = ((off ushr 24) and 255).toByte()
        val len = 8L + body.size
        table[to + 4] = (len and 255).toByte(); table[to + 5] = ((len ushr 8) and 255).toByte()
        table[to + 6] = ((len ushr 16) and 255).toByte(); table[to + 7] = ((len ushr 24) and 255).toByte()
        out.write(head)
        out.write(body)
        off += len
    }
    val data = out.toByteArray()
    check(layout.size <= 0xFFFF, "the layout is too big")
    val head = ByteArray(16)
    head[0] = BIN_VERSION.toByte(); head[1] = 0
    head[2] = (layout.size and 255).toByte(); head[3] = ((layout.size ushr 8) and 255).toByte()
    val tl = table.size.toLong(); val dl = data.size.toLong()
    head[4] = (tl and 255).toByte(); head[5] = ((tl ushr 8) and 255).toByte(); head[6] = ((tl ushr 16) and 255).toByte(); head[7] = ((tl ushr 24) and 255).toByte()
    head[8] = (dl and 255).toByte(); head[9] = ((dl ushr 8) and 255).toByte(); head[10] = ((dl ushr 16) and 255).toByte(); head[11] = ((dl ushr 24) and 255).toByte()
    return concatBytes(head, layout, table, data)
}

// ---------- pixels ----------

fun toRGBA(im: Picture): ByteArray {
    val n = im.w * im.h
    val out = ByteArray(n * 4)
    for (i in 0 until n) {
        if (im.fmt == ARGB8888) {
            out[i * 4] = im.raw[i * 4 + 2]
            out[i * 4 + 1] = im.raw[i * 4 + 1]
            out[i * 4 + 2] = im.raw[i * 4]
            out[i * 4 + 3] = im.raw[i * 4 + 3]
        } else {
            val p = (im.raw[i * 2].toInt() and 255) or ((im.raw[i * 2 + 1].toInt() and 255) shl 8)
            val r = p ushr 11
            val g = (p ushr 5) and 63
            val b = p and 31
            out[i * 4] = ((r shl 3) or (r ushr 2)).toByte()
            out[i * 4 + 1] = ((g shl 2) or (g ushr 4)).toByte()
            out[i * 4 + 2] = ((b shl 3) or (b ushr 2)).toByte()
            out[i * 4 + 3] = 255.toByte()
        }
    }
    return out
}

fun fromRGBA(fmt: Int, w: Int, h: Int, rgba: ByteArray, dither: Boolean): Picture {
    val raw = ByteArray(paddedSize(fmt, w, h))
    if (fmt == ARGB8888) {
        for (i in 0 until w * h) {
            val a = rgba[i * 4 + 3].toInt() and 255
            if (a == 0) continue
            raw[i * 4] = rgba[i * 4 + 2]
            raw[i * 4 + 1] = rgba[i * 4 + 1]
            raw[i * 4 + 2] = rgba[i * 4]
            raw[i * 4 + 3] = rgba[i * 4 + 3]
        }
    } else {
        val px = FloatArray(rgba.size)
        for (i in rgba.indices) px[i] = (rgba[i].toInt() and 255).toFloat()
        val levels = intArrayOf(31, 63, 31)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val i = y * w + x
                val q = IntArray(3)
                for (c in 0..2) {
                    val old = px[i * 4 + c].coerceIn(0f, 255f)
                    q[c] = Math.round(old * levels[c] / 255.0).toInt()
                    if (dither) {
                        val err = old - (q[c] * 255.0 / levels[c]).toFloat()
                        fun spread(dx: Int, dy: Int, f: Float) {
                            if (x + dx >= 0 && x + dx < w && y + dy >= 0 && y + dy < h) {
                                px[((y + dy) * w + x + dx) * 4 + c] += err * f
                            }
                        }
                        spread(1, 0, 7f / 16f); spread(-1, 1, 3f / 16f); spread(0, 1, 5f / 16f); spread(1, 1, 1f / 16f)
                    }
                }
                val p = (q[0] shl 11) or (q[1] shl 5) or q[2]
                raw[i * 2] = (p and 255).toByte()
                raw[i * 2 + 1] = ((p ushr 8) and 255).toByte()
            }
        }
    }
    return Picture(fmt, w, h, raw)
}

fun flatten(rgba: ByteArray, w: Int, h: Int, tolerance: Float, unit: Int): ByteArray {
    val out = rgba.copyOf()
    if (!(tolerance > 0f)) return out
    val limit = floatArrayOf(tolerance * 1.5f, tolerance, tolerance * 1.5f)
    val low = IntArray(3)
    val high = IntArray(3)
    val l = IntArray(3)
    val u = IntArray(3)
    for (y in 0 until h) {
        var x = 0
        while (x < w) {
            low.fill(255)
            high.fill(0)
            var n = 0
            grow@ while (x + n + unit <= w) {
                for (c in 0..2) {
                    l[c] = low[c]
                    u[c] = high[c]
                    for (k in 0 until unit) {
                        val v = rgba[((y * w + x + n + k) * 4 + c)].toInt() and 255
                        if (v < l[c]) l[c] = v
                        if (v > u[c]) u[c] = v
                    }
                    if (u[c] - l[c] > limit[c]) break@grow
                }
                for (c in 0..2) {
                    low[c] = l[c]
                    high[c] = u[c]
                }
                n += unit
            }
            if (n < 4 * unit) {
                x += unit
                continue
            }
            for (i in x until x + n) for (c in 0..2) out[(y * w + i) * 4 + c] = ((low[c] + high[c] + 1) shr 1).toByte()
            x += n
        }
    }
    return out
}

/** Median of each pixel's 3x3 neighbourhood per channel. */
fun despeckle(rgba: ByteArray, w: Int, h: Int): ByteArray {
    val out = rgba.copyOf()
    val v = IntArray(9)
    fun order(i: Int, j: Int) {
        if (v[i] > v[j]) {
            val t = v[i]; v[i] = v[j]; v[j] = t
        }
    }
    for (y in 0 until h) {
        val rows = intArrayOf(maxOf(0, y - 1), y, minOf(h - 1, y + 1))
        for (x in 0 until w) {
            val columns = intArrayOf(maxOf(0, x - 1), x, minOf(w - 1, x + 1))
            for (c in 0..2) {
                for (k in 0..8) v[k] = rgba[(rows[k / 3] * w + columns[k % 3]) * 4 + c].toInt() and 255
                order(1, 2); order(4, 5); order(7, 8); order(0, 1); order(3, 4); order(6, 7); order(1, 2); order(4, 5); order(7, 8)
                order(0, 3); order(5, 8); order(4, 7); order(3, 6); order(1, 4); order(2, 5); order(4, 7); order(4, 2); order(6, 4); order(4, 2)
                out[(y * w + x) * 4 + c] = v[4].toByte()
            }
        }
    }
    return out
}

/** Redraw a picture with only `count` colours (k-means) after removing speckle. Deterministic. */
fun fewColours(rgba: ByteArray, w: Int, h: Int, count: Int, passes: Int = 1): ByteArray {
    var px = rgba.copyOf()
    repeat(passes) { px = despeckle(px, w, h) }
    val n = w * h
    fun light(i: Int): Int = (px[i * 4].toInt() and 255) * 3 + (px[i * 4 + 1].toInt() and 255) * 6 + (px[i * 4 + 2].toInt() and 255)
    val sorted = (0 until n).sortedWith(compareBy<Int> { light(it) }.thenBy { it })
    val centres = Array(count) { k ->
        val i = sorted[((k + 0.5) * n / count).toInt()]
        doubleArrayOf((px[i * 4].toInt() and 255).toDouble(), (px[i * 4 + 1].toInt() and 255).toDouble(), (px[i * 4 + 2].toInt() and 255).toDouble())
    }
    fun nearest(i: Int): Int {
        var best = 0
        var least = Double.POSITIVE_INFINITY
        for (k in 0 until count) {
            val c = centres[k]
            val r = (px[i * 4].toInt() and 255) - c[0]
            val g = (px[i * 4 + 1].toInt() and 255) - c[1]
            val b = (px[i * 4 + 2].toInt() and 255) - c[2]
            val far = 3 * r * r + 4 * g * g + 2 * b * b
            if (far < least) {
                least = far; best = k
            }
        }
        return best
    }
    repeat(10) {
        val sum = Array(count) { DoubleArray(4) }
        for (i in 0 until n) {
            val s = sum[nearest(i)]
            s[0] += px[i * 4].toInt() and 255
            s[1] += px[i * 4 + 1].toInt() and 255
            s[2] += px[i * 4 + 2].toInt() and 255
            s[3]++
        }
        for (k in 0 until count) if (sum[k][3] > 0) for (j in 0..2) centres[k][j] = Math.round(sum[k][j] / sum[k][3]).toDouble()
    }
    val out = px.copyOf()
    for (i in 0 until n) {
        val c = centres[nearest(i)]
        out[i * 4] = c[0].toInt().toByte()
        out[i * 4 + 1] = c[1].toInt().toByte()
        out[i * 4 + 2] = c[2].toInt().toByte()
    }
    return out
}

/** Bytes a picture takes in the binary: its table entry, header and packed pixels. */
fun packedSize(im: Picture): Int = 16 + rle(im.raw).size

fun blankImage(): Picture = Picture(ARGB8888, 1, 1, ByteArray(4))

// ---------- zip ----------

class ZipFileEntry(val name: String, val data: ByteArray)

private fun deflateRaw(data: ByteArray): ByteArray {
    val d = Deflater(Deflater.DEFAULT_COMPRESSION, true)
    val out = ByteArrayOutputStream()
    try {
        d.setInput(data)
        d.finish()
        val buf = ByteArray(16384)
        while (!d.finished()) {
            val n = d.deflate(buf)
            if (n > 0) out.write(buf, 0, n)
        }
    } finally {
        d.end()
    }
    return out.toByteArray()
}

private fun inflateRaw(data: ByteArray): ByteArray {
    val inf = Inflater(true)
    val out = ByteArrayOutputStream()
    try {
        inf.setInput(data)
        val buf = ByteArray(16384)
        var total = 0L
        while (!inf.finished()) {
            val n = inf.inflate(buf)
            if (n == 0) {
                if (inf.needsInput() || inf.needsDictionary()) break
            } else {
                total += n
                check(total <= MAX_FILE_BYTES, "file inside the zip is too big")
                out.write(buf, 0, n)
            }
        }
    } finally {
        inf.end()
    }
    return out.toByteArray()
}

fun readZip(u8: ByteArray): List<ZipFileEntry> {
    var end = u8.size - 22
    while (end >= 0 && u32le(u8, end) != 0x06054b50L) end--
    check(end >= 0, "not a zip file")
    val count = u16le(u8, end + 10)
    var p = u32le(u8, end + 16).toInt()
    val entries = ArrayList<ZipFileEntry>()
    for (i in 0 until count) {
        check(p >= 0 && p + 46 <= u8.size && u32le(u8, p) == 0x02014b50L, "damaged zip directory")
        val method = u16le(u8, p + 10)
        val csize = u32le(u8, p + 20).toInt()
        val nameLen = u16le(u8, p + 28)
        val extra = u16le(u8, p + 30)
        val comment = u16le(u8, p + 32)
        val local = u32le(u8, p + 42).toInt()
        val name = String(u8, p + 46, nameLen, Charsets.UTF_8)
        check(local >= 0 && local + 30 <= u8.size, "damaged zip directory")
        val start = local + 30 + u16le(u8, local + 26) + u16le(u8, local + 28)
        check(start >= 0 && start + csize <= u8.size, "damaged zip entry")
        val packed = u8.copyOfRange(start, start + csize)
        check(method == 0 || method == 8, "unsupported zip compression")
        val data = if (method == 8) inflateRaw(packed) else packed
        entries.add(ZipFileEntry(name, data))
        p += 46 + nameLen + extra + comment
    }
    return entries
}

fun writeZip(entries: List<ZipFileEntry>): ByteArray {
    val out = ByteArrayOutputStream()
    val dir = ByteArrayOutputStream()
    var offset = 0L
    for (e in entries) {
        val name = e.name.toByteArray(Charsets.UTF_8)
        val method = if (e.data.isNotEmpty()) 8 else 0
        val packed = if (method == 8) deflateRaw(e.data) else e.data
        val crc = CRC32().apply { update(e.data) }.value
        val lh = ByteArrayOutputStream()
        putU32(lh, 0x04034b50L); putU16(lh, 20); putU16(lh, 0); putU16(lh, method)
        putU16(lh, 0); putU16(lh, 0x21); putU32(lh, crc); putU32(lh, packed.size.toLong()); putU32(lh, e.data.size.toLong()); putU16(lh, name.size); putU16(lh, 0)
        out.write(lh.toByteArray()); out.write(name); out.write(packed)
        putU32(dir, 0x02014b50L); putU16(dir, 20); putU16(dir, 20); putU16(dir, 0); putU16(dir, method)
        putU16(dir, 0); putU16(dir, 0x21); putU32(dir, crc); putU32(dir, packed.size.toLong()); putU32(dir, e.data.size.toLong())
        putU16(dir, name.size); putU16(dir, 0); putU16(dir, 0); putU16(dir, 0); putU16(dir, 0); putU32(dir, 0); putU32(dir, offset)
        dir.write(name)
        offset += 30 + name.size + packed.size
    }
    val d = dir.toByteArray()
    out.write(d)
    val eh = ByteArrayOutputStream()
    putU32(eh, 0x06054b50L); putU16(eh, 0); putU16(eh, 0); putU16(eh, entries.size); putU16(eh, entries.size)
    putU32(eh, d.size.toLong()); putU32(eh, offset); putU16(eh, 0)
    out.write(eh.toByteArray())
    return out.toByteArray()
}

// ---------- SHA-256 / PNG ----------

fun sha256Hex(u8: ByteArray): String {
    val h = MessageDigest.getInstance("SHA-256").digest(u8)
    return h.joinToString("") { "%02x".format(it.toInt() and 255) }.uppercase()
}

private fun deflateZlib(data: ByteArray): ByteArray {
    val d = Deflater(Deflater.DEFAULT_COMPRESSION, false)
    val out = ByteArrayOutputStream()
    try {
        d.setInput(data)
        d.finish()
        val buf = ByteArray(16384)
        while (!d.finished()) {
            val n = d.deflate(buf)
            if (n > 0) out.write(buf, 0, n)
        }
    } finally {
        d.end()
    }
    return out.toByteArray()
}

/** RGBA PNG (8-bit, colour type 6, filter 0), like the editor's pictures for XML faces. */
fun png(w: Int, h: Int, rgba: ByteArray): ByteArray {
    val rows = ByteArray((w * 4 + 1) * h)
    for (y in 0 until h) {
        rows[y * (w * 4 + 1)] = 0
        System.arraycopy(rgba, y * w * 4, rows, y * (w * 4 + 1) + 1, w * 4)
    }
    fun putU32be(o: ByteArrayOutputStream, v: Long) {
        o.write(((v ushr 24) and 255).toInt())
        o.write(((v ushr 16) and 255).toInt())
        o.write(((v ushr 8) and 255).toInt())
        o.write((v and 255).toInt())
    }
    fun chunk(type: String, data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        putU32be(out, data.size.toLong())
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        out.write(typeBytes); out.write(data)
        val crc = CRC32().apply { update(typeBytes); update(data) }.value
        putU32be(out, crc)
        return out.toByteArray()
    }
    val head = ByteArrayOutputStream()
    putU32be(head, w.toLong()); putU32be(head, h.toLong())
    head.write(byteArrayOf(8, 6, 0, 0, 0))
    return concatBytes(
        byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10),
        chunk("IHDR", head.toByteArray()),
        chunk("IDAT", deflateZlib(rows)),
        chunk("IEND", ByteArray(0)),
    )
}
