package app.maktaba.reader.readium

import android.view.ViewGroup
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.commit
import app.maktaba.reader.R
import app.maktaba.reader.data.Library
import app.maktaba.reader.ui.ReaderPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.util.Locale

/**
 * The reader screen, on the Readium navigator. Everything outside the page is ours: the bars,
 * the table of contents, the settings. The page itself is Readium's.
 */
@Composable
fun ReadiumReaderScreen(
    bookId: String,
    library: Library,
    prefs: ReaderPrefs,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val handle = remember(bookId) { ReadiumSession.handle(bookId) }
    val scope = rememberCoroutineScope()

    var title by remember { mutableStateOf("") }
    var failure by remember { mutableStateOf<String?>(null) }
    var tocOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var fallbackNote by remember { mutableStateOf(true) }
    var stage by remember { mutableStateOf("يفتح الملف") }
    var cssState by remember { mutableStateOf<String?>(null) }
    var opened by remember { mutableStateOf(false) }

    LaunchedEffect(bookId) {
        val book = library.book(bookId)
        if (book == null) {
            failure = "الكتاب غير موجود في المكتبة"
            return@LaunchedEffect
        }
        title = book.title
        try {
            stage = "يفتح الملف"
            withContext(Dispatchers.IO) {
                withTimeout(OPEN_TIMEOUT_MS) {
                    ReadiumSession.open(context, bookId, library.bookFile(book))
                }
            }
            opened = true
            stage = "يهيّئ الصفحات"
        } catch (t: TimeoutCancellationException) {
            failure = "تأخّر فتح الكتاب ولم يكتمل. أعد فتحه، فإن تكرّر فالملف هو السبب."
        } catch (t: Throwable) {
            failure = t.message ?: "تعذّر فتح الكتاب"
        }
    }

    LaunchedEffect(settingsOpen) {
        if (settingsOpen) cssState = handle.cssState()
    }

    // The bars are chrome, not furniture: they come back on a tap and leave on their own.
    LaunchedEffect(handle.barsVisible) {
        if (handle.barsVisible) {
            delay(BARS_VISIBLE_MS)
            handle.hideBars()
        }
    }

    // The navigator must not be able to leave the screen turning forever with no word.
    LaunchedEffect(opened) {
        if (!opened) return@LaunchedEffect
        delay(NAVIGATOR_TIMEOUT_MS)
        if (!handle.ready) {
            failure = "فُتح الملف، لكن العرض لم يبدأ. المرحلة: $stage"
        }
    }

    DisposableEffect(bookId) {
        onDispose {
            activity?.supportFragmentManager?.findFragmentById(R.id.readium_host)?.let { fragment ->
                activity.supportFragmentManager.commit { remove(fragment) }
            }
            ReadiumSession.close(bookId)
        }
    }

    val error = failure
    Box(Modifier.fillMaxSize()) {
        when {
            error != null -> Failure(error, onClose)
            !handle.ready -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text(stage, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (activity != null && error == null) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        // Pages re-lay out around the bars so no line hides under them. Scrolling
                        // keeps its size, so the text never jumps under his eyes.
                        if (prefs.layoutMode == "paged" && handle.barsVisible) {
                            Modifier.padding(top = 56.dp, bottom = 48.dp)
                        } else {
                            Modifier
                        },
                    ),
                factory = { ctx ->
                    FragmentContainerView(ctx).apply {
                        id = R.id.readium_host
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                    }
                },
                update = { view ->
                    val manager = activity.supportFragmentManager
                    if (opened && manager.findFragmentById(R.id.readium_host) == null) {
                        manager.commit {
                            replace(R.id.readium_host, ReadiumReaderFragment.newInstance(bookId))
                        }
                    }
                },
            )
        }

        if (handle.ready && handle.barsVisible) {
            Surface(
                modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                    }
                    Text(
                        text = handle.chapter.ifBlank { title },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { tocOpen = true }) {
                        Icon(Icons.Filled.List, contentDescription = "الفهرس")
                    }
                    IconButton(onClick = { settingsOpen = true }) {
                        Icon(Icons.Filled.Settings, contentDescription = "الإعدادات")
                    }
                }
            }

            if (handle.autoFellBack && fallbackNote) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 56.dp)
                        .clickable { fallbackNote = false },
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        text = "فُتح الكتاب في وضع التمرير، إذ لم تُرسم الصفحات على هذا الجهاز.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(onClick = { handle.prev() }) {
                        Icon(Icons.Filled.ChevronRight, contentDescription = "السابق")
                    }
                    Text(
                        text = percent(handle.fraction),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    IconButton(onClick = { handle.next() }) {
                        Icon(Icons.Filled.ChevronLeft, contentDescription = "التالي")
                    }
                }
            }
        }
    }

    if (tocOpen) {
        Dialog(onDismissRequest = { tocOpen = false }) {
            Surface(shape = MaterialTheme.shapes.large) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("الفهرس", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(Modifier.fillMaxWidth().height(420.dp)) {
                        items(handle.toc) { entry ->
                            Text(
                                text = entry.label,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        handle.goTo(entry)
                                        tocOpen = false
                                    }
                                    .padding(start = (entry.depth * 16).dp, top = 10.dp, bottom = 10.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (settingsOpen) {
        Dialog(onDismissRequest = { settingsOpen = false }) {
            Surface(shape = MaterialTheme.shapes.large) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("طريقة العرض", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("paged" to "صفحات", "scroll" to "تمرير").forEach { (value, label) ->
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .clickable {
                                        prefs.chooseLayoutMode(value)
                                        handle.applyPreferences(prefs.toEpubPreferences())
                                    }
                                    .background(
                                        if (prefs.layoutMode == value) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surface,
                                    )
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("حجم الخط", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Slider(
                        value = prefs.fontSize.toFloat(),
                        onValueChange = { value ->
                            prefs.chooseFontSize(value.toInt())
                            handle.applyPreferences(prefs.toEpubPreferences())
                        },
                        valueRange = 14f..44f,
                        steps = 29,
                    )
                    Text(
                        text = "المطبَّق: ${(handle.appliedFontSize ?: 0.0).toInt()}٪",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("تباعد الأسطر", style = MaterialTheme.typography.titleMedium)
                    Slider(
                        value = prefs.lineHeight,
                        onValueChange = { value ->
                            prefs.chooseLineHeight(value)
                            handle.applyPreferences(prefs.toEpubPreferences())
                        },
                        valueRange = 1.6f..2.6f,
                    )
                    Text("الاتجاه", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("auto" to "تلقائي", "rtl" to "يمين", "ltr" to "يسار").forEach { (value, label) ->
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .clickable {
                                        prefs.chooseDirection(value)
                                        handle.applyPreferences(prefs.toEpubPreferences())
                                    }
                                    .background(
                                        if (prefs.direction == value) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surface,
                                    )
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("day" to "نهار", "sepia" to "سيبيا", "night" to "ليل").forEach { (value, label) ->
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .clickable {
                                        prefs.chooseTheme(value)
                                        handle.applyPreferences(prefs.toEpubPreferences())
                                    }
                                    .background(
                                        if (prefs.theme == value) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surface,
                                    )
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "تشخيص: ${cssState ?: "…"}",
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Text(
                            text = "تم",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.clickable { settingsOpen = false }.padding(8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Failure(message: String, onClose: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(message, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            Text(
                text = "رجوع",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.clickable(onClick = onClose).padding(8.dp),
            )
        }
    }
}

private const val BARS_VISIBLE_MS = 4_000L
private const val OPEN_TIMEOUT_MS = 15_000L
private const val NAVIGATOR_TIMEOUT_MS = 20_000L

private fun percent(fraction: Float): String {
    val safe = fraction.coerceIn(0f, 1f)
    return NumberFormat.getPercentInstance(Locale.US).format(safe.toDouble())
}
