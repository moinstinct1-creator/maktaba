// What the ink file does when it is there, when it is missing, and when it is not something this
// build can read: written down as cases and run against disposable files in a temporary folder.
import app.maktaba.reader.pdf.InkStore
import app.maktaba.reader.pdf.LoadedInk
import java.io.File

private fun json(layers: String) = """{"pages":{"0":[$layers]}}"""

private fun layer(id: String, visible: Boolean, body: String) =
    """{"id":"$id","name":"طبقة","visible":$visible$body}"""

private val legacyFile = json(
    layer(
        "layer-ink", true,
        ""","strokes":[{"id":1700000000002,"nib":"Fountain","colour":-360334,"width":0.02,""" +
            """"highlighter":true,"alpha":0.34,"points":[0.18,0.42,0.5,0.42,0.82,0.42]}],""" +
            """"texts":[{"id":1700000000003,"x":0.22,"y":0.55,"text":"نصّ قديم يجب أن يبقى قابلًا للتعديل",""" +
            """"size":0.026,"colour":-16777216,"wide":0.86,"high":0.06}]""",
    ) + "," + layer(
        "layer-hidden", false,
        ""","strokes":[{"id":1700000000004,"nib":"Fountain","colour":-65536,"width":0.004,""" +
            """"highlighter":false,"alpha":1.0,"points":[0.3,0.7,0.32,0.72,0.34,0.74]}]""",
    ),
)

fun main(args: Array<String>) {
    var failed = 0
    fun check(name: String, ok: Boolean) {
        println((if (ok) "ok   " else "FAIL ") + name)
        if (!ok) failed++
    }

    val root = File(args.firstOrNull() ?: (System.getProperty("java.io.tmpdir") + "/inkcheck"))
    root.deleteRecursively()
    root.mkdirs()
    val store = InkStore(root)

    // 1. No file at all.
    check("a book with no file reads as absent", store.read("fresh") is LoadedInk.Absent)
    check("and its pages are none", store.load("fresh").isEmpty())

    // 2. A valid legacy file, read whole, and written back without losing anything.
    val legacy = File(root, "legacy-book.json")
    legacy.writeText(legacyFile)
    val before = legacy.readBytes()
    val read = store.read("legacy-book")
    check("a valid legacy file reads as read", read is LoadedInk.Read)
    val pages = (read as? LoadedInk.Read)?.pages ?: emptyMap()
    val layers = pages[0] ?: emptyList()
    check("its two layers are there", layers.size == 2)
    check("the hidden layer is still hidden", layers.firstOrNull { it.id == "layer-hidden" }?.visible == false)
    check(
        "the box keeps its words, size and size on the page",
        layers.firstOrNull { it.id == "layer-ink" }?.texts?.firstOrNull()?.let {
            it.text == "نصّ قديم يجب أن يبقى قابلًا للتعديل" &&
                kotlin.math.abs(it.size - 0.026f) < 0.0001f &&
                kotlin.math.abs(it.wide - 0.86f) < 0.0001f &&
                kotlin.math.abs(it.high - 0.06f) < 0.0001f
        } == true,
    )
    check("reading did not touch the file", legacy.readBytes().contentEquals(before))
    check("the pages are worth writing", InkStore.writable(pages))
    check("writing them back succeeds", store.save("legacy-book", pages))
    check("no half-written file is left beside it", !File(root, "legacy-book.json.next").exists())
    val again = (store.read("legacy-book") as? LoadedInk.Read)?.pages ?: emptyMap()
    check("and they come back the same", again == pages)

    // 3. A file that is there but cannot be read: left exactly as it is.
    val cut = File(root, "cut.json")
    cut.writeText(legacyFile.take(legacyFile.length / 2))
    val cutBefore = cut.readBytes()
    check("a half-written file reads as unreadable", store.read("cut") is LoadedInk.Unreadable)
    check("its bytes are untouched by the read", cut.readBytes().contentEquals(cutBefore))

    // 4. A shape this build does not know.
    val odd = File(root, "odd.json")
    odd.writeText("""{"pages":{"first":[]}}""")
    check("a page key that is not a number reads as unreadable", store.read("odd") is LoadedInk.Unreadable)

    // 5. Nothing malformed is written over a good file.
    val good = File(root, "legacy-book.json")
    val goodBefore = good.readBytes()
    val broken = mapOf(0 to listOf(app.maktaba.reader.pdf.InkLayer("", "طبقة")))
    check("a layer with no id is not worth writing", !InkStore.writable(broken))
    check("and the write is refused", !store.save("legacy-book", broken))
    check("so the good file is still there, unchanged", good.readBytes().contentEquals(goodBefore))

    // 6. A version this build does not write is not read, and so cannot be rewritten lossily.
    val newer = File(root, "newer.json")
    newer.writeText("""{"version":2,"pages":{"0":[]}}""")
    val newerBefore = newer.readBytes()
    check("a file from a newer shape reads as unreadable", store.read("newer") is LoadedInk.Unreadable)
    check("and its bytes are untouched", newer.readBytes().contentEquals(newerBefore))
    val sameVersion = File(root, "v1.json")
    sameVersion.writeText("""{"version":1,"pages":{"0":[]}}""")
    check("the shape this build writes reads as read", store.read("v1") is LoadedInk.Read)
    store.save("stamped", pages)
    check(
        "what it writes carries its own version",
        File(root, "stamped.json").readText().contains("\"version\":1"),
    )

    val extra = File(root, "extra.json")
    extra.writeText("""{"version":1,"pages":{"0":[]},"notes":{"a":1}}""")
    check("a field this build does not know reads as unreadable", store.read("extra") is LoadedInk.Unreadable)

    // 7. Nested fields this build does not write: the file is left alone rather than rewritten.
    val nested = File(root, "nested.json")
    nested.writeText(
        """{"version":1,"pages":{"0":[{"id":"layer-ink","name":"طبقة","visible":true,""" +
            """"strokes":[],"texts":[],"colour":-1}]}}""",
    )
    val nestedBefore = nested.readBytes()
    check("an unknown field inside a layer reads as unreadable", store.read("nested") is LoadedInk.Unreadable)
    check("and that file is untouched", nested.readBytes().contentEquals(nestedBefore))

    // 8. The older shape of a box: a plain «bold» flag and no «weight», which must still read.
    val oldBox = File(root, "old-box.json")
    oldBox.writeText(
        """{"pages":{"0":[{"id":"layer-1","name":"طبقة","visible":true,"strokes":[],""" +
            """"texts":[{"id":1,"x":0.2,"y":0.3,"text":"قديم","size":0.03,"colour":-1,"bold":true}]}]}}""",
    )
    val oldRead = (store.read("old-box") as? LoadedInk.Read)?.pages?.get(0)?.flatMap { it.texts }
    check("a box with the old bold flag still reads", oldRead?.size == 1)
    check("and its bold becomes the heaviest weight", oldRead?.firstOrNull()?.weight == 2)
    check("and a file with no version is still writable", store.save("old-box", store.load("old-box")))

    // 9. The oldest shape: a layer with no «visible», a stroke with only the fields it needs.
    val oldest = File(root, "oldest.json")
    oldest.writeText(
        """{"pages":{"0":[{"id":"layer-1","name":"طبقة","strokes":[""" +
            """{"id":9,"colour":-1,"width":0.01,"points":[0.1,0.1,0.2,0.2]}],"texts":[]}]}}""",
    )
    val oldestRead = (store.read("oldest") as? LoadedInk.Read)?.pages?.get(0)
    check("a layer with no «visible» reads as visible", oldestRead?.firstOrNull()?.visible == true)
    check("a stroke with no nib reads as the fountain pen", oldestRead?.firstOrNull()?.strokes?.firstOrNull()?.nib?.name == "Fountain")
    check("a stroke with no alpha keeps the highlighter's own", oldestRead?.firstOrNull()?.strokes?.firstOrNull()?.alpha == 0.32f)
    check("and that file can be written again", store.save("oldest", store.load("oldest")))

    // 10. A real fixture, when one is named on the command line.
    args.getOrNull(1)?.let { path ->
        val real = File(path)
        val copy = File(root, "real.json")
        real.copyTo(copy, overwrite = true)
        val readReal = store.read("real")
        check("the real fixture reads as read", readReal is LoadedInk.Read)
        val realPages = (readReal as? LoadedInk.Read)?.pages ?: emptyMap()
        check("it holds one page", realPages.keys == setOf(0))
        check(
            "with its box and its hidden layer",
            realPages[0]?.flatMap { it.texts }?.any { it.text.isNotBlank() } == true &&
                realPages[0]?.any { !it.visible } == true,
        )
        check("the real file is untouched by reading it", real.readBytes().contentEquals(copy.readBytes()))
    }

    println(if (failed == 0) "all cases passed" else "$failed case(s) failed")
    root.deleteRecursively()
    if (failed != 0) kotlin.system.exitProcess(1)
}
