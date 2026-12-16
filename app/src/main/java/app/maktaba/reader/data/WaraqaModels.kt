package app.maktaba.reader.data

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * «وارقة»: the second recogniser's two models, kept beside «النصّاص»'s own and fetched the same way
 * — on his tap, once, with the size shown before anything moves, and offline for good afterwards.
 *
 * They are not bundled in the app on purpose. The pair is 18.3 MiB, and a reader that carries every
 * model it might ever use is a reader that is heavy before it has read a page. The files are pinned
 * by their SHA-256, so a download that arrives damaged or is replaced upstream is refused rather
 * than loaded: a wrong model reads wrong words and says nothing.
 *
 * Licences: the reader and the line finder are Apache-2.0 (Waraqa, and PaddleOCR's PP-OCRv5 for the
 * finder). The notice written beside them carries both, as the dictionary packs do.
 */
object WaraqaModels {

    data class Model(
        val id: String,
        val name: String,
        val bytes: Long,
        val sha256: String,
        val url: String,
        val licence: String,
    )

    /** The small pair: the int8 reader measured equal to the full one, and the line finder. */
    val READER = Model(
        id = "waraqa-reader",
        name = "قارئ الأسطر (وارقة v1 int8)",
        bytes = 14_430_201L,
        sha256 = "37acb6288f5d557b0dbf16cbd864baa7aedd6cd10e630fbf8f4f2b5ce5b9f8a6",
        url = "https://huggingface.co/ieasybooks-org/waraqa/resolve/main/models/v1-int8.onnx",
        licence = "Apache-2.0 — Waraqa v1, iEasyBooks",
    )

    val FINDER = Model(
        id = "waraqa-lines",
        name = "مكتشف الأسطر (PP-OCRv5)",
        bytes = 4_826_590L,
        sha256 = "6e58ad7b36ebe196f8dfabc26bb5a47e2dde247d8aba0c084149a00ef67af85e",
        url = "https://huggingface.co/ieasybooks-org/waraqa/resolve/main/book/lines.onnx",
        licence = "Apache-2.0 — PaddleOCR PP-OCRv5 detector",
    )

    val MODELS = listOf(READER, FINDER)

    /** What both files weigh together, for the line that asks him before anything is fetched. */
    val totalBytes: Long = MODELS.sumOf { it.bytes }

    fun folder(context: Context): File = File(context.filesDir, "waraqa").apply { mkdirs() }

    fun file(context: Context, model: Model): File = File(folder(context), "${model.id}.onnx")

    fun installed(context: Context, model: Model): Boolean {
        val file = file(context, model)
        return file.isFile && file.length() == model.bytes
    }

    /** Both halves are needed: a reader with no line finder has nothing to read. */
    fun installed(context: Context): Boolean = MODELS.all { installed(context, it) }

    fun remove(context: Context, model: Model): Boolean = file(context, model).delete()

    /**
     * Fetches one model. It lands beside the real one under a temporary name and only takes its
     * place when it is the size and the hash it was promised as; a connection that drops halfway
     * leaves nothing behind that the engine could mistake for a model.
     */
    fun download(
        context: Context,
        model: Model,
        onProgress: (Float) -> Unit = {},
    ): Result<String> = runCatching {
        val temp = File(folder(context), "${model.id}.part")
        temp.delete()
        val connection = (URL(model.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 120_000
            instanceFollowRedirects = true
        }
        try {
            connection.connect()
            val code = connection.responseCode
            if (code !in 200..299) error("تعذّر التنزيل (${code}).")
            val total = connection.contentLengthLong.takeIf { it > 0 } ?: model.bytes
            val digest = MessageDigest.getInstance("SHA-256")
            connection.inputStream.use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(128 * 1024)
                    var done = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        done += read
                        onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            if (temp.length() != model.bytes) {
                temp.delete()
                error("الملف جاء بحجم مختلف عن الموعود؛ لم يُثبَّت.")
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            if (!hash.equals(model.sha256, ignoreCase = true)) {
                temp.delete()
                error("بصمة الملف لا تطابق الموعود؛ لم يُثبَّت.")
            }
        } finally {
            connection.disconnect()
        }
        if (!temp.renameTo(file(context, model))) {
            temp.delete()
            error("تعذّر تثبيت النموذج.")
        }
        note(context)
        model.id
    }

    /** Beside the models: where they came from and under what licence, as the dictionaries do. */
    private fun note(context: Context) {
        runCatching {
            File(folder(context), "NOTICE.txt").writeText(
                buildString {
                    append("Waraqa — Arabic OCR for printed books\n")
                    append("Source: https://github.com/ieasybooks/waraqa\n")
                    append("Models: https://huggingface.co/ieasybooks-org/waraqa\n")
                    MODELS.forEach { append("\n${it.name}\n  ${it.url}\n  ${it.licence}\n  sha256 ${it.sha256}\n") }
                    append("\nThe files are unmodified. Apache License 2.0 applies to each of them.\n")
                },
            )
        }
    }

    fun notice(context: Context): String? =
        runCatching { File(folder(context), "NOTICE.txt").readText() }.getOrNull()
}
