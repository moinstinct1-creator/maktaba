package app.maktaba.reader.ui

import android.content.res.AssetManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

/** The files the app ships its own face in: the same ones the reader hands to the navigator. */
const val AMIRI_REGULAR = "fonts/Amiri-Regular.ttf"
const val AMIRI_BOLD = "fonts/Amiri-Bold.ttf"

/**
 * The face the app writes in and draws its covers with: Arabic and its marks. It is read from the
 * one copy the APK carries, in assets, instead of a second copy under res — the same bytes twice
 * cost the file half a megabyte and buy nothing.
 */
fun amiriFamily(assets: AssetManager): FontFamily = FontFamily(
    Font(AMIRI_REGULAR, assets, FontWeight.Normal),
    Font(AMIRI_BOLD, assets, FontWeight.Bold),
)

@Composable
fun rememberAmiri(): FontFamily {
    val assets = LocalContext.current.assets
    return remember(assets) { amiriFamily(assets) }
}
