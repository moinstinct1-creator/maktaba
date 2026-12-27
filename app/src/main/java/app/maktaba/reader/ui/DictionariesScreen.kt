package app.maktaba.reader.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.maktaba.reader.data.Dictionaries
import app.maktaba.reader.ui.RootLine
import app.maktaba.reader.ui.shownRoot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * «القواميس»: every dictionary the app can read with, its size before he touches it, and whether it
 * is on the phone. Nothing is fetched until he taps «نزّل», and a pack he was given as a file
 * installs here too, so a dictionary never has to come from a public address.
 */
@Composable
fun DictionariesScreen(
    onMenu: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf(0f) }
    var message by remember { mutableStateOf<String?>(null) }
    var licence by remember { mutableStateOf<Pair<String, String>?>(null) }
    // The dictionary's own field: a word he types, with no book open at all.
    var typed by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Dictionaries.Meaning>>(emptyList()) }
    var opened by remember { mutableStateOf<Dictionaries.Meaning?>(null) }
    var searched by remember { mutableStateOf(false) }
    // The packs the last search asked, with what each one holds: a word that is not there is
    // answered by saying where it was looked for, not by an empty screen.
    var searchedPacks by remember { mutableStateOf<List<String>>(emptyList()) }
    // What is on the phone, read once per change: a directory, a manifest and an index are files,
    // and reading them on the thread that draws the screen is how a list stutters.
    var installedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var faults by remember { mutableStateOf<Map<String, Dictionaries.PackFault?>>(emptyMap()) }
    var sourcesOf by remember { mutableStateOf<Map<String, String?>>(emptyMap()) }

    LaunchedEffect(tick) {
        val (ids, sources, found) = withContext(Dispatchers.IO) {
            val there = Dictionaries.OFFERS.mapNotNull { offer ->
                if (Dictionaries.installed(context, offer.id)) offer.id else null
            }.toSet()
            Triple(
                there,
                // The address a pack's text came from, read from its own record: a file, and not
                // the drawing thread's business.
                there.associateWith { Dictionaries.sourceUrl(context, it) },
                there.associateWith { Dictionaries.packFault(context, it) },
            )
        }
        installedIds = ids
        sourcesOf = sources
        faults = found
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = "file"
        scope.launch {
            val outcome = withContext(Dispatchers.IO) { Dictionaries.installFrom(context, uri) }
            busy = null
            tick++
            message = outcome.fold(
                onSuccess = { "ثُبّت القاموس." },
                onFailure = { "تعذّر تثبيت الحزمة: ${it.message ?: "ملف غير معروف"}" },
            )
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Cream)
            .safeDrawingPadding(),
    ) {
        TopBar(onMenu = onMenu, title = "القواميس", onBack = onBack)

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            Text(
                "القاموس ملفٌّ يُنزَّل مرة واحدة، ثم يُقرأ من الهاتف بلا شبكة.",
                fontSize = 12.sp,
                color = Soft,
            )
            Spacer(Modifier.height(10.dp))

            // The word on its own, without a book in his hand.
            OutlinedTextField(
                value = typed,
                onValueChange = { value ->
                    typed = value
                    val word = value.trim()
                    if (word.isEmpty()) {
                        results = emptyList()
                        searched = false
                        return@OutlinedTextField
                    }
                    scope.launch {
                        // Asking what is installed is reading the disk, so it happens with the
                        // search and not before it, on the thread that reads the packs.
                        val (found, named) = withContext(Dispatchers.IO) {
                            val packs = Dictionaries.ORDER
                                .filter { Dictionaries.installed(context, it) }
                            val out = ArrayList<Dictionaries.Meaning>()
                            for (id in packs) out += Dictionaries.search(context, id, word)
                            val labelled = packs.map { id ->
                                val name = Dictionaries.OFFERS.firstOrNull { it.id == id }?.name ?: id
                                val count = Dictionaries.entries(context, id)
                                if (count != null) "$name ($count مدخل)" else name
                            }
                            // The surest entries first, the closest ones after them, wherever they
                            // were found: the order of the packs is not the order of certainty.
                            out.sortedBy { it.match.ordinal }.take(20) to labelled
                        }
                        searchedPacks = named
                        results = found
                        searched = true
                    }
                },
                label = { Text("ابحث في القواميس", fontSize = 13.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (searched && results.isEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    if (searchedPacks.isEmpty()) {
                        "لم يُنزَّل قاموس بعد. تجده في هذه الصفحة، وحجمه يُعرض قبل التنزيل."
                    } else {
                        "لا مدخل بهذه الكلمة في: ${searchedPacks.joinToString("، ")}."
                    },
                    fontSize = 12.sp,
                    color = Soft,
                )
            }
            results.forEach { found ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { opened = found }
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(found.head, fontSize = 15.sp, color = Charcoal)
                        // The card over the page says it, so the list says it too: a meaning that
                        // was reached by a root or a guess is the closest entry, not the word's own.
                        if (found.derived) {
                            Text(
                                "أقرب مدخل · من «${found.looked}»",
                                fontSize = 11.sp,
                                color = Accent,
                            )
                        }
                    }
                    // With more than one dictionary installed, each result says which one it came
                    // from, so he never has to guess.
                    val installedPacks = Dictionaries.OFFERS.filter { it.id in installedIds }
                    if (installedPacks.size > 1) {
                        Text(
                            installedPacks.firstOrNull { it.id == found.pack }?.name.orEmpty(),
                            fontSize = 11.sp,
                            color = Soft,
                        )
                    }
                    Text("‹", fontSize = 18.sp, color = Soft)
                }
            }
            Spacer(Modifier.height(10.dp))

            Dictionaries.OFFERS.forEach { offer ->
                val installed = offer.id in installedIds
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(Panel, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Text(offer.name, fontSize = 16.sp, color = Charcoal, fontWeight = FontWeight.Medium)
                    Text(
                        "${offer.language} · ${size(offer.bytes)}",
                        fontSize = 12.sp,
                        color = Soft,
                    )
                    Spacer(Modifier.height(6.dp))
                    if (busy == offer.id) {
                        Text("يُنزَّل… ${(progress * 100).toInt()}٪", fontSize = 13.sp, color = Accent)
                    } else if (installed) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("مثبَّت على الهاتف", fontSize = 13.sp, color = Charcoal, modifier = Modifier.weight(1f))
                            Text(
                                "حذف",
                                fontSize = 14.sp,
                                color = Accent,
                                modifier = Modifier
                                    .clickable {
                                        Dictionaries.remove(context, offer.id)
                                        tick++
                                        message = "حُذف القاموس من الهاتف."
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    } else if (offer.url.isBlank()) {
                        Text(
                            "يُثبَّت من ملف: ${size(offer.bytes)}",
                            fontSize = 13.sp,
                            color = Charcoal,
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "نزّل (${size(offer.bytes)})",
                                fontSize = 14.sp,
                                color = Accent,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clickable {
                                        busy = offer.id
                                        progress = 0f
                                        message = null
                                        scope.launch {
                                            val outcome = withContext(Dispatchers.IO) {
                                                Dictionaries.download(context, offer) { done ->
                                                    progress = done
                                                }
                                            }
                                            busy = null
                                            tick++
                                            message = outcome.fold(
                                                onSuccess = { "نُزّل القاموس وصار في الهاتف." },
                                                onFailure = { "تعذّر التنزيل: ${it.message ?: "سبب غير معروف"}" },
                                            )
                                        }
                                    }
                                    .padding(vertical = 4.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    if (installed) {
                        // The pack's own record of where its text came from, under what licence:
                        // the name, the licence and the source, with both reachable in one line.
                        val source = sourcesOf[offer.id]
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${offer.name} · ${offer.licence}",
                                fontSize = 11.sp,
                                color = Soft,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        val text = Dictionaries.licenceText(context, offer.id)
                                        if (text != null) licence = offer.name to text
                                    },
                            )
                            if (source != null) {
                                Text(
                                    "المصدر ↗",
                                    fontSize = 11.sp,
                                    color = Accent,
                                    modifier = Modifier
                                        .clickable { openUrl(context, source) }
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        // An index whose keys are not written the way the search asks for them
                        // answers nothing at all, and looks like an empty dictionary. It is said
                        // here, where he can see it, instead of in an empty result.
                        val fault = faults[offer.id]
                        if (fault != null) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (fault.aliasesUnsorted) {
                                    "جدول صيغ هذه الحزمة غير مرتّب، فالبحث فيه يمشي كلمة كلمة " +
                                        "ويبطؤ، لكنه لا يفقد كلمة."
                                } else if (fault.unsorted) {
                                    "ترتيب مفاتيح هذه الحزمة مقلوب، فلا يجدها البحث. " +
                                        "عيّنة من أول ${fault.checked} مفاتيح، وليست فحصًا كاملًا للحزمة."
                                } else {
                                    "مفاتيح هذه الحزمة غير مطابقة، مثال: ${fault.example}. " +
                                        "عيّنة من أول ${fault.checked} مفاتيح، وليست فحصًا كاملًا للحزمة."
                                },
                                fontSize = 11.sp,
                                color = Accent,
                            )
                        }
                    } else {
                        Text(
                            "الترخيص: ${offer.licence}",
                            fontSize = 11.sp,
                            color = Soft,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Panel, RoundedCornerShape(14.dp))
                    .clickable(enabled = busy == null) { picker.launch(arrayOf("*/*")) }
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "ثبّت من ملف",
                    fontSize = 16.sp,
                    color = Charcoal,
                    modifier = Modifier.weight(1f),
                )
                Text("‹", fontSize = 20.sp, color = Soft)
            }

            message?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, fontSize = 13.sp, color = Soft)
            }
            Spacer(Modifier.height(28.dp))
        }
    }

    opened?.let { entry ->
        // «الجذر»: ما وقف عليه المدخل، ومكان يكتب فيه جذره هو لو البرنامج ما عرفهوش.
        var rootEditing by remember(entry.head) { mutableStateOf(false) }
        var rootTyped by remember(entry.head) { mutableStateOf("") }
        var rootNote by remember(entry.head) { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { opened = null },
            containerColor = Cream,
            title = {
                Column {
                    Text(entry.head, fontSize = 16.sp, color = Charcoal)
                    if (entry.derived) {
                        Text(
                            "أقرب مدخل · من «${entry.looked}»",
                            fontSize = 11.sp,
                            color = Accent,
                        )
                    }
                }
            },
            text = {
                Column {
                    RootLine(
                        root = shownRoot(entry),
                        editing = rootEditing,
                        typed = rootTyped,
                        note = rootNote,
                        onEdit = {
                            rootTyped = shownRoot(entry) ?: entry.looked
                            rootNote = null
                            rootEditing = true
                        },
                        onTyped = { rootTyped = it },
                        onSearch = {
                            val word = Dictionaries.oneWord(rootTyped)
                            if (word.isEmpty()) {
                                rootNote = "اكتب جذرًا أولًا."
                            } else {
                                scope.launch {
                                    val answer = withContext(Dispatchers.IO) {
                                        Dictionaries.byRoot(context, word)
                                    }
                                    val first = answer?.first
                                    when {
                                        answer == null -> rootNote = "لم يُنزَّل قاموس بعد."
                                        first == null && answer.second.isEmpty() ->
                                            rootNote = "لا مدخل للجذر «$word» في القواميس المثبَّتة."
                                        else -> {
                                            opened = first ?: answer.second.first()
                                            rootNote = null
                                            rootEditing = false
                                        }
                                    }
                                }
                            }
                        },
                        onClose = {
                            rootEditing = false
                            rootNote = null
                        },
                    )
                    Text(
                        entry.text,
                        fontSize = 13.sp,
                        color = Charcoal,
                        modifier = Modifier
                            .heightIn(max = 380.dp)
                            .verticalScroll(rememberScrollState()),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { opened = null }) { Text("رجوع", color = Charcoal) }
            },
        )
    }

    licence?.let { (title, text) ->
        AlertDialog(
            onDismissRequest = { licence = null },
            containerColor = Cream,
            title = { Text(title, fontSize = 16.sp, color = Charcoal) },
            text = {
                Text(
                    text.take(6000),
                    fontSize = 11.sp,
                    color = Soft,
                    modifier = Modifier.height(360.dp).verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                TextButton(onClick = { licence = null }) { Text("تم", color = Charcoal) }
            },
        )
    }
}

/** The size he is about to spend data on, said plainly before he taps anything. */
private fun size(bytes: Long): String =
    String.format(Locale.US, "%.1f م.ب", bytes / 1048576.0)

/** The source of a pack, opened in whatever the phone reads pages with. */
private fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
