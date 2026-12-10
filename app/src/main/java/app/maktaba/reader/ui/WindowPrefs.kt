package app.maktaba.reader.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The set of windows the drawer shows. He decides it from settings, and the drawer only reads it.
 * The window the app opens on («يُقرأ») is always in the set, so the app never starts with nothing
 * to show. الإضافات and الإعدادات sit below the divider and are not part of the set.
 */
class WindowPrefs(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("windows", Context.MODE_PRIVATE)

    var shown by mutableStateOf(read())
        private set

    private fun read(): List<Destination> {
        val saved = prefs.getString("shown", null) ?: return allWindows()
        val names = saved.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val picked = Destination.entries.filter { it.name in names }
        return order(picked + Destination.Reading)
    }

    private fun allWindows(): List<Destination> = Destination.entries.filter { it.isWindow }

    private fun order(set: List<Destination>): List<Destination> =
        Destination.entries.filter { it.isWindow && it in set }

    fun isShown(destination: Destination): Boolean =
        !destination.isWindow || destination.isHome || destination in shown

    fun toggle(destination: Destination) {
        if (!destination.isWindow || destination.isHome) return
        val next = if (destination in shown) shown - destination else shown + destination
        shown = order(next)
        prefs.edit().putString("shown", shown.joinToString(",") { it.name }).apply()
    }
}
