import app.maktaba.reader.convert.PdfToEpub
import java.io.File
fun main() {
    for (p in listOf("/tmp/fix/ctl.pdf", "/tmp/durra.pdf")) {
        val r = PdfToEpub.convert(File(p), "تجربة")
        r.onSuccess { o ->
            val out = File("/tmp/fix/" + File(p).nameWithoutExtension + ".epub")
            out.writeBytes(o.bytes)
            println("$p pages=${o.pages} empty=${o.empty} images=${o.images} skipped=${o.skipped} bytes=${o.bytes.size} -> ${out.path}")
        }
        r.onFailure { println("$p error=${it.message}") }
    }
}
