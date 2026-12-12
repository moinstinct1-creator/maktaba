package app.maktaba.reader.data

import android.content.Context
import android.net.Uri
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * «النصّاص»: the recognition models, kept the way the dictionaries are — each language its own
 * file, downloaded on his tap or installed from a file he already has, with its size shown before
 * anything is fetched and a delete after.
 */
object OcrModels {

    data class Model(
        val id: String,
        val name: String,
        val bytes: Long,
        val url: String,
    )

    /**
     * The accurate set from tessdata_best, measured at the source: ara 12,603,724 bytes and eng
     * 15,400,601 bytes. Apache-2.0, and the pack carries that licence and its address beside it.
     */
    val MODELS = listOf(
        Model(
            id = "ara",
            name = "العربية",
            bytes = 12_603_724L,
            url = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_best/main/ara.traineddata",
        ),
        Model(
            id = "eng",
            name = "الإنجليزية",
            bytes = 15_400_601L,
            url = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_best/main/eng.traineddata",
        ),
    )

    fun folder(context: Context): File = File(context.filesDir, "ocr").apply { mkdirs() }

    fun file(context: Context, id: String): File = File(folder(context), "$id.traineddata")

    fun installed(context: Context, id: String): Boolean = file(context, id).isFile

    /** The languages that are on the phone, as tesseract names them together: «ara+eng». */
    fun installedLanguages(context: Context): String =
        MODELS.filter { installed(context, it.id) }.joinToString("+") { it.id }

    fun remove(context: Context, id: String): Boolean = file(context, id).delete()

    fun licenceText(context: Context, id: String): String? =
        runCatching { File(folder(context), "$id.txt").readText() }.getOrNull()

    /** From a file he already has: the same .traineddata, whatever its name. */
    fun installFrom(context: Context, uri: Uri, id: String): Result<String> = runCatching {
        val target = file(context, id)
        val temp = File(folder(context), "$id.new")
        context.contentResolver.openInputStream(uri)?.use { input ->
            temp.outputStream().use { output -> input.copyTo(output) }
        } ?: error("تعذّر فتح الملف.")
        if (temp.length() < 100_000L) {
            temp.delete()
            error("الملف ليس نموذجًا (أصغر من أن يكون واحدًا).")
        }
        if (!temp.renameTo(target)) error("تعذّر تثبيت النموذج.")
        note(context, id)
        id
    }

    fun download(context: Context, model: Model, onProgress: (Float) -> Unit = {}): Result<String> =
        runCatching {
            val temp = File(folder(context), "${model.id}.new")
            val connection = (URL(model.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 60_000
                instanceFollowRedirects = true
            }
            try {
                connection.connect()
                val code = connection.responseCode
                if (code !in 200..299) error("تعذّر التنزيل (${code}).")
                val total = connection.contentLengthLong
                connection.inputStream.use { input ->
                    temp.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            done += read
                            if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
            } finally {
                connection.disconnect()
            }
            if (!temp.renameTo(file(context, model.id))) error("تعذّر تثبيت النموذج.")
            note(context, model.id)
            model.id
        }

    /** Beside each model, where it came from and under what licence, as the dictionary packs do. */
    private fun note(context: Context, id: String) {
        val model = MODELS.firstOrNull { it.id == id } ?: return
        runCatching {
            File(folder(context), "$id.txt").writeText(
                "Model: $id\n" +
                    "Source: ${model.url}\n" +
                    "Licence: Apache-2.0 (tesseract-ocr/tessdata_best)\n" +
                    "The file is unmodified.\n",
            )
        }
    }
}
