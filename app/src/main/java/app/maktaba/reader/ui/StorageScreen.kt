package app.maktaba.reader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import app.maktaba.reader.data.Library
import kotlinx.coroutines.launch
import java.util.Locale

/** A size the way a reader says it, not a number of bytes. */
fun humanSize(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> String.format(Locale.US, "%.2f جيجابايت", bytes / (1024.0 * 1024 * 1024))
    bytes >= 1024L * 1024 -> String.format(Locale.US, "%.0f ميجابايت", bytes / (1024.0 * 1024))
    bytes >= 1024L -> String.format(Locale.US, "%.0f كيلوبايت", bytes / 1024.0)
    else -> "$bytes بايت"
}

/**
 * What the app is holding in his phone, said plainly: what it can let go of, what it must keep and
 * why, and one button that clears only the first. The total sits on the settings row itself, so he
 * sees it without opening anything.
 */
@Composable
fun StorageScreen(library: Library, onBack: () -> Unit, onCleared: () -> Unit) {
    var report by remember { mutableStateOf<Library.StorageReport?>(null) }
    var busy by remember { mutableStateOf(false) }
    var before by remember { mutableStateOf<Long?>(null) }
    var freed by remember { mutableStateOf<Long?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(Unit) { report = library.storageReport() }

    Column(
        Modifier
            .fillMaxSize()
            .background(Cream)
            .safeDrawingPadding(),
    ) {
        TopBar(onMenu = {}, title = "المساحة", onBack = onBack)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            val now = report
            if (now == null) {
                Text("يُقاس…", fontSize = 14.sp, color = Soft)
                return@Column
            }

            Text(
                "يحفظ التطبيقُ الآن ${humanSize(now.totalBytes)}، منها ${humanSize(now.clearableBytes)} قابلةٌ للإخلاء.",
                fontSize = 15.sp,
                color = Charcoal,
                lineHeight = 26.sp,
            )
            Spacer(Modifier.height(18.dp))

            Text("قابلٌ للإخلاء", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Charcoal)
            Spacer(Modifier.height(8.dp))
            StorageLine(
                "نسخٌ للقراءة",
                "نسخةٌ تُصنع عند فتح كتابٍ من مجلدك، ثم تُبنى من جديد عند الحاجة.",
                now.copiesBytes,
                now.copiesCount,
            )
            Spacer(Modifier.height(8.dp))
            StorageLine(
                "ملفّاتُ تحويلٍ",
                "تُبنى من ملفك في مجلدك كلّما فتحتَ الكتاب من جديد.",
                now.convertedBytes,
                now.convertedCount,
            )
            Spacer(Modifier.height(8.dp))
            StorageLine(
                "ملفّاتٌ لا كتابَ لها",
                "خلّفها كتابٌ حُذف أو تحويلٌ انقطع.",
                now.orphanBytes,
                now.orphanCount,
            )

            Spacer(Modifier.height(20.dp))
            Text("لا يُمَسّ", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Charcoal)
            Spacer(Modifier.height(8.dp))
            StorageLine(
                "كتبٌ يحفظها التطبيقُ وحدها",
                "لا أصلَ لها في مجلدك؛ حذفُها يحذفُ الكتاب.",
                now.keptBytes,
                now.keptCount,
            )
            Spacer(Modifier.height(8.dp))
            StorageLine(
                "أغلفةٌ وما يحتاجه التطبيق",
                "قاعدةُ البيانات والأغلفةُ والخطوطُ والإضافات.",
                now.coversBytes + now.otherBytes,
                0,
            )

            Spacer(Modifier.height(18.dp))
            Text(
                "المتاحُ في الهاتف: ${humanSize(context.filesDir.usableSpace)}.",
                fontSize = 13.sp,
                color = Soft,
            )

            Spacer(Modifier.height(18.dp))
            val canClear = now.clearableCount > 0 && !busy
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (canClear) Accent else Panel)
                    .clickable(enabled = canClear) {
                        scope.launch {
                            busy = true
                            val was = report?.totalBytes ?: 0L
                            val got = library.clearStorage()
                            report = library.storageReport()
                            before = was
                            freed = got
                            busy = false
                            onCleared()
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Text(
                    when {
                        busy -> "يُخلى…"
                        now.clearableCount == 0 -> "ليس شيءٌ قابلًا للإخلاء"
                        else -> "إخلاءُ ما يقبل الإخلاء (${humanSize(now.clearableBytes)})"
                    },
                    fontSize = 16.sp,
                    color = if (canClear) Cream else Charcoal,
                )
            }

            val done = freed
            val was = before
            if (done != null && was != null) {
                Spacer(Modifier.height(10.dp))
                Text(
                    if (done > 0) {
                        "أُخلي ${humanSize(done)}: كان ${humanSize(was)} فصار ${humanSize(report?.totalBytes ?: 0L)}."
                    } else {
                        "لم يُخلَّ شيء: كلُّ ما هنا لا يُخلّى بأمان."
                    },
                    fontSize = 13.sp,
                    color = Soft,
                    lineHeight = 22.sp,
                )
            }
            Spacer(Modifier.height(26.dp))
        }
    }
}

@Composable
private fun StorageLine(title: String, detail: String, bytes: Long, count: Int) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Panel)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontSize = 16.sp, color = Charcoal, modifier = Modifier.weight(1f))
            Text(
                if (count > 0) "${humanSize(bytes)} · $count" else humanSize(bytes),
                fontSize = 13.sp,
                color = Soft,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(detail, fontSize = 12.sp, color = Soft, lineHeight = 20.sp)
    }
}
