package app.maktaba.reader.convert

import android.content.Context
import java.io.File

/**
 * A PDF in, a Word file out. The text is gathered the same way as for EPUB — page by page from the
 * file's own text layer — and then written by the Word writer the library already has, so both
 * directions share one writer and one set of limits.
 */
object PdfToDocx {

    const val KEEPS = "يبقى: النصّ مرتّبًا في فصول، والعناوين المكتشفة بحجم خطّها، والصور، " +
        "والحواشي حواشيَ حقيقية في Word."

    const val LOSS = "يضيع: شكل الصفحة ومقاسها، والحواشي تُدمج في النصّ قبل أن تُكتب، " +
        "ويُبنى المستند بالخطّ والحجم والهوامش التي تختارها الآن."

    const val LIMIT = "وما لا تحمله الصيغة: الجدول (يُكتب نصًّا)، والرسم المتجه، وصورة JPEG2000، " +
        "والصفحة المصوّرة بلا طبقة نصّ."

    fun convert(
        context: Context,
        file: File,
        title: String,
        look: PdfLook,
        onProgress: (Float) -> Unit = {},
    ): Result<android.net.Uri> = runCatching {
        val epub = PdfToEpub.convert(file, title) { onProgress(it * 0.5f) }.getOrThrow()
        val temp = File(context.cacheDir, "pdf-to-docx-${System.currentTimeMillis()}.epub")
        try {
            temp.writeBytes(epub.bytes)
            EpubToDocx.convert(context, temp, title, look) { onProgress(0.5f + it * 0.5f) }.getOrThrow()
        } finally {
            temp.delete()
        }
    }
}
