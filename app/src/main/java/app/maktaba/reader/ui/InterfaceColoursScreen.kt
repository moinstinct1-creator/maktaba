package app.maktaba.reader.ui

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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/**
 * The interface's colours, in his hands: the eight roles every screen is drawn from, a set for the
 * day and a set for the night, each with a picker and a live preview of what the app will look like.
 *
 * Nothing here is corrected behind his back. When two colours he picked sit too close to be read,
 * the screen says which two and how far apart they are, and leaves them as he set them. The reading
 * page's own colours are a separate setting and are not touched from here.
 */
@Composable
fun InterfaceColoursScreen(onBack: () -> Unit) {
    // Opens on the mode the app is wearing, because that is the one he is looking at.
    var night by remember { mutableStateOf(MaktabaPalette.night) }
    var picking by remember { mutableStateOf<String?>(null) }
    var confirmingReset by remember { mutableStateOf(false) }

    val colour: (String) -> Int = { role -> InterfaceColours.value(role, night, defaultColour(role, night)) }

    Column(
        Modifier
            .fillMaxSize()
            .background(Cream)
            .safeDrawingPadding(),
    ) {
        TopBar(onMenu = {}, title = "ألوان الواجهة", onBack = onBack)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
        ) {
            Spacer(Modifier.height(6.dp))
            Text(
                "الألوان التي تُبنى منها الواجهة كلُّها: لوحةٌ واحدةٌ للنهار ولوحةٌ لليل. اختر اللونَ الذي تريده، وتنظرُ ما يصير إليه التطبيقُ قبل أن تخرج.",
                fontSize = 13.sp,
                color = Soft,
                lineHeight = 22.sp,
            )
            Spacer(Modifier.height(12.dp))

            // Which palette is being edited.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeChip("نهاري", !night) { night = false }
                ModeChip("ليلي", night) { night = true }
            }
            Spacer(Modifier.height(16.dp))

            Text("ما ستراه", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Charcoal)
            Spacer(Modifier.height(8.dp))
            Preview(colour)
            Spacer(Modifier.height(18.dp))

            Text("الألوان", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Charcoal)
            Spacer(Modifier.height(6.dp))
            InterfaceColours.ROLES.forEach { role ->
                ColourRow(roleName(role), colour(role)) { picking = role }
                Spacer(Modifier.height(8.dp))
            }

            Spacer(Modifier.height(10.dp))
            Warnings(colour)
            Spacer(Modifier.height(16.dp))

            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Panel)
                    .clickable { confirmingReset = true }
                    .padding(horizontal = 14.dp, vertical = 14.dp),
            ) {
                Text(
                    "استعادة الألوان الأصلية",
                    fontSize = 16.sp,
                    color = Charcoal,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                if (night) "يعيد ألوان الوضع الليلي وحدها إلى ما جاءت به النسخة." else "يعيد ألوان الوضع النهاري وحدها إلى ما جاءت به النسخة.",
                fontSize = 12.sp,
                color = Soft,
            )
            Spacer(Modifier.height(26.dp))
        }
    }

    val which = picking
    if (which != null) {
        ColourPickerDialog(
            title = roleName(which),
            initial = colour(which),
            onPick = { argb -> InterfaceColours.set(which, night, argb) },
            onDismiss = { picking = null },
        )
    }

    if (confirmingReset) {
        AlertDialog(
            onDismissRequest = { confirmingReset = false },
            containerColor = CreamDeep,
            title = { Text("استعادة الألوان الأصلية", fontSize = 18.sp, color = Charcoal) },
            text = {
                Text(
                    if (night) "تُعاد ألوان الوضع الليلي التي اخترتَها إلى ما كانت عليه في النسخة. أتريد ذلك؟"
                    else "تُعاد ألوان الوضع النهاري التي اخترتَها إلى ما كانت عليه في النسخة. أتريد ذلك؟",
                    fontSize = 15.sp,
                    color = Charcoal,
                    lineHeight = 24.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    InterfaceColours.reset(night)
                    confirmingReset = false
                }) { Text("استعادة", color = Terracotta) }
            },
            dismissButton = {
                TextButton(onClick = { confirmingReset = false }) { Text("إلغاء", color = Soft) }
            },
        )
    }
}

private fun roleName(role: String): String = when (role) {
    "ground" -> "الأرضية"
    "raised" -> "اللوحة المرتفعة"
    "border" -> "الخطّ الفاصل"
    "row" -> "الصفّ المختار"
    "ink" -> "النصّ"
    "soft" -> "النصّ الثاني"
    "accent" -> "لون التمييز"
    else -> "الشعار والكلمة"
}

@Composable
private fun ModeChip(label: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (on) Accent else Panel)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
    ) {
        Text(label, fontSize = 15.sp, color = if (on) Cream else Charcoal)
    }
}

/** The library as it will look: the mark, a line, a card, a chosen row and a button. */
@Composable
private fun Preview(colour: (String) -> Int) {
    val ground = Color(colour("ground"))
    val raised = Color(colour("raised"))
    val border = Color(colour("border"))
    val row = Color(colour("row"))
    val ink = Color(colour("ink"))
    val soft = Color(colour("soft"))
    val accent = Color(colour("accent"))
    val mark = Color(colour("mark"))

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ground)
            .padding(14.dp),
    ) {
        Text("المكتبة", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = mark)
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(border))
        Spacer(Modifier.height(12.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(raised)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text("رسالة الغفران", fontSize = 16.sp, color = ink)
            Spacer(Modifier.height(3.dp))
            Text("أبو العلاء المعرّي", fontSize = 12.sp, color = soft)
        }
        Spacer(Modifier.height(8.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(row)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text("الفهرست", fontSize = 16.sp, color = ink)
            Spacer(Modifier.height(3.dp))
            Text("ابن النديم", fontSize = 12.sp, color = soft)
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text("متابعة القراءة", fontSize = 13.sp, color = ground)
            }
            Spacer(Modifier.width(12.dp))
            Text("مؤخّرًا", fontSize = 13.sp, color = soft)
        }
    }
}

/**
 * The pairs that decide whether anything can be read, said plainly and named. He decides what to do
 * about them; nothing is refused and nothing is changed for him.
 */
@Composable
private fun Warnings(colour: (String) -> Int) {
    val pairs = listOf(
        Triple("النصّ", "الأرضية", 4.5),
        Triple("النصّ", "اللوحة المرتفعة", 4.5),
        Triple("النصّ", "الصفّ المختار", 4.5),
        Triple("النصّ الثاني", "الأرضية", 4.5),
        Triple("لون التمييز", "الأرضية", 3.0),
        Triple("الشعار والكلمة", "الأرضية", 3.0),
    )
    val roleOf = mapOf(
        "النصّ" to "ink",
        "النصّ الثاني" to "soft",
        "الأرضية" to "ground",
        "اللوحة المرتفعة" to "raised",
        "الصفّ المختار" to "row",
        "لون التمييز" to "accent",
        "الشعار والكلمة" to "mark",
    )
    val weak = pairs.mapNotNull { (a, b, least) ->
        val ratio = contrastRatio(colour(roleOf.getValue(a)), colour(roleOf.getValue(b)))
        if (ratio < least) Triple(a, b, ratio) else null
    }

    if (weak.isEmpty()) {
        Text(
            "كلُّ زوجٍ من هذه الألوان يُقرأ: النصُّ على ما تحته واضحٌ في اللوحتين.",
            fontSize = 13.sp,
            color = Soft,
            lineHeight = 22.sp,
        )
        return
    }

    Column(Modifier.fillMaxWidth()) {
        weak.forEach { (a, b, ratio) ->
            Text(
                "بين «$a» و«$b» تباينٌ مقداره ${String.format(Locale.US, "%.1f", ratio)}، وهو أقلُّ من أن يُقرأ بسهولة. اللونان كما اخترتَهما.",
                fontSize = 13.sp,
                color = Warn,
                lineHeight = 22.sp,
            )
            Spacer(Modifier.height(4.dp))
        }
    }
}
