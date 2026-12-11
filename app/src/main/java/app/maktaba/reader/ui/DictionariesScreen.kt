package app.maktaba.reader.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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

            Dictionaries.OFFERS.forEach { offer ->
                val installed = remember(tick, offer.id) { Dictionaries.installed(context, offer.id) }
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
                    Text(
                        "الترخيص: ${offer.licence}",
                        fontSize = 11.sp,
                        color = Soft,
                        modifier = Modifier.clickable {
                            val text = Dictionaries.licenceText(context, offer.id)
                            if (text != null) licence = offer.name to text
                        },
                    )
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
