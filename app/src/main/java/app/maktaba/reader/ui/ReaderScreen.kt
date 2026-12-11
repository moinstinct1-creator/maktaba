package app.maktaba.reader.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.view.WindowManager
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebViewAssetLoader
import app.maktaba.reader.data.Library
import app.maktaba.reader.data.Note
import app.maktaba.reader.reader.BookAssetHandler
import app.maktaba.reader.reader.MaktabaAssetsPathHandler
import app.maktaba.reader.reader.PluginAssetHandler
import app.maktaba.reader.reader.PluginStore
import app.maktaba.reader.reader.ReaderBridge
import app.maktaba.reader.reader.ReaderWebView
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private const val BASE_URL = "https://appassets.androidplatform.net"

@Composable
fun ReaderScreen(
    bookId: String,
    library: Library,
    prefs: ReaderPrefs,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val session = remember(bookId) { ReaderSession(library, bookId, prefs, scope) }

    LaunchedEffect(bookId) {
        session.load()
        session.watchOpen()
    }

    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val assetLoader = remember {
        WebViewAssetLoader.Builder()
            .setDomain("appassets.androidplatform.net")
            .addPathHandler("/assets/", MaktabaAssetsPathHandler(context))
            .addPathHandler("/books/", BookAssetHandler(context))
            .addPathHandler("/plugins/", PluginAssetHandler(context))
            .build()
    }

    Box(Modifier.fillMaxSize().background(Paper)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val web = ReaderWebView(ctx)
                web.settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    allowFileAccess = false
                    allowContentAccess = false
                    setSupportZoom(false)
                    builtInZoomControls = false
                    displayZoomControls = false
                    mediaPlaybackRequiresUserGesture = true
                    textZoom = 100
                    // The reader's own files come from the app's assets, and a WebView that keeps
                    // an old copy of them can run last version's page inside this version's app.
                    cacheMode = WebSettings.LOAD_NO_CACHE
                }
                web.clearCache(true)
                // Algorithmic darkening rewrites the page's colours behind the
                // app's back, and light text on a light background is exactly
                // what it can produce. The reader draws its own themes.
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        web.settings.isAlgorithmicDarkeningAllowed = false
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        @Suppress("DEPRECATION")
                        web.settings.forceDark = WebSettings.FORCE_DARK_OFF
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) web.setForceDarkAllowed(false)
                } catch (e: Exception) {
                    // an older WebView without these switches
                }
                web.setBackgroundColor(0xFFFBF7EE.toInt())
                web.addJavascriptInterface(ReaderBridge(PluginStore(ctx), session.events), "Android")
                web.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: WebResourceRequest,
                    ): WebResourceResponse? = assetLoader.shouldInterceptRequest(request.url)

                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest,
                    ): Boolean = true

                    override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                        session.onPageStarted(url)
                    }

                    override fun onPageFinished(view: WebView, url: String) {
                        if (url.contains("assets/reader.html")) session.onPageFinished()
                    }

                    override fun onReceivedError(
                        view: WebView,
                        request: WebResourceRequest,
                        error: WebResourceError,
                    ) {
                        if (request.isForMainFrame) {
                            session.onLoadError(error.description?.toString() ?: "unknown")
                        }
                    }
                }
                web.webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                        val line = "${message.messageLevel()} ${message.message()} (${message.lineNumber()})"
                        session.onConsole(line)
                        return true
                    }
                }
                web.onTapZone = { zone ->
                    if (zone == 1) session.bars = !session.bars
                    else session.js("Reader.tap($zone)")
                }
                web.onSwipe = { direction -> session.js("Reader.swipe($direction)") }
                web.onSelectionAction = { note -> session.askSelection(note) }
                session.webView = web
                session.onPageCreated()
                session.applyRenderMode()
                web.loadUrl("$BASE_URL/assets/reader.html")
                web
            },
            onRelease = { web ->
                try {
                    web.loadUrl("about:blank")
                    web.destroy()
                } catch (e: Exception) {
                    // already gone
                }
                if (session.webView === web) session.webView = null
            },
        )

        if (!session.ready) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Leather)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        session.status,
                        color = Muted,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = session.bars,
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            TopBar(session, onClose)
        }

        AnimatedVisibility(
            visible = session.bars,
            // Clear of the system's own gesture strip: a swipe up from the bottom belongs to the
            // phone, and the progress bar must not be what that swipe lands on.
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding(),
        ) {
            BottomBar(session) { session.settingsOpen = true }
        }

        // What he selects is offered here, above the bars: keep it as a highlight, or write on it.
        session.selection?.let { picked ->
            Surface(
                color = Paper.copy(alpha = 0.98f),
                shadowElevation = 3.dp,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 92.dp, start = 12.dp, end = 12.dp),
            ) {
                Row(
                    Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { session.highlightSelection() }) {
                        Text("تظليل", color = Accent, fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = { session.noteSelection() }) {
                        Text("ملاحظة", color = Accent, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        session.hint?.let { line ->
            LaunchedEffect(line) {
                delay(4000)
                if (session.hint == line) session.hint = null
            }
            Surface(
                color = Ink,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 120.dp, start = 12.dp, end = 12.dp),
            ) {
                Text(
                    line,
                    Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    color = Paper,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        session.failure?.let { message ->
            Surface(
                color = Color(0xFF7A2E2E),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(16.dp)
                    .clip(RoundedCornerShape(10.dp)),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        message,
                        color = Color.White,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        session.diagnosticsText(),
                        color = Color(0xFFE8CFCF),
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = {
                            try {
                                val clipboard =
                                    context.getSystemService(ClipboardManager::class.java)
                                clipboard?.setPrimaryClip(
                                    ClipData.newPlainText("maktaba", session.diagnosticsText())
                                )
                            } catch (e: Exception) {
                                // nothing to do: the text is on screen anyway
                            }
                        }) { Text("انسخ التفاصيل", color = Color.White) }
                        TextButton(onClick = onClose) { Text("إغلاق", color = Color.White) }
                    }
                }
            }
        }
    }

    if (session.tocOpen) {
        TocSheet(session) { session.tocOpen = false }
    }
    if (session.settingsOpen) {
        SettingsSheet(session, prefs) { session.settingsOpen = false }
    }
    if (session.notesOpen) {
        NotesSheet(session) { session.notesOpen = false }
    }
    session.composing?.let { draft -> ComposeNoteDialog(session, draft) { session.composing = null } }
    session.opened?.let { note -> OpenedNoteDialog(session, note) { session.opened = null } }
    session.panel?.let { panel ->
        Dialog(onDismissRequest = { session.panel = null }) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Paper,
                modifier = Modifier.fillMaxWidth().height(420.dp),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        panel.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Ink,
                    )
                    Spacer(Modifier.height(8.dp))
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                setBackgroundColor(0x00FFFFFF)
                                loadDataWithBaseURL(
                                    "$BASE_URL/assets/",
                                    panel.html,
                                    "text/html",
                                    "utf-8",
                                    null,
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TopBar(session: ReaderSession, onClose: () -> Unit) {
    Surface(color = Paper.copy(alpha = 0.97f), shadowElevation = 2.dp) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع", tint = Ink)
            }
            Text(
                session.title,
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                color = Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(onClick = { session.notesOpen = true }) {
                Icon(Icons.Filled.Edit, contentDescription = "الملاحظات", tint = Ink)
            }
            IconButton(onClick = { session.tocOpen = true }) {
                Icon(Icons.Filled.List, contentDescription = "الفهرس", tint = Ink)
            }
        }
    }
}

@Composable
private fun BottomBar(session: ReaderSession, onSettings: () -> Unit) {
    Surface(color = Paper.copy(alpha = 0.97f), shadowElevation = 2.dp) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                // Pages of the section on screen. The engine's own "location"
                // numbers are 1024-character blocks, not pages.
                if (session.page in 1..session.total && session.total > 1)
                    "صفحة ${session.page} من ${session.total}" else "",
                style = MaterialTheme.typography.labelMedium,
                color = Muted,
            )
            IconButton(onClick = { session.turnPage(next = false) }) {
                Icon(Icons.Filled.ChevronLeft, contentDescription = "الصفحة السابقة", tint = Ink)
            }
            Spacer(Modifier.width(4.dp))
            Box(Modifier.weight(1f)) {
                ProgressBar(session.fraction, Modifier.fillMaxWidth())
            }
            Spacer(Modifier.width(12.dp))
            Text(
                "${(session.fraction * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = Muted,
            )
            IconButton(onClick = { session.turnPage(next = true) }) {
                Icon(Icons.Filled.ChevronRight, contentDescription = "الصفحة التالية", tint = Ink)
            }
            IconButton(onClick = onSettings) {
                Icon(Icons.Filled.Settings, contentDescription = "الإعدادات", tint = Ink)
            }
        }
    }
}

@Composable
private fun TocSheet(session: ReaderSession, onClose: () -> Unit) {
    Surface(
        color = Paper,
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(Modifier.padding(top = 18.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "الفهرس",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Ink,
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onClose) { Text("إغلاق") }
            }
            if (session.toc.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("لا فهرس في هذا الكتاب", color = Muted)
                }
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(session.toc) { entry ->
                        Text(
                            entry.label.ifBlank { "بلا عنوان" },
                            Modifier
                                .fillMaxWidth()
                                .clickable { session.goToHref(entry.href) }
                                .padding(
                                    start = 18.dp + (entry.depth * 14).dp,
                                    end = 18.dp,
                                    top = 12.dp,
                                    bottom = 12.dp,
                                ),
                            style = MaterialTheme.typography.bodyLarge,
                            color = Ink,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSheet(session: ReaderSession, prefs: ReaderPrefs, onClose: () -> Unit) {
    Surface(
        color = Paper,
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "إعدادات القراءة",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Ink,
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onClose) { Text("تم") }
            }

            // Always readable, even when the page itself is not: which way the book
            // document got into the frame, and what is on the current page.
            Text(
                "مسار الصفحة: ${session.framePath} · ${session.pageProbe}",
                style = MaterialTheme.typography.labelSmall,
                color = Muted,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            ChoiceRow(
                label = "وضع التصيير",
                options = listOf("hw" to "عادي", "sw" to "بديل"),
                selected = prefs.renderMode,
                onSelect = { prefs.chooseRenderMode(it); session.applyRenderMode() },
            )
            ChoiceRow(
                label = "الوضع",
                options = listOf("auto" to "تلقائي", "day" to "نهاري", "sepia" to "سيبيا", "night" to "ليلي", "custom" to "لوني"),
                selected = prefs.theme,
                onSelect = { prefs.chooseTheme(it); session.applyPrefs() },
            )
            ChoiceRow(
                label = "اتجاه التقليب",
                options = listOf("auto" to "تلقائي", "rtl" to "عربي", "ltr" to "إنجليزي"),
                selected = prefs.direction,
                onSelect = { prefs.chooseDirection(it); session.applyPrefs() },
            )
            ChoiceRow(
                label = "أنماط الكتاب",
                options = listOf("off" to "مقفول", "on" to "مفتوح"),
                selected = if (prefs.bookStyles) "on" else "off",
                onSelect = { prefs.chooseBookStyles(it == "on"); session.applyPrefs() },
            )

            Spacer(Modifier.height(10.dp))
            Text("حجم الخط: ${prefs.fontSize}", style = MaterialTheme.typography.labelMedium, color = Muted)
            Slider(
                colors = maktabaSliderColors(),
                value = prefs.fontSize.toFloat(),
                onValueChange = { prefs.chooseFontSize(it.roundToInt()) },
                onValueChangeFinished = { session.applyPrefs() },
                valueRange = 14f..34f,
                steps = 19,
            )
            Text(
                "المسافة بين السطور: ${"%.1f".format(prefs.lineHeight)}",
                style = MaterialTheme.typography.labelMedium,
                color = Muted,
            )
            Slider(
                colors = maktabaSliderColors(),
                value = prefs.lineHeight,
                onValueChange = { prefs.chooseLineHeight(it) },
                onValueChangeFinished = { session.applyPrefs() },
                valueRange = 1.6f..2.6f,
                steps = 9,
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ChoiceRow(
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((value, text) in options) {
                val active = value == selected
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (active) Leather else PaperDeep,
                    modifier = Modifier.clickable { onSelect(value) },
                ) {
                    Text(
                        text,
                        Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (active) Color.White else Ink,
                    )
                }
            }
        }
    }
}

@Composable
private fun NotesSheet(session: ReaderSession, onClose: () -> Unit) {
    Surface(
        color = Paper,
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(Modifier.padding(top = 18.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "الملاحظات",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Ink,
                )
                if (session.notes.isNotEmpty()) {
                    Text(
                        "  " + countInArabic(session.notes.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = Muted,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (session.notes.isNotEmpty()) {
                    TextButton(onClick = { session.exportNotes() }) {
                        Text("تصدير", color = Accent)
                    }
                }
                TextButton(onClick = onClose) { Text("إغلاق") }
            }
            session.exportNote?.let { line ->
                Text(
                    line,
                    Modifier.padding(horizontal = 18.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
            }
            if (session.notes.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("لا ملاحظات في هذا الكتاب بعد", color = Muted)
                }
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(session.notes) { note ->
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(
                                Modifier
                                    .weight(1f)
                                    .clickable { session.jumpTo(note) }
                                    .padding(vertical = 10.dp),
                            ) {
                                if (note.place.isNotBlank()) {
                                    Text(
                                        note.place,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    note.quote,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Ink,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (note.note.isNotBlank()) {
                                    Text(
                                        note.note,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Accent,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            IconButton(onClick = { session.editNote(note) }) {
                                Icon(Icons.Filled.Edit, contentDescription = "تعديل", tint = Muted)
                            }
                            IconButton(onClick = { session.removeNote(note) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "حذف", tint = Muted)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ComposeNoteDialog(session: ReaderSession, draft: Composing, onClose: () -> Unit) {
    var text by remember(draft) { mutableStateOf(draft.text) }
    var colour by remember(draft) { mutableStateOf(draft.colour) }
    Dialog(onDismissRequest = onClose) {
        Surface(shape = RoundedCornerShape(16.dp), color = Paper) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    if (draft.id == null) "ملاحظة" else "تعديل الملاحظة",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Ink,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "«" + draft.quote + "»",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NOTE_COLOURS.forEach { pair ->
                        val value = pair.first
                        Box(
                            Modifier
                                .padding(end = 8.dp)
                                .size(28.dp)
                                .background(Color(value), CircleShape)
                                .border(
                                    if (value == colour) 2.dp else 1.dp,
                                    if (value == colour) Ink else Muted,
                                    CircleShape,
                                )
                                .clickable { colour = value },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onClose) { Text("إلغاء", color = Muted) }
                    TextButton(onClick = {
                        session.keepComposing(text, colour)
                        onClose()
                    }) {
                        Text("حفظ", color = Accent, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun OpenedNoteDialog(session: ReaderSession, note: Note, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose) {
        Surface(shape = RoundedCornerShape(16.dp), color = Paper) {
            Column(Modifier.padding(16.dp)) {
                if (note.place.isNotBlank()) {
                    Text(
                        note.place,
                        style = MaterialTheme.typography.labelMedium,
                        color = Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                }
                Text("«" + note.quote + "»", style = MaterialTheme.typography.bodyMedium, color = Ink)
                if (note.note.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(note.note, style = MaterialTheme.typography.bodyMedium, color = Accent)
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { session.removeNote(note); onClose() }) {
                        Text("حذف", color = Muted)
                    }
                    TextButton(onClick = { session.editNote(note); onClose() }) {
                        Text("تعديل", color = Accent)
                    }
                    TextButton(onClick = onClose) { Text("إغلاق", color = Ink) }
                }
            }
        }
    }
}

/** A number in the digits he reads. */
private fun countInArabic(value: Int): String {
    val digits = "٠١٢٣٤٥٦٧٨٩"
    return value.toString().map { digits[it - '0'] }.joinToString("")
}
