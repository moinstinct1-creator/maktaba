package app.maktaba.reader.data

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The two scripts the reader keeps apart. */
enum class FontScript { ARABIC, LATIN }

/**
 * What a font file can actually draw, read from the file's own character map.
 *
 * A font's name says nothing reliable about its script: «Amiri» and «Noto Naskh Arabic» are named in
 * Latin letters and draw Arabic, and a Latin face can carry an Arabic-looking name. So the file is
 * opened and its cmap table asked which characters it maps: Arabic letters (ا م ل ب) or Latin ones.
 * When the file cannot be read the answer is null, and the caller falls back to the name rather than
 * dropping the face.
 */
object FontCoverage {

    private val ARABIC_LETTERS = intArrayOf(0x0627, 0x0645, 0x0644, 0x0628)
    private val LATIN_LETTERS = intArrayOf(0x0041, 0x0061, 0x0065)

    fun scriptOf(file: File): FontScript? = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val directory = fontDirectory(raf) ?: return null
            val cmap = tableOffset(raf, directory, "cmap") ?: return null
            val reader = cmapReader(raf, cmap) ?: return null
            val arabic = ARABIC_LETTERS.count { reader(it) }
            val latin = LATIN_LETTERS.count { reader(it) }
            when {
                arabic >= 3 -> FontScript.ARABIC
                latin >= 2 -> FontScript.LATIN
                else -> null
            }
        }
    }.getOrNull()

    /** The first font in a collection, or the file itself when it holds one font. */
    private fun fontDirectory(raf: RandomAccessFile): Long? {
        val head = ByteArray(16)
        raf.seek(0)
        if (raf.read(head) < 12) return null
        val tag = String(head, 0, 4, Charsets.US_ASCII)
        return when (tag) {
            "ttcf" -> {
                if (head.size < 16) return null
                val first = ByteBuffer.wrap(head).order(ByteOrder.BIG_ENDIAN).getInt(12)
                first.toLong() and 0xFFFFFFFFL
            }
            "\u0000\u0001\u0000\u0000", "OTTO", "true", "typ1" -> 0L
            else -> null
        }
    }

    /** Where a named table starts, from the table directory at [directory]. */
    private fun tableOffset(raf: RandomAccessFile, directory: Long, wanted: String): Long? {
        raf.seek(directory + 4)
        val countBytes = ByteArray(2)
        raf.readFully(countBytes)
        val count = ByteBuffer.wrap(countBytes).order(ByteOrder.BIG_ENDIAN).short.toInt() and 0xFFFF
        if (count <= 0 || count > 200) return null
        val records = ByteArray(count * 16)
        raf.seek(directory + 12)
        raf.readFully(records)
        for (i in 0 until count) {
            val at = i * 16
            val tag = String(records, at, 4, Charsets.US_ASCII)
            if (tag == wanted) {
                val entry = ByteBuffer.wrap(records, at, 16).order(ByteOrder.BIG_ENDIAN)
                return entry.getInt(8).toLong() and 0xFFFFFFFFL
            }
        }
        return null
    }

    /**
     * A function that says whether the font maps a character to a real glyph. Unicode subtables are
     * preferred (format 12 first, then format 4); a font with neither cannot be judged.
     */
    private fun cmapReader(raf: RandomAccessFile, cmap: Long): ((Int) -> Boolean)? {
        val header = ByteArray(4)
        raf.seek(cmap)
        raf.readFully(header)
        val count = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN).getShort(2).toInt() and 0xFFFF
        if (count <= 0 || count > 64) return null
        val records = ByteArray(count * 8)
        raf.seek(cmap + 4)
        raf.readFully(records)

        var bestOffset = -1L
        var bestFormat = 0
        for (i in 0 until count) {
            val at = i * 8
            val record = ByteBuffer.wrap(records, at, 8).order(ByteOrder.BIG_ENDIAN)
            val platform = record.getShort(0).toInt() and 0xFFFF
            val encoding = record.getShort(2).toInt() and 0xFFFF
            val offset = record.getInt(4).toLong() and 0xFFFFFFFFL
            if (platform != 0 && platform != 3) continue
            val unicode = platform == 0 || encoding == 1 || encoding == 10
            if (!unicode) continue
            val formatBytes = ByteArray(2)
            raf.seek(cmap + offset)
            raf.readFully(formatBytes)
            val format = ByteBuffer.wrap(formatBytes).order(ByteOrder.BIG_ENDIAN).short.toInt() and 0xFFFF
            if (format != 4 && format != 12) continue
            if (format == 12) {
                bestOffset = cmap + offset
                bestFormat = 12
                break
            }
            if (bestFormat != 12) {
                bestOffset = cmap + offset
                bestFormat = 4
            }
        }
        if (bestOffset < 0) return null

        val size = if (bestFormat == 12) 256 * 1024 else 128 * 1024
        val bytes = ByteArray(size)
        raf.seek(bestOffset)
        var read = 0
        while (read < size) {
            val n = raf.read(bytes, read, size - read)
            if (n <= 0) break
            read += n
        }
        val buffer = ByteBuffer.wrap(bytes, 0, read).order(ByteOrder.BIG_ENDIAN).slice()
        return { codePoint -> if (bestFormat == 12) has12(buffer, codePoint) else has4(buffer, codePoint) }
    }

    /** Format 4: segments of character codes, mapped through deltas or a glyph index array. */
    private fun has4(buffer: ByteBuffer, codePoint: Int): Boolean {
        if (codePoint > 0xFFFF) return false
        val segCount = (buffer.getShort(6).toInt() and 0xFFFF) / 2
        if (segCount <= 0) return false
        val endBase = 14
        val startBase = endBase + segCount * 2 + 2
        val deltaBase = startBase + segCount * 2
        val rangeBase = deltaBase + segCount * 2
        if (rangeBase + segCount * 2 > buffer.capacity()) return false
        for (i in 0 until segCount) {
            val end = buffer.getShort(endBase + i * 2).toInt() and 0xFFFF
            if (end < codePoint) continue
            val start = buffer.getShort(startBase + i * 2).toInt() and 0xFFFF
            if (start > codePoint) return false
            val delta = buffer.getShort(deltaBase + i * 2).toInt()
            val rangeOffset = buffer.getShort(rangeBase + i * 2).toInt() and 0xFFFF
            if (rangeOffset == 0) return ((codePoint + delta) and 0xFFFF) != 0
            val at = rangeBase + i * 2 + rangeOffset + (codePoint - start) * 2
            if (at + 2 > buffer.capacity()) return false
            val glyph = buffer.getShort(at).toInt() and 0xFFFF
            if (glyph == 0) return false
            return ((glyph + delta) and 0xFFFF) != 0
        }
        return false
    }

    /** Format 12: groups of character code ranges, each with the first glyph of its run. */
    private fun has12(buffer: ByteBuffer, codePoint: Int): Boolean {
        val groups = buffer.getInt(12)
        if (groups <= 0 || groups > 100_000) return false
        var low = 0
        var high = groups - 1
        while (low <= high) {
            val mid = (low + high) / 2
            val at = 16 + mid * 12
            if (at + 12 > buffer.capacity()) return false
            val start = buffer.getInt(at)
            val end = buffer.getInt(at + 4)
            when {
                codePoint < start -> high = mid - 1
                codePoint > end -> low = mid + 1
                else -> {
                    val first = buffer.getInt(at + 8)
                    return first + (codePoint - start) != 0
                }
            }
        }
        return false
    }
}
