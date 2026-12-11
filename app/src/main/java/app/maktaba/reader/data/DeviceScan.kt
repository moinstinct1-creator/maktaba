package app.maktaba.reader.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import java.io.File

/**
 * «الاطلاع على ملفات الجهاز»: the app looks through the phone's own files, finds what it can
 * read, and brings those in one after another, in the order it found them.
 *
 * Nothing here touches his files: a book that can be read where it lies stays where it lies, and
 * only the formats that have to be turned into another one are copied. The walk is bounded, so a
 * phone with tens of thousands of files is walked once and stops rather than running away. It also
 * reports as it goes and stops the moment it is asked to, so the screen never sits on a card that
 * has gone quiet.
 */
object DeviceScan {

    /** What the library truly opens. Anything else is not worth a second look on a whole phone. */
    val READABLE = setOf("epub", "pdf", "txt", "docx", "fb2", "cbz", "cbr", "mobi", "azw", "azw3")

    /** Folders that hold no books of his, or hold what the system keeps for itself. */
    private val PASSED_OVER = setOf("Android", "LOST.DIR", "Music", "Movies", "Recordings")

    /** How far the walk goes, and how much it is allowed to take on. */
    const val MAX_FILES = 2000
    const val MAX_DEPTH = 12
    const val MAX_FOLDERS = 20000

    class Found(
        /** The readable files, in the order the walk met them. */
        val files: List<File>,
        /** How many folders were opened. */
        val folders: Int,
        /** True when a limit or his own stop cut the walk before the phone ran out. */
        val stopped: Boolean,
    )

    /**
     * Walks [root] folder by folder, shallow before deep, so the nearest files are found first and
     * a limit cuts off the far end rather than the whole search. Each folder is read in name order,
     * so the same phone gives the same order twice.
     *
     * [hidden] takes in what starts with a dot as well. [stopped] is asked before every folder, so
     * a walk over a full card ends the moment he presses «إيقاف». [onStep] is told how many folders
     * have been opened and how many files found, once per folder, so the screen can say where the
     * search has reached.
     */
    fun walk(
        root: File,
        hidden: Boolean = false,
        stopped: () -> Boolean = { false },
        onStep: (folders: Int, files: Int) -> Unit = { _, _ -> },
    ): Found {
        val files = ArrayList<File>()
        var folders = 0
        var stoppedEarly = false
        val queue = ArrayDeque<Pair<File, Int>>()
        queue.add(root to 0)
        while (queue.isNotEmpty()) {
            if (stopped()) {
                stoppedEarly = true
                break
            }
            val (folder, depth) = queue.removeFirst()
            folders++
            if (folders > MAX_FOLDERS) {
                stoppedEarly = true
                break
            }
            val children = runCatching { folder.listFiles() }.getOrNull()
            if (children == null) {
                onStep(folders, files.size)
                continue
            }
            for (child in children.sortedBy { it.name.lowercase() }) {
                if (!hidden && child.name.startsWith(".")) continue
                if (child.isDirectory) {
                    if (depth >= MAX_DEPTH) continue
                    if (child.name in PASSED_OVER) continue
                    queue.add(child to depth + 1)
                } else {
                    val ext = child.name.substringAfterLast('.', "").lowercase()
                    if (ext !in READABLE) continue
                    if (child.length() <= 0L) continue
                    files.add(child)
                    if (files.size >= MAX_FILES) {
                        return Found(files, folders, true)
                    }
                }
            }
            onStep(folders, files.size)
        }
        return Found(files, folders, stoppedEarly)
    }

    /**
     * Whether the app is allowed to see the phone's files. Android 11 and later ask for this one
     * grant in the system settings; before that it is the ordinary read permission.
     */
    fun allowed(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            context.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }

    fun root(): File = Environment.getExternalStorageDirectory()
}
