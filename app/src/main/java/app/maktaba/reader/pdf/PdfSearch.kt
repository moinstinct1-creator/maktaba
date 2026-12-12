package app.maktaba.reader.pdf

import app.maktaba.reader.data.OcrText

/**
 * A word search inside a PDF that has been read by «النصّاص»: the words the reader kept for each
 * page are the book's text, so a hit knows its page and the words around it. Arabic is matched
 * without its marks, as a book's search is, so a word typed plainly finds it in a vocalised page.
 */
object PdfSearch {

    data class Hit(val page: Int, val snippet: String, val word: Int)

    private val MARKS = Regex("[\\u064B-\\u0652\\u0670\\u0640\\u06D6-\\u06ED]")

    private fun normalise(text: String): String = MARKS.replace(text, "").lowercase()

    fun find(pages: Map<Int, List<OcrText.Word>>, query: String, limit: Int = 300): List<Hit> {
        val needle = normalise(query.trim())
        if (needle.length < 2) return emptyList()
        val hits = ArrayList<Hit>()
        for ((page, words) in pages.toSortedMap()) {
            if (hits.size >= limit) break
            if (words.isEmpty()) continue
            val starts = IntArray(words.size)
            val flat = StringBuilder()
            words.forEachIndexed { index, word ->
                starts[index] = flat.length
                flat.append(normalise(word.text)).append(' ')
            }
            val text = flat.toString()
            var from = text.indexOf(needle)
            while (from >= 0 && hits.size < limit) {
                val at = wordAt(starts, from)
                val first = (at - 6).coerceAtLeast(0)
                val last = (at + 8).coerceAtMost(words.size - 1)
                val snippet = if (last >= first) {
                    words.subList(first, last + 1).joinToString(" ") { it.text }
                } else {
                    words[at].text
                }
                hits += Hit(page, snippet, at)
                from = text.indexOf(needle, from + needle.length)
            }
        }
        return hits
    }

    /** The word a character offset falls in, by the offsets each word starts at. */
    private fun wordAt(starts: IntArray, offset: Int): Int {
        var low = 0
        var high = starts.size - 1
        var found = 0
        while (low <= high) {
            val mid = (low + high) / 2
            if (starts[mid] <= offset) {
                found = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return found
    }
}
