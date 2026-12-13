package app.maktaba.reader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.maktaba.reader.data.Book
import app.maktaba.reader.data.Collection
import app.maktaba.reader.data.Library
import kotlinx.coroutines.launch

/**
 * «المجموعات»: the collections he made, how many books each holds, and the books inside one when he
 * opens it. A collection is only a name he chose and the books he put in it.
 */
@Composable
fun CollectionsScreen(
    library: Library,
    prefs: ReaderPrefs,
    onOpen: (String) -> Unit,
    onMenu: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val collections by library.collections.collectAsState(initial = emptyList())
    val counts by library.collectionCounts.collectAsState(initial = emptyMap())
    val books by library.books.collectAsState(initial = emptyList())
    var open by remember { mutableStateOf<Collection?>(null) }
    var adding by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var menuFor by remember { mutableStateOf<Book?>(null) }

    val inside: List<Book>? = open?.let { picked ->
        val ids = library.collectionBookIds(picked.id)
            .collectAsState(initial = emptySet<String>()).value
        books.filter { it.id in ids }
    }

    if (open != null) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Cream)
                .safeDrawingPadding(),
        ) {
            TopBar(
                onMenu = onMenu,
                title = open!!.name,
                onBack = { open = null },
                trailing = { LayoutToggle(prefs) },
            )
            val shown = inside.orEmpty()
            if (shown.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(horizontal = 32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "لا كتب في هذه المجموعة بعد.",
                        fontSize = 15.sp,
                        color = Soft,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                BookCollection(
                    shown,
                    listView = prefs.libraryView == "list",
                    onOpen = onOpen,
                    onLongPress = { menuFor = it },
                )
            }
        }
        BookMenuHost(library, menuFor) { menuFor = null }
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Cream)
            .safeDrawingPadding(),
    ) {
        TopBar(onMenu = onMenu, title = "المجموعات", onAdd = { adding = true })
        if (collections.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(horizontal = 32.dp), contentAlignment = Alignment.Center) {
                Text(
                    "لا مجموعات بعد. اضغط على + وسمِّ واحدة.",
                    fontSize = 15.sp,
                    color = Soft,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(collections, key = { it.id }) { collection ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(Panel, RoundedCornerShape(14.dp))
                            .clickable { open = collection }
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.LibraryBooks,
                            contentDescription = null,
                            tint = Accent,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.size(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                collection.name,
                                fontSize = 16.sp,
                                color = Charcoal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${counts[collection.id] ?: 0} كتابًا",
                                fontSize = 12.sp,
                                color = Soft,
                            )
                        }
                    }
                }
            }
        }
    }

    if (adding) {
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("مجموعة جديدة") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    placeholder = { Text("اسم المجموعة") },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val clean = name.trim()
                        if (clean.isEmpty()) return@TextButton
                        scope.launch {
                            library.createCollection(clean)
                            name = ""
                            adding = false
                        }
                    },
                ) { Text("أضف", color = Accent) }
            },
            dismissButton = {
                TextButton(onClick = { adding = false }) { Text("إلغاء") }
            },
        )
    }

    BookMenuHost(library, menuFor) { menuFor = null }
}
