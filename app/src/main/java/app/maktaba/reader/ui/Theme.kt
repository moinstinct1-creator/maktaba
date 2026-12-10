package app.maktaba.reader.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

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
            outline = Border,
            outlineVariant = Border,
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
    // Every word in the app that does not name its own colour takes it from here. Left to itself
    // Compose falls back to black, which is right on the cream page and invisible on his brown: it
    // was the dark text on the dark chips, and one of the two browns he saw.
    CompositionLocalProvider(
        LocalContentColor provides if (MaktabaPalette.night) Charcoal else Ink,
    ) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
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

/**
 * The night ladder, role by role. One ground, one raised surface, one hairline, one row, two inks,
 * one accent and one beige for the mark. Every night value in the app comes from here, so no screen
 * invents its own black or its own shade of brown, and every step is a step that can be seen.
 */
private object Night {
    /** The base surface: the page behind everything. His own warm brown, not a black. */
    val ground = Color(0xFF221A15)
    /** A card, a bar, a raised block: a clear step above the ground. */
    val raised = Color(0xFF382A1F)
    /** The hairline between things: seen as a line, not as a shade of the surface. */
    val border = Color(0xFF57422F)
    /** The row he is standing on: a step above the raised surface, not a shade of it. */
    val row = Color(0xFF54402F)
    /** The ink. */
    val ink = Color(0xFFF3E7D3)
    /** The quieter ink: a second line, a hint, a count. */
    val soft = Color(0xFFC0AE96)
    /** His terracotta, lifted enough to read on the brown. */
    val accent = Color(0xFFE4936A)
    /** The beige his mark, his wordmark and the line under it are drawn in at night. */
    val mark = Color(0xFFE7D8B9)
}

/** The day ladder: the cream he drew, kept as the values every role falls back to. */
private object Day {
    val ground = Color(0xFFF8F2E4)
    val raised = Color(0xFFEFE3C8)
    val border = Color(0xFFEFE3C8)
    val row = Color(0xFFEFE3C8)
    val ink = Color(0xFF2C2620)
    val soft = Color(0xFF8A8175)
    val accent = Color(0xFFC0633C)
    val mark = Color(0xFF301D16)
}

/**
 * One role, in whichever palette the app is wearing, as he set it or as it shipped. Every colour
 * below comes through here, so one change in the editor reaches every screen that uses it.
 */
private fun role(name: String, night: Int, day: Int): Color {
    val on = MaktabaPalette.night
    return Color(InterfaceColours.value(name, on, if (on) night else day))
}

/**
 * What a role is when he has not changed it: the ladder this app shipped with, in the mode asked
 * for. The editor shows these, and «استعادة الألوان الأصلية» puts them back.
 */
internal fun defaultColour(role: String, night: Boolean): Int = (
    if (night) when (role) {
        "ground" -> Night.ground
        "raised" -> Night.raised
        "border" -> Night.border
        "row" -> Night.row
        "ink" -> Night.ink
        "soft" -> Night.soft
        "accent" -> Night.accent
        else -> Night.mark
    } else when (role) {
        "ground" -> Day.ground
        "raised" -> Day.raised
        "border" -> Day.border
        "row" -> Day.row
        "ink" -> Day.ink
        "soft" -> Day.soft
        "accent" -> Day.accent
        else -> Day.mark
    }
).toArgb()

/** The ground: the page behind everything. */
val Cream: Color get() = role("ground", Night.ground.toArgb(), Day.ground.toArgb())

/** The panel: a card, a bar, a raised block on the ground. */
val CreamDeep: Color get() = role("raised", Night.raised.toArgb(), Day.raised.toArgb())

/**
 * A block that sits on the ground: a settings group, a card, a sheet. Solid at night, because a
 * translucent panel over a brown ground makes a third brown that is neither the ground nor the
 * panel; by day it keeps the same quiet wash it had.
 */
val Panel: Color
    get() = if (MaktabaPalette.night) CreamDeep else CreamDeep.copy(alpha = 0.45f)

/**
 * The hairline between things. By day it is the same quiet tone the screens already used, so the
 * day is untouched; by night it is its own step, because a line drawn in the surface's own colour
 * is a line he cannot see.
 */
val Border: Color get() = role("border", Night.border.toArgb(), Day.border.toArgb())

/**
 * The row he is standing on. A clear step above the panel rather than a shade of it, so which row
 * he is on reads at a glance in both palettes.
 */
val RowActive: Color get() = role("row", Night.row.toArgb(), Day.row.toArgb())

/** His terracotta, kept for fills: a button, a bar, a mark. */
val Terracotta = Color(0xFFC0633C)

/** The same terracotta for letters and small icons on the ground, lifted at night to stay readable. */
val Accent: Color get() = role("accent", Night.accent.toArgb(), Day.accent.toArgb())

/**
 * A quiet terracotta wash: the tint behind a chosen row, a selected chip, a zone he is editing. The
 * same small percentage that reads on cream nearly vanishes on a dark ground, so at night it leans
 * on the colour harder while staying a wash and not a fill.
 */
fun terracottaWash(alpha: Float): Color =
    if (MaktabaPalette.night) Accent.copy(alpha = if (alpha < 0.5f) (alpha * 2.2f).coerceAtMost(0.5f) else alpha)
    else Color(0xFFC0633C).copy(alpha = alpha)

/** The ink: his charcoal by day, his cream by night. */
val Charcoal: Color get() = role("ink", Night.ink.toArgb(), Day.ink.toArgb())

/** The quieter ink: a second line, a hint, a count. */
val Soft: Color get() = role("soft", Night.soft.toArgb(), Day.soft.toArgb())

/**
 * The colour his mark, his wordmark and the line under it are drawn in. The artwork is his own
 * brown, which on the night ground is 1.07:1 — a tone sitting on its own tone, which is what he
 * saw. At night the same shapes are drawn in beige, at 12:1; by day the artwork is untouched.
 */
val MarkInk: Color get() = role("mark", Night.mark.toArgb(), Day.mark.toArgb())

/** A warning, kept legible on either ground: the only colour that is not his. */
val Warn: Color get() = if (MaktabaPalette.night) Color(0xFFF0A8A0) else Color(0xFF9B2C1E)

/**
 * A slider's two halves, told apart: his terracotta for where the value is, the border tone for the
 * rest of the track. Left to Material's own colours both halves take tones a step apart on the
 * brown, and where the value sits stops being visible.
 */
@Composable
fun maktabaSliderColors() = androidx.compose.material3.SliderDefaults.colors(
    thumbColor = Accent,
    activeTrackColor = Accent,
    inactiveTrackColor = Border,
    activeTickColor = Cream,
    inactiveTickColor = Soft,
    disabledThumbColor = Soft,
    disabledActiveTrackColor = Border,
    disabledInactiveTrackColor = Border,
)

/** The read part of a book's progress bar, measured from his own library design. */
val BookProgress: Color get() = if (MaktabaPalette.night) Color(0xFFD9A97A) else Color(0xFF5B421E)
