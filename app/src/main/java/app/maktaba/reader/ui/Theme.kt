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
