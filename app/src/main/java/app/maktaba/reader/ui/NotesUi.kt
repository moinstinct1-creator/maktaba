package app.maktaba.reader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.maktaba.reader.data.Library
import app.maktaba.reader.data.MarkIntensity
import app.maktaba.reader.data.Note
import app.maktaba.reader.pdf.inkColoursFor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The colour a note takes when he has not picked one: the first of the colours he kept. */
private const val FALLBACK_COLOUR = 0xFFE8B84B.toInt()

/** A note being written: the passage it will sit on, and what he has typed so far. */
data class Composing(
    /** The note he is changing, or null when it is a new one. */
    val id: String?,
    val quote: String,
    /** Where the passage is, as the reader itself names the place. */
    val anchor: String,
    val place: String,
    val text: String,
    val colour: Int,
)

/**
 * His notes on one book: what he marked, what he wrote, and the copy he keeps. The screen owns the
 * drawing — a note is drawn by the reader's own decorations — so this holds only what is stored.
 */
class NotesState(
    private val library: Library,
    private val bookId: String,
    private val scope: CoroutineScope,
    private val prefs: ReaderPrefs,
) {
    /**
     * The colours he kept for notes: his own sets, the same ones the pen and the highlighter offer,
     * narrowed to the sets he left ticked. One list of his colours in the app, not a second copy.
     */
    val colours: List<Int> get() = inkColoursFor(prefs.noteSets)

    private val defaultColour: Int get() = colours.firstOrNull() ?: FALLBACK_COLOUR

    var notes by mutableStateOf<List<Note>>(emptyList())
        private set
    var composing by mutableStateOf<Composing?>(null)
    var opened by mutableStateOf<Note?>(null)
    var sheetOpen by mutableStateOf(false)
    var exportNote by mutableStateOf<String?>(null)

    /** The strength a new mark takes: the reader's own «شدة التظليل» setting. */
    val intensity: Int get() = prefs.highlightAlpha

    fun load() {
        scope.launch { notes = library.notesFor(bookId) }
    }

    /** «تظليل»: the passage kept with nothing written about it. */
    fun highlight(anchor: String, quote: String, place: String) =
        save(Composing(null, quote, anchor, place, "", defaultColour))

    fun startNote(anchor: String, quote: String, place: String) {
        composing = Composing(null, quote, anchor, place, "", defaultColour)
    }

    fun edit(note: Note) {
        opened = null
        composing = Composing(note.id, note.quote, note.cfi, note.place, note.note, note.colour)
    }

    /** Keeps what he typed: a new note, or the note he was changing. */
    fun save(draft: Composing, text: String = draft.text, colour: Int = draft.colour) {
        composing = null
        scope.launch {
            // The row is asked of the library when the list in hand does not hold it: a list one
            // step behind would make a second note of the one he is changing.
            val existing = draft.id?.let { id ->
                notes.firstOrNull { it.id == id } ?: library.noteById(id)
            }
            val note = existing?.copy(note = text.trim(), colour = colour)
                ?: Note(
                    id = java.util.UUID.randomUUID().toString(),
                    bookId = bookId,
                    cfi = draft.anchor,
                    place = draft.place,
                    quote = draft.quote,
                    note = text.trim(),
                    colour = colour,
                    createdAt = System.currentTimeMillis(),
                )
            library.putNote(note)
            notes = library.notesFor(bookId)
        }
    }

    /**
     * «حذف»: a note leaves the list. A page that keeps the deleted note in hand, so «تراجع» can
     * bring it back, sets [deleter] and does the deleting itself; a book sets nothing and the note is
     * deleted here, exactly as before.
     */
    var deleter: ((Note) -> Unit)? = null

    /** A page that keeps what it deleted takes the hook with it when it goes. */
    fun releaseDeleter() {
        deleter = null
    }

    fun remove(note: Note) {
        opened = null
        val kept = deleter
        if (kept != null) {
            kept(note)
            return
        }
        scope.launch {
            library.deleteNote(note.id)
            notes = library.notesFor(bookId)
        }
    }

    /**
     * «شدة التظليل» for this mark alone, kept with the mark's own place record: one highlight can
     * be faint while another is firm, and the reader's setting stays the one new marks take.
     */
    fun setIntensity(note: Note, alpha: Int) {
        val updated = note.copy(cfi = MarkIntensity.with(note.cfi, alpha))
        // A dialog that is already showing this note follows it; one that is not stays shut, so a
        // slider moved on the page never opens a dialog of its own.
        if (opened?.id == note.id) opened = updated
        scope.launch {
            library.putNote(updated)
            notes = library.notesFor(bookId)
        }
    }

    /** The copy he keeps: the one thing that outlives the app. */
    fun export() {
        val kept = notes
        scope.launch {
            val found = library.book(bookId) ?: return@launch
            exportNote = library.exportNotes(found, kept).fold(
                onSuccess = { "صُدِّرت الملاحظات إلى التنزيلات." },
                onFailure = { "تعذّر التصدير: " + (it.message ?: "سبب غير معروف") },
            )
        }
    }
}

/** «تظليل» and «ملاحظة», over the page, the moment he selects a passage. */
@Composable
fun SelectionActions(
    onHighlight: () -> Unit,
    onNote: () -> Unit,
    onMeaning: () -> Unit,
    /**
     * «نسخ»: the words he selected, put on the clipboard. A page of a document has no selection of
     * its own to copy from, so it brings its own; a book keeps the copy its reader already gives,
     * and passes nothing here, which is why the button is only drawn when there is something to do.
     */
    onCopy: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
        shadowElevation = 3.dp,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier,
    ) {
        Row(
            Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onCopy != null) {
                val copy = onCopy
                TextButton(onClick = copy) {
                    Text("نسخ", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
            }
            TextButton(onClick = onMeaning) {
                Text("معنى", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = onHighlight) {
                Text("تظليل", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = onNote) {
                Text("ملاحظة", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Every note in the book, with the way back to the words it was made on. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotesSheet(
    state: NotesState,
    onJump: (Note) -> Unit,
    onExport: () -> Unit,
    onClose: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        // The last note in the list, and the export line under it, stay clear of the gesture strip.
        Column(
            Modifier
                .windowInsetsPadding(
                    WindowInsets.navigationBarsIgnoringVisibility.only(WindowInsetsSides.Bottom),
                )
                .padding(top = 18.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "الملاحظات",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                if (state.notes.isNotEmpty()) {
                    Text(
                        "  " + arabicCount(state.notes.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (state.notes.isNotEmpty()) {
                    TextButton(onClick = onExport) {
                        Text("تصدير", color = MaterialTheme.colorScheme.primary)
                    }
                }
                TextButton(onClick = onClose) { Text("إغلاق") }
            }
            state.exportNote?.let { line ->
                Text(
                    line,
                    Modifier.padding(horizontal = 18.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.notes.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "لا ملاحظات في هذا الكتاب بعد",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(state.notes) { note ->
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(
                                Modifier
                                    .weight(1f)
                                    .clickable { onJump(note) }
                                    .padding(vertical = 10.dp),
                            ) {
                                if (note.place.isNotBlank()) {
                                    Text(
                                        note.place,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    note.quote,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (note.note.isNotBlank()) {
                                    Text(
                                        note.note,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            IconButton(onClick = { state.edit(note) }) {
                                Icon(Icons.Filled.Edit, contentDescription = "تعديل")
                            }
                            IconButton(onClick = { state.remove(note) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "حذف")
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Writing a note, or changing one: the passage above, his words below, and its colour. */
@Composable
fun ComposeNoteDialog(state: NotesState, draft: Composing, onClose: () -> Unit) {
    var text by remember(draft) { mutableStateOf(draft.text) }
    var colour by remember(draft) { mutableStateOf(draft.colour) }
    Dialog(onDismissRequest = onClose) {
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    if (draft.id == null) "ملاحظة" else "تعديل الملاحظة",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "«" + draft.quote + "»",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth().height(120.dp),
                    placeholder = { Text("اكتب ملاحظتك") },
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // A note made in a colour he has since hidden keeps it, so editing never
                    // silently repaints it; it sits first, where he can see it.
                    val offered = state.colours.let {
                        if (colour in it || it.isEmpty()) it else listOf(colour) + it
                    }
                    offered.forEach { value ->
                        Box(
                            Modifier
                                .padding(end = 8.dp)
                                .size(28.dp)
                                .background(Color(value), CircleShape)
                                .border(
                                    if (value == colour) 2.dp else 1.dp,
                                    if (value == colour) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.outline,
                                    CircleShape,
                                )
                                .clickable { colour = value },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onClose) { Text("إلغاء") }
                    TextButton(onClick = {
                        state.save(draft, text, colour)
                        onClose()
                    }) {
                        Text("حفظ", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/** The note that sits on a marked passage he tapped. */
@Composable
fun OpenedNoteDialog(state: NotesState, note: Note, onClose: () -> Unit) {
    // «شدة التظليل»: the mark's own strength when he gave it one, and the reader's setting when it
    // has none — the same rule the page draws by, so the slider starts where the mark stands.
    var strength by remember(note.id, note.cfi) {
        mutableStateOf(MarkIntensity.of(note.cfi).let { if (it > 0) it else state.intensity })
    }
    Dialog(onDismissRequest = onClose) {
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(16.dp)) {
                if (note.place.isNotBlank()) {
                    Text(
                        note.place,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                }
                Text("«" + note.quote + "»", style = MaterialTheme.typography.bodyMedium)
                if (note.note.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        note.note,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.height(10.dp))
                // One mark, one number: the wash under this highlight and no other.
                Row(
                    Modifier.width(280.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "شدة التظليل",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text("أخفّ", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Slider(
                        value = strength.toFloat(),
                        onValueChange = { strength = it.toInt() },
                        onValueChangeFinished = { state.setIntensity(note, strength) },
                        valueRange = HIGHLIGHT_ALPHA_MIN.toFloat()..HIGHLIGHT_ALPHA_MAX.toFloat(),
                        modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                    )
                    Text("أقوى", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { state.remove(note); onClose() }) { Text("حذف") }
                    TextButton(onClick = { state.edit(note); onClose() }) { Text("تعديل") }
                    TextButton(onClick = onClose) { Text("إغلاق") }
                }
            }
        }
    }
}

/** A number in the digits he reads. */
private fun arabicCount(value: Int): String {
    val digits = "٠١٢٣٤٥٦٧٨٩"
    return value.toString().map { digits[it - '0'] }.joinToString("")
}
