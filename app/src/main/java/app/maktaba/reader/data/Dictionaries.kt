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

    /**
     * The packs a lookup walks, in the order he reads: the Arabic four first, the English one last.
     * Both readers and the dictionary's own field ask in this order, so a word one of them finds is
     * never a word another misses.
     */
    val ORDER = listOf(LISAN, QAMUS, TAJ, ASAS, GCIDE)

    /** How a head word was reached from the word he selected, from the surest to the loosest. */
    enum class Match {
        /** The word itself is a head word. */
        EXACT,

        /** The word with its article off: «الكتاب» asked as «كتاب». */
        ARTICLE,

        /** The word with a plural, a possessive or a feminine ending off. */
        SUFFIX,

        /** The root the word was built on, or the pattern it was cast in: «الكتاب» is «كتب». */
        ROOT,

        /** A leading letter read as a prefix: the last resort, and the one that can be wrong. */
        GUESS,
    }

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
        val match: Match = Match.EXACT,
    ) {
        /**
         * True when the entry is the word's root or a guess rather than the word itself. The card
         * says so: a meaning that was reached by a guess is never shown as the word's own meaning.
         */
        val derived: Boolean get() = match == Match.ROOT || match == Match.GUESS
    }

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

    fun remove(context: Context, id: String): Boolean {
        forget(id)
        return folder(context, id).deleteRecursively()
    }

    // ---- reading a pack -------------------------------------------------------

    private class Loaded(
        val keys: Array<String>,
        val offsets: IntArray,
        val lengths: IntArray,
        val file: File,
    )

    /**
     * What has been read of a pack lives as long as the app does, and a pack can be installed again
     * or removed while a search is still running. One lock guards the two caches and the count that
     * says a pack changed: a search never answers from a new index with an old table of forms, and a
     * search that began before the change never publishes what it read of the old pack.
     */
    private val cacheLock = Any()
    private val loaded = HashMap<String, Loaded>()
    private val aliases = HashMap<String, Aliases>()
    private val changes = HashMap<String, Int>()

    private fun changed(id: String): Int = synchronized(cacheLock) { changes[id] ?: 0 }

    /** The pack is gone or replaced: what was read of it is dropped, and reads under way know it. */
    private fun forget(id: String) {
        synchronized(cacheLock) {
            changes[id] = (changes[id] ?: 0) + 1
            loaded.remove(id)
            aliases.remove(id)
        }
    }

    private fun load(context: Context, id: String): Loaded? {
        synchronized(cacheLock) { loaded[id]?.let { return it } }
        val began = changed(id)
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
        return synchronized(cacheLock) {
            // A pack installed or removed while this one was being read is a different pack: what
            // was read may point into a file that has already been replaced, so it is not answered
            // with at all — the next search reads the new pack and answers properly.
            if ((changes[id] ?: 0) != began) return null
            loaded[id] = pack
            pack
        }
    }

    /**
     * What the card shows for a word he selected, or null when the pack has nothing for it. The
     * pack's own index of forms answers when the word's own forms do not: a pack that was built
     * with one knows what «استعانوا» is, and there is nothing left to guess.
     */
    fun lookup(context: Context, id: String, selected: String): Meaning? {
        val began = changed(id)
        val answer = lookupOnce(context, id, selected)
        // The pack was replaced while this search was running: the answer may stand on an index
        // that is gone and a table of forms that is not. Asked once more, on the pack as it is now.
        return if (changed(id) == began) answer else lookupOnce(context, id, selected)
    }

    private fun lookupOnce(context: Context, id: String, selected: String): Meaning? {
        val pack = load(context, id) ?: return null
        val word = selected.trim().replace(Regex("\\s+"), " ")
        if (word.isEmpty()) return null
        for (candidate in candidates(word)) {
            val at = pack.keys.binarySearch(candidate.form)
            if (at >= 0) {
                val text = read(pack, at) ?: continue
                return Meaning(
                    head = text.substringBefore('\n'),
                    looked = candidate.form,
                    text = text,
                    pack = id,
                    match = candidate.match,
                )
            }
        }
        val base = key(word)
        val alias = aliasAt(context, id, pack, base) ?: return null
        val text = read(pack, alias) ?: return null
        return Meaning(text.substringBefore('\n'), base, text, id, Match.EXACT)
    }

    /**
     * What he types into the dictionary's own field, looked up without a book in his hand. An exact
     * head word first; when the word is a root that carries several entries, the ones that begin
     * with what he typed.
     */
    fun search(context: Context, id: String, typed: String, limit: Int = 20): List<Meaning> {
        val began = changed(id)
        val answer = searchOnce(context, id, typed, limit)
        return if (changed(id) == began) answer else searchOnce(context, id, typed, limit)
    }

    private fun searchOnce(context: Context, id: String, typed: String, limit: Int): List<Meaning> {
        val pack = load(context, id) ?: return emptyList()
        val base = key(typed.trim())
        if (base.isEmpty()) return emptyList()
        val out = ArrayList<Meaning>()
        for (candidate in candidates(typed)) {
            val at = pack.keys.binarySearch(candidate.form)
            if (at >= 0) {
                val text = read(pack, at) ?: continue
                out += Meaning(text.substringBefore('\n'), candidate.form, text, id, candidate.match)
            }
        }
        if (out.isEmpty()) {
            val alias = aliasAt(context, id, pack, base)
            val text = alias?.let { read(pack, it) }
            if (text != null) out += Meaning(text.substringBefore('\n'), base, text, id, Match.EXACT)
        }
        if (out.isEmpty()) {
            var at = pack.keys.binarySearch(base)
            if (at < 0) at = -at - 1
            var i = at
            while (i < pack.keys.size && out.size < limit && pack.keys[i].startsWith(base)) {
                val text = read(pack, i)
                if (text == null) {
                    // A pack whose index points past its own text: step over the entry and carry
                    // on. This loop must always move forward, or the search never answers.
                    i++
                    continue
                }
                out += Meaning(text.substringBefore('\n'), pack.keys[i], text, id, Match.EXACT)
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
    internal fun key(word: String): String {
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
     * One form a pack may keep the word under, and how sure that form is. The order of the list is
     * the order of certainty, and the card reads it: a form reached by a guess is never shown as
     * the word's own meaning.
     */
    internal data class Candidate(val form: String, val match: Match)

    /**
     * The word as he selected it, then the forms a dictionary keeps it under: a plural, a verb's
     * ending, a possessive. English first, because that is the pack this build carries.
     */
    internal fun candidates(word: String): List<Candidate> {
        val base = key(word)
        val forms = LinkedHashMap<String, Match>()
        fun add(form: String, match: Match) {
            if (form.isNotEmpty() && form !in forms) forms[form] = match
        }
        if (base.isEmpty()) return emptyList()
        add(base, Match.EXACT)
        if (base.endsWith("'s")) add(base.dropLast(2), Match.SUFFIX)
        if (base.endsWith("ies") && base.length > 4) add(base.dropLast(3) + "y", Match.SUFFIX)
        if (base.endsWith("es") && base.length > 3) add(base.dropLast(2), Match.SUFFIX)
        if (base.endsWith("s") && base.length > 3) add(base.dropLast(1), Match.SUFFIX)
        if (base.endsWith("ied") && base.length > 4) add(base.dropLast(3) + "y", Match.SUFFIX)
        if (base.endsWith("ed") && base.length > 3) {
            add(base.dropLast(2), Match.SUFFIX)
            add(base.dropLast(1), Match.SUFFIX)
        }
        if (base.endsWith("ing") && base.length > 4) {
            add(base.dropLast(3), Match.SUFFIX)
            add(base.dropLast(3) + "e", Match.SUFFIX)
        }
        if (base.endsWith("ly") && base.length > 4) add(base.dropLast(2), Match.SUFFIX)

        // «وكتبها» has to reach «كتب», and «الكتاب» has to reach «كتاب» — or, in a root-ordered
        // dictionary, «كتب». The order is the whole of it, and it is the order of certainty: what
        // he selected, then with its article off, then the endings it takes in a sentence, then the
        // root the pattern was built on, and only last the guesses — a leading letter taken for a
        // prefix, which can turn «كتاب» into «تاب» if it is tried too early.
        val arabic = base.any { it in '\u0600'..'\u06FF' }
        if (arabic) {
            if (base.startsWith("ال") && base.length > 3) add(base.drop(2), Match.ARTICLE)
            // An article behind a conjunction or a preposition: «والكتاب», «بالكتاب».
            for (prefix in listOf("وال", "فال", "بال", "كال", "ولل", "فلل", "لل")) {
                if (base.startsWith(prefix) && base.length > prefix.length + 2) {
                    add(base.drop(prefix.length), Match.ARTICLE)
                }
            }
            for (form in forms.keys.toList()) {
                for (suffix in SUFFIXES) {
                    if (form.length > suffix.length + 1 && form.endsWith(suffix)) {
                        // A single letter taken off a three-letter word leaves two letters at
                        // best, and mostly noise: the root step is the one to ask.
                        if (suffix.length == 1 && form.length < 4) continue
                        add(form.dropLast(suffix.length), Match.SUFFIX)
                    }
                }
            }
            // The root the pattern was built on: the long vowels are the pattern's, not the root's.
            // The shortest form is asked first, because the ending has to come off before the root
            // is read: «تلاوة» is «تلو», while the same root off the undropped ending is «تله».
            for (form in forms.keys.sortedBy { it.length }) {
                for (root in rootsOf(form)) {
                    if (root.length >= 2 && root != form) add(root, Match.ROOT)
                }
            }
            // The patterns a root is cast in, which no single rule reaches: «استعانوا» is «عون» and
            // «استخراج» is «خرج».
            for (form in forms.keys.toList()) {
                for (root in rootOfPattern(form)) add(root, Match.ROOT)
            }
            // The guesses, last: a leading و ف ب ك ل read as a prefix.
            for (form in forms.keys.toList()) {
                for (prefix in listOf("و", "ف", "ب", "ك", "ل")) {
                    if (form.length > 3 && form.startsWith(prefix)) add(form.drop(1), Match.GUESS)
                }
            }
            // Then a participle's or an imperfect verb's leading letter, with the long vowels out:
            // «معلم» reaches «علم» and «مكتب» reaches «كتب».
            for (form in forms.keys.toList()) {
                for (prefix in listOf("م", "ت", "ن", "ي", "ا")) {
                    if (form.length > 3 && form.startsWith(prefix)) {
                        val root = stripVowels(form.drop(1))
                        if (root.length == 3) add(root, Match.ROOT)
                    }
                }
            }
        }
        // The order of the answer is the order of certainty, not the order the forms were found
        // in: a root read off a pattern is added after the guesses and is still surer than them.
        return forms.map { Candidate(it.key, it.value) }.sortedBy { it.match.ordinal }
    }

    /** The endings a word takes in a sentence: a plural, a possessive, a feminine. */
    private val SUFFIXES = listOf(
        "هما", "كما", "تما", "ها", "هم", "هن", "كم", "كن", "نا", "ات", "ون", "ين", "ان", "وا", "ية",
        "تم", "تن", "ه", "ي", "ا", "و", "ت",
    )

    private fun stripVowels(word: String): String =
        word.filterNot { it == 'ا' || it == 'و' || it == 'ي' }

    /**
     * The root of a form, two ways: the long vowels out (كتاب -> كتب), and the long vowels out with
     * the last letter kept, because a final one can be the root's own third letter (تلاو -> تلو).
     */
    private fun rootsOf(word: String): List<String> {
        if (word.isEmpty()) return emptyList()
        val body = stripVowels(word.dropLast(1))
        return listOf(body + word.last(), stripVowels(word))
    }

    /**
     * The root of a word cast in a pattern this rule reads by shape. Three shapes, and only these:
     *
     * - a word that begins with است, with the root after it: استفعال and استفعل alike — «استعانوا»
     *   is است + عان, «استخراج» is است + خراج;
     * - a word of five letters or more whose first is ا and whose third is ت: the افتعال and افتعل
     *   family — «اجتهاد» is ا + ج + ت + هاد;
     * - a word whose first letter is م, ت, ن, ي or ا and whose remainder, long vowels out, leaves
     *   exactly three letters: مفعول, مفعال, تفعيل, تفعّل — «معلم» is م + علم. (انفعال and يفتعل
     *   are not in this shape: the rule takes one letter off, and four are left.)
     *
     * Anything else is left to the root step and then to the last-resort guesses, in that order:
     * فعّال and فعالة, for instance, are not read here at all, because the letter they are cast in
     * is ف and this rule cannot tell it from a root's own first letter.
     */
    private fun rootOfPattern(form: String): List<String> {
        val out = ArrayList<String>()
        if (form.length >= 6 && form.startsWith("است")) out += rootLetters(form.drop(3))
        if (form.length >= 5 && form[0] == 'ا' && form[2] == 'ت') {
            out += rootLetters(form[1].toString() + form.drop(3))
        }
        if (form.length >= 4 && form[0] in PATTERN_LETTERS) {
            val bare = stripVowels(form.drop(1))
            if (bare.length == 3) out += bare
        }
        return out
    }

    /** The letters a pattern puts in front of the root: a participle's م and an imperfect's ت ن ي ا. */
    private val PATTERN_LETTERS = listOf('م', 'ت', 'ن', 'ي', 'ا')

    /**
     * A root's letters out of a pattern's stem: the long vowels belong to the pattern. When two
     * letters are left the root is hollow or defective and its third letter can only be a long
     * vowel, so «عان» offers «عون» and «عين» and the pack decides which of them it has.
     */
    private fun rootLetters(stem: String): List<String> {
        val bare = stripVowels(stem)
        if (bare.length >= 3) return listOf(bare)
        if (bare.length == 2) {
            val first = bare[0]
            val last = bare[1]
            // The braces are not a style: an Arabic letter is a letter of an identifier, so
            // "$firstو" reads as one name and never as the letter after the value.
            return listOf("${first}و${last}", "${first}ي${last}", "$first${last}و", "$first${last}ي")
        }
        return emptyList()
    }

    // ---- the pack's own index of forms ---------------------------------------

    /**
     * A pack may carry `aliases.tsv`: one line for every form its entries answer to, the form as
     * the pack's own builder reduced it, then the entry's place in the index. When it is there the
     * lookup asks it instead of guessing, and when it is not the guesses above are all there is.
     */
    private class Aliases(
        val names: Array<String>,
        val places: IntArray,
        /** Whether the file was in the order the search needs; a pack built by hand may not be. */
        val sorted: Boolean,
    )

    /**
     * The largest table of forms read into memory. It lives as long as the app does, so a pack
     * carrying a very large one is answered by the rules instead: those are what the app had before
     * the index existed, and they cost nothing to keep.
     */
    private const val MAX_ALIAS_BYTES = 4L * 1024 * 1024
    private const val MAX_ALIAS_LINES = 200_000

    private fun aliasPack(context: Context, id: String, pack: Loaded): Aliases? {
        synchronized(cacheLock) { aliases[id]?.let { return it } }
        val began = changed(id)
        val file = File(folder(context, id), "aliases.tsv")
        if (!file.isFile) return null
        if (file.length() > MAX_ALIAS_BYTES) return null
        val names = ArrayList<String>()
        val places = ArrayList<Int>()
        var sorted = true
        var previous: String? = null
        runCatching {
            file.bufferedReader(Charsets.UTF_8).useLines { lines ->
                for (line in lines) {
                    if (names.size >= MAX_ALIAS_LINES) break
                    val tab = line.indexOf('\t')
                    if (tab <= 0) continue
                    val place = line.substring(tab + 1).trim().toIntOrNull() ?: continue
                    if (place !in pack.keys.indices) continue
                    val form = line.substring(0, tab)
                    // A file out of order is not refused: it is read the long way round, because a
                    // search that answers «مفيش» for a word the pack carries is worse than a slow one.
                    if (previous != null && form < previous!!) sorted = false
                    previous = form
                    names.add(form)
                    places.add(place)
                }
            }
        }.getOrNull() ?: return null
        if (names.isEmpty()) return null
        val built = Aliases(names.toTypedArray(), places.toIntArray(), sorted)
        return synchronized(cacheLock) {
            // The same rule as the index: a table read while the pack was being replaced may point
            // at places in the index that is no longer there.
            if ((changes[id] ?: 0) != began) return null
            aliases[id] = built
            built
        }
    }

    /** The entry the pack's own index points this form at, or null when it carries no such form. */
    private fun aliasAt(context: Context, id: String, pack: Loaded, form: String): Int? {
        if (form.isEmpty()) return null
        val table = aliasPack(context, id, pack) ?: return null
        if (table.sorted) {
            val at = table.names.binarySearch(form)
            return if (at >= 0) table.places[at] else null
        }
        val at = table.names.indexOfFirst { it == form }
        return if (at >= 0) table.places[at] else null
    }

    // ---- reading a pack's own state ------------------------------------------

    /**
     * What is wrong with a pack's index, if anything: the first key that the lookup's own rule
     * would rewrite, or the first that breaks the order the binary search needs. A pack built with
     * its head words as they are written, diacritics and all, can never be found by a search that
     * asks in the reduced form, and saying so is better than answering with nothing.
     */
    data class PackFault(
        val example: String,
        val checked: Int,
        val unsorted: Boolean,
        /** The pack's table of forms is out of order: every search over it is a scan. */
        val aliasesUnsorted: Boolean = false,
    )

    internal fun packFault(context: Context, id: String, probe: Int = 10): PackFault? {
        val index = File(folder(context, id), "index.tsv")
        if (!index.isFile) return null
        var previous: String? = null
        var checked = 0
        index.bufferedReader(Charsets.UTF_8).use { reader ->
            while (checked < probe) {
                val line = reader.readLine() ?: break
                val k = line.substringBefore('\t')
                if (k.isEmpty()) continue
                checked++
                if (key(k) != k) return PackFault(k, checked, false)
                if (previous != null && k < previous!!) return PackFault(k, checked, true)
                previous = k
            }
        }
        // The table of forms answers a word its own forms do not: a pack whose table is out of
        // order answers every search with a scan, and saying so is better than a slow silence.
        val forms = File(folder(context, id), "aliases.tsv")
        if (forms.isFile && forms.length() <= MAX_ALIAS_BYTES) {
            var previous: String? = null
            var lines = 0
            var unsorted = false
            runCatching {
                forms.bufferedReader(Charsets.UTF_8).useLines { rows ->
                    for (row in rows) {
                        if (lines >= MAX_ALIAS_LINES) break
                        val tab = row.indexOf('\t')
                        if (tab <= 0) continue
                        val form = row.substring(0, tab)
                        lines++
                        if (previous != null && form < previous!!) {
                            unsorted = true
                            break
                        }
                        previous = form
                    }
                }
            }
            if (unsorted) return PackFault("aliases.tsv", lines, false, true)
        }
        return null
    }

    /** How many entries a pack carries, as its own manifest states it, or null when it is silent. */
    fun entries(context: Context, id: String): Int? = runCatching {
        JSONObject(File(folder(context, id), "manifest.json").readText(Charsets.UTF_8))
            .optInt("entries")
            .takeIf { it > 0 }
    }.getOrNull()

    /**
     * What both readers show for a word he picked out of a book: the surest meaning any installed
     * pack has for it, and the heads of the rest, in the order of certainty. Null when no pack is
     * installed at all, which is a different sentence from "no pack knows this word".
     */
    fun lookUp(context: Context, word: String, limit: Int = 12): Pair<Meaning?, List<Meaning>>? {
        val installed = ORDER.filter { installed(context, it) }
        if (installed.isEmpty()) return null
        val found = ArrayList<Meaning?>()
        val hits = LinkedHashMap<String, Meaning>()
        for (id in installed) {
            found += lookup(context, id, word)
            // Every pack is asked: the prefix a later pack carries is not lost because an earlier
            // one filled the list.
            for (hit in search(context, id, word, limit)) {
                hits.putIfAbsent(hit.pack + "\u0000" + hit.looked, hit)
            }
        }
        return bestOf(found) to surestFirst(hits.values, limit)
    }

    /**
     * The root he types himself, asked the same way a word he selected is: one word only — a root
     * is one word, and a phrase here is a slip of the finger — reduced the way every lookup reduces
     * a word, and asked of every installed pack. Null when no pack is installed.
     */
    fun byRoot(context: Context, typed: String, limit: Int = 12): Pair<Meaning?, List<Meaning>>? {
        val word = oneWord(typed)
        if (word.isEmpty()) return null
        return lookUp(context, word, limit)
    }

    /**
     * The one word he meant: the first of what he typed, with what a keyboard puts between two
     * words taken as the end of it, reduced as [key] reduces every head word.
     */
    internal fun oneWord(typed: String): String {
        val parts = typed.trim().split(Regex("[\\s\\u00A0\\u200F\\u200E]+"))
            .filter { it.isNotEmpty() }
        if (parts.isEmpty()) return ""
        // Letters written one by one — «ع و ن» — are one root, and a keyboard that spaces them is
        // the common way of writing a root he is sounding out. Anything else is the first word.
        val joined = if (parts.size > 1 && parts.all { it.length == 1 }) {
            parts.joinToString("")
        } else {
            parts.first()
        }
        return key(joined)
    }

    /**
     * The surest meaning wins, not the earliest pack: an exact head word in the last pack is a
     * better answer than a root guessed in the first, and the card says which one it is.
     */
    internal fun bestOf(found: List<Meaning?>): Meaning? =
        found.filterNotNull().minByOrNull { it.match.ordinal }

    /**
     * The entries from the surest to the loosest — an exact head word first, a guess last — cut to
     * what he asked for, so the cut takes the surest and never the other way round.
     * [Iterable], not [Collection]: this package has a `Collection` of its own — the shelf a book
     * stands on — and the simple name would name that one here.
     */
    internal fun surestFirst(hits: Iterable<Meaning>, limit: Int): List<Meaning> =
        hits.sortedBy { it.match.ordinal }.take(limit)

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
    internal fun unpack(context: Context, file: File): String {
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
                for (name in listOf(
                    "manifest.json", "LICENSE.txt", "SOURCE.txt", "index.tsv", "entries.bin",
                    "aliases.tsv",
                )) {
                    val entry = zip.getEntry(name) ?: continue
                    zip.getInputStream(entry).use { input ->
                        File(staging, name).outputStream().use { output -> input.copyTo(output) }
                    }
                }
                // The pack is a different pack from here on, and the swap happens under the same
                // lock the reader's cache is kept under: the number goes up before the files are
                // touched and again when they are in place, so a search that read the old index and
                // one that reads the new files can never both see the same number — and a search
                // that does sees it and asks again on the pack as it is now.
                val target = File(root, id)
                forget(id)
                synchronized(cacheLock) {
                    target.deleteRecursively()
                    if (!staging.renameTo(target)) error("تعذّر تثبيت الحزمة.")
                }
                forget(id)
            } finally {
                staging.deleteRecursively()
            }
            id
        }
    }
}
