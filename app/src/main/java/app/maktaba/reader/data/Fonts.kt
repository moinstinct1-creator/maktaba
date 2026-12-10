package app.maktaba.reader.data

import android.content.Context
import android.net.Uri
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/** A font he brought in himself: the file inside the app, and the name it calls itself. */
data class ImportedFont(
    val id: String,
    val name: String,
    val fileName: String,
)

/**
 * The fonts he brings in, and the ones already on the phone.
 *
 * A font is kept in the app's own folder, and its name is read from the file's own name table, so
 * the list shows what the font calls itself instead of the name of the file he happened to pick.
 */
class Fonts(context: Context) {

    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("fonts", Context.MODE_PRIVATE)
    private val dir = File(app.filesDir, "fonts").apply { mkdirs() }

    fun list(): List<ImportedFont> {
        val raw = prefs.getString("imported", null) ?: return emptyList()
        val out = ArrayList<ImportedFont>()
        runCatching {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                val font = ImportedFont(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    fileName = o.getString("file"),
                )
                if (File(dir, font.fileName).exists()) out += font
            }
        }
        return out
    }

    fun file(font: ImportedFont): File = File(dir, font.fileName)

    /** Copies the file he picked into the app and reads the name out of it. */
    fun import(uri: Uri, fallbackName: String): ImportedFont? = runCatching {
        val id = UUID.randomUUID().toString()
        val target = File(dir, "$id.ttf")
        val input = app.contentResolver.openInputStream(uri) ?: return null
        input.use { source -> target.outputStream().use { output -> source.copyTo(output) } }
        if (target.length() < 1024L) {
            target.delete()
            return null
        }
        val family = familyName(target) ?: fallbackName.substringBeforeLast('.').ifBlank { "خط" }
        val font = ImportedFont(id = id, name = family, fileName = target.name)
        save(list() + font)
        font
    }.getOrNull()

    fun remove(font: ImportedFont) {
        File(dir, font.fileName).delete()
        save(list().filterNot { it.id == font.id })
    }

    /** The script the face inside this file is written for; null when the file cannot be opened. */
    fun scriptOf(font: ImportedFont): FontScript? = cachedScript(file(font))

    /**
     * The phone's own faces, each with the script read from its file. Read once per session and kept
     * beside the answers already worked out, so opening the panel again does not re-read every file.
     */
    fun systemFaces(): List<SystemFace> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyList()
        if (systemCache != null) return systemCache!!
        val faces = LinkedHashMap<String, SystemFace>()
        runCatching {
            for (font in android.graphics.fonts.SystemFonts.getAvailableFonts()) {
                val file: File = font.file ?: continue
                val name = runCatching { familyName(file) }.getOrNull()
                if (name.isNullOrBlank()) continue
                faces.getOrPut(name) { SystemFace(name, cachedScript(file)) }
            }
        }
        val out = faces.values.sortedBy { it.name }
        systemCache = out
        return out
    }

    private var systemCache: List<SystemFace>? = null

    /**
     * The script answer for a file, remembered by path, size and time so a large font is opened once.
     * The answer is one of "a" (Arabic), "l" (Latin) or "?" (could not be read).
     */
    private fun cachedScript(file: File): FontScript? {
        val key = "${file.absolutePath}:${file.length()}:${file.lastModified()}"
        val stored = coverage().optString(key, "")
        when (stored) {
            "a" -> return FontScript.ARABIC
            "l" -> return FontScript.LATIN
            "?" -> return null
        }
        val script = FontCoverage.scriptOf(file)
        val mark = when (script) {
            FontScript.ARABIC -> "a"
            FontScript.LATIN -> "l"
            null -> "?"
        }
        coverage().put(key, mark)
        prefs.edit().putString("coverage", coverage().toString()).apply()
        return script
    }

    private var coverageJson: JSONObject? = null

    private fun coverage(): JSONObject {
        coverageJson?.let { return it }
        val json = runCatching { JSONObject(prefs.getString("coverage", "{}") ?: "{}") }
            .getOrDefault(JSONObject())
        coverageJson = json
        return json
    }

    /**
     * The families installed on the phone, read from the system's own font list. Android keeps that
     * list from version 10; on an older phone this is empty, and the screen says so.
     */
    fun systemFamilies(): List<String> = systemFaces().map { it.name }


    private fun save(fonts: List<ImportedFont>) {
        val array = JSONArray()
        fonts.forEach { font ->
            array.put(
                JSONObject()
                    .put("id", font.id)
                    .put("name", font.name)
                    .put("file", font.fileName),
            )
        }
        prefs.edit().putString("imported", array.toString()).apply()
    }

    /**
     * Reads the family name out of an OpenType file's name table. Nothing else in the file is
     * touched: the table directory says where the names sit, and the first name that is meant for
     * the user (nameID 1, then 4) is the one a person would call the font.
     */
    private fun familyName(file: File): String? = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val header = ByteArray(12)
            raf.readFully(header)
            val buffer = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
            val tables = buffer.getShort(4).toInt() and 0xFFFF
            var nameOffset = -1L
            var nameLength = 0
            for (i in 0 until tables) {
                val record = ByteArray(16)
                raf.readFully(record)
                val entry = ByteBuffer.wrap(record).order(ByteOrder.BIG_ENDIAN)
                val tag = String(record, 0, 4, Charsets.US_ASCII)
                if (tag == "name") {
                    nameOffset = entry.getInt(8).toLong() and 0xFFFFFFFFL
                    nameLength = entry.getInt(12)
                    break
                }
            }
            if (nameOffset < 0) return null
            raf.seek(nameOffset)
            val table = ByteArray(nameLength.coerceAtMost(200_000))
            raf.readFully(table)
            val name = ByteBuffer.wrap(table).order(ByteOrder.BIG_ENDIAN)
            val count = name.getShort(2).toInt() and 0xFFFF
            val storage = name.getShort(4).toInt() and 0xFFFF
            var best: String? = null
            for (i in 0 until count) {
                val at = 6 + i * 12
                if (at + 12 > table.size) break
                val platform = name.getShort(at).toInt() and 0xFFFF
                val nameId = name.getShort(at + 6).toInt() and 0xFFFF
                if (nameId != 1 && nameId != 4) continue
                val length = name.getShort(at + 8).toInt() and 0xFFFF
                val offset = storage + (name.getShort(at + 10).toInt() and 0xFFFF)
                if (offset + length > table.size) continue
                val text = if (platform == 3 || platform == 0) {
                    String(table, offset, length, Charsets.UTF_16BE)
                } else {
                    String(table, offset, length, Charsets.ISO_8859_1)
                }.trim()
                if (text.isEmpty()) continue
                if (nameId == 1) return text
                if (best == null) best = text
            }
            best
        }
    }.getOrNull()
}

/** True for a family name written in Arabic letters: those belong to the Arabic field. */
fun isArabicScript(name: String): Boolean = name.any {
    it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' ||
        it in '\uFB50'..'\uFDFF' || it in '\uFE70'..'\uFEFF'
}

/** One of the phone's faces, and the script its file turned out to carry. */
data class SystemFace(val name: String, val script: FontScript?)

/**
 * Which field a face belongs in. The glyphs inside the file decide; when the file cannot be read the
 * name decides instead, so a face never drops out of both lists.
 */
fun fieldOf(script: FontScript?, name: String): FontScript =
    script ?: if (isArabicScript(name)) FontScript.ARABIC else FontScript.LATIN
