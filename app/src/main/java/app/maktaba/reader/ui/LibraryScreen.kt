package app.maktaba.reader.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.maktaba.reader.data.Book
import app.maktaba.reader.data.Library
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** A file that did not make it in, with the sentence that says why. */
private data class Rejected(val name: String, val reason: String)

@Composable
fun LibraryScreen(
    library: Library,
    onOpen: (String) -> Unit,
    onPlugins: () -> Unit,
    outsideFailure: String? = null,
    onDismissOutsideFailure: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val books by library.books.collectAsState(initial = emptyList())
    val continueReading by library.continueReading.collectAsState(initial = null)
    var message by remember { mutableStateOf<String?>(null) }
    var rejected by remember { mutableStateOf<List<Rejected>>(emptyList()) }
    var pendingDelete by remember { mutableStateOf<Book?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNullOrEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            var done = 0
            val bad = ArrayList<Rejected>()
            for (uri in uris) {
                val name = library.displayName(uri).ifBlank { "ملف" }
                val result = library.import(uri)
                if (result.isSuccess) {
                    done++
                } else {
                    bad += Rejected(name, result.exceptionOrNull()?.message ?: "تعذّرت الإضافة.")
                }
            }
            message = when {
                done == 1 && bad.isEmpty() -> "تمّت إضافة الكتاب"
                done > 1 && bad.isEmpty() -> "تمّت إضافة $done كتب"
                done == 1 -> "تمّت إضافة كتاب، وفيه ملف مفتحش"
                done > 1 -> "تمّت إضافة $done كتب، وفيه ملفات مفتحتش"
                else -> null
            }
            rejected = bad
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Paper)
            .systemBarsPadding()
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "المكتبة",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Ink,
            )
            Spacer(Modifier.width(8.dp))
            // So he can tell at a glance that what he installed is a test build.
            Text(
                "تجريبي ${app.maktaba.reader.BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.labelSmall,
                color = Leather,
                modifier = Modifier.padding(top = 6.dp),
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onPlugins) { Text("الإضافات") }
            IconButton(onClick = { picker.launch(arrayOf("*/*")) }) {
                Icon(Icons.Filled.Add, contentDescription = "أضف كتابًا", tint = Leather)
            }
        }

        message?.let {
            Text(
                it,
                Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
        }

        if (rejected.isNotEmpty() || outsideFailure != null) {
            ImportProblems(
                rejected = rejected,
                outside = outsideFailure,
                onDismiss = {
                    rejected = emptyList()
                    onDismissOutsideFailure()
                },
            )
        }

        if (books.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 32.dp),
                ) {
                    Text("مفيش كتب لسه", style = MaterialTheme.typography.titleMedium, color = Ink)
                    Spacer(Modifier.height(8.dp))
                    Text("اضغط + واختار ملف EPUB من تليفونك", color = Muted)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "أو من مدير الملفات: اضغط على الكتاب واختار «افتح بـ» ← المكتبة",
                        color = Muted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(104.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (continueReading != null) {
                    item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                        ContinueCard(continueReading!!, onOpen)
                    }
                }
                items(books, key = { it.id }) { book ->
                    BookCell(
                        book = book,
                        onOpen = { onOpen(book.id) },
                        onLongPress = { pendingDelete = book },
                    )
                }
            }
        }
    }

    pendingDelete?.let { book ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("تحذف الكتاب؟") },
            text = { Text("«${book.title}» هيتشال من المكتبة، والملف اللي جوّه البرنامج هيتمسح.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { library.delete(book) }
                    pendingDelete = null
                }) { Text("احذف") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("سيبها") }
            },
        )
    }
}

/**
 * What did not come in, file by file, in Arabic, and it stays until he closes it.
 * A bare count tells him nothing about which file or why.
 */
@Composable
private fun ImportProblems(
    rejected: List<Rejected>,
    outside: String?,
    onDismiss: () -> Unit,
) {
    Surface(
        color = PaperDeep,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp)) {
            if (outside != null) {
                Text(
                    outside,
                    style = MaterialTheme.typography.bodySmall,
                    color = Ink,
                )
                Spacer(Modifier.height(8.dp))
            }
            for (item in rejected) {
                Text(
                    "«${item.name}»",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = Ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    item.reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
                Spacer(Modifier.height(8.dp))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("تمام") }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContinueCard(book: Book, onOpen: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(PaperDeep)
            .combinedClickable(onClick = { onOpen(book.id) }, onLongClick = {})
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(
            book.coverFile,
            Modifier
                .width(56.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(6.dp)),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("كمّل قراءة", style = MaterialTheme.typography.labelSmall, color = Muted)
            Text(
                book.title,
                style = MaterialTheme.typography.titleMedium,
                color = Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            ProgressBar(book.fraction, Modifier.fillMaxWidth())
            Spacer(Modifier.height(4.dp))
            Text("${(book.fraction * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall, color = Muted)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookCell(book: Book, onOpen: () -> Unit, onLongPress: () -> Unit) {
    Column {
        Cover(
            book.coverFile,
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(8.dp))
                .combinedClickable(onClick = onOpen, onLongClick = onLongPress),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            book.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = Ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (book.author.isNotEmpty()) {
            Text(
                book.author,
                style = MaterialTheme.typography.labelSmall,
                color = Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (book.fraction > 0f) {
            Spacer(Modifier.height(6.dp))
            ProgressBar(book.fraction, Modifier.fillMaxWidth())
        }
    }
}
