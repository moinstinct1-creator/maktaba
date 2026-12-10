package app.maktaba.reader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * The reading controls, written once and shown in both places: the panel at the reader and the
 * settings screen. Both read and write the same ReaderPrefs, so a value can never disagree with
 * itself; the surface only decides where the control appears.
 */
@Composable
fun ReaderGroup(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 6.dp, bottom = 6.dp),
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

@Composable
fun FontFamilyControl(prefs: ReaderPrefs, onChange: () -> Unit) {
    Text("نوع الخط", style = MaterialTheme.typography.bodyMedium)
    Choices(
        options = listOf(
            "amiri" to "أميري",
            "serif" to "نسخي",
            "sans" to "بلا زخرفة",
            "garamond" to "جاراموند",
            "inter" to "إنتر",
        ),
        current = prefs.fontFamily,
    ) { value ->
        prefs.chooseFontFamily(value)
        onChange()
    }
}

@Composable
fun TextAlignControl(prefs: ReaderPrefs, onChange: () -> Unit) {
    Text("محاذاة النص", style = MaterialTheme.typography.bodyMedium)
    Choices(
        options = listOf("justify" to "ضبط", "center" to "وسط", "start" to "بداية"),
        current = prefs.textAlign,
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
    Text("طريقة العرض", style = MaterialTheme.typography.bodyMedium)
    Choices(
        options = listOf("paged" to "صفحات", "scroll" to "تمرير"),
        current = prefs.layoutMode,
    ) { value ->
        prefs.chooseLayoutMode(value)
        onChange()
    }
}

@Composable
fun DirectionControl(prefs: ReaderPrefs, onChange: () -> Unit) {
    Text("الاتجاه", style = MaterialTheme.typography.bodyMedium)
    Choices(
        options = listOf("auto" to "تلقائي", "rtl" to "يمين", "ltr" to "يسار"),
        current = prefs.direction,
    ) { value ->
        prefs.chooseDirection(value)
        onChange()
    }
}

@Composable
fun ThemeControl(prefs: ReaderPrefs, onChange: () -> Unit) {
    Choices(
        options = listOf("day" to "نهار", "sepia" to "ورقي", "night" to "ليل"),
        current = prefs.theme,
    ) { value ->
        prefs.chooseTheme(value)
        onChange()
    }
}

@Composable
private fun Choices(
    options: List<Pair<String, String>>,
    current: String,
    onPick: (String) -> Unit,
) {
    Column {
        // Three to a row, so a list that grows never runs off the edge of the screen.
        options.chunked(3).forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 2.dp),
            ) {
                row.forEach { (value, label) ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .clickable { onPick(value) }
                            .background(
                                if (current == value) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surface,
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}
