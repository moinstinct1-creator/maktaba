import app.maktaba.reader.convert.EpubBuilder
import java.io.File
fun main() {
    val msg = try {
        val b = EpubBuilder("كتاب", "", "ar")
        b.chapter("c1.xhtml", "<p>Tom & Jerry</p>")
        b.build()
        "GUARD FAILED"
    } catch (e: Throwable) { "GUARD OK: " + e.message }
    File("/tmp/msg.txt").writeText(msg, Charsets.UTF_8)
    println("done")
}
