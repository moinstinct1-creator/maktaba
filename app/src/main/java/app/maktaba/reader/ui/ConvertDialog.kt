package app.maktaba.reader.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.maktaba.reader.convert.DocxToEpub
import app.maktaba.reader.convert.DocxToPdf
import app.maktaba.reader.convert.EpubToDocx
import app.maktaba.reader.convert.EpubToCbz
import app.maktaba.reader.convert.EpubToFb2
import app.maktaba.reader.convert.EpubToOdt
import app.maktaba.reader.convert.EpubToPdf
import app.maktaba.reader.convert.OdtToEpub
import app.maktaba.reader.convert.PdfToDocx
import app.maktaba.reader.convert.PdfToEpub
import app.maktaba.reader.convert.PdfLook
import app.maktaba.reader.data.Book
import app.maktaba.reader.data.Fonts
import app.maktaba.reader.data.Library
import app.maktaba.reader.data.isArabicScript
import app.maktaba.reader.readium.GARAMOND
import app.maktaba.reader.readium.INTER_LATIN
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import java.io.File
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * «تحويل إلى PDF»: he chooses the look first, because a PDF cannot be edited afterwards. Every
 * control here is one the writer honours; nothing is shown that does nothing.
 */
@Composable
fun ConvertDialog(
    library: Library,
    book: Book,
    onDismiss: () -> Unit,
    // «تحويل إلى PDF» من قائمة الكتاب يفتح النافذة على الوجهة التي طلبها، لا على أول وجهة فيها.
    startDirection: String? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fonts = remember { Fonts(context) }
    val imported by produceState(emptyList<String>()) {
        value = runCatching { fonts.list().map { it.name } }.getOrDefault(emptyList())
    }
    val system by produceState(emptyList<String>()) {
        value = runCatching { fonts.systemFamilies() }.getOrDefault(emptyList())
    }

    // Only the directions this file can take. Nothing is shown greyed out: what does not apply to
    // this file is simply not there.
    val directions = when (book.format.uppercase()) {
        "PDF" -> listOf("epub" to "إلى EPUB", "docx" to "إلى DOCX")
        // A Word document becomes a PDF inside the library: the look is chosen here, and the page
        // he is shown is the writer's own first page.
        "DOCX" -> listOf("epub" to "إلى EPUB", "pdf" to "إلى PDF")
        else -> listOf(
            "pdf" to "إلى PDF",
            "docx" to "إلى DOCX",
            "fb2" to "إلى FB2",
            "cbz" to "إلى CBZ",
            "odt" to "إلى ODT",
        )
    }
    var direction by remember(book.id) {
        mutableStateOf(startDirection ?: directions.firstOrNull()?.first ?: "pdf")
    }

    // A Word document was converted at A4 before this window existed, so that is where it opens.
    var look by remember {
        mutableStateOf(PdfLook(page = if (book.format.uppercase() == "DOCX") "a4" else "a5"))
    }
    var busy by remember { mutableStateOf(false) }
    // What the file will look like, built before anything is written. A PDF or a DOCX carries his
    // look, so the page he is shown is the writer's own first page; a DOCX turned into an EPUB
    // carries only the text, so he is shown the text as it will be laid out.
    var previewPage by remember { mutableStateOf<Bitmap?>(null) }
    // The page can be brought closer inside the preview: a line of ten points cannot be judged on
    // a thumbnail, and the whole point of the preview is to judge it.
    var previewZoom by remember { mutableFloatStateOf(1f) }
    var previewPan by remember { mutableStateOf(Offset.Zero) }
    var previewText by remember { mutableStateOf<String?>(null) }
    var previewing by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    // A Word document converted to PDF lands in the library, not in the downloads: the sentence at
    // the end has to say which of the two happened.
    var addedTitle by remember { mutableStateOf<String?>(null) }
    // A Word document longer than the writer takes is converted up to the ceiling, and says so:
    // silence would read as «the whole file went through».
    var cutAt by remember { mutableStateOf<Int?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    // What the book gave the writer to break pages on, so a book with no titles at all can say so.
    var noTitles by remember(book.id) { mutableStateOf(false) }

    val faces = listOf("amiri" to "أميري", "serif" to "نسخي", "sans" to "بلا زخرفة") +
        listOf("garamond" to GARAMOND, "inter" to INTER_LATIN) +
        imported.map { "own:$it" to it } +
        system.map { "sys:$it" to it }

    LaunchedEffect(previewPage) {
        previewZoom = 1f
        previewPan = Offset.Zero
    }

    LaunchedEffect(direction, look, book.id) {
        previewPage = null
        previewText = null
        previewing = true
        // Only a direction that is built from something we can show here gets a preview. The rest
        // say so plainly rather than showing a page that is not the one they will get.
        if (direction in setOf("fb2", "cbz", "odt") || book.format.uppercase() == "PDF") {
            previewing = false
            return@LaunchedEffect
        }
        // A slider sends a change with every finger movement, and every change used to start a
        // whole page build. The build waits for the finger to rest, so one look makes one preview.
        delay(320)
        // A book the library turned into an EPUB has no Word document in hand any more: the file it
        // holds is the built book. Converting it again needs the document he brought.
        if (direction == "epub" && !library.hasSource(book)) {
            note = "هذا الكتاب صار EPUB بالفعل، ولا نسخة Word له على الهاتف."
            previewing = false
            return@LaunchedEffect
        }
        val built = try {
            withContext(Dispatchers.IO) {
            runCatching {
                if (direction == "epub") {
                    val source = library.sourceFile(book) ?: return@runCatching null
                    DocxToEpub.toEpubBytes(source.readBytes(), book.title)
                        .getOrNull()?.let { firstChapter(it) }
                } else if (book.format.uppercase() == "DOCX") {
                    // The Word document is built by its own writer, and that writer is asked for
                    // its first page: the same code that will print the book, stopped after one.
                    val source = library.sourceFile(book) ?: return@runCatching null
                    DocxToPdf.preview(context, source.readBytes(), book.title, look)
                } else {
                    EpubToPdf.preview(context, library.bookFile(book), look)
                }
            }.getOrNull()
            }
        } catch (failure: Throwable) {
            // A preview that cannot be built is a sentence, never a dead app.
            null
        }
        if (direction == "epub") previewText = built as? String else previewPage = built as? Bitmap
        previewing = false
    }

    Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
        androidx.compose.material3.Surface(shape = MaterialTheme.shapes.large) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Text(
                    "تحويل الكتاب",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Charcoal,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    if (direction == "epub") {
                        "يُبنى الملف على شكل الكتاب، والخط والحجم يختارهما القارئ."
                    } else {
                        "يُحفظ الملف في التنزيلات. اختر الشكل قبل التحويل، فملف PDF لا يُعدَّل بعده."
                    },
                    fontSize = 12.sp,
                    color = Soft,
                )
                Spacer(Modifier.height(10.dp))
                if (directions.size > 1) {
                    ChoiceField("الصيغة الناتجة", directions, direction, columns = 2) {
                        direction = it
                    }
                }
                // What stays and what goes, before anything is written: he asked for the whole
                // picture, not only the bill.
                // One text per direction, and the same text is used before the conversion and
                // after it: a warning that says one thing before and another after is worse than
                // none, because it teaches him not to trust either.
                val (keeps, loses) = when (direction) {
                    "fb2" -> EpubToFb2.KEEPS to EpubToFb2.LOSS
                    "cbz" -> EpubToCbz.KEEPS to EpubToCbz.LOSS
                    "odt" -> EpubToOdt.KEEPS to EpubToOdt.LOSS
                    "epub" -> if (book.format.uppercase() == "PDF") {
                        PdfToEpub.KEEPS to PdfToEpub.LOSS
                    } else {
                        DocxToEpub.KEEPS to DocxToEpub.LOSS
                    }
                    "docx" -> if (book.format.uppercase() == "PDF") {
                        PdfToDocx.KEEPS to PdfToDocx.LOSS
                    } else {
                        EpubToDocx.KEEPS to EpubToDocx.LOSS
                    }
                    else -> if (book.format.uppercase() == "DOCX") {
                        DocxToEpub.KEEPS to DocxToEpub.LOSS
                    } else {
                        EpubToPdf.KEEPS to EpubToPdf.LOSS
                    }
                }
                val limit = when (direction) {
                    "fb2" -> EpubToFb2.LIMIT
                    "cbz" -> EpubToCbz.LIMIT
                    "odt" -> EpubToOdt.LIMIT
                    "epub" -> if (book.format.uppercase() == "PDF") PdfToEpub.LIMIT else DocxToEpub.LIMIT
                    "docx" -> if (book.format.uppercase() == "PDF") PdfToDocx.LIMIT else EpubToDocx.LIMIT
                    else -> if (book.format.uppercase() == "DOCX") DocxToEpub.LIMIT else EpubToPdf.LIMIT
                }
                Text(keeps, fontSize = 11.sp, color = Charcoal)
                if (loses.isNotEmpty()) Text(loses, fontSize = 11.sp, color = Soft)
                if (limit.isNotEmpty()) Text(limit, fontSize = 11.sp, color = Soft)
                Spacer(Modifier.height(6.dp))

                if (direction != "epub") {
                ChoiceField("الخط", faces, look.font, columns = 2) { look = look.copy(font = it) }

                Text("حجم الخط", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    colors = maktabaSliderColors(),
                    value = look.sizePt,
                    onValueChange = { look = look.copy(sizePt = it) },
                    valueRange = 10f..24f,
                )

                Text("سمك الخط", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    colors = maktabaSliderColors(),
                    value = look.weight,
                    onValueChange = { look = look.copy(weight = it) },
                    valueRange = 0.6f..2f,
                )

                ChoiceField(
                    "نمط الخط",
                    listOf("regular" to "عادي", "bold" to "عريض", "italic" to "مائل", "both" to "عريض مائل"),
                    when {
                        look.bold && look.italic -> "both"
                        look.bold -> "bold"
                        look.italic -> "italic"
                        else -> "regular"
                    },
                    columns = 2,
                ) { value ->
                    look = look.copy(
                        bold = value == "bold" || value == "both",
                        italic = value == "italic" || value == "both",
                    )
                }

                Text("الهوامش", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    colors = maktabaSliderColors(),
                    value = look.marginPt,
                    onValueChange = { look = look.copy(marginPt = it) },
                    valueRange = 24f..96f,
                )

                Text("تباعد الأسطر", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    colors = maktabaSliderColors(),
                    value = look.lineSpacing,
                    onValueChange = { look = look.copy(lineSpacing = it) },
                    valueRange = 1.2f..2.4f,
                )

                ChoiceField(
                    "المحاذاة",
                    listOf("justify" to "ضبط", "start" to "بداية", "center" to "وسط"),
                    look.align,
                ) { look = look.copy(align = it) }

                ChoiceField(
                    "حجم الصفحة",
                    listOf("a5" to "A5", "a4" to "A4"),
                    look.page,
                    columns = 2,
                ) { look = look.copy(page = it) }
                }

                Spacer(Modifier.height(10.dp))
                Text("معاينة", fontSize = 14.sp, color = Charcoal)
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 300.dp)
                        .background(Cream, RoundedCornerShape(10.dp))
                        .border(1.dp, Border, RoundedCornerShape(10.dp))
                        .padding(8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val page = previewPage
                    val text = previewText
                    when {
                        previewing -> Text("تُبنى المعاينة…", fontSize = 12.sp, color = Soft)
                        page != null -> Image(
                            bitmap = page.asImageBitmap(),
                            contentDescription = "معاينة الصفحة الأولى",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer(
                                    scaleX = previewZoom,
                                    scaleY = previewZoom,
                                    translationX = previewPan.x,
                                    translationY = previewPan.y,
                                )
                                .pointerInput(page) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        val next = (previewZoom * zoom).coerceIn(1f, 6f)
                                        previewZoom = next
                                        previewPan = if (next <= 1.01f) {
                                            Offset.Zero
                                        } else {
                                            previewPan + pan
                                        }
                                    }
                                }
                                .pointerInput(page) {
                                    detectTapGestures(
                                        onDoubleTap = {
                                            if (previewZoom > 1.05f) {
                                                previewZoom = 1f
                                                previewPan = Offset.Zero
                                            } else {
                                                previewZoom = 2.5f
                                            }
                                        },
                                    )
                                },
                        )
                        text != null -> Text(
                            text,
                            fontSize = 13.sp,
                            color = Charcoal,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        else -> Text("لا معاينة لهذا الملف.", fontSize = 12.sp, color = Soft)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        direction == "epub" ->
                            "هكذا سيُقرأ النص بعد التحويل. الشكل والخط يختارهما القارئ بعد ذلك."
                        previewPage != null ->
                            "هذه الصفحة الأولى كما ستخرج بالضبط. قرّبها بإصبعين أو بضغطة مزدوجة لتحكم على الخط. لم يُكتب شيء بعد."
                        else -> "هذه الصفحة الأولى كما ستخرج بالضبط. لم يُكتب شيء بعد."
                    },
                    fontSize = 11.sp,
                    color = Soft,
                )

                Spacer(Modifier.height(12.dp))
                note?.let {
                    Text(it, fontSize = 12.sp, color = if (it.startsWith("تعذّر")) Accent else Charcoal)
                    Spacer(Modifier.height(8.dp))
                }

                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (busy) "الكتاب يُحوَّل… ${(progress * 100).toInt()}٪" else "تحويل",
                        fontSize = 14.sp,
                        color = Cream,
                        modifier = Modifier
                            .background(
                                if (busy) Soft else Accent,
                                RoundedCornerShape(12.dp),
                            )
                            .clickable(enabled = !busy) {
                                busy = true
                                progress = 0f
                                note = null
                                addedTitle = null
                                cutAt = null
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        when (direction) {
                                            "odt" -> EpubToOdt.convert(library.bookFile(book), book.title)
                                                .mapCatching { bytes ->
                                                    save(context, bytes, name(book.title, "odt"), "application/vnd.oasis.opendocument.text")
                                                }
                                            "fb2" -> EpubToFb2.convert(library.bookFile(book), book.title)
                                                .mapCatching { text ->
                                                    save(context, text.toByteArray(Charsets.UTF_8), name(book.title, "fb2"), "application/fb2")
                                                }
                                            "cbz" -> EpubToCbz.convert(library.bookFile(book), book.title)
                                                .mapCatching { bytes ->
                                                    save(context, bytes, name(book.title, "cbz"), "application/vnd.comicbook+zip")
                                                }
                                            "epub" -> if (book.format.uppercase() == "PDF") {
                                                PdfToEpub.convert(library.bookFile(book), book.title) { progress = it }
                                                    .mapCatching { out ->
                                                        save(
                                                            context,
                                                            out.bytes,
                                                            name(book.title, "epub"),
                                                            "application/epub+zip",
                                                        )
                                                    }
                                            } else {
                                                when (val source = library.sourceFile(book)) {
                                                    null -> Result.failure(
                                                        DocxToEpub.Refusal(
                                                            "هذا الكتاب صار EPUB بالفعل، ولا نسخة Word له على الهاتف.",
                                                        ),
                                                    )
                                                    else -> DocxToEpub.convert(context, source, book.title) {
                                                        progress = it
                                                    }
                                                }
                                            }
                                            "docx" -> if (book.format.uppercase() == "PDF") {
                                                PdfToDocx.convert(
                                                    context, library.bookFile(book), book.title, look,
                                                ) { progress = it }
                                            } else {
                                                EpubToDocx.convert(
                                                    context, library.bookFile(book), book.title, look,
                                                ) { progress = it }
                                            }
                                            else -> if (book.format.uppercase() == "DOCX") {
                                                // The Word document becomes a book in the library,
                                                // the same copy the menu used to make, now with the
                                                // look he chose and the page he was shown.
                                                val added = library.docxToPdf(
                                                    book,
                                                    look,
                                                    { progress = it },
                                                ) { pages, truncated ->
                                                    if (truncated) cutAt = pages
                                                }
                                                addedTitle = added.getOrNull()?.title
                                                added.map { }
                                            } else EpubToPdf.convert(
                                                context, library.bookFile(book), book.title, look,
                                                onProgress = { progress = it },
                                                onCounts = { counts ->
                                                    noTitles = counts.headings == 0 && counts.bold == 0
                                                },
                                            )
                                        }
                                    }
                                    busy = false
                                    note = result.fold(
                                        onSuccess = {
                                            val added = addedTitle
                                            if (added != null) {
                                                val cut = cutAt
                                                "أُضيفت «" + added + "» إلى المكتبة، نسخةً في PDF." +
                                                    if (cut != null) {
                                                        " والمستند أطول من $cut صفحة، " +
                                                            "فحُوِّل أوله فقط، والباقي لم يُحوَّل."
                                                    } else {
                                                        ""
                                                    }
                                            } else "حُوِّل الكتابُ، وملفُّه في التنزيلات. " + loses +
                                                if (noTitles) {
                                                    " ولا عنوان ولا فقرة غليظة في هذا الكتاب، " +
                                                        "فالصفحات لا تنكسر عند بداية باب."
                                                } else {
                                                    ""
                                                }
                                        },
                                        onFailure = { "تعذّر التحويل: ${it.message ?: "سبب غير معروف"}" },
                                    )
                                }
                            }
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        "رجوع",
                        fontSize = 14.sp,
                        color = Accent,
                        modifier = Modifier
                            .clickable(enabled = !busy) { onDismiss() }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

/** The opening of the first chapter of a built EPUB, as plain words, for the preview. */
private fun firstChapter(epub: ByteArray): String? = runCatching {
    java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(epub)).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            if (entry.name.endsWith(".xhtml") && entry.name.contains("/text/")) {
                val html = zip.readBytes().toString(Charsets.UTF_8)
                val body = html.substringAfter("<body", "").substringAfter(">", "")
                return body
                    .replace(Regex("(?is)<[^>]*>"), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                    .take(700)
            }
        }
    }
    null
}.getOrNull()

/** The name a converted file takes in التنزيلات. */
private fun name(title: String, extension: String): String {
    val clean = title.trim().ifEmpty { "كتاب" }.replace(Regex("[/\\\\:*?\"<>|]"), " ")
    return clean.take(60) + "." + extension
}

/** Bytes into التنزيلات, the way the PDF and the Word file land there. */
private fun save(
    context: android.content.Context,
    bytes: ByteArray,
    fileName: String,
    mime: String,
): android.net.Uri {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(android.provider.MediaStore.Downloads.MIME_TYPE, mime)
            put(android.provider.MediaStore.Downloads.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
            put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("تعذّر إنشاء الملف في التنزيلات")
        resolver.openOutputStream(uri)?.use { it.write(bytes) }
            ?: error("تعذّر الكتابة في التنزيلات")
        values.clear()
        values.put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return uri
    }
    val dir = File(
        context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
        "",
    )
    dir.mkdirs()
    val out = File(dir, fileName)
    out.writeBytes(bytes)
    return android.net.Uri.fromFile(out)
}
