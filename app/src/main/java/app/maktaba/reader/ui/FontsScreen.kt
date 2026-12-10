package app.maktaba.reader.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.maktaba.reader.data.Fonts
import app.maktaba.reader.data.ImportedFont
import app.maktaba.reader.data.SystemFace
import app.maktaba.reader.data.fieldOf

/**
 * «الخطوط»: the fonts he brought into the app, and the ones already on the phone. Picking one makes
 * it the reader's font; the reader's own list still carries the four faces we ship.
 */
@Composable
fun FontsScreen(
    prefs: ReaderPrefs,
    onMenu: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val fonts = remember { Fonts(context) }
    var imported by remember { mutableStateOf(fonts.list()) }
    var system by remember { mutableStateOf<List<SystemFace>?>(null) }
    var note by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val fallback = uri.lastPathSegment?.substringAfterLast('/') ?: "خط"
        val added = fonts.import(uri, fallback)
        imported = fonts.list()
        note = if (added != null) "أُضيف «${added.name}»" else "تعذّر قراءة هذا الملف كخط."
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Cream)
            .safeDrawingPadding(),
    ) {
        TopBar(onMenu = onMenu, title = "الخطوط", onBack = onBack)

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Text(
                "كل خط يدخل خانته: العربي في خانة العربي، واللاتيني في خانة اللاتيني.",
                fontSize = 12.sp,
                color = Soft,
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "خطوط مستوردة",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Charcoal,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    Modifier
                        .background(Terracotta, RoundedCornerShape(12.dp))
                        .clickable { picker.launch(arrayOf("*/*")) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = null,
                        tint = Cream,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text("استيراد خط", fontSize = 13.sp, color = Cream)
                }
            }
            Spacer(Modifier.height(6.dp))
            note?.let {
                Text(it, fontSize = 12.sp, color = Soft)
                Spacer(Modifier.height(6.dp))
            }
            if (imported.isEmpty()) {
                Text("لا خطوط مستوردة بعد.", fontSize = 13.sp, color = Soft)
            }
            imported.forEach { font ->
                // A face goes to the field of the script its file carries; only a file that will
                // not open is judged by its name.
                val arabic = fieldOf(fonts.scriptOf(font), font.name) ==
                    app.maktaba.reader.data.FontScript.ARABIC
                FontRow(
                    name = font.name,
                    chosen = if (arabic) prefs.fontArabic == "own:${font.name}"
                    else prefs.fontLatin == "own:${font.name}",
                    onPick = {
                        if (arabic) prefs.chooseFontArabic("own:${font.name}")
                        else prefs.chooseFontLatin("own:${font.name}")
                    },
                    onRemove = {
                        fonts.remove(font)
                        imported = fonts.list()
                        if (prefs.fontArabic == "own:${font.name}") prefs.chooseFontArabic("amiri")
                        if (prefs.fontLatin == "own:${font.name}") prefs.chooseFontLatin("garamond")
                    },
                )
            }

            Spacer(Modifier.height(18.dp))
            Text(
                "خطوط النظام",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Charcoal,
            )
            Spacer(Modifier.height(6.dp))
            if (system == null) {
                // Reading the phone's own list touches the file system; it is done once, on first
                // sight of this page.
                system = fonts.systemFaces()
            }
            val families = system.orEmpty()
            if (families.isEmpty()) {
                Text(
                    "لم يُعثر على خطوط نظام يمكن قراءتها على هذا الجهاز.",
                    fontSize = 13.sp,
                    color = Soft,
                )
            }
            families.forEach { face ->
                val family = face.name
                val arabic = fieldOf(face.script, family) ==
                    app.maktaba.reader.data.FontScript.ARABIC
                FontRow(
                    name = family,
                    chosen = if (arabic) prefs.fontArabic == "sys:$family"
                    else prefs.fontLatin == "sys:$family",
                    onPick = {
                        if (arabic) prefs.chooseFontArabic("sys:$family")
                        else prefs.chooseFontLatin("sys:$family")
                    },
                    onRemove = null,
                )
            }
            val unread = imported.count { fonts.scriptOf(it) == null } +
                families.count { it.script == null }
            if (unread > 0) {
                Spacer(Modifier.height(10.dp))
                // A face whose file cannot be opened is not hidden: it stays in the list, and its
                // name is what places it.
                Text(
                    "خطوط تعذّر فتح ملفاتها، فحُكم عليها بأسمائها: $unread، وهي باقية في القائمة.",
                    fontSize = 12.sp,
                    color = Soft,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun FontRow(
    name: String,
    chosen: Boolean,
    onPick: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(
                if (chosen) Terracotta.copy(alpha = 0.16f) else CreamDeep.copy(alpha = 0.40f),
                RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onPick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
    ) {
        Text(
            name,
            fontSize = 15.sp,
            color = Charcoal,
            modifier = Modifier.weight(1f),
        )
        if (onRemove != null) {
            Text(
                "حذف",
                fontSize = 12.sp,
                color = Soft,
                modifier = Modifier.clickable(onClick = onRemove).padding(8.dp),
            )
        }
    }
}
