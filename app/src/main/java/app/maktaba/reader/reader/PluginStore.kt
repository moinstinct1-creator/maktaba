package app.maktaba.reader.reader

import android.content.Context

/** A small key-value store each plugin gets for itself. */
class PluginStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("plugin-store", Context.MODE_PRIVATE)

    fun get(pluginId: String, key: String): String? = prefs.getString("$pluginId/$key", null)

    fun set(pluginId: String, key: String, value: String) {
        prefs.edit().putString("$pluginId/$key", value).apply()
    }

    fun clear(pluginId: String) {
        val all = prefs.all
        val editor = prefs.edit()
        for (key in all.keys) {
            if (key.startsWith("$pluginId/")) editor.remove(key)
        }
        editor.apply()
    }
}
