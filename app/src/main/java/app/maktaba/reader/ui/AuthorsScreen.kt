package app.maktaba.reader.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.maktaba.reader.data.Book
import app.maktaba.reader.data.Library

/**
 * «المؤلفون»: the names the EPUB files carry, gathered here. Each author opens his own books.
 * Nothing is typed by hand and nothing is invented: an author with no name in the file sits under
 * one plain heading.
 */
@Composable
fun AuthorsScreen(
    library: Library,
    onMenu: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val books by library.books.collectAsState(initial = emptyList())
    var picked by remember { mutableStateOf<String?>(null) }

    val byAuthor = remember(books) {
        books.groupBy { it.author.trim().ifBlank { NO_AUTHOR } }
            .toList()
            .sortedBy { it.first }
    }

    BackHandler(enabled = picked != null) { picked = null }

    val author = picked
    Column(
        Modifier
            .fillMaxSize()
            .background(Cream)
            .safeDrawingPadding(),
    ) {
        TopBar(onMenu = onMenu, title = author ?: "المؤلفون")

        if (byAuthor.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("لا كتب في المكتبة بعد", fontSize = 16.sp, color = Soft)
            }
            return@Column
        }

        if (author == null) {
            LazyColumn(
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(byAuthor, key = { it.first }) { (name, list) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(CreamDeep.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .clickable { picked = name }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                name,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Medium,
                                color = Charcoal,
                            )
                            Text(
                                countLabel(list.size),
                                fontSize = 12.sp,
                                color = Soft,
                            )
                        }
                        Text("‹", fontSize = 20.sp, color = Soft)
                    }
                }
            }
        } else {
            val list: List<Book> = byAuthor.firstOrNull { it.first == author }?.second.orEmpty()
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(list, key = { it.id }) { book ->
                    BookCell(book = book, onOpen = { onOpen(book.id) }, onLongPress = {})
                }
            }
        }
    }
}

private const val NO_AUTHOR = "بلا مؤلف"

private fun countLabel(count: Int): String = when (count) {
    1 -> "كتاب واحد"
    2 -> "كتابان"
    in 3..10 -> "$count كتب"
    else -> "$count كتابًا"
}
