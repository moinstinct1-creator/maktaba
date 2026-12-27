package app.maktaba.reader.data

import android.content.Context
import app.maktaba.reader.data.Dictionaries.Match
import org.junit.Assert.assertEquals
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

    private fun <T> within(seconds: Long, block: () -> T): T {
        val pool = Executors.newSingleThreadExecutor()
        try {
            return pool.submit(Callable { block() }).get(seconds, TimeUnit.SECONDS)
        } finally {
            pool.shutdownNow()
        }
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
