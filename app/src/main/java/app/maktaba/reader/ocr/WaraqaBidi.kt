package app.maktaba.reader.ocr

/**
 * Reading order for a line that mixes right-to-left and left-to-right text.
 *
 * The Waraqa reader is a CTC model: it walks the line from left to right, so what it hands back is
 * the line as it is *printed*, not as it is *read*. A line of Arabic printed right to left arrives
 * reversed, and its Latin words, numbers and brackets arrive inside that reversal still in their
 * own order. This is the part of Waraqa's own pipeline (``bidi.py``, Apache-2.0) that turns the
 * printed order back into the reading order, ported rule for rule, because a word read backwards is
 * a wrong word in the dictionary, the search and the export alike.
 *
 * The rules are the Unicode Bidirectional Algorithm, UAX #9, limited to what a printed line needs:
 * no embedding controls, no isolates, one paragraph per line. Each rule is named where it is
 * applied, so the port can be checked against the standard rather than against a memory of it.
 *
 * Note on the Quranic parentheses ﴾ (U+FD3E) and ﴿ (U+FD3F): UAX #9 does not class them as
 * mirrored, so they are left out of [MIRROR] and pass through as they are.
 */
object WaraqaBidi {

    /** Characters that turn round when a run is reversed: brackets and quotation marks. */
    private val MIRROR = mapOf(
        '(' to ')', ')' to '(',
        '[' to ']', ']' to '[',
        '{' to '}', '}' to '{',
        '<' to '>', '>' to '<',
        '«' to '»', '»' to '«',
        '‹' to '›', '›' to '‹',
    )

    private val BRACKETS = mapOf('(' to ')', '[' to ']', '{' to '}')

    private val ARABIC_PUNCT = setOf('،', '؛', '؟', '«', '»')

    /**
     * The line in reading order. A line with no right-to-left letter in it is already in that order
     * and is returned untouched; anything else is rebuilt and then *checked*: a candidate is only
     * accepted when laying it out again reproduces the printed string exactly. Three candidates are
     * tried against two paragraph directions, so a line that the first guess gets wrong still lands.
     */
    fun logicalFromVisual(visual: String): String {
        if (!hasRtl(visual)) return visual
        val candidates = listOf(islands(visual, digitsJoin = true), reverseRuns(visual), islands(visual, digitsJoin = false))
        for (base in listOf(1, 0)) {
            for (candidate in candidates) {
                if (visualLabel(candidate, base) == visual) return candidate
            }
        }
        return candidates.first()
    }

    /** The line as it would be printed, left to right, when its reading order is [text]. */
    fun visualLabel(text: String, base: Int = 1): String {
        val levels = levels(text, base)
        val order = visualOrder(levels)
        val out = StringBuilder(order.size)
        for (index in order) {
            val char = text[index]
            out.append(if (levels[index] % 2 == 1) MIRROR[char] ?: char else char)
        }
        return out.toString()
    }

    /** Whether the first strong character of the line is left to right. */
    fun startsLtr(text: String): Boolean {
        for (char in text) {
            when (kind(char)) {
                "R", "AL" -> return false
                "L" -> return true
            }
        }
        return false
    }

    /** The paragraph's base level: 1 for a line read right to left, 0 for one read left to right. */
    fun paragraphBase(text: String): Int = if (hasRtl(text) && !startsLtr(text)) 1 else 0

    /** Whether anything in the line is written in Arabic letters or Arabic-Indic digits. */
    fun hasRtl(text: String): Boolean {
        var sawLatin = false
        var sawNumber = false
        for (char in text) {
            when (kind(char)) {
                "R", "AL" -> return true
                "L" -> sawLatin = true
                "AN" -> sawNumber = true
                else -> if (char in ARABIC_PUNCT) sawNumber = true
            }
        }
        return !sawLatin && sawNumber
    }

    /**
     * One embedding level per character, following the rules of UAX #9 in the order the standard
     * applies them: W1–W7 (weak types), N0 (brackets), N1–N2 (neutrals), I1–I2 (implicit), then L1
     * (trailing space belongs to the paragraph).
     */
    fun levels(text: String, base: Int = 1): IntArray {
        val n = text.length
        val types = Array(n) { kind(text[it]) }
        // X9: boundary neutrals are not part of the run sequence; they take a level at the end.
        val real = ArrayList<Int>(n)
        for (index in 0 until n) if (types[index] != "BN") real.add(index)
        val t = Array(real.size) { types[real[it]] }
        val sos = if (base % 2 == 1) "R" else "L"
        val embedding = sos

        // W1: a combining mark takes the type of the character it sits on.
        for (index in t.indices) {
            if (t[index] == "NSM") t[index] = if (index > 0) t[index - 1] else sos
        }
        // W2: a European number after Arabic letters is an Arabic number.
        var lastStrong = sos
        for (index in t.indices) {
            val type = t[index]
            if (type == "R" || type == "L" || type == "AL") {
                lastStrong = type
            } else if (type == "EN" && lastStrong == "AL") {
                t[index] = "AN"
            }
        }
        // W3: Arabic letters count as right to left from here on.
        for (index in t.indices) if (t[index] == "AL") t[index] = "R"
        // W4: a separator between two numbers is a number.
        for (index in 1 until t.size - 1) {
            if (t[index] == "ES" && t[index - 1] == "EN" && t[index + 1] == "EN") {
                t[index] = "EN"
            } else if (t[index] == "CS" && t[index - 1] == t[index + 1] &&
                (t[index - 1] == "EN" || t[index - 1] == "AN")
            ) {
                t[index] = t[index - 1]
            }
        }
        // W5: a percent or degree sign next to a number is part of the number.
        for ((start, end) in runs(t.size) { t[it] == "ET" }) {
            val joins = (start > 0 && t[start - 1] == "EN") || (end < t.size && t[end] == "EN")
            if (joins) for (index in start until end) t[index] = "EN"
        }
        // W6: whatever is left of those separators is neutral.
        for (index in t.indices) {
            if (t[index] == "ES" || t[index] == "ET" || t[index] == "CS") t[index] = "ON"
        }
        // W7: a European number after Latin letters is Latin.
        lastStrong = sos
        for (index in t.indices) {
            val type = t[index]
            if (type == "R" || type == "L") {
                lastStrong = type
            } else if (type == "EN" && lastStrong == "L") {
                t[index] = "L"
            }
        }

        // N0: a pair of brackets takes the direction of what it holds, else of what comes before it.
        val chars = Array(real.size) { text[real[it]] }
        for ((open, close) in bracketPairs(chars, t).sortedWith(compareBy({ it.first }, { it.second }))) {
            val inside = HashSet<String>()
            for (index in open + 1 until close) strong(t[index])?.let { inside.add(it) }
            if (inside.isEmpty()) continue
            val direction = if (embedding in inside) {
                embedding
            } else {
                var before = sos
                for (index in open - 1 downTo 0) {
                    val found = strong(t[index])
                    if (found != null) {
                        before = found
                        break
                    }
                }
                before
            }
            t[open] = direction
            t[close] = direction
        }
        // N1, N2: a run of neutrals takes its neighbours' direction when they agree, else the
        // paragraph's.
        for ((start, end) in runs(t.size) { t[it] == "B" || t[it] == "S" || t[it] == "WS" || t[it] == "ON" }) {
            val before = if (start > 0) asStrong(t[start - 1]) else sos
            val after = if (end < t.size) asStrong(t[end]) else sos
            val take = if (before == after) before else embedding
            for (index in start until end) t[index] = take
        }
        // I1, I2: the embedding level each character actually gets.
        val resolved = IntArray(t.size)
        for (index in t.indices) {
            val type = t[index]
            resolved[index] = if (base % 2 == 0) {
                base + when (type) {
                    "R" -> 1
                    "AN", "EN" -> 2
                    else -> 0
                }
            } else {
                base + if (type == "L" || type == "EN" || type == "AN") 1 else 0
            }
        }
        val levels = IntArray(n) { base }
        for (index in real.indices) levels[real[index]] = resolved[index]
        for (index in 0 until n) {
            if (types[index] == "BN") {
                levels[index] = when {
                    index > 0 -> levels[index - 1]
                    index + 1 < n -> levels[index + 1]
                    else -> base
                }
            }
        }
        // L1: white space at the end of the line belongs to the paragraph, not to the run before it.
        var index = n - 1
        while (index >= 0 && (types[index] == "WS" || types[index] == "BN")) {
            levels[index] = base
            index--
        }
        return levels
    }

    /** L2: character indices in the order they are printed, left to right. */
    fun visualOrder(levels: IntArray): IntArray {
        val order = IntArray(levels.size) { it }
        val odd = levels.filter { it % 2 == 1 }
        if (odd.isEmpty()) return order
        val lowestOdd = odd.min()
        val highest = levels.max()
        for (level in highest downTo lowestOdd) {
            for ((start, end) in runs(order.size) { levels[order[it]] >= level }) {
                reverse(order, start, end)
            }
        }
        return order
    }

    /**
     * Candidate: the printed line read backwards, keeping every left-to-right stretch (Latin words,
     * numbers and the punctuation between them) together and in its own order.
     */
    private fun islands(visual: String, digitsJoin: Boolean): String {
        val kinds = visual.map { char ->
            when (val type = kind(char)) {
                "L" -> "ltr"
                "R", "AL" -> "rtl"
                "EN", "AN" -> if (digitsJoin) "ltr" else "digit"
                else -> "neutral"
            }
        }
        val tokens = ArrayList<String>()
        var index = 0
        while (index < visual.length) {
            if (kinds[index] == "ltr" || kinds[index] == "digit") {
                val first = kinds[index]
                var walk = index
                var last = index
                while (walk < visual.length && kinds[walk] != "rtl" && !(kinds[walk] in setOf("ltr", "digit") && kinds[walk] != first)) {
                    if (kinds[walk] == first) last = walk
                    walk++
                }
                // A stretch that opens a bracket also takes its closing bracket, so a pair is never
                // split across the reversal.
                while (last + 1 < visual.length && visual[last + 1] in ")]}" &&
                    openBrackets(visual.substring(index, last + 1)) > 0
                ) {
                    last++
                }
                tokens.add(visual.substring(index, last + 1))
                index = last + 1
            } else {
                tokens.add(MIRROR[visual[index]]?.toString() ?: visual[index].toString())
                index++
            }
        }
        return tokens.reversed().joinToString("")
    }

    /**
     * Candidate: reverse the whole line, then put back the order of the left-to-right runs inside it.
     */
    private fun reverseRuns(visual: String): String {
        val reversed = visual.reversed().map { MIRROR[it] ?: it }
        val text = reversed.joinToString("")
        val levels = levels(text, 1)
        val out = StringBuilder(text.length)
        var index = 0
        while (index < text.length) {
            if (levels[index] % 2 == 0) {
                var end = index
                while (end < text.length && levels[end] % 2 == 0) end++
                for (back in end - 1 downTo index) out.append(MIRROR[text[back]] ?: text[back])
                index = end
            } else {
                out.append(text[index])
                index++
            }
        }
        return out.toString()
    }

    private fun openBrackets(text: String): Int =
        listOf('(' to ')', '[' to ']', '{' to '}').sumOf { (open, close) ->
            text.count { it == open } - text.count { it == close }
        }

    /** The strong direction a resolved type stands for: numbers count as right to left. */
    private fun strong(type: String): String? = when (type) {
        "R", "EN", "AN" -> "R"
        "L" -> "L"
        else -> null
    }

    private fun asStrong(type: String): String =
        if (type == "R" || type == "EN" || type == "AN") "R" else type

    /** The (start, end) of every maximal stretch of positions passing [test]. */
    private inline fun runs(size: Int, test: (Int) -> Boolean): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        var start = -1
        for (index in 0 until size) {
            if (test(index)) {
                if (start < 0) start = index
            } else if (start >= 0) {
                out.add(start to index)
                start = -1
            }
        }
        if (start >= 0) out.add(start to size)
        return out
    }

    /** Every bracket pair in the line, as positions of the two brackets. */
    private fun bracketPairs(chars: Array<Char>, types: Array<String>): List<Pair<Int, Int>> {
        val stack = ArrayList<Pair<Char, Int>>()
        val pairs = ArrayList<Pair<Int, Int>>()
        for (index in chars.indices) {
            if (types[index] != "ON") continue
            val char = chars[index]
            if (char in BRACKETS) {
                if (stack.size < 63) stack.add(BRACKETS.getValue(char) to index)
            } else if (char in BRACKETS.values) {
                for (depth in stack.size - 1 downTo 0) {
                    if (stack[depth].first == char) {
                        pairs.add(stack[depth].second to index)
                        while (stack.size > depth) stack.removeAt(stack.size - 1)
                        break
                    }
                }
            }
        }
        return pairs
    }

    private fun reverse(values: IntArray, start: Int, end: Int) {
        var left = start
        var right = end - 1
        while (left < right) {
            val held = values[left]
            values[left] = values[right]
            values[right] = held
            left++
            right--
        }
    }

    /**
     * The Unicode bidi class of one character, named the way UAX #9 names it.
     *
     * The constants are the platform's own rather than numbers written here, so the same source
     * answers the same way on the phone and on a desktop JVM. An unassigned character has no
     * direction of its own and is treated as neutral, which is what Waraqa's pipeline does too.
     */
    private fun kind(char: Char): String = when (Character.getDirectionality(char)) {
        Character.DIRECTIONALITY_LEFT_TO_RIGHT -> "L"
        Character.DIRECTIONALITY_RIGHT_TO_LEFT -> "R"
        Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> "AL"
        Character.DIRECTIONALITY_EUROPEAN_NUMBER -> "EN"
        Character.DIRECTIONALITY_EUROPEAN_NUMBER_SEPARATOR -> "ES"
        Character.DIRECTIONALITY_EUROPEAN_NUMBER_TERMINATOR -> "ET"
        Character.DIRECTIONALITY_ARABIC_NUMBER -> "AN"
        Character.DIRECTIONALITY_COMMON_NUMBER_SEPARATOR -> "CS"
        Character.DIRECTIONALITY_PARAGRAPH_SEPARATOR -> "B"
        Character.DIRECTIONALITY_SEGMENT_SEPARATOR -> "S"
        Character.DIRECTIONALITY_WHITESPACE -> "WS"
        Character.DIRECTIONALITY_NONSPACING_MARK -> "NSM"
        Character.DIRECTIONALITY_BOUNDARY_NEUTRAL -> "BN"
        else -> "ON"
    }
}
