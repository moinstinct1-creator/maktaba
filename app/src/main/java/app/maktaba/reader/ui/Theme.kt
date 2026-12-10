package app.maktaba.reader.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

val Ink = Color(0xFF2A2118)
val Paper = Color(0xFFFBF7EE)
val PaperDeep = Color(0xFFF2E7CE)
val Leather = Color(0xFF6B4B1E)
val Muted = Color(0xFF8A7A63)

@Composable
fun MaktabaTheme(content: @Composable () -> Unit) {
    // The material pieces the app borrows — a slider, a dialog surface, a text field — take the
    // same two palettes, so nothing stays pale inside a dark screen.
    val scheme = if (MaktabaPalette.night) {
        darkColorScheme(
            primary = Accent,
            onPrimary = Color(0xFF221A15),
            background = Cream,
            onBackground = Charcoal,
            surface = CreamDeep,
            onSurface = Charcoal,
            surfaceVariant = RowActive,
            onSurfaceVariant = Soft,
            secondaryContainer = RowActive,
            onSecondaryContainer = Charcoal,
            primaryContainer = RowActive,
            onPrimaryContainer = Charcoal,
        )
    } else {
        lightColorScheme(
            primary = Leather,
            onPrimary = Color.White,
            background = Paper,
            onBackground = Ink,
            surface = Color(0xFFFFFDF7),
            onSurface = Ink,
            surfaceVariant = PaperDeep,
            onSurfaceVariant = Muted,
            primaryContainer = PaperDeep,
            onPrimaryContainer = Ink,
            secondaryContainer = PaperDeep,
            onSecondaryContainer = Ink,
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

// The library's own palette, from his designs. Kept separate from the reader's colours so the
// reading screen does not change when the library is restyled.
//
// Two sets of the same colours: the cream day he drew, and his own night — a warm dark ground, not a
// black one, with the same terracotta and the same cream kept for the letters. Every value below is
// read through a single switch, so no screen can be left behind in the wrong palette.

/** Which of the two palettes the app is wearing right now. */
object MaktabaPalette {
    var night by mutableStateOf(false)
        internal set
}

/** The ground: the page behind everything. */
val Cream: Color get() = if (MaktabaPalette.night) Color(0xFF221A15) else Color(0xFFF8F2E4)

/** The panel: a card, a bar, a raised block on the ground. */
val CreamDeep: Color get() = if (MaktabaPalette.night) Color(0xFF2F241C) else Color(0xFFEFE3C8)

/**
 * The row he is standing on. A clear step above the panel rather than a shade of it, so which row
 * he is on reads at a glance in both palettes.
 */
val RowActive: Color get() = if (MaktabaPalette.night) Color(0xFF5A4233) else Color(0xFFEFE3C8)

/** His terracotta, kept for fills: a button, a bar, a mark. */
val Terracotta = Color(0xFFC0633C)

/** The same terracotta for letters and small icons on the ground, lifted at night to stay readable. */
val Accent: Color get() = if (MaktabaPalette.night) Color(0xFFE4936A) else Color(0xFFC0633C)

/**
 * A quiet terracotta wash: the tint behind a chosen row, a selected chip, a zone he is editing. The
 * same small percentage that reads on cream nearly vanishes on a dark ground, so at night it leans
 * on the colour harder while staying a wash and not a fill.
 */
fun terracottaWash(alpha: Float): Color =
    if (MaktabaPalette.night) Accent.copy(alpha = if (alpha < 0.5f) (alpha * 2.2f).coerceAtMost(0.5f) else alpha)
    else Color(0xFFC0633C).copy(alpha = alpha)

/** The ink: his charcoal by day, his cream by night. */
val Charcoal: Color get() = if (MaktabaPalette.night) Color(0xFFF3E7D3) else Color(0xFF2C2620)

/** The quieter ink: a second line, a hint, a count. */
val Soft: Color get() = if (MaktabaPalette.night) Color(0xFFC0AE96) else Color(0xFF8A8175)

/** A warning, kept legible on either ground: the only colour that is not his. */
val Warn: Color get() = if (MaktabaPalette.night) Color(0xFFF0A8A0) else Color(0xFF9B2C1E)

/** The read part of a book's progress bar, measured from his own library design. */
val BookProgress: Color get() = if (MaktabaPalette.night) Color(0xFFD9A97A) else Color(0xFF5B421E)
