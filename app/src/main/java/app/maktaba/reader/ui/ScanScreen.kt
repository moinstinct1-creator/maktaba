package app.maktaba.reader.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.maktaba.reader.data.DeviceScan
import app.maktaba.reader.data.Library
import kotlinx.coroutines.launch

/**
 * «البحث عن ملفات»: he chooses how far the search reaches — the folders he already added, the whole
 * phone, or both — and the app reads them in one pass, adds what it can read, and says where it has
 * reached while it runs. «إيقاف» ends it at once, and a book that is already in the library is
 * passed over instead of added a second time.
 */
@Composable
fun ScanScreen(
    library: Library,
    onMenu: () -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val folders by library.folders.collectAsState(initial = emptyList())
    val places = folders.filter { !library.isDeviceFolder(it) }

    // Nothing chosen by him yet means everything he has: the search he starts is the one that
    // reads what he added, without his having to tick it every time.
    var picked by remember { mutableStateOf<Set<String>?>(null) }
    val chosen = picked ?: places.map { it.id }.toSet()

    var device by remember { mutableStateOf(false) }
    var hidden by remember { mutableStateOf(false) }
    var askingDevice by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var stopRequested by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Library.ScanProgress?>(null) }
    var report by remember { mutableStateOf<Library.ScanReport?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    fun start() {
        if (running) return
        val list = places.filter { it.id in chosen }
        if (list.isEmpty() && !device) {
            message = "اختر مدى البحث أولًا: مجلدًا من مجلداتك، أو الجهاز كله."
            return
        }
        message = null
        report = null
        progress = null
        stopRequested = false
        running = true
        scope.launch {
            val outcome = library.scan(list, device, hidden, stopped = { stopRequested }) {
                progress = it
            }
            running = false
            report = outcome.getOrNull()
            if (outcome.isFailure) message = "تعذّر إتمام البحث. جرّب مرة أخرى."
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            message = "يقرأ المجلد…"
            message = library.addFolder(uri).fold(
                onSuccess = { scan ->
                    picked = (chosen + scan.folder.id)
                    scanSentence(scan.added, scan.skipped)
                },
                onFailure = { "تعذّرت قراءة هذا المجلد. جرّب مجلدًا آخر." },
            )
        }
    }

    // The all-files grant comes from the system settings, so the choice is made when he comes back.
    val settingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        if (DeviceScan.allowed(context)) {
            device = true
            message = null
        } else {
            device = false
            message = "لم يُمنح الإذن، فلم يُضف الجهاز إلى مدى البحث."
        }
    }

    val readLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        device = granted
        if (!granted) message = "لم يُمنح الإذن، فلم يُضف الجهاز إلى مدى البحث."
    }

    fun chooseDevice() {
        if (DeviceScan.allowed(context)) {
            device = !device
            return
        }
        askingDevice = true
    }

    fun askForDevice() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val app = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:" + context.packageName),
            )
            val started = runCatching { settingsLauncher.launch(app) }.isSuccess
            if (!started) {
                runCatching {
                    settingsLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
            }
        } else {
            readLauncher.launch(android.Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Cream)
            .safeDrawingPadding(),
    ) {
        TopBar(onMenu = onMenu, title = "البحث عن ملفات", onBack = onBack)

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            Text("المدى", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Charcoal)
            Spacer(Modifier.height(3.dp))
            Text(
                "يقرأ التطبيق ما يجد في هذا المدى من ملفات يستطيع قراءتها، ويضمّها إلى المكتبة.",
                fontSize = 12.sp,
                color = Soft,
            )
            Spacer(Modifier.height(8.dp))

            ChoiceRow(
                title = "الجهاز كله",
                subtitle = "كل ما في الهاتف من كتب ومستندات، وما في بطاقة الذاكرة إن كانت فيه.",
                checked = device,
                enabled = !running,
                onToggle = { chooseDevice() },
            )

            Spacer(Modifier.height(14.dp))
            Text("مجلداتك", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Charcoal)
            Spacer(Modifier.height(3.dp))
            Text(
                "ما أضفته من مجلدات، يُقرأ كل واحد منها ويُضاف ما استُجدّ فيه.",
                fontSize = 12.sp,
                color = Soft,
            )
            Spacer(Modifier.height(6.dp))

            if (places.isEmpty()) {
                Text(
                    "لم تُضف مجلدًا بعد.",
                    fontSize = 13.sp,
                    color = Soft,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            } else {
                places.forEach { folder ->
                    ChoiceRow(
                        title = folder.name,
                        subtitle = null,
                        checked = folder.id in chosen,
                        enabled = !running,
                        onToggle = {
                            picked = if (folder.id in chosen) chosen - folder.id else chosen + folder.id
                        },
                    )
                    Spacer(Modifier.height(6.dp))
                }
            }

            Spacer(Modifier.height(4.dp))
            Row(
                Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = !running) { picker.launch(null) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("أضف مجلدًا", fontSize = 14.sp, color = Accent)
            }

            Spacer(Modifier.height(12.dp))
            ChoiceRow(
                title = "الملفات المخفيّة",
                subtitle = "ما يبدأ اسمه بنقطة، والمجلدات التي يخفيها الهاتف.",
                checked = hidden,
                enabled = !running,
                onToggle = { hidden = !hidden },
            )

            message?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, fontSize = 13.sp, color = Soft)
            }

            if (running) {
                Spacer(Modifier.height(14.dp))
                RunningCard(progress)
            }

            report?.let { done ->
                if (!running) {
                    Spacer(Modifier.height(14.dp))
                    ResultCard(done)
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (running) Panel else Accent)
                    .clickable { if (running) stopRequested = true else start() }
                    .padding(vertical = 15.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    when {
                        running -> "إيقاف"
                        report != null -> "ابحث من جديد"
                        else -> "ابدأ البحث"
                    },
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (running) Charcoal else Cream,
                )
            }
            Spacer(Modifier.height(28.dp))
        }
    }

    if (askingDevice) {
        AlertDialog(
            onDismissRequest = { askingDevice = false },
            containerColor = Cream,
            title = { Text("الاطلاع على ملفات الجهاز", fontSize = 17.sp, color = Charcoal) },
            text = {
                Text(
                    "يبحث التطبيق في هاتفك عمّا يستطيع قراءته من كتب ومستندات، فيضمّه إلى " +
                        "«ملفات الجهاز» أولًا بأول. لا يمسّ ملفاتك ولا يرسل منها شيئًا، " +
                        "ويحتاج إلى إذن من إعدادات الهاتف مرة واحدة.",
                    fontSize = 13.sp,
                    color = Soft,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    askingDevice = false
                    askForDevice()
                }) { Text("متابعة", color = Charcoal) }
            },
            dismissButton = {
                TextButton(onClick = { askingDevice = false }) { Text("ليس الآن", color = Soft) }
            },
        )
    }
}

/** One place the search can reach: what it is, and whether it is in this search. */
@Composable
private fun ChoiceRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Panel, RoundedCornerShape(14.dp))
            .clickable(enabled = enabled) { onToggle() }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, color = Charcoal)
            if (subtitle != null) Text(subtitle, fontSize = 12.sp, color = Soft)
        }
        Spacer(Modifier.width(10.dp))
        Checkbox(
            checked = checked,
            onCheckedChange = { if (enabled) onToggle() },
            enabled = enabled,
            colors = CheckboxDefaults.colors(
                checkedColor = Terracotta,
                uncheckedColor = Soft,
                checkmarkColor = Cream,
            ),
        )
    }
}

/**
 * Where the search has reached: the folder being read, how many folders are done, and the file it
 * is adding now. It is said in words rather than a turning circle, because a number that moves is
 * the only thing that tells him the card has not gone quiet.
 */
@Composable
private fun RunningCard(progress: Library.ScanProgress?) {
    val now = progress
    Column(
        Modifier
            .fillMaxWidth()
            .background(CreamDeep, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        if (now == null) {
            Text(
                "يتهيّأ البحث…",
                fontSize = 15.sp,
                color = Charcoal,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(8.dp))
            Bar(fraction = null)
        } else if (now.phase == Library.ScanProgress.Phase.Walking) {
            Text(
                "يقرأ «${now.reading}»…",
                fontSize = 15.sp,
                color = Charcoal,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(4.dp))
            Text(walkingLine(now), fontSize = 12.sp, color = Soft)
            Spacer(Modifier.height(8.dp))
            Bar(fraction = null)
        } else {
            Text(
                "يضيف الكتب…",
                fontSize = 15.sp,
                color = Charcoal,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(4.dp))
            Text("${now.filesDone} من ${now.filesTotal}", fontSize = 12.sp, color = Soft)
            Spacer(Modifier.height(8.dp))
            Bar(
                fraction = if (now.filesTotal <= 0) 0f
                else now.filesDone.toFloat() / now.filesTotal,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "أُضيف ${books(now.added)}، وتُخطّي ${books(now.skipped)}.",
                fontSize = 12.sp,
                color = Soft,
            )
        }
    }
}

/** «وُجد ٣٤ ملفًا، و٢ من ٥ مجلدات»: what the walk has met so far, and how far through it is. */
private fun walkingLine(progress: Library.ScanProgress): String {
    val found = when (progress.filesFound) {
        0 -> "لم يُوجد ملف بعد"
        else -> "وُجد ${files(progress.filesFound)}"
    }
    val folders = when (progress.foldersTotal) {
        0 -> ""
        1 -> "، في مجلد واحد"
        2 -> "، و${progress.foldersDone} من مجلدين"
        in 3..10 -> "، و${progress.foldersDone} من ${progress.foldersTotal} مجلدات"
        else -> "، و${progress.foldersDone} من ${progress.foldersTotal} مجلدًا"
    }
    return found + folders
}

/** What the search did, in his words: what was added, what was already there, what could not be. */
@Composable
private fun ResultCard(report: Library.ScanReport) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Panel, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(addedSentence(report.added), fontSize = 16.sp, color = Charcoal, fontWeight = FontWeight.Medium)
        if (report.found == 0) {
            Text("لم يُعثر على ملفات في المدى الذي اخترته.", fontSize = 12.sp, color = Soft)
        } else if (report.skipped > 0) {
            Text("و${books(report.skipped)} منها في المكتبة من قبل.", fontSize = 12.sp, color = Soft)
        }
        if (report.failed > 0) {
            Text("وتعذّرت إضافة ${books(report.failed)}.", fontSize = 12.sp, color = Soft)
        }
        if (report.stopped) {
            Text("أُوقف البحث، وما وُجد قبل الإيقاف أُضيف إلى المكتبة.", fontSize = 12.sp, color = Soft)
        }
    }
}

/** The bar itself: a track, and the part of it that is done. */
@Composable
private fun Bar(fraction: Float?) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(Soft.copy(alpha = 0.22f)),
    ) {
        if (fraction != null) {
            Box(
                Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Accent),
            )
        }
    }
}

// ---- the words the numbers take ----

private fun counted(n: Int, one: String, two: String, few: String, many: String): String = when {
    n == 1 -> one
    n == 2 -> two
    n in 3..10 -> "$n $few"
    else -> "$n $many"
}

private fun books(n: Int): String = counted(n, "كتاب واحد", "كتابان", "كتب", "كتابًا")

private fun files(n: Int): String = counted(n, "ملف واحد", "ملفان", "ملفات", "ملفًا")

private fun addedSentence(n: Int): String = when {
    n == 0 -> "لم يُضف شيء"
    n == 1 -> "أُضيف كتاب واحد"
    n == 2 -> "أُضيف كتابان"
    n in 3..10 -> "أُضيفت $n كتب"
    else -> "أُضيف $n كتابًا"
}

private fun scanSentence(added: Int, skipped: Int): String = when {
    added == 0 && skipped == 0 -> "لم يُعثر على كتب في هذا المجلد."
    added == 0 -> "لا جديد في هذا المجلد."
    else -> "${addedSentence(added)} من هذا المجلد."
}
