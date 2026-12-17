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
     * Installs a model from a file he already has (a download of his own, or a copy from a
     * computer): the file's size and the SHA-256 pinned above are what decide, never its name, so
     * the right file goes in the right place even when it was picked under another name — and a
     * file that is neither is refused with what it is. No network.
     */
    fun installFrom(context: Context, uri: android.net.Uri, wanted: Model? = null): Result<String> = runCatching {
        val temp = File(folder(context), "from-file.part")
        temp.delete()
        context.contentResolver.openInputStream(uri)?.use { input ->
            temp.outputStream().use { output -> input.copyTo(output) }
        } ?: error("تعذّر فتح الملف.")
        val size = temp.length()
        val digest = MessageDigest.getInstance("SHA-256")
        temp.inputStream().use { input ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        // (the file says which half it is; the row he tapped only says which one he meant)
        val model = MODELS.firstOrNull { it.sha256.equals(hash, ignoreCase = true) }
        if (model == null) {
            temp.delete()
            val wrong = when {
                size == READER.bytes || size == FINDER.bytes -> "حجم الملف صحيح لكن بصمته لا تطابق الموعود؛ لم يُثبَّت."
                else -> "هذا ليس أحد ملفَّي وارقة (${size / 1048576.0} م.ب)."
            }
            error(wrong)
        }
        if (model != wanted && wanted != null) {
            // (he picked the other half: it goes where it belongs, and the screen says which)
        }
        val target = file(context, model)
        target.delete()
        if (!temp.renameTo(target)) {
            temp.delete()
            error("تعذّر تثبيت النموذج.")
        }
        note(context)
        model.id
    }

    /** The most recently fetched share of a model waiting for the rest, 0 when none is waiting. */
    fun partialBytes(context: Context, model: Model): Long =
        File(folder(context), "${model.id}.part").takeIf { it.isFile }?.length() ?: 0L

    /**
     * Fetches one model, carrying on from what a last attempt left. It lands beside the real one
     * under a temporary name and only takes its place when it is the size and the hash it was
     * promised as; a connection that drops halfway leaves the part it reached, so the next attempt
     * asks for the rest instead of starting again from nothing (a phone in Egypt lost the whole
     * eighteen megabytes to one drop, every time).
     *
     * `onProgress` is told how many bytes are on disk now, not a share.
     */
    fun download(
        context: Context,
        model: Model,
        onProgress: (Long) -> Unit = {},
    ): Result<String> = runCatching {
        val temp = File(folder(context), "${model.id}.part")
        var have = temp.takeIf { it.isFile }?.length() ?: 0L
        if (have > model.bytes) {
            temp.delete()
            have = 0L
        }
        val digest = MessageDigest.getInstance("SHA-256")
        if (have > 0L) {
            // (the part already on disk goes into the hash first: the finished file is judged whole)
            temp.inputStream().use { input ->
                val buffer = ByteArray(128 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
        }
        if (have < model.bytes) {
            val connection = (URL(model.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 120_000
                instanceFollowRedirects = true
                if (have > 0L) setRequestProperty("Range", "bytes=$have-")
            }
            try {
                connection.connect()
                val code = connection.responseCode
                // (a server that will not carry on gives the whole file again: start from nothing)
                val carryingOn = code == HttpURLConnection.HTTP_PARTIAL && have > 0L
                if (code !in 200..299) error("تعذّر التنزيل (${code}).")
                if (!carryingOn && have > 0L) {
                    temp.delete()
                    have = 0L
                    digest.reset()
                }
                connection.inputStream.use { input ->
                    java.io.FileOutputStream(temp, carryingOn).use { output ->
                        val buffer = ByteArray(128 * 1024)
                        var done = have
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            done += read
                            onProgress(done)
                        }
                    }
                }
            } finally {
                connection.disconnect()
            }
        }
        if (temp.length() != model.bytes) {
            // (the part stays: what arrived is what the next attempt carries on from)
            error("الملف جاء بحجم مختلف عن الموعود (${temp.length()} من ${model.bytes})؛ لم يُثبَّت بعد.")
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        if (!hash.equals(model.sha256, ignoreCase = true)) {
            temp.delete()
            error("بصمة الملف لا تطابق الموعود؛ لم يُثبَّت.")
        }
        if (!temp.renameTo(file(context, model))) {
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
