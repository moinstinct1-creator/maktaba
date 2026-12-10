package app.maktaba.reader.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.window.Dialog
import app.maktaba.reader.data.FontScript
import app.maktaba.reader.data.Fonts

/**
 * «إدارة الخطوط»: the faces a field shows, and the ones it could show. His own list sits at the top
 * under «الخطوط المعروضة»; below it every other face of that script, one tap away from the list; and
 * «أضف خطًّا» brings a file in from the phone.
 */
@Composable
fun FontManagerDialog(
    prefs: ReaderPrefs,
    fonts: Fonts,
    script: FontScript,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var available by remember { mutableStateOf<List<String>?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var imports by remember { mutableStateOf(0) }
    val addLabel = if (script == FontScript.ARABIC) "أضف إلى العربي" else "أضف إلى اللاتيني"

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val fallback = uri.lastPathSegment?.substringAfterLast('/') ?: "خط"
        val added = fonts.import(uri, fallback)
        note = if (added != null) {
            // A file he brings in joins the field it is written for, so it is there when he looks.
            prefs.addShown(script, "own:${added.name}")
            "أُضيف «${added.name}»"
        } else {
            "تعذّر قراءة هذا الملف كخط."
        }
        imports += 1
    }

    // Reading the faces touches the file system; it is done once, and again after an import.
    LaunchedEffect(script, imports) {
        available = availableFaces(fonts, script)
    }

    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .background(Cream, RoundedCornerShape(18.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Text(
                "إدارة الخطوط",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Charcoal,
            )
            Spacer(Modifier.height(10.dp))
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Text("الخطوط المعروضة", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Charcoal)
                Spacer(Modifier.height(4.dp))
                val shown = prefs.shownFor(script)
                if (shown.isEmpty()) {
                    Text("لا خطوط في هذه الخانة.", fontSize = 13.sp, color = Soft)
                }
                shown.forEach { value ->
                    FontManagerRow(
                        label = fontLabel(value),
                        action = "إزالة",
                        onClick = { prefs.removeShown(script, value) },
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(addLabel, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Charcoal)
                Text("انقر على أي خط لإضافته إلى هذه الخانة.", fontSize = 12.sp, color = Soft)
                Spacer(Modifier.height(4.dp))
                val rest = available?.filterNot { it in shown }
                if (rest == null) {
                    Text("…", fontSize = 13.sp, color = Soft)
                } else if (rest.isEmpty()) {
                    Text("لم يبق خط آخر لهذا الخطّ.", fontSize = 13.sp, color = Soft)
                }
                rest?.forEach { value ->
                    FontManagerRow(
                        label = fontLabel(value),
                        action = addLabel,
                        onClick = { prefs.addShown(script, value) },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            note?.let {
                Text(it, fontSize = 12.sp, color = Soft)
                Spacer(Modifier.height(6.dp))
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "أضف خطًّا",
                    fontSize = 14.sp,
                    color = Cream,
                    modifier = Modifier
                        .background(Terracotta, RoundedCornerShape(12.dp))
                        .clickable { picker.launch(arrayOf("*/*")) }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "تم",
                    fontSize = 14.sp,
                    color = Charcoal,
                    modifier = Modifier
                        .background(CreamDeep, RoundedCornerShape(12.dp))
                        .clickable(onClick = onClose)
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                )
            }
        }
    }
}

@Composable
private fun FontManagerRow(label: String, action: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .background(CreamDeep.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 14.sp, color = Charcoal, modifier = Modifier.weight(1f))
        Text(action, fontSize = 12.sp, color = Terracotta)
    }
}
