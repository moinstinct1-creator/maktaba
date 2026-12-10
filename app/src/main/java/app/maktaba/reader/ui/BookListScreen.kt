package app.maktaba.reader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.sp
import app.maktaba.reader.data.Book

/**
 * The way between the two arrangements, on every list of books: two full covers in a row, or one
 * book a row with what it says about itself. It reads and writes the one saved choice, so the list
 * he opens next is already the way he left the last one.
 */
@Composable
fun LayoutToggle(prefs: ReaderPrefs) {
    val listView = prefs.libraryView == "list"
    Box(
        Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(CreamDeep)
            .clickable { prefs.chooseLibraryView(if (listView) "grid" else "list") },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (listView) Icons.Filled.GridView else Icons.Filled.ViewList,
            contentDescription = if (listView) "عرض كتابين في الصف" else "عرض صفًّا لكل كتاب",
            tint = Charcoal,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** The books of one window, in whichever of the two arrangements he last chose. */
@Composable
fun BookCollection(
    books: List<Book>,
    listView: Boolean,
    onOpen: (String) -> Unit,
    onLongPress: (Book) -> Unit,
    onMenu: (Book) -> Unit = onLongPress,
    modifier: Modifier = Modifier,
) {
    if (listView) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = modifier.fillMaxSize(),
        ) {
            items(books, key = { it.id }) { book ->
                BookRow(
                    book = book,
                    selected = false,
                    onOpen = { onOpen(book.id) },
                    onLongPress = { onLongPress(book) },
                    onMenu = { onMenu(book) },
                )
            }
        }
    } else {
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
                    onMenu = { onMenu(book) },
                )
            }
        }
    }
}

/** The books of one window, drawn the way the library draws them. */
@Composable
fun BookGrid(
    books: List<Book>,
    listView: Boolean = false,
    onOpen: (String) -> Unit,
    onLongPress: (Book) -> Unit,
    onMenu: (Book) -> Unit = onLongPress,
    modifier: Modifier = Modifier,
) {
    BookCollection(books, listView, onOpen, onLongPress, onMenu, modifier)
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
    prefs: ReaderPrefs,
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
        TopBar(
            onMenu = onMenu,
            title = title,
            onBack = onBack,
            trailing = { LayoutToggle(prefs) },
        )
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
            BookCollection(books, prefs.libraryView == "list", onOpen, onLongPress)
        }
    }
}
