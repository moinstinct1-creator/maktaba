package app.maktaba.reader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.maktaba.reader.data.Fonts
import app.maktaba.reader.data.FontScript
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.maktaba.reader.data.fieldOf
import app.maktaba.reader.readium.GARAMOND
import app.maktaba.reader.readium.INTER_LATIN

/**
 * The reading controls, written once and shown in both places: the panel at the reader and the
 * settings screen. Both read and write the same ReaderPrefs, so a value can never disagree with
 * itself; the surface only decides where the control appears.
 */
@Composable
fun ReaderGroup(title: String) {
    // A group title has to read as a title: darker and larger than the rows under it.
    Text(
        title,
        style = MaterialTheme.typography.titleLarge,
        color = Charcoal,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 14.dp, bottom = 8.dp),
    )
}

@Composable
fun FontSizeControl(prefs: ReaderPrefs, appliedPercent: Int?, onChange: () -> Unit) {
    Text("حجم الخط", style = MaterialTheme.typography.bodyMedium)
    Slider(
        colors = maktabaSliderColors(),
        value = prefs.fontSize.toFloat(),
        onValueChange = { value ->
            prefs.chooseFontSize(value.toInt())
            onChange()
        },
        valueRange = 14f..44f,
        steps = 29,
    )
    if (appliedPercent != null) {
        Text("المطبَّق: $appliedPercent٪", style = MaterialTheme.typography.bodySmall)
    }
}

/**
 * «زمن ظهور قائمة الملاحظات»: the wait before the reader looks again at what he has selected. It is
 * the part of the delay that is ours; the platform's own long press is not ours to move.
 */
@Composable
fun SelectionDelayControl(prefs: ReaderPrefs) {
    Text("زمن ظهور قائمة الملاحظات", style = MaterialTheme.typography.bodyMedium)
    Slider(
        colors = maktabaSliderColors(),
        value = prefs.selectionDelay.toFloat(),
        onValueChange = { prefs.chooseSelectionDelay(it.toInt()) },
        valueRange = 0f..500f,
        steps = 9,
    )
    Text("${prefs.selectionDelay} مللي ثانية", style = MaterialTheme.typography.bodySmall)
}

@Composable
fun LineSpacingControl(prefs: ReaderPrefs, onChange: () -> Unit) {
    Text("تباعد الأسطر", style = MaterialTheme.typography.bodyMedium)
    Slider(
        colors = maktabaSliderColors(),
        value = prefs.lineHeight,
        onValueChange = { value ->
            prefs.chooseLineHeight(value)
            onChange()
        },
        valueRange = 1.6f..2.6f,
    )
}

@Composable
fun FontWeightControl(prefs: ReaderPrefs, onChange: () -> Unit) {
    Text("سمك الخط", style = MaterialTheme.typography.bodyMedium)
    Slider(
        colors = maktabaSliderColors(),
        value = prefs.fontWeight,
        onValueChange = { value ->
            prefs.chooseFontWeight(value)
            onChange()
        },
        valueRange = 0.6f..2.0f,
    )
}

/** The name a stored face is shown under. */
fun fontLabel(value: String): String = when {
    value == "amiri" -> "أميري"
    value == "serif" -> "نسخي"
    value == "sans" -> "بلا زخرفة"
    value == "garamond" -> GARAMOND
    value == "inter" -> INTER_LATIN
    value.startsWith("own:") -> value.removePrefix("own:")
    value.startsWith("sys:") -> value.removePrefix("sys:")
    else -> value
}

/** Every face that belongs to a script: the ones we ship, his own, and the phone's. */
suspend fun availableFaces(fonts: Fonts, script: FontScript): List<String> =
    withContext(Dispatchers.IO) {
        val shipped = if (script == FontScript.ARABIC) ReaderPrefs.DEFAULT_ARABIC
        else ReaderPrefs.DEFAULT_LATIN
        val own = runCatching {
            fonts.list()
                .filter { fieldOf(fonts.scriptOf(it), it.name) == script }
                .map { "own:${it.name}" }
        }.getOrDefault(emptyList())
        val system = runCatching {
            fonts.systemFaces()
                .filter { fieldOf(it.script, it.name) == script }
                .map { "sys:${it.name}" }
        }.getOrDefault(emptyList())
        shipped + own + system
    }

/**
 * The font, in two fields: one for the Arabic face and one for the Latin. Each field shows the faces
 * he put in it, and its last cell opens «إدارة الخطوط» where he adds and removes them.
 */
@Composable
fun FontFamilyControl(prefs: ReaderPrefs, onChange: () -> Unit) {
    val context = LocalContext.current
    val fonts = remember { Fonts(context) }
    var managing by remember { mutableStateOf<FontScript?>(null) }

    Text("نوع الخط", style = MaterialTheme.typography.bodyMedium)

    FontField(prefs, fonts, FontScript.ARABIC, "العربي", "أضف إلى العربي", onChange) { managing = it }
    FontField(prefs, fonts, FontScript.LATIN, "اللاتيني", "أضف إلى اللاتيني", onChange) { managing = it }

    managing?.let { script ->
        FontManagerDialog(
            prefs = prefs,
            fonts = fonts,
            script = script,
            onClose = {
                managing = null
                onChange()
            },
        )
    }
}

@Composable
private fun FontField(
    prefs: ReaderPrefs,
    fonts: Fonts,
    script: FontScript,
    label: String,
    addLabel: String,
    onChange: () -> Unit,
    onManage: (FontScript) -> Unit,
) {
    val current = if (script == FontScript.ARABIC) prefs.fontArabic else prefs.fontLatin
    val shown = prefs.shownFor(script)
    // A face chosen somewhere else stays visible even before he adds it to this field.
    val values = if (current.isNotBlank() && current !in shown) listOf(current) + shown else shown
    val options = values.map { it to fontLabel(it) } + ("manage" to addLabel)
    ChoiceField(label, options, current, columns = 2) { value ->
        if (value == "manage") {
            onManage(script)
        } else {
            if (script == FontScript.ARABIC) prefs.chooseFontArabic(value)
            else prefs.chooseFontLatin(value)
            onChange()
        }
    }
}

@Composable
fun TextAlignControl(prefs: ReaderPrefs, onChange: () -> Unit) {
    ChoiceField(
        "محاذاة النص",
        listOf("justify" to "ضبط", "center" to "وسط", "start" to "بداية"),
        prefs.textAlign,
    ) { value ->
        prefs.chooseTextAlign(value)
        onChange()
    }
}

@Composable
fun MarginsControl(prefs: ReaderPrefs, onChange: () -> Unit) {
    Text("الهوامش", style = MaterialTheme.typography.bodyMedium)
    Slider(
        colors = maktabaSliderColors(),
        value = prefs.pageMargins,
        onValueChange = { value ->
            prefs.choosePageMargins(value)
            onChange()
        },
        valueRange = 0.6f..2.4f,
    )
}

@Composable
fun LayoutModeControl(prefs: ReaderPrefs, onChange: () -> Unit) {
    ChoiceField(
        "طريقة العرض",
        listOf("paged" to "صفحات", "scroll" to "تمرير"),
        prefs.layoutMode,
    ) { value ->
        prefs.chooseLayoutMode(value)
        onChange()
    }
}

@Composable
fun DirectionControl(prefs: ReaderPrefs, onChange: () -> Unit) {
    ChoiceField(
        "الاتجاه",
        listOf("auto" to "تلقائي", "rtl" to "يمين", "ltr" to "يسار"),
        prefs.direction,
    ) { value ->
        prefs.chooseDirection(value)
        onChange()
    }
}

@Composable
fun ThemeControl(prefs: ReaderPrefs, onChange: () -> Unit) {
    ChoiceField(
        null,
        listOf("auto" to "تلقائي", "day" to "نهار", "sepia" to "ورقي", "night" to "ليل", "custom" to "لوني"),
        prefs.theme,
    ) { value ->
        prefs.chooseTheme(value)
        onChange()
    }
}

/**
 * A setting picked from a list: the value in use shows on its own row, and a tap opens the list.
 * This is how he wants the panel: one list per setting, not every option laid out under every
 * title. The settings that run along a slider keep their slider.
 */
@Composable
fun ChoiceField(
    label: String?,
    options: List<Pair<String, String>>,
    current: String,
    columns: Int = 3,
    onPick: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val shown = options.firstOrNull { it.first == current }?.second ?: current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { open = !open },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (label != null) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                shown,
                style = MaterialTheme.typography.bodyMedium,
                color = Charcoal,
                modifier = Modifier
                    .background(if (open) Panel else CreamDeep, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        if (open) {
            ChoiceList(options, current, columns) { value ->
                onPick(value)
                open = false
            }
        }
    }
}

@Composable
private fun ChoiceList(
    options: List<Pair<String, String>>,
    current: String,
    columns: Int,
    onPick: (String) -> Unit,
) {
    Column {
        // Every cell takes the same share of the row, and a name that is too long is cut short
        // with an ellipsis instead of being broken one letter to a line.
        options.chunked(columns).forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
            ) {
                row.forEach { (value, label) ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        // A cell he can read: a surface of its own with the app's ink on it, and
                        // the chosen one in his terracotta with the ground's colour, which turns
                        // with the palette instead of staying black.
                        color = if (current == value) Cream else Charcoal,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onPick(value) }
                            .background(
                                if (current == value) Accent else Panel,
                                RoundedCornerShape(10.dp),
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
