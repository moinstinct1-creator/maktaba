package app.maktaba.reader.ui

import androidx.compose.foundation.background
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

@Composable
fun LineSpacingControl(prefs: ReaderPrefs, onChange: () -> Unit) {
    Text("تباعد الأسطر", style = MaterialTheme.typography.bodyMedium)
    Slider(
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
        value = prefs.fontWeight,
        onValueChange = { value ->
            prefs.chooseFontWeight(value)
            onChange()
        },
        valueRange = 0.6f..2.0f,
    )
}

/**
 * The font, in two fields: one for the Arabic face and one for the Latin. Tapping a field opens the
 * faces that belong to that script, so the two lists never mix.
 */
@Composable
fun FontFamilyControl(prefs: ReaderPrefs, onChange: () -> Unit) {
    val context = LocalContext.current
    val fonts = remember { Fonts(context) }
    // Faces he brought in and the ones already on the phone are read once, when the panel opens.
    // Each face carries the script its own file turned out to hold, not the one its name suggests.
    val imported by produceState(emptyList<Pair<String, FontScript>>()) {
        value = runCatching {
            fonts.list().map { it.name to fieldOf(fonts.scriptOf(it), it.name) }
        }.getOrDefault(emptyList())
    }
    val system by produceState(emptyList<Pair<String, FontScript>>()) {
        value = runCatching {
            fonts.systemFaces().map { it.name to fieldOf(it.script, it.name) }
        }.getOrDefault(emptyList())
    }

    Text("نوع الخط", style = MaterialTheme.typography.bodyMedium)

    // The Arabic faces keep Arabic names; a Latin face is named in its own Latin letters.
    val arabic = listOf("amiri" to "أميري", "serif" to "نسخي", "sans" to "بلا زخرفة") +
        imported.filter { it.second == FontScript.ARABIC }.map { "own:${it.first}" to it.first } +
        system.filter { it.second == FontScript.ARABIC }.map { "sys:${it.first}" to it.first }
    val latin = listOf("garamond" to GARAMOND, "inter" to INTER_LATIN) +
        imported.filter { it.second == FontScript.LATIN }.map { "own:${it.first}" to it.first } +
        system.filter { it.second == FontScript.LATIN }.map { "sys:${it.first}" to it.first }

    ChoiceField("العربي", arabic, prefs.fontArabic, columns = 2) { value ->
        prefs.chooseFontArabic(value)
        onChange()
    }
    ChoiceField("اللاتيني", latin, prefs.fontLatin, columns = 2) { value ->
        prefs.chooseFontLatin(value)
        onChange()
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
        listOf("day" to "نهار", "sepia" to "ورقي", "night" to "ليل"),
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
                modifier = Modifier
                    .background(
                        if (open) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surface,
                    )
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
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onPick(value) }
                            .background(
                                if (current == value) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surface,
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
