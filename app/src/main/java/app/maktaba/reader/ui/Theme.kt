package app.maktaba.reader.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Ink = Color(0xFF2A2118)
val Paper = Color(0xFFFBF7EE)
val PaperDeep = Color(0xFFF2E7CE)
val Leather = Color(0xFF6B4B1E)
val Muted = Color(0xFF8A7A63)

@Composable
fun MaktabaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Leather,
            onPrimary = Color.White,
            background = Paper,
            onBackground = Ink,
            surface = Color(0xFFFFFDF7),
            onSurface = Ink,
            surfaceVariant = PaperDeep,
            onSurfaceVariant = Muted,
        ),
        content = content,
    )
}

// The library's own palette, from his designs. Kept separate from the reader's colours so the
// reading screen does not change when the library is restyled.
val Cream = Color(0xFFF8F2E4)
val CreamDeep = Color(0xFFEFE3C8)
val Terracotta = Color(0xFFC0633C)
val Charcoal = Color(0xFF2C2620)

/** The read part of a book's progress bar, measured from his own library design. */
val BookProgress = Color(0xFF5B421E)
val Soft = Color(0xFF8A8175)
