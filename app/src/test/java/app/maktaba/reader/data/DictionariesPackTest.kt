package app.maktaba.reader.data

import android.content.Context
import app.maktaba.reader.data.Dictionaries.Match
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * A pack on the phone, as the reader meets it: an index, the entries it points at, and the forms
 * the pack itself says its entries answer to. What is checked here is that a word reaches its
 * entry, that a pack whose index is written in a form the search never asks for is reported as
 * such instead of answering nothing, and that an index pointing past its own text can never stand
 * the search still.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DictionariesPackTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    /** A pack written the way the builder writes one: keys in order, entries behind them. */
    private fun writePack(
        id: String,
        entries: List<Pair<String, String>>,
        aliases: List<Pair<String, Int>> = emptyList(),
    ) {
        Dictionaries.remove(context, id)
        val dir = File(context.filesDir, "dicts/$id")
        dir.mkdirs()
        val sorted = entries.sortedBy { it.first }
        val bytes = java.io.ByteArrayOutputStream()
        val index = StringBuilder()
        for ((key, body) in sorted) {
            val entry = (key + "\n" + body).toByteArray(Charsets.UTF_8)
            index.append(key).append('\t').append(bytes.size()).append('\t').append(entry.size).append('\n')
            bytes.write(entry)
        }
        File(dir, "entries.bin").writeBytes(bytes.toByteArray())
        File(dir, "index.tsv").writeText(index.toString(), Charsets.UTF_8)
        File(dir, "manifest.json").writeText(
            """{"id":"$id","name":"$id","entries":${sorted.size}}""",
            Charsets.UTF_8,
        )
        if (aliases.isNotEmpty()) {
            val table = aliases.sortedBy { it.first }
                .joinToString("") { (name, place) -> "$name\t$place\n" }
            File(dir, "aliases.tsv").writeText(table, Charsets.UTF_8)
        }
    }

    /** An index whose only entry points past the end of the text it is meant to index. */
    private fun writePackWithABrokenEntry(id: String, key: String) {
        Dictionaries.remove(context, id)
        val dir = File(context.filesDir, "dicts/$id")
        dir.mkdirs()
        File(dir, "entries.bin").writeBytes(ByteArray(0))
        File(dir, "index.tsv").writeText("$key\t0\t100\n", Charsets.UTF_8)
        File(dir, "manifest.json").writeText("""{"id":"$id","entries":1}""", Charsets.UTF_8)
    }

    // A daemon thread: a search that will not come back must fail this test, not keep the whole
    // suite standing at the end of the run.
    private fun <T> within(seconds: Long, block: () -> T): T {
        val pool = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "dictionary-test").apply { isDaemon = true }
        }
        try {
            return pool.submit(Callable { block() }).get(seconds, TimeUnit.SECONDS)
        } finally {
            pool.shutdownNow()
        }
    }

    /** A pack whose table of forms was written out of order: what a hand-made pack may look like. */
    private fun unsortAliases(id: String, rows: List<Pair<String, Int>>) {
        // The table is keyed the way the search asks for a form — the reduced form, not the written
        // one — and it is written backwards on purpose: a pack made by hand can look like this.
        val file = File(context.filesDir, "dicts/$id/aliases.tsv")
        file.writeText(
            rows.map { Dictionaries.key(it.first) to it.second }
                .sortedByDescending { it.first }
                .joinToString("") { (name, place) -> "$name\t$place\n" },
            Charsets.UTF_8,
        )
    }

    @Test
    fun aTableOfFormsOutOfOrderStillAnswersAndSaysSo() {
        writePack("test-unsorted", listOf("كتب" to "الكِتاب: مصدر."))
        // «زئبقة» is nothing the rules could derive: only the pack's own table knows it.
        unsortAliases(
            "test-unsorted",
            listOf("زئبقة" to 0, "أبجدية" to 0),
        )
        val found = Dictionaries.lookup(context, "test-unsorted", "زئبقة")
        assertNotNull("الجدول غير المرتّب ما بيسكتش عن كلمة عنده", found)
        assertEquals("كتب", found!!.head)

        val fault = Dictionaries.packFault(context, "test-unsorted")
        assertNotNull(fault)
        assertTrue("الحزمة بتقول إن جدولها مش مرتّب", fault!!.aliasesUnsorted)
    }

    /** A pack as a file he brings: the zip the install reads, written the way the builder writes one. */
    private fun packZip(id: String, key: String, body: String): File {
        val file = File.createTempFile("pack-$id", ".mkt")
        java.util.zip.ZipOutputStream(file.outputStream()).use { zip ->
            fun entry(name: String, bytes: ByteArray) {
                zip.putNextEntry(java.util.zip.ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            val text = (key + "\n" + body).toByteArray(Charsets.UTF_8)
            entry("manifest.json", """{"id":"$id","name":"$id","entries":1}""".toByteArray(Charsets.UTF_8))
            entry("entries.bin", text)
            entry("index.tsv", "$key\t0\t${text.size}\n".toByteArray(Charsets.UTF_8))
        }
        return file
    }

    @Test
    fun aPackInstalledOverAnotherIsReadAfresh() {
        val first = packZip("test-over", "كتب", "الأول")
        val second = packZip("test-over", "كتب", "الثاني")
        try {
            Dictionaries.unpack(context, first)
            assertTrue(Dictionaries.lookup(context, "test-over", "كتب")?.text?.contains("الأول") == true)
            // Installed again over the one in place: nothing was removed first, so what answers now
            // has to be the new pack and not the one still held from the first read.
            Dictionaries.unpack(context, second)
            assertTrue(Dictionaries.lookup(context, "test-over", "كتب")?.text?.contains("الثاني") == true)
        } finally {
            first.delete()
            second.delete()
        }
    }

    @Test
    fun aSearchRunningThroughASwapAnswersOnePackOrTheOther() {
        val first = packZip("test-race", "كتب", "الأول")
        val second = packZip("test-race", "كتب", "الثاني")
        try {
            Dictionaries.unpack(context, first)
            val answers = java.util.Collections.synchronizedList(ArrayList<String>())
            val searching = Thread {
                repeat(200) {
                    Dictionaries.lookup(context, "test-race", "كتب")?.text?.let { answers += it }
                }
            }
            searching.start()
            // Swapped again and again under the search: a search that read the old index and one
            // that read the new files may never both see the same generation.
            repeat(5) { Dictionaries.unpack(context, if (it % 2 == 0) second else first) }
            searching.join(20_000)
            assertTrue("البحث رجّع إجابات", answers.isNotEmpty())
            for (text in answers) {
                assertTrue("إجابة من حزمة واحدة: $text", text.contains("الأول") || text.contains("الثاني"))
                assertFalse("ما فيهاش خلط: $text", text.contains("الأول") && text.contains("الثاني"))
            }
        } finally {
            first.delete()
            second.delete()
        }
    }

    @Test
    fun aPackInstalledAgainUnderTheSameIdIsReadAfresh() {
        writePack("test-swap", listOf("كتب" to "الأول"))
        assertTrue(Dictionaries.lookup(context, "test-swap", "كتب")?.text?.contains("الأول") == true)
        // The same id, a different pack: what was read of the first one may not answer for it.
        writePack("test-swap", listOf("كتب" to "الثاني"))
        assertTrue(Dictionaries.lookup(context, "test-swap", "كتب")?.text?.contains("الثاني") == true)
    }

    @Test
    fun aWordReachesItsRootInARootOrderedPack() {
        writePack("test-root", listOf("كتب" to "الكِتاب: مصدر كتب، وجمعه كتب."))
        val found = Dictionaries.lookup(context, "test-root", "الكتاب")
        assertNotNull("«الكتاب» تجد مدخل «كتب»", found)
        assertEquals("كتب", found!!.head)
        assertEquals(Match.ROOT, found.match)
        assertTrue("البطاقة تقول إنه مدخل جذر", found.derived)
        assertTrue(Dictionaries.search(context, "test-root", "الكتاب").isNotEmpty())
    }

    @Test
    fun thePacksOwnIndexAnswersWhatNoRuleReaches() {
        writePack(
            "test-alias",
            listOf("اختبار" to "الاختبار: الامتحان، والجمع اختبارات."),
            aliases = listOf("امتحان" to 0),
        )
        val found = Dictionaries.lookup(context, "test-alias", "امتحان")
        assertNotNull("فهرس الحزمة يوصل «امتحان» إلى مدخل «اختبار»", found)
        assertEquals("اختبار", found!!.head)
        assertEquals(Match.EXACT, found.match)
    }

    @Test
    fun aPackWithNoIndexOfFormsStillAnswersThroughThePatterns() {
        writePack("test-old", listOf("عون" to "العون: الظهر."))
        val found = Dictionaries.lookup(context, "test-old", "استعانوا")
        assertNotNull("الحزمة القديمة بلا aliases ترجع للتوليد ولا تقع", found)
        assertEquals("عون", found!!.head)
    }

    @Test
    fun anIndexThatPointsPastItsTextNeverStopsTheSearch() {
        writePackWithABrokenEntry("test-broken", "زززز")
        val hits = within(5) { Dictionaries.search(context, "test-broken", "زززز") }
        assertTrue("البحث يرجع، ولا يلف على المدخل البايظ", hits.isEmpty())
    }

    /** The same pack, as a file: what he installs, rather than what the builder leaves behind. */
    private fun writePackFile(
        file: File,
        id: String,
        entries: List<Pair<String, String>>,
        aliases: List<Pair<String, Int>> = emptyList(),
    ) {
        val sorted = entries.sortedBy { it.first }
        val bytes = java.io.ByteArrayOutputStream()
        val index = StringBuilder()
        for ((key, body) in sorted) {
            val entry = (key + "\n" + body).toByteArray(Charsets.UTF_8)
            index.append(key).append('\t').append(bytes.size()).append('\t').append(entry.size).append('\n')
            bytes.write(entry)
        }
        java.util.zip.ZipOutputStream(file.outputStream()).use { zip ->
            fun put(name: String, data: ByteArray) {
                zip.putNextEntry(java.util.zip.ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
            put("manifest.json", """{"id":"$id","name":"$id","entries":${sorted.size}}""".toByteArray())
            put("index.tsv", index.toString().toByteArray(Charsets.UTF_8))
            put("entries.bin", bytes.toByteArray())
            if (aliases.isNotEmpty()) {
                val table = aliases.sortedBy { it.first }
                    .joinToString("") { (name, place) -> "$name\t$place\n" }
                put("aliases.tsv", table.toByteArray(Charsets.UTF_8))
            }
        }
    }

    @Test
    fun aPackInstalledAgainUnderTheSameIdLosesTheOldTablesOfForms() {
        val first = File(context.cacheDir, "first.mkt")
        writePackFile(
            first,
            "test-replace",
            listOf("اختبار" to "الأول: الامتحان."),
            aliases = listOf("امتحان" to 0),
        )
        assertEquals("test-replace", Dictionaries.unpack(context, first))
        assertNotNull(
            "الحزمة الأولى تجيب «امتحان» من فهرسها",
            Dictionaries.lookup(context, "test-replace", "امتحان"),
        )

        // The same id, another pack, and no table of forms at all: what was read of the first must
        // not answer for the second, or a place in the old index lands on a different entry here.
        val second = File(context.cacheDir, "second.mkt")
        writePackFile(second, "test-replace", listOf("اختبار" to "الثاني: غير ذلك."))
        assertEquals("test-replace", Dictionaries.unpack(context, second))

        assertNull(
            "فهرس الحزمة القديمة لا يبقى للحزمة الجديدة",
            Dictionaries.lookup(context, "test-replace", "امتحان"),
        )
        val replaced = Dictionaries.lookup(context, "test-replace", "اختبار")
        assertNotNull(replaced)
        // The entry carries its head word on its first line, then what the pack says about it.
        assertTrue(
            "الحزمة الجديدة هي التي تجيب المدخل",
            replaced!!.text.contains("الثاني: غير ذلك."),
        )
    }

    @Test
    fun anExactEntryInTheLastPackBeatsARootInTheFirst() {
        val root = Dictionaries.Meaning("كتب", "الكتاب", "جذر", "first", Match.ROOT)
        val exact = Dictionaries.Meaning("كتاب", "كتاب", "مدخل", "last", Match.EXACT)
        val guess = Dictionaries.Meaning("تاب", "تاب", "تخمين", "middle", Match.GUESS)
        assertEquals(
            "المطابقة المؤكدة في آخر حزمة تغلب الجذر في أولها",
            exact,
            Dictionaries.bestOf(listOf(root, exact, guess)),
        )
        assertEquals(
            "والجذر يغلب التخمين",
            root,
            Dictionaries.bestOf(listOf(guess, root)),
        )
        assertEquals(
            "والترتيب من اليقين إلى الأقل",
            listOf(exact, root, guess),
            Dictionaries.surestFirst(listOf(guess, root, exact), 3),
        )
    }

    @Test
    fun aPackWhoseKeysAreWrittenWithDiacriticsIsSaidToBeWrong() {
        writePack("test-raw", listOf("كِتَابُ" to "مدخل"))
        val fault = Dictionaries.packFault(context, "test-raw")
        assertNotNull("الحزمة غير المطابقة تُكشف", fault)
        assertEquals("كِتَابُ", fault!!.example)
        assertEquals(1, fault.checked)
        assertTrue("المشكلة في الكتابة لا في الترتيب", !fault.unsorted)
    }

    @Test
    fun aPackWhoseKeysAreInOrderAndReducedIsNotBlamed() {
        writePack("test-good", listOf("كتاب" to "مدخل", "كتب" to "مدخل آخر"))
        assertNull(Dictionaries.packFault(context, "test-good"))
    }
}
