package app.maktaba.reader.data

import android.content.Context
import java.io.File

/**
 * The last time a page was read, and what came of it. It is written whether the reading worked or
 * failed, and it is read from «النصّاص» in the settings, so the reason a page would not read is
 * known from the phone itself — no cable, no log.
 */
object OcrLog {

    private fun file(context: Context): File = File(OcrModels.folder(context), "last.txt")

    fun write(context: Context, line: String) {
        runCatching { file(context).writeText(line) }
    }

    fun last(context: Context): String? =
        runCatching { file(context).readText().trim().ifEmpty { null } }.getOrNull()

    fun clear(context: Context) {
        runCatching { file(context).delete() }
    }
}
