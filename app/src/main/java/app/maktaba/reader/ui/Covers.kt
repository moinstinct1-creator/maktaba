package app.maktaba.reader.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import app.maktaba.reader.R
import androidx.compose.ui.unit.dp
import java.io.File

/** The font the default cover is written in: it carries Arabic and its marks, so no empty boxes. */
private val Amiri = FontFamily(
    Font(R.font.amiri_regular, FontWeight.Normal),
    Font(R.font.amiri_bold, FontWeight.Medium),
)

fun decodeCover(path: String, maxWidth: Int = 420): Bitmap? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    while (bounds.outWidth > 0 && bounds.outWidth / sample > maxWidth) sample *= 2
    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
} catch (e: Exception) {
    null
}

/**
 * A book's cover. When the file carries none, the cover is still a cover: a plain card in the
 * app's own colours with the title and the author written on it, so nothing in the library is a
 * grey rectangle. Only EPUB can be missing one, since it is the only format we open.
 */
@Composable
fun Cover(
    path: String?,
    title: String = "",
    author: String = "",
    modifier: Modifier = Modifier,
) {
    val bitmap = remember(path) {
        if (path != null && File(path).exists()) decodeCover(path) else null
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    } else {
        // No cover in the file, so the cover is made here: plain, in the app's colours, with the
        // title and the author written on it. The writing sizes itself to whatever the book is
        // called, and it is set in Amiri, which carries Arabic and its marks, so no word can come
        // out as empty boxes.
        Box(
            modifier
                .background(Cream)
                .padding(9.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .border(1.dp, CreamDeep, RoundedCornerShape(3.dp))
                    .padding(horizontal = 9.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                FitText(
                    text = title.ifBlank { "بلا عنوان" },
                    maxLines = 5,
                    weight = FontWeight.Medium,
                    color = Charcoal,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
                if (author.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier
                            .width(24.dp)
                            .height(1.dp)
                            .background(CreamDeep),
                    )
                    Spacer(Modifier.height(8.dp))
                    FitText(
                        text = author,
                        maxLines = 2,
                        weight = FontWeight.Normal,
                        color = Soft,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 34.dp),
                    )
                }
            }
        }
    }
}

/**
 * Writing that fits its box: the largest size in a sensible range that still holds every word, so
 * a long title shrinks instead of being cut and a short one stays readable.
 */
@Composable
private fun FitText(
    text: String,
    maxLines: Int,
    weight: FontWeight,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val widthPx = constraints.maxWidth
        val heightPx = constraints.maxHeight
        var size = 20f
        var chosen = 9f
        while (size >= 9f) {
            val result = measurer.measure(
                text = AnnotatedString(text),
                style = TextStyle(
                    fontFamily = Amiri,
                    fontWeight = weight,
                    fontSize = size.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = (size * 1.35f).sp,
                ),
                constraints = Constraints(maxWidth = widthPx),
                maxLines = maxLines,
            )
            val fitsHeight = heightPx <= 0 || result.size.height <= heightPx
            if (fitsHeight && !result.hasVisualOverflow) {
                chosen = size
                break
            }
            size -= 1f
        }
        Text(
            text = text,
            color = color,
            textAlign = TextAlign.Center,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                fontFamily = Amiri,
                fontWeight = weight,
                fontSize = chosen.sp,
                lineHeight = (chosen * 1.35f).sp,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier) {
    Box(
        modifier
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(CreamDeep)
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .background(BookProgress)
        )
    }
}
