package app.maktaba.reader.ui

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Label
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Window
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import org.json.JSONArray
import org.json.JSONObject

/**
 * One window in the drawer. The built-in ones carry the names he wrote on his design; the ones he
 * creates carry the name he types. A window he has not described yet opens a plain page with its
 * name and icon and nothing else.
 */
data class Window(
    val id: String,
    val label: String,
    /** What the window is for, in his own words. Empty on the built-in windows he has not described. */
    val description: String = "",
    val icon: String,
    val shown: Boolean,
    val builtIn: Boolean,
    val home: Boolean = false,
    val trashed: Boolean = false,
)

/** The icons he can choose from when he adds a window. Keys are stored, so they must never change. */
object WindowIcons {
    val all: List<Pair<String, ImageVector>> = listOf(
        "book" to Icons.Outlined.MenuBook,
        "star" to Icons.Outlined.StarBorder,
        "schedule" to Icons.Outlined.Schedule,
        "done" to Icons.Outlined.DoneAll,
        "person" to Icons.Outlined.PersonOutline,
        "library" to Icons.Outlined.LibraryBooks,
        "layers" to Icons.Outlined.Layers,
        "folder" to Icons.Outlined.FolderOpen,
        "delete" to Icons.Outlined.DeleteOutline,
        "label" to Icons.Outlined.Label,
        "bookmark" to Icons.Outlined.BookmarkBorder,
        "note" to Icons.Outlined.StickyNote2,
        "search" to Icons.Outlined.Search,
        "list" to Icons.Outlined.FormatListBulleted,
        "window" to Icons.Outlined.Window,
    )

    fun of(key: String): ImageVector =
        all.firstOrNull { it.first == key }?.second ?: Icons.Outlined.MenuBook
}

/**
 * The window set: which windows exist, which of them the drawer shows, and which icon each one
 * carries. Saved as JSON, so a window he creates is still there after a restart.
 *
 * «يُقرأ» is the window the app opens on. It is always shown and cannot be removed, so the app can
 * never start with nothing to show. The built-in windows can be hidden but not deleted; a window he
 * creates can be deleted.
 */
class WindowPrefs(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("windows", Context.MODE_PRIVATE)

    var windows by mutableStateOf(read())
        private set

    val shown: List<Window> get() = windows.filter { it.shown && !it.trashed }

    /** Windows he deleted. They are out of the drawer but not gone; «المحذوفات» brings them back. */
    val trashed: List<Window> get() = windows.filter { it.trashed }

    fun byId(id: String?): Window? = windows.firstOrNull { it.id == id } ?: windows.firstOrNull { it.home }

    /**
     * Shows a window in the drawer, or takes it out. Both directions: this used to return early when
     * asked to show one, so a window he had turned off could never be turned back on. The home
     * window is always shown and is the only one this cannot touch.
     */
    fun setShown(id: String, shown: Boolean) {
        val target = windows.firstOrNull { it.id == id } ?: return
        if (target.home) return
        if (target.shown == shown) return
        windows = windows.map { if (it.id == id) it.copy(shown = shown) else it }
        save()
    }

    fun add(label: String, description: String, icon: String): Window? {
        val name = label.trim()
        val what = description.trim()
        if (name.isEmpty() || what.isEmpty()) return null
        val window = Window(
            id = "w-" + System.currentTimeMillis().toString(36),
            label = name,
            description = what,
            icon = icon,
            shown = true,
            builtIn = false,
        )
        windows = windows + window
        save()
        return window
    }

    /**
     * Deleting a window moves it to «المحذوفات», where it can be brought back. Nothing he deletes
     * from settings is gone until he deletes it a second time from the trash.
     */
    fun trash(id: String) {
        windows = windows.map { if (it.id == id && !it.home) it.copy(trashed = true) else it }
        save()
    }

    fun restore(id: String) {
        windows = windows.map { if (it.id == id) it.copy(trashed = false, shown = true) else it }
        save()
    }

    /** Only from «المحذوفات», and only after he has seen the warning. */
    fun deletePermanently(id: String) {
        windows = windows.filterNot { it.id == id && !it.home }
        save()
    }

    private fun save() {
        val array = JSONArray()
        for (window in windows) {
            array.put(
                JSONObject()
                    .put("id", window.id)
                    .put("label", window.label)
                    .put("description", window.description)
                    .put("icon", window.icon)
                    .put("shown", window.shown)
                    .put("builtIn", window.builtIn)
                    .put("home", window.home)
                    .put("trashed", window.trashed),
            )
        }
        prefs.edit().putString("set", array.toString()).apply()
    }

    private fun read(): List<Window> {
        val saved = prefs.getString("set", null)
        if (saved != null) {
            runCatching {
                val array = JSONArray(saved)
                val out = ArrayList<Window>()
                for (i in 0 until array.length()) {
                    val o = array.getJSONObject(i)
                    out += Window(
                        id = o.getString("id"),
                        label = o.getString("label"),
                        description = o.optString("description", ""),
                        icon = o.optString("icon", "book"),
                        shown = o.optBoolean("shown", true),
                        builtIn = o.optBoolean("builtIn", false),
                        home = o.optBoolean("home", false),
                        trashed = o.optBoolean("trashed", false),
                    )
                }
                if (out.isNotEmpty()) return normalise(out)
            }
        }
        return normalise(builtIns(hidden = oldHidden()))
    }

    /** 0.3.5 saved a comma-separated list of the windows he had turned off; keep his choice. */
    private fun oldHidden(): Set<String> {
        val old = prefs.getString("shown", null) ?: return emptySet()
        val names = old.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val map = mapOf(
            "Reading" to "reading",
            "Favorites" to "favorites",
            "ReadLater" to "later",
            "Finished" to "finished",
            "Authors" to "authors",
            "Collections" to "collections",
            "Formats" to "formats",
            "Folders" to "folders",
            "Trash" to "trash",
        )
        val kept = map.filterValues { it in names }.keys
        return map.filterKeys { it !in kept }.values.toSet()
    }

    private fun builtIns(hidden: Set<String>): List<Window> = listOf(
        Window(id = "reading", label = "يُقرأ", icon = "book", shown = true, builtIn = true, home = true),
        Window(id = "favorites", label = "المفضلة", icon = "star", shown = "favorites" !in hidden, builtIn = true),
        Window(id = "later", label = "لاحقًا", icon = "schedule", shown = "later" !in hidden, builtIn = true),
        Window(id = "finished", label = "المقروء", icon = "done", shown = "finished" !in hidden, builtIn = true),
        Window(id = "authors", label = "المؤلفون", icon = "person", shown = "authors" !in hidden, builtIn = true),
        Window(id = "collections", label = "المجموعات", icon = "library", shown = "collections" !in hidden, builtIn = true),
        Window(id = "formats", label = "الصيغ", icon = "layers", shown = "formats" !in hidden, builtIn = true),
        Window(id = "folders", label = "المجلدات", icon = "folder", shown = "folders" !in hidden, builtIn = true),
        Window(id = "trash", label = "المحذوفات", icon = "delete", shown = "trash" !in hidden, builtIn = true),
        // The window that manages the windows: what the drawer shows, and making a new one.
        Window(id = "windows", label = "النوافذ", icon = "window", shown = true, builtIn = true),
    )

    private fun normalise(list: List<Window>): List<Window> {
        val withHome = if (list.any { it.home }) list else list + builtIns(emptySet()).first()
        // A window added in a later build is missing from what an older build saved; it is put
        // back once, and after that his choice about it is the one that counts.
        val withWindows = if (withHome.any { it.id == "windows" }) {
            withHome
        } else {
            withHome + builtIns(emptySet()).first { it.id == "windows" }
        }
        return withWindows.map { if (it.home) it.copy(shown = true) else it }.distinctBy { it.id }
    }
}
