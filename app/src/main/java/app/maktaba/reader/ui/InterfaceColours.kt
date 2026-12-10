package app.maktaba.reader.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * The interface's colours as he sets them, one set for the day and one for the night.
 *
 * He edits roles, not widgets: the ground, the raised surface, the hairline, the row he is on, the
 * ink, the quieter ink, his terracotta and the beige his mark is drawn in. Every screen takes its
 * colours from those, so one change reaches the whole app.
 *
 * Nothing is stored until he changes something: until then every role answers with the value the
 * app shipped with, which is what he has now. The reading page's own colours are a different
 * setting entirely and are not touched from here.
 */
object InterfaceColours {

    /** Every role the editor offers, in the order it shows them. */
    val ROLES = listOf("ground", "raised", "border", "row", "ink", "soft", "accent", "mark")

    private var prefs: android.content.SharedPreferences? = null

    /** Bumped whenever a colour changes, so every screen drawn from these colours is redrawn. */
    var revision by mutableIntStateOf(0)
        private set

    fun attach(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences("interface", Context.MODE_PRIVATE)
        }
    }

    private fun key(role: String, night: Boolean) = "${if (night) "night" else "day"}.$role"

    /** The colour he chose for this role, or the one the app shipped with when he has not chosen. */
    fun value(role: String, night: Boolean, fallback: Int): Int {
        // Reading the revision here is what makes a change redraw the screens that use the colour.
        revision
        return prefs?.getInt(key(role, night), fallback) ?: fallback
    }

    fun set(role: String, night: Boolean, colour: Int) {
        prefs?.edit()?.putInt(key(role, night), colour)?.apply()
        revision++
    }

    fun isSet(role: String, night: Boolean): Boolean =
        prefs?.contains(key(role, night)) == true

    /** Puts his own palette back for one mode, and only for that mode. */
    fun reset(night: Boolean) {
        val editor = prefs?.edit() ?: return
        ROLES.forEach { editor.remove(key(it, night)) }
        editor.apply()
        revision++
    }

    fun hasAnyChange(night: Boolean): Boolean = ROLES.any { isSet(it, night) }
}
