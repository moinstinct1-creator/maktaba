package app.maktaba.reader.data

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipFile

/**
 * «القواميس»: each dictionary is a pack of its own — a small file with the entries, an index by
 * head word, the licence and where the text came from. It is downloaded on his tap or installed
 * from a file he already has, and it lives in the app's own folder. Nothing is fetched in the
 * background, and nothing leaves the phone: a lookup reads the pack where it lies.
 */
object Dictionaries {

    const val GCIDE = "gcide"
    const val LISAN = "lisan"
    const val QAMUS = "qamus"
    const val TAJ = "taj"
    const val ASAS = "asas"

    /** A pack the app can offer: what it is, what it costs to fetch, and where it comes from. */
    data class Offer(
        val id: String,
        val name: String,
        val language: String,
        val bytes: Long,
        val licence: String,
        val url: String,
    )

    /** One entry, as the card over the page shows it. */
    data class Meaning(
        val head: String,
        val looked: String,
        val text: String,
        val pack: String,
    )

    /**
     * The English one is GCIDE, the GNU dictionary: GPLv3, and the pack carries its licence and the
     * address of the source it was built from.
     */
    val OFFERS = listOf(
        Offer(
            id = LISAN,
            name = "لسان العرب",
            language = "العربية",
            bytes = 8_610_000L,
            licence = "CC BY-NC-SA 4.0 · OpenITI",
            // Not published anywhere: the pack comes to him as a file and installs from it.
            url = "",
        ),
        Offer(
            id = QAMUS,
            name = "القاموس المحيط",
            language = "العربية",
            bytes = 1_800_000L,
            licence = "CC BY-NC-SA 4.0 · OpenITI",
            url = "",
        ),
        Offer(
            id = TAJ,
            name = "تاج العروس",
            language = "العربية",
            bytes = 11_900_000L,
            licence = "CC BY-NC-SA 4.0 · OpenITI",
            url = "",
        ),
        Offer(
            id = ASAS,
            name = "أساس البلاغة",
            language = "العربية",
            bytes = 900_000L,
            licence = "CC BY-NC-SA 4.0 · OpenITI",
            url = "",
        ),
        Offer(
            id = GCIDE,
            name = "قاموس وبستر (GCIDE)",
            language = "الإنجليزية",
            bytes = 12_280_000L,
            licence = "GPL-3.0-or-later",
            url = "https://github.com/moinstinct1-creator/maktaba/releases/download/" +
                "dict-gcide-0.53/gcide-0.53.mkt",
        ),
    )

    fun root(context: Context): File = File(context.filesDir, "dicts").apply { mkdirs() }

    fun folder(context: Context, id: String): File = File(root(context), id)

    /** A pack is here when its index is: the entries are read through it, never without it. */
    fun installed(context: Context, id: String): Boolean =
        File(folder(context, id), "index.tsv").isFile

    fun licenceText(context: Context, id: String): String? =
        runCatching { File(folder(context, id), "LICENSE.txt").readText() }.getOrNull()

    fun sourceText(context: Context, id: String): String? =
        runCatching { File(folder(context, id), "SOURCE.txt").readText() }.getOrNull()

    /**
     * Where the text in an installed pack came from, as the pack itself records it: the manifest
     * first, then SOURCE.txt, then the offer's own address. The licence obliges us to show the
     * source, so it is read from the pack that is on the phone rather than from a table that could
     * drift from what was installed.
     */
    fun sourceUrl(context: Context, id: String): String? {
        val dir = folder(context, id)
        val fromManifest = runCatching {
            JSONObject(File(dir, "manifest.json").readText(Charsets.UTF_8))
                .optString("source")
                .trim()
        }.getOrDefault("")
        if (fromManifest.isNotEmpty()) return fromManifest
        val fromSource = sourceText(context, id)
            ?.lineSequence()
            ?.firstOrNull { it.startsWith("Source:", ignoreCase = true) }
            ?.substringAfter(':')
            ?.trim()
            .orEmpty()
        if (fromSource.isNotEmpty()) return fromSource
        return OFFERS.firstOrNull { it.id == id }?.url?.takeIf { it.isNotBlank() }
    }

    fun remove(context: Context, id: String): Boolean = folder(context, id).deleteRecursively()

    // ---- reading a pack -------------------------------------------------------

    private class Loaded(
        val keys: Array<String>,
        val offsets: IntArray,
        val lengths: IntArray,
        val file: File,
    )

    private val loaded = HashMap<String, Loaded>()

    private fun load(context: Context, id: String): Loaded? {
        loaded[id]?.let { return it }
        val dir = folder(context, id)
        val index = File(dir, "index.tsv")
        val entries = File(dir, "entries.bin")
        if (!index.isFile || !entries.isFile) return null
        val keys = ArrayList<String>()
        val offsets = ArrayList<Int>()
        val lengths = ArrayList<Int>()
        runCatching {
            index.bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.forEach { line ->
                    val first = line.indexOf('\t')
                    if (first <= 0) return@forEach
                    val second = line.indexOf('\t', first + 1)
                    if (second <= first) return@forEach
                    val offset = line.substring(first + 1, second).toIntOrNull() ?: return@forEach
                    val length = line.substring(second + 1).toIntOrNull() ?: return@forEach
                    keys.add(line.substring(0, first))
                    offsets.add(offset)
                    lengths.add(length)
                }
            }
        }.getOrNull() ?: return null
        if (keys.isEmpty()) return null
        val pack = Loaded(keys.toTypedArray(), offsets.toIntArray(), lengths.toIntArray(), entries)
        loaded[id] = pack
        return pack
    }

    /** What the card shows for a word he selected, or null when the pack has nothing for it. */
    fun lookup(context: Context, id: String, selected: String): Meaning? {
        val pack = load(context, id) ?: return null
        val word = selected.trim().replace(Regex("\\s+"), " ")
        if (word.isEmpty()) return null
        for (candidate in candidates(word)) {
            val at = pack.keys.binarySearch(candidate)
            if (at >= 0) {
                val text = read(pack, at) ?: continue
                return Meaning(head = text.substringBefore('\n'), looked = candidate, text = text, pack = id)
            }
        }
        return null
    }

    /**
     * What he types into the dictionary's own field, looked up without a book in his hand. An exact
     * head word first; when the word is a root that carries several entries, the ones that begin
     * with what he typed.
     */
    fun search(context: Context, id: String, typed: String, limit: Int = 20): List<Meaning> {
        val pack = load(context, id) ?: return emptyList()
        val base = key(typed.trim())
        if (base.isEmpty()) return emptyList()
        val out = ArrayList<Meaning>()
        for (candidate in candidates(typed)) {
            val at = pack.keys.binarySearch(candidate)
            if (at >= 0) {
                val text = read(pack, at) ?: continue
                out += Meaning(text.substringBefore('\n'), candidate, text, id)
            }
        }
        if (out.isEmpty()) {
            var at = pack.keys.binarySearch(base)
            if (at < 0) at = -at - 1
            var i = at
            while (i < pack.keys.size && out.size < limit && pack.keys[i].startsWith(base)) {
                val text = read(pack, i) ?: continue
                out += Meaning(text.substringBefore('\n'), pack.keys[i], text, id)
                i++
            }
        }
        return out
    }

    private fun read(pack: Loaded, at: Int): String? = runCatching {
        RandomAccessFile(pack.file, "r").use { file ->
            val bytes = ByteArray(pack.lengths[at])
            file.seek(pack.offsets[at].toLong())
            file.readFully(bytes)
            String(bytes, Charsets.UTF_8)
        }
    }.getOrNull()

    /**
     * The head word as it is written, and the word he selected, so a wrong match is visible.
     *
     * Arabic is reduced the way a dictionary keeps it: the diacritics and the tatweel go, the alef
     * and hamza forms become one alef, the alef maqsura becomes ya, the ta marbuta becomes ha, and
     * a hamza on its own is dropped. A builder that wrote the pack and a reader that looks in it
     * must agree on this, so the pack's own keys are made by the same rule.
     */
    private fun key(word: String): String {
        val out = StringBuilder()
        for (raw in word.lowercase()) {
            var c = raw
            if (c == '\u0640') continue
            if (c in '\u064B'..'\u0652' || c == '\u0670' || c in '\u06D6'..'\u06ED') continue
            c = when (c) {
                '\u0623', '\u0625', '\u0622', '\u0671' -> '\u0627'
                '\u0649' -> '\u064A'
                '\u0629' -> '\u0647'
                '\u0624' -> '\u0648'
                '\u0626' -> '\u064A'
                '\u0621' -> continue
                else -> c
            }
            when {
                c.isLetterOrDigit() -> out.append(c)
                c == '\'' || c == '-' -> out.append(c)
                else -> out.append(' ')
            }
        }
        val trimmed = out.toString().replace(Regex("\\s+"), " ").trim()
        return trimmed.trimStart { !it.isLetterOrDigit() }
    }

    /**
     * The word as he selected it, then the forms a dictionary keeps it under: a plural, a verb's
     * ending, a possessive. English first, because that is the pack this build carries.
     */
    private fun candidates(word: String): List<String> {
        val base = key(word)
        val out = LinkedHashSet<String>()
        if (base.isEmpty()) return out.toList()
        out += base
        if (base.endsWith("'s")) out += base.dropLast(2)
        if (base.endsWith("ies") && base.length > 4) out += base.dropLast(3) + "y"
        if (base.endsWith("es") && base.length > 3) out += base.dropLast(2)
        if (base.endsWith("s") && base.length > 3) out += base.dropLast(1)
        if (base.endsWith("ied") && base.length > 4) out += base.dropLast(3) + "y"
        if (base.endsWith("ed") && base.length > 3) {
            out += base.dropLast(2)
            out += base.dropLast(1)
        }
        if (base.endsWith("ing") && base.length > 4) {
            out += base.dropLast(3)
            out += base.dropLast(3) + "e"
        }
        if (base.endsWith("ly") && base.length > 4) out += base.dropLast(2)

        // Arabic: «وكتبها» has to reach «كتب», and «الكتاب» has to reach «كتاب» — or, in a
        // root-ordered dictionary, «كتب». The order is the whole of it, and it is the order of
        // certainty: what he selected, then with its article off, then the endings it takes in a
        // sentence, then the root the pattern was built on, and only last the guesses — a leading
        // letter taken for a prefix, which can turn «كتاب» into «تاب» if it is tried too early.
        val arabic = base.any { it in '\u0600'..'\u06FF' }
        if (arabic) {
            val forms = LinkedHashSet<String>()
            fun stripVowels(word: String): String = word.filterNot { it == 'ا' || it == 'و' || it == 'ي' }
            // The root of a form, two ways: the long vowels out (كتاب -> كتب), and the long
            // vowels out with the last letter kept, because a final one can be the root's own
            // third letter (تلاو -> تلو). The kept one is asked first: where the last letter is
            // a consonant the two answers are the same word.
            fun rootsOf(word: String): List<String> {
                if (word.isEmpty()) return emptyList()
                val body = word.dropLast(1).filterNot { it == 'ا' || it == 'و' || it == 'ي' }
                return listOf(body + word.last(), stripVowels(word))
            }

            forms += base
            if (base.startsWith("ال") && base.length > 3) forms += base.drop(2)
            // The endings, on every form reached so far.
            for (form in forms.toList()) {
                for (suffix in listOf(
                    "ها", "هما", "هم", "هن", "كم", "كن", "نا", "ات", "ون", "ين", "ان", "ي", "ا", "ه",
                )) {
                    if (form.length > suffix.length + 1 && form.endsWith(suffix)) {
                        forms += form.dropLast(suffix.length)
                    }
                }
            }
            // The root the pattern was built on: the long vowels are the pattern's, not the root's.
            // It comes before any letter is taken for a prefix, because «كتاب» is not «تاب»; and
            // the shortest form is asked first, because the ending has to come off before the root
            // is read: «تلاوة» is «تلو», while the same root off the undropped ending is «تله».
            for (form in forms.toList().sortedBy { it.length }) {
                for (root in rootsOf(form)) {
                    if (root.length >= 2 && root != form) forms += root
                }
            }
            // The guesses, last: a leading و ف ب ك ل read as a prefix, then a participle's or an
            // imperfect verb's leading letter, each with the long vowels taken off as well.
            for (form in forms.toList()) {
                for (prefix in listOf("و", "ف", "ب", "ك", "ل")) {
                    if (form.length > 3 && form.startsWith(prefix)) forms += form.drop(1)
                }
            }
            for (form in forms.toList()) {
                for (prefix in listOf("م", "ت", "ن", "ي", "ا")) {
                    if (form.length > 3 && form.startsWith(prefix)) {
                        val root = stripVowels(form.drop(1))
                        if (root.length >= 2) forms += root
                    }
                }
            }
            out += forms
        }
        return out.toList()
    }

    // ---- getting a pack onto the phone ---------------------------------------

    /**
     * From a file he already has: the same format the download produces, so a pack he was given
     * elsewhere installs here without anything being fetched.
     */
    fun installFrom(context: Context, uri: Uri): Result<String> = runCatching {
        val temp = File(context.cacheDir, "dict-pack.mkt")
        context.contentResolver.openInputStream(uri)?.use { input ->
            temp.outputStream().use { output -> input.copyTo(output) }
        } ?: error("تعذّر فتح الملف.")
        try {
            unpack(context, temp)
        } finally {
            temp.delete()
        }
    }

    /** Only on his tap: the offer's own address, then the same unpacking as a file he picked. */
    fun download(context: Context, offer: Offer, onProgress: (Float) -> Unit = {}): Result<String> =
        runCatching {
            val temp = File(context.cacheDir, "dict-${offer.id}.mkt")
            val connection = (URL(offer.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 60_000
                instanceFollowRedirects = true
            }
            try {
                connection.connect()
                val code = connection.responseCode
                if (code !in 200..299) error("تعذّر التنزيل (${code}).")
                val total = connection.contentLengthLong
                connection.inputStream.use { input ->
                    temp.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            done += read
                            if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
            } finally {
                connection.disconnect()
            }
            try {
                unpack(context, temp)
            } finally {
                temp.delete()
            }
        }

    /** The pack is unpacked beside its final place and moved in only when it is whole. */
    private fun unpack(context: Context, file: File): String {
        return ZipFile(file).use { zip ->
            val manifestEntry = zip.getEntry("manifest.json") ?: error("الملف ليس حزمة قاموس.")
            val manifest = runCatching {
                JSONObject(zip.getInputStream(manifestEntry).use { it.readBytes().toString(Charsets.UTF_8) })
            }.getOrElse { error("الملف ليس حزمة قاموس.") }
            val id = manifest.optString("id")
            if (id.isBlank()) error("الملف ليس حزمة قاموس.")
            if (zip.getEntry("index.tsv") == null || zip.getEntry("entries.bin") == null) {
                error("الحزمة ناقصة.")
            }
            val root = root(context)
            val staging = File(root, "$id.new")
            staging.deleteRecursively()
            staging.mkdirs()
            try {
                for (name in listOf("manifest.json", "LICENSE.txt", "SOURCE.txt", "index.tsv", "entries.bin")) {
                    val entry = zip.getEntry(name) ?: continue
                    zip.getInputStream(entry).use { input ->
                        File(staging, name).outputStream().use { output -> input.copyTo(output) }
                    }
                }
                val target = File(root, id)
                target.deleteRecursively()
                if (!staging.renameTo(target)) error("تعذّر تثبيت الحزمة.")
            } finally {
                staging.deleteRecursively()
            }
            loaded.remove(id)
            id
        }
    }
}
