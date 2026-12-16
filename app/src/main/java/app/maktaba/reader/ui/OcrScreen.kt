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
import androidx.compose.material3.Text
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
import app.maktaba.reader.data.OcrLog
import app.maktaba.reader.data.OcrModels
import app.maktaba.reader.data.WaraqaModels
import app.maktaba.reader.ocr.PageOcr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * «النصّاص»: the recognition models, in the same shape as «القواميس» — each language its own file,
 * its size shown before anything is tapped, install-from-file beside it, and a delete.
 */
@Composable
fun OcrScreen(onMenu: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf(0f) }
    var message by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .background(Cream)
            .safeDrawingPadding(),
    ) {
        TopBar(onMenu = onMenu, title = "النصّاص", onBack = onBack)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            Text(
                "نموذج لكل لغة، يُنزَّل مرة واحدة ثم يقرأ الصفحات من الهاتف بلا شبكة.",
                fontSize = 12.sp,
                color = Soft,
            )
            Spacer(Modifier.height(10.dp))

            // What the reader did, newest first: the last page it read, and the first that stopped.
            val last = remember(tick, busy) { OcrLog.last(context) }
            if (last.isNotEmpty()) {
                Text("آخر ما فعله القارئ", fontSize = 13.sp, color = Charcoal, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                last.take(12).forEach { line ->
                    Text(line, fontSize = 11.sp, color = Soft)
                }
                Spacer(Modifier.height(10.dp))
            }

            // «وارقة»: the second engine, for the scanned pages of printed books. It is its own
            // card because it is its own pair of files, fetched once and kept, and because the
            // choice of which engine reads a scanned page is his to make.
            val waraqaReady = remember(tick, busy) { WaraqaModels.installed(context) }
            val waraqaWanted = remember(tick) { PageOcr.wanted(context) }
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Panel, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Text("وارقة", fontSize = 16.sp, color = Charcoal, fontWeight = FontWeight.Medium)
                Text(
                    "محرّك ثانٍ للصفحات الممسوحة: يقرأ التشكيل والحروف كما هي مطبوعة، ويعمل على الهاتف بلا شبكة.",
                    fontSize = 12.sp,
                    color = Soft,
                )
                Text(size(WaraqaModels.totalBytes) + " — يُنزَّل مرة واحدة", fontSize = 12.sp, color = Soft)
                Spacer(Modifier.height(6.dp))
                if (busy == "waraqa") {
                    Text("يُنزَّل… ${(progress * 100).toInt()}٪", fontSize = 13.sp, color = Accent)
                } else if (waraqaReady) {
                    Text(
                        if (waraqaWanted) "يقرأ الصفحات الممسوحة: نعم" else "يقرأ الصفحات الممسوحة: لا",
                        fontSize = 13.sp,
                        color = Charcoal,
                        modifier = Modifier
                            .clickable {
                                PageOcr.setWanted(context, !waraqaWanted)
                                tick++
                            }
                            .padding(vertical = 4.dp),
                    )
                    Text(
                        "حذف",
                        fontSize = 14.sp,
                        color = Accent,
                        modifier = Modifier
                            .clickable {
                                WaraqaModels.MODELS.forEach { WaraqaModels.remove(context, it) }
                                tick++
                                message = "حُذفت وارقة."
                            }
                            .padding(vertical = 4.dp),
                    )
                } else {
                    Text(
                        "نزّل (${size(WaraqaModels.totalBytes)})",
                        fontSize = 14.sp,
                        color = Accent,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clickable {
                                busy = "waraqa"
                                progress = 0f
                                scope.launch {
                                    var done = 0L
                                    var failure: String? = null
                                    for (model in WaraqaModels.MODELS) {
                                        if (WaraqaModels.installed(context, model)) {
                                            done += model.bytes
                                            progress = done.toFloat() / WaraqaModels.totalBytes
                                            continue
                                        }
                                        val outcome = withContext(Dispatchers.IO) {
                                            WaraqaModels.download(context, model) { part ->
                                                progress = (done + (part * model.bytes).toLong()).toFloat() /
                                                    WaraqaModels.totalBytes
                                            }
                                        }
                                        failure = outcome.exceptionOrNull()?.let { it.message ?: "سبب غير معروف" }
                                        if (failure != null) break
                                        done += model.bytes
                                        progress = done.toFloat() / WaraqaModels.totalBytes
                                    }
                                    busy = null
                                    tick++
                                    message = failure?.let { "تعذّر التنزيل: $it" } ?: "نُزّلت وارقة."
                                }
                            }
                            .padding(vertical = 4.dp),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text("Apache-2.0 · Waraqa v1 int8 · PP-OCRv5", fontSize = 11.sp, color = Soft)
            }
            Spacer(Modifier.height(10.dp))

            OcrModels.MODELS.forEach { model ->
                val installed = remember(tick, model.id) { OcrModels.installed(context, model.id) }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(Panel, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Text(model.name, fontSize = 16.sp, color = Charcoal, fontWeight = FontWeight.Medium)
                    Text(size(model.bytes), fontSize = 12.sp, color = Soft)
                    Spacer(Modifier.height(6.dp))
                    if (busy == model.id) {
                        Text("يُنزَّل… ${(progress * 100).toInt()}٪", fontSize = 13.sp, color = Accent)
                    } else if (installed) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "مثبَّت على الهاتف",
                                fontSize = 13.sp,
                                color = Charcoal,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "حذف",
                                fontSize = 14.sp,
                                color = Accent,
                                modifier = Modifier
                                    .clickable {
                                        OcrModels.remove(context, model.id)
                                        tick++
                                        message = "حُذف النموذج."
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    } else {
                        Text(
                            "نزّل (${size(model.bytes)})",
                            fontSize = 14.sp,
                            color = Accent,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clickable {
                                    busy = model.id
                                    progress = 0f
                                    scope.launch {
                                        val outcome = withContext(Dispatchers.IO) {
                                            OcrModels.download(context, model) { progress = it }
                                        }
                                        busy = null
                                        tick++
                                        message = outcome.fold(
                                            onSuccess = { "نُزّل النموذج." },
                                            onFailure = { "تعذّر التنزيل: ${it.message ?: "سبب غير معروف"}" },
                                        )
                                    }
                                }
                                .padding(vertical = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("Apache-2.0 · tessdata_best", fontSize = 11.sp, color = Soft)
                }
                Spacer(Modifier.height(10.dp))
            }

            OcrModels.MODELS.forEach { model ->
                val picker = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument(),
                ) { uri ->
                    if (uri == null) return@rememberLauncherForActivityResult
                    scope.launch {
                        val outcome = withContext(Dispatchers.IO) {
                            OcrModels.installFrom(context, uri, model.id)
                        }
                        tick++
                        message = outcome.fold(
                            onSuccess = { "ثُبّت نموذج ${model.name}." },
                            onFailure = { "تعذّر التثبيت: ${it.message ?: "ملف غير معروف"}" },
                        )
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { picker.launch(arrayOf("*/*")) }
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "ثبّت ${model.name} من ملف",
                        fontSize = 14.sp,
                        color = Charcoal,
                        modifier = Modifier.weight(1f),
                    )
                    Text("‹", fontSize = 18.sp, color = Soft)
                }
            }

            message?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, fontSize = 13.sp, color = Soft)
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

private fun size(bytes: Long): String = String.format(Locale.US, "%.1f م.ب", bytes / 1048576.0)
