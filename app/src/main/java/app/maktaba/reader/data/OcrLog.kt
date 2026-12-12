package app.maktaba.reader.data

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What the reader has done, attempt by attempt, with the hour of each. It is written whether the
 * reading worked, failed, or was cut short, and it is read from «النصّاص» in the settings — so the
 * reason a page would not read, and the moment reading stopped, are known from the phone itself.
 */
object OcrLog {

    /** Enough to see the last successful reading and the first that stopped after it. */
    private const val KEEP = 60

    private fun file(context: Context): File = File(OcrModels.folder(context), "log.txt")

    fun append(context: Context, line: String) {
        runCatching {
            val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
            val kept = if (file(context).isFile) file(context).readLines() else emptyList()
            val all = (kept + "$stamp  $line").takeLast(KEEP)
            file(context).writeText(all.joinToString("\n"))
        }
    }

    /** The newest line first, so the last thing that happened is the first thing he reads. */
    fun last(context: Context): List<String> =
        runCatching {
            if (file(context).isFile) file(context).readLines().reversed() else emptyList()
        }.getOrDefault(emptyList())

    fun clear(context: Context) {
        runCatching { file(context).delete() }
    }
}
