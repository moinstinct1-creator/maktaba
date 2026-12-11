package app.maktaba.reader.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.maktaba.reader.data.Book
import app.maktaba.reader.data.Folder
import app.maktaba.reader.data.Library
import kotlinx.coroutines.launch

/**
 * «المجلدات»: he adds a folder once with the plus, and the app reads everything readable inside it,
 * folders inside folders included. What he gets is the tree itself, so a folder of books on one
 * subject opens to show the folders under it and the books in each, the way he files them.
 */
@Composable
fun FoldersScreen(
    library: Library,
    onMenu: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val folders by library.folders.collectAsState(initial = emptyList())
    val books by library.books.collectAsState(initial = emptyList())
    var message by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<Set<String>>(emptySet()) }
    var asking by remember { mutableStateOf<Folder?>(null) }
    var scanOpen by remember { mutableStateOf(false) }

    if (scanOpen) {
        ScanScreen(library = library, onMenu = onMenu, onBack = { scanOpen = false })
        return
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            message = "يقرأ المجلد…"
            message = library.addFolder(uri).fold(
                onSuccess = { scan -> scanSentence(scan.folder.name, scan.added, scan.skipped) },
                onFailure = { "تعذّرت قراءة هذا المجلد. جرّب مجلدًا آخر." },
            )
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Cream)
            .safeDrawingPadding(),
    ) {
        TopBar(
            onMenu = onMenu,
            title = "المجلدات",
            onAdd = { picker.launch(null) },
            // Anywhere inside a folder, this closes every folder he opened in one tap and puts the
            // list back at its root, instead of climbing out one folder at a time.
            trailing = if (open.isNotEmpty()) {
                {
                    Text(
                        "البداية",
                        fontSize = 13.sp,
                        color = Accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .clickable { open = emptySet() }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            } else {
                null
            },
        )

        ScanRow(onTap = { scanOpen = true })

        message?.let {
            Text(
                it,
                Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                fontSize = 13.sp,
                color = Soft,
            )
        }

        if (folders.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 32.dp),
                ) {
                    Text("لم تُضف مجلدًا بعد", fontSize = 17.sp, color = Charcoal)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "اضغط + واختر مجلدًا من هاتفك، فيُقرأ كل ما فيه من كتب، وما في مجلداته الداخلية.",
                        fontSize = 13.sp,
                        color = Soft,
                    )
                }
            }
            return@Column
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 28.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            folders.forEach { folder ->
                val root = buildTree(books.filter { it.folderId == folder.id })
                val key = folder.id
                item(key = key) {
                    FolderRow(
                        name = folder.name,
                        depth = 0,
                        expanded = key in open,
                        onToggle = { open = if (key in open) open - key else open + key },
                        onLongPress = { asking = folder },
                    )
                }
                if (key in open) {
                    treeRows(root, 1, open).forEach { row ->
                        item(key = row.key) {
                            when (row) {
                                is Row.Dir -> FolderRow(
                                    name = row.name,
                                    depth = row.depth,
                                    expanded = row.path in open,
                                    onToggle = {
                                        open = if (row.path in open) open - row.path else open + row.path
                                    },
                                    onLongPress = null,
                                )
                                is Row.File -> BookRow(
                                    book = row.book,
                                    depth = row.depth,
                                    onOpen = { onOpen(row.book.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    asking?.let { folder ->
        AlertDialog(
            onDismissRequest = { asking = null },
            containerColor = Cream,
            title = { Text(folder.name, color = Charcoal) },
            text = { Text("تقرأ المجلد من جديد وتضيف ما استُجدّ فيه.", color = Charcoal, fontSize = 14.sp) },
            confirmButton = {
                TextButton(onClick = {
                    asking = null
                    scope.launch {
                        message = "يقرأ المجلد…"
                        message = library.rescanFolder(folder).fold(
                            onSuccess = { scan -> scanSentence(scan.folder.name, scan.added, scan.skipped) },
                            onFailure = { "تعذّرت قراءة هذا المجلد." },
                        )
                    }
                }) { Text("تحديث", color = Accent) }
            },
            dismissButton = {
                TextButton(onClick = {
                    asking = null
                    scope.launch {
                        library.forgetFolder(folder)
                        message = "أُزيل «${folder.name}» من القائمة، وبقيت كتبه في المكتبة."
                    }
                }) { Text("إزالة", color = Charcoal) }
            },
        )
    }
}

private fun scanSentence(name: String, added: Int, skipped: Int): String = when {
    added == 0 && skipped == 0 -> "لم يُعثر على كتب في «$name»."
    added == 0 -> "لا جديد في «$name»."
    added == 1 -> "أُضيف كتاب واحد من «$name»."
    else -> "أُضيف $added كتابًا من «$name»."
}

@Composable
private fun FolderRow(
    name: String,
    depth: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    onLongPress: (() -> Unit)?,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = (depth * 16).dp, top = 2.dp, bottom = 2.dp)
            .background(Panel, RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onToggle, onLongClick = { onLongPress?.invoke() })
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (expanded) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowLeft,
            contentDescription = null,
            tint = Soft,
            modifier = Modifier.width(18.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            name,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            color = Charcoal,
            modifier = Modifier.weight(1f),
        )
        Icon(
            Icons.Outlined.FolderOpen,
            contentDescription = null,
            tint = Accent,
            modifier = Modifier.width(20.dp),
        )
    }
}

@Composable
private fun BookRow(book: Book, depth: Int, onOpen: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = (depth * 16).dp, top = 1.dp, bottom = 1.dp)
            .clickable(onClick = onOpen)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            book.title,
            fontSize = 15.sp,
            color = Charcoal,
            modifier = Modifier.weight(1f),
        )
        if (book.author.isNotBlank()) {
            Text(book.author, fontSize = 12.sp, color = Soft)
        }
    }
}

// ---- the tree, built from where each book sat inside the folder he added ----

private class Node(val name: String, val path: String) {
    val dirs = LinkedHashMap<String, Node>()
    val books = ArrayList<Book>()
}

private fun buildTree(books: List<Book>): Node {
    val root = Node("", "")
    for (book in books) {
        val path = book.relativePath ?: book.title
        val parts = path.split('/').filter { it.isNotBlank() }
        val dirs = parts.dropLast(1)
        var node = root
        var prefix = ""
        for (part in dirs) {
            prefix = if (prefix.isEmpty()) part else "$prefix/$part"
            node = node.dirs.getOrPut(part) { Node(part, prefix) }
        }
        node.books += book
    }
    return root
}

private sealed class Row(val key: String) {
    class Dir(val name: String, val path: String, val depth: Int) : Row("d:$path")
    class File(val book: Book, val depth: Int) : Row("f:${book.id}")
}

private fun treeRows(root: Node, depth: Int, open: Set<String>): List<Row> {
    val out = ArrayList<Row>()
    fun walk(node: Node, level: Int) {
        node.dirs.values.forEach { dir ->
            out += Row.Dir(dir.name, dir.path, level)
            if (dir.path in open) walk(dir, level + 1)
        }
        node.books.forEach { out += Row.File(it, level) }
    }
    walk(root, depth)
    return out
}

/**
 * «البحث عن ملفات»: the one row he taps to have his folders and the phone looked through, with the
 * reach, the progress and the stop on its own screen.
 */
@Composable
private fun ScanRow(onTap: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .background(CreamDeep, RoundedCornerShape(14.dp))
            .clickable { onTap() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(
            "البحث عن ملفات",
            fontSize = 15.sp,
            color = Charcoal,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            "يقرأ مجلداتك وملفات الجهاز، ويضيف ما يجده، ويحدّث ما أضفته من قبل.",
            fontSize = 11.sp,
            color = Soft,
        )
    }
}
