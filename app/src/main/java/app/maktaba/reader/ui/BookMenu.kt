package app.maktaba.reader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.maktaba.reader.data.Book
import app.maktaba.reader.data.Collection
import app.maktaba.reader.data.Library
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The menu a long press on a book opens, and the two pages it can lead to: the file's information
 * and the collections. Every mark it changes is saved at once, so closing the menu never asks him
 * to confirm what he just chose.
 */
@Composable
fun BookMenuHost(
    library: Library,
    book: Book?,
    /** The books he has selected: when there are some, «إزالة من القائمة» acts on them. */
    selection: Set<String> = emptySet(),
    onDismiss: () -> Unit,
) {
    if (book == null) return
    val scope = rememberCoroutineScope()
    var mode by remember(book.id) { mutableStateOf(MENU) }
    var current by remember(book.id) { mutableStateOf(book) }
    var detail by remember(book.id) { mutableStateOf(book) }
    var askingDelete by remember(book.id) { mutableStateOf(false) }
    var askingRestore by remember(book.id) { mutableStateOf(false) }
    // When the copy kept before the last save was made: the way back is offered only while one is
    // there, and it says how old it is before anything is replaced.
    var backupAt by remember(book.id) { mutableStateOf<Long?>(null) }
    var converting by remember(book.id) { mutableStateOf(false) }
    // Which direction the conversion window opens on, so «تحويل إلى PDF» opens on PDF rather than
    // on the first direction in the list.
    var convertTo by remember(book.id) { mutableStateOf<String?>(null) }
    var message by remember(book.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(current.id) {
        backupAt = withContext(Dispatchers.IO) { library.backupTime(current) }
    }

    LaunchedEffect(book.id, mode) {
        if (mode == DETAILS) detail = library.refreshDetails(book.id) ?: book
    }

    fun reload() {
        scope.launch { library.book(book.id)?.let { current = it } }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                Text(
                    text = current.title,
                    fontSize = 17.sp,
                    color = Charcoal,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = Border)
                Spacer(Modifier.height(4.dp))

                when (mode) {
                    DETAILS -> DetailsPage(detail, onBack = { mode = MENU })
                    COLLECTIONS -> CollectionsPage(
                        library = library,
                        book = current,
                        onBack = { mode = MENU },
                        onChange = { reload() },
                    )
                    else -> {
                        MenuRow("التفاصيل", Icons.Outlined.Info) { mode = DETAILS }
                        MenuRow(
                            label = "المفضلة",
                            icon = if (current.favorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                            tint = if (current.favorite) Accent else Charcoal,
                        ) {
                            scope.launch {
                                library.setFavorite(book.id, !current.favorite)
                                library.book(book.id)?.let { current = it }
                            }
                        }
                        MenuRow(
                            label = "القراءة لاحقًا",
                            icon = Icons.Outlined.Schedule,
                            trailing = if (current.later) Icons.Filled.Check else null,
                        ) {
                            scope.launch {
                                library.setLater(book.id, !current.later)
                                library.book(book.id)?.let { current = it }
                            }
                        }
                        MenuRow("إضافة إلى مجموعة", Icons.Outlined.LibraryBooks) { mode = COLLECTIONS }
                        // «إزالة من القائمة» takes the book out of «يُقرأ» and nothing else; opening
                        // it again puts it back.
                        // A selection made at the top of the library is what this acts on; with
                        // nothing selected it takes this one book out of «يُقرأ».
                        val removal = if (selection.isNotEmpty()) selection else setOf(current.id)
                        if (selection.isNotEmpty() || (current.lastOpenedAt > 0 && current.inReading)) {
                            MenuRow(
                                label = if (selection.size > 1) {
                                    "إزالة من القائمة (${selection.size})"
                                } else {
                                    "إزالة من القائمة"
                                },
                                icon = Icons.Outlined.RemoveCircleOutline,
                            ) {
                                scope.launch { library.leaveReadingList(removal.toList()) }
                                onDismiss()
                            }
                        }
                        // Only the directions this file can actually take are offered; a PDF has
                        // none, so the row is not there at all.
                        when (current.format.uppercase()) {
                            // A PDF converts too, now that its own text layer is read: the row is
                            // there for every book the library can open.
                            "UNSUPPORTED" -> Unit
                            "DOCX" -> {
                                MenuRow("تحويل إلى EPUB", Icons.Outlined.Description) {
                                    convertTo = "epub"
                                    converting = true
                                }
                                // The look is chosen and the first page is shown before anything is
                                // written: a PDF cannot be edited afterwards.
                                MenuRow("تحويل إلى PDF", Icons.Outlined.PictureAsPdf) {
                                    convertTo = "pdf"
                                    converting = true
                                }
                            }
                            else -> MenuRow("تحويل الكتاب", Icons.Outlined.PictureAsPdf) {
                                convertTo = null
                                converting = true
                            }
                        }
                        message?.let {
                            Spacer(Modifier.height(6.dp))
                            Text(it, fontSize = 13.sp, color = Soft)
                        }
                        Spacer(Modifier.height(4.dp))
                        HorizontalDivider(color = Border)
                        Spacer(Modifier.height(4.dp))
                        // A book saved over in his own folder keeps a copy of what was there: this
                        // is the way back, and it is here only while that copy exists.
                        if (backupAt != null) {
                            MenuRow("رجّع النسخة", Icons.Outlined.Restore) { askingRestore = true }
                        }
                        MenuRow("حذف", Icons.Outlined.DeleteOutline, tint = Accent) {
                            askingDelete = true
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = onDismiss) { Text("تم", color = Accent) }
                        }
                    }
                }
            }
        }
    }

    if (converting) {
        ConvertDialog(
            library = library,
            book = current,
            onDismiss = { converting = false },
            startDirection = convertTo,
        )
    }

    if (askingRestore) {
        val kept = backupAt
        AlertDialog(
            onDismissRequest = { askingRestore = false },
            title = { Text("أرجّع النسخة؟") },
            text = {
                Text(
                    "يُستبدل ملف «${current.title}» بالنسخة المحفوظة" +
                        (kept?.let { " في " + keptAt(it) } ?: "") +
                        "، وكل ما حُفظ بعده يضيع.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    askingRestore = false
                    scope.launch {
                        val done = library.restoreBackup(current)
                        backupAt = withContext(Dispatchers.IO) { library.backupTime(current) }
                        message = done.fold(
                            onSuccess = { "رجعت النسخة." },
                            onFailure = { it.message ?: "تعذّر إرجاع النسخة." },
                        )
                    }
                }) { Text("رجّع") }
            },
            dismissButton = {
                TextButton(onClick = { askingRestore = false }) { Text("إلغاء") }
            },
        )
    }

    if (askingDelete) {
        AlertDialog(
            onDismissRequest = { askingDelete = false },
            title = { Text("أتحذف الكتاب؟") },
            text = { Text("يُزال «${current.title}» من المكتبة، ويُحذف ملفه من البرنامج.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { library.delete(current) }
                    askingDelete = false
                    onDismiss()
                }) { Text("احذف") }
            },
            dismissButton = {
                TextButton(onClick = { askingDelete = false }) { Text("إلغاء") }
            },
        )
    }
}

/** The time the copy was kept, written the way a date is read on this phone. */
private fun keptAt(millis: Long): String = runCatching {
    java.text.DateFormat.getDateTimeInstance(
        java.text.DateFormat.MEDIUM,
        java.text.DateFormat.SHORT,
    ).format(java.util.Date(millis))
}.getOrDefault("")

/** The file's own information: its name, its author, its format, and what the book says of itself. */
@Composable
private fun DetailsPage(book: Book, onBack: () -> Unit) {
    Column(
        Modifier
            .heightIn(max = 520.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        DetailLine("الاسم", book.title)
        if (book.author.isNotBlank()) DetailLine("المؤلف", book.author)
        DetailLine("الصيغة", book.format)
        if (book.originalName.isNotBlank() && book.originalName != book.title) {
            DetailLine("اسم الملف", book.originalName)
        }
        if (book.description.isNotBlank()) {
            DetailLine("الوصف", book.description)
        } else {
            Text(
                "لا وصف لهذا الكتاب.",
                fontSize = 13.sp,
                color = Soft,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onBack) { Text("رجوع", color = Accent) }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, fontSize = 12.sp, color = Soft)
        Spacer(Modifier.height(2.dp))
        Text(value, fontSize = 15.sp, color = Charcoal)
    }
}

/**
 * Adding the book to a collection: the ones he has, with a mark on the ones the book is already in,
 * and a field to name a new one on the spot.
 */
@Composable
private fun CollectionsPage(
    library: Library,
    book: Book,
    onBack: () -> Unit,
    onChange: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val collections by library.collections.collectAsState(initial = emptyList())
    var memberOf by remember(book.id) { mutableStateOf<Set<String>>(emptySet()) }
    var newName by remember(book.id) { mutableStateOf("") }

    LaunchedEffect(book.id) {
        memberOf = library.collectionsOf(book.id)
    }

    Column(
        Modifier
            .heightIn(max = 520.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        if (collections.isEmpty()) {
            Text(
                "لا مجموعات بعد. اكتب اسمًا وسمِّها من هنا.",
                fontSize = 13.sp,
                color = Soft,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
        collections.forEach { collection: Collection ->
            val inside = collection.id in memberOf
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        scope.launch {
                            if (inside) {
                                library.removeFromCollection(collection.id, book.id)
                            } else {
                                library.addToCollection(collection.id, book.id)
                            }
                            memberOf = library.collectionsOf(book.id)
                            onChange()
                        }
                        }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(collection.name, fontSize = 15.sp, color = Charcoal, modifier = Modifier.weight(1f))
                if (inside) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = Accent, modifier = Modifier.size(20.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = newName,
            onValueChange = { newName = it },
            singleLine = true,
            placeholder = { Text("اسم المجموعة") },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(
                onClick = {
                    val name = newName.trim()
                    if (name.isEmpty()) return@TextButton
                    scope.launch {
                        val made = library.createCollection(name)
                        if (made != null) {
                            library.addToCollection(made.id, book.id)
                            memberOf = library.collectionsOf(book.id)
                            newName = ""
                            onChange()
                        }
                    }
                },
            ) { Text("أضف", color = Accent) }
            TextButton(onClick = onBack) { Text("رجوع", color = Charcoal) }
        }
    }
}

@Composable
private fun MenuRow(
    label: String,
    icon: ImageVector,
    tint: androidx.compose.ui.graphics.Color = Charcoal,
    trailing: ImageVector? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
        Spacer(Modifier.size(12.dp))
        Text(label, fontSize = 16.sp, color = if (tint == Accent || tint == Terracotta) Accent else Charcoal, modifier = Modifier.weight(1f))
        if (trailing != null) {
            Icon(trailing, contentDescription = null, tint = Accent, modifier = Modifier.size(19.dp))
        }
    }
}

private const val MENU = "menu"
private const val DETAILS = "details"
private const val COLLECTIONS = "collections"
