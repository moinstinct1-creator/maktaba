package app.maktaba.reader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.maktaba.reader.data.Book

/** The books of one window, drawn the way the library draws them. */
@Composable
fun BookGrid(
    books: List<Book>,
    onOpen: (String) -> Unit,
    onLongPress: (Book) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        items(books, key = { it.id }) { book ->
            BookCell(
                book = book,
                onOpen = { onOpen(book.id) },
                onLongPress = { onLongPress(book) },
            )
        }
    }
}

/**
 * A window whose content is a set of books: «المفضلة», «لاحقًا», «المقروء», and a collection.
 * When there is nothing in it yet, it says so in one short line instead of showing a blank page.
 */
@Composable
fun BookListScreen(
    title: String,
    books: List<Book>,
    emptyText: String,
    onOpen: (String) -> Unit,
    onLongPress: (Book) -> Unit,
    onMenu: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Cream)
            .safeDrawingPadding(),
    ) {
        TopBar(onMenu = onMenu, title = title, onBack = onBack)
        if (books.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(horizontal = 32.dp), contentAlignment = Alignment.Center) {
                Text(
                    emptyText,
                    fontSize = 15.sp,
                    color = Soft,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            BookGrid(books, onOpen, onLongPress)
        }
    }
}
