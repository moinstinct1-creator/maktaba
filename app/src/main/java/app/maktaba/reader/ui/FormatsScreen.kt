package app.maktaba.reader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.maktaba.reader.data.Book
import app.maktaba.reader.data.Library

/**
 * «الصيغ»: built from what the library actually holds, not kept by hand. Every format on his shelf
 * appears once, with how many books are in it, the fullest first; a format he has none of is not
 * there at all, and nothing he owns is left out — a file the app cannot read yet still has its own
 * group and still opens, and says plainly that it cannot be read.
 */
@Composable
fun FormatsScreen(
    library: Library,
    prefs: ReaderPrefs,
    onOpen: (String) -> Unit,
    onLongPress: (Book) -> Unit,
    onMenu: () -> Unit,
) {
    val books by library.books.collectAsState(initial = emptyList())
    var picked by remember { mutableStateOf<String?>(null) }

    val groups = books
        .groupBy { formatOf(it) }
        .map { (format, inFormat) -> FormatGroup(format, inFormat) }
        .sortedWith(
            compareByDescending<FormatGroup> { it.books.size }
                .thenBy { rank(it.format) }
                .thenBy { it.format },
        )

    val chosen = picked
    if (chosen != null) {
        BookListScreen(
            title = chosen,
            books = groups.firstOrNull { it.format == chosen }?.books ?: emptyList(),
            emptyText = "لم يبقَ كتابٌ بهذه الصيغة.",
            prefs = prefs,
            onOpen = onOpen,
            onLongPress = onLongPress,
            onMenu = onMenu,
            onBack = { picked = null },
        )
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Cream)
            .safeDrawingPadding(),
    ) {
        TopBar(onMenu = onMenu, title = "الصيغ")
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Text(
                "الصيغ التي في مكتبتك الآن، والأكثرُ منها أوّلًا.",
                fontSize = 13.sp,
                color = Soft,
                lineHeight = 22.sp,
            )
            Spacer(Modifier.height(12.dp))
            if (groups.isEmpty()) {
                Text(
                    "لا كتابَ في المكتبة بعد. حين تُضيف كتابًا تظهر صيغتُه هنا من نفسها.",
                    fontSize = 15.sp,
                    color = Soft,
                    lineHeight = 26.sp,
                )
            }
            groups.forEach { group ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Panel)
                        .clickable { picked = group.format }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(group.format, fontSize = 17.sp, color = Charcoal)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            if (group.readable) {
                                booksWord(group.books.size)
                            } else {
                                "${booksWord(group.books.size)} · لا يُقرأ في المكتبة بعد"
                            },
                            fontSize = 12.sp,
                            color = if (group.readable) Soft else Warn,
                        )
                    }
                    Text("‹", fontSize = 20.sp, color = Soft)
                }
                Spacer(Modifier.height(8.dp))
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

private class FormatGroup(val format: String, val books: List<Book>) {
    /** A file the app cannot open is still a book on his shelf; it is not quietly dropped. */
    val readable: Boolean get() = format in READABLE
}

private const val UNREADABLE_LABEL = "غير معروفة"

/** What this app can open: the two it reads whole, and the ones it builds an EPUB from first. */
private val READABLE = setOf("EPUB", "PDF", "TXT", "MOBI", "AZW3", "AZW", "DOCX", "FB2", "CBZ", "CBR")

/** The format as it reads on the shelf: a file the app cannot open still shows what it is. */
private fun formatOf(book: Book): String {
    val declared = book.format.trim()
    if (declared.isNotEmpty() && !declared.equals("UNSUPPORTED", true)) return declared.uppercase()
    val name = book.relativePath ?: book.originalName ?: book.fileName
    val ext = name.substringAfterLast('.', "").trim()
    return if (ext.isEmpty()) UNREADABLE_LABEL else ext.uppercase()
}

/**
 * The order the common formats take when two groups hold the same number of books: the two the app
 * reads whole first, then the ones it builds an EPUB from, then the rest by name.
 */
private fun rank(format: String): Int = when (format) {
    "EPUB" -> 0
    "PDF" -> 1
    "TXT" -> 2
    "MOBI" -> 3
    "AZW3" -> 4
    "AZW" -> 5
    "DOCX" -> 6
    "FB2" -> 7
    "CBZ" -> 8
    "CBR" -> 9
    else -> 50
}

/** One, two, or a number with the word that fits it. */
private fun booksWord(count: Int): String = when {
    count == 1 -> "كتاب واحد"
    count == 2 -> "كتابان"
    count in 3..10 -> "$count كتب"
    else -> "$count كتابًا"
}
