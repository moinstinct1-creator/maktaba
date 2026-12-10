package app.maktaba.reader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.maktaba.reader.data.Library

/**
 * A file the library knows of and cannot open yet. It is listed rather than hidden, and it says so
 * here in one plain line, so a book he can see in his folder never simply vanishes from the app.
 */
@Composable
fun UnsupportedScreen(bookId: String, library: Library, onClose: () -> Unit) {
    var title by remember(bookId) { mutableStateOf("") }
    LaunchedEffect(bookId) { title = library.book(bookId)?.title.orEmpty() }

    Column(
        Modifier
            .fillMaxSize()
            .background(Cream)
            .safeDrawingPadding(),
    ) {
        TopBar(onMenu = {}, title = "المكتبة", onBack = onClose)
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 18.dp)) {
            if (title.isNotBlank()) {
                Text(title, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Charcoal)
                Spacer(Modifier.height(10.dp))
            }
            Text(
                "هذا الملف لا يُقرأ في المكتبة بعد. الكتاب باقٍ في مجلدك كما هو، ويمكنك تحويله إلى صيغةٍ تُقرأ ثم إضافته.",
                fontSize = 15.sp,
                color = Soft,
                lineHeight = 27.sp,
            )
        }
    }
}
