package app.maktaba.reader.convert

/**
 * «فصل» و«باب»: what opens a page of its own in a converted PDF.
 *
 * Two ways in, and only these: a heading the document itself declares — a Word heading style, an
 * HTML `h1`–`h6` — and a short line that names the chapter in the words an Arabic book uses. The
 * second is a reading of the text, so it is kept narrow on purpose: a line is a chapter line only
 * when it is short, begins with one of the words, and does not end in the punctuation of a sentence
 * that is talking about a chapter rather than being one.
 */
object Chapter {

    /** The words an Arabic book opens a chapter with. */
    val OPENERS = listOf("الباب", "باب", "الفصل", "فصل", "مقدمة", "الخاتمة", "خاتمة", "تمهيد")

    /** A chapter line is short: a long line is a sentence, whatever it begins with. */
    const val MOST = 60

    /** The punctuation that turns a chapter line, or a title, back into a sentence. */
    private val ENDS = listOf(':', '،', ',', '؛', ';', '.', '؟', '?', '!', '…', '۔')

    /**
     * What a reader's eye skips: the diacritics, and the stretching letter a typesetter uses to fill
     * a line — «الفَصْل» and «البـاب» are «الفصل» and «الباب», and both still open a chapter.
     */
    private val TASHKEEL = Regex("[\\u064B-\\u0652\\u0670\\u0640]")

    /** The line as it reads: no diacritics, no surrounding space. */
    fun plain(text: String): String = TASHKEEL.replace(text.trim(), "").trim()

    /** Whether this line ends the way a sentence ends rather than the way a title stands. */
    fun endsSentence(line: String): Boolean = line.isNotEmpty() && line.last() in ENDS

    /**
     * Whether this paragraph opens a chapter. [heading] is the level the document declared, 0 when
     * it declared none, and [text] the words of the paragraph as they will be printed.
     */
    fun starts(heading: Int, text: String): Boolean {
        if (heading in 1..6) return true
        val line = plain(text)
        if (line.isEmpty() || line.length > MOST) return false
        if (endsSentence(line)) return false
        // The word has to be a word of its own: «الباب» opens a chapter, «البابا» does not, and
        // «البحث» never did.
        for (opener in OPENERS) {
            if (!line.startsWith(opener)) continue
            val after = line.getOrNull(opener.length) ?: return true
            if (after == ' ' || after == '\u00A0' || after == ':' || after.isDigit()) return true
        }
        return false
    }
}
