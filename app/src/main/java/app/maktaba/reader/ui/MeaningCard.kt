package app.maktaba.reader.ui

import app.maktaba.reader.data.Dictionaries

/**
 * Whether «معنى»'s card stands over the book.
 *
 * A meaning of the word itself, the entries that begin with it, or the sentence that says why
 * there is nothing: any one of the three is something to show. The entries alone are the answer
 * for a word that is no head word of its own — a word with no entry but with three that begin
 * with it used to be told «لم يُعثر» while the page listed them.
 */
internal fun meaningCardOpen(
    meaning: Dictionaries.Meaning?,
    hits: List<Dictionaries.Meaning>,
    note: String?,
): Boolean = meaning != null || hits.isNotEmpty() || note != null
