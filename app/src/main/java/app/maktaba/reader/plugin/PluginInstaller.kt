package app.maktaba.reader.plugin

import android.content.Context
import android.net.Uri
import app.maktaba.reader.data.Plugin
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipFile

/**
 * A plugin is a zip with a plugin.json manifest, a JavaScript entry file and any
 * files that entry needs. Installing copies it into the app's private storage
 * after checking the manifest; nothing is executed at install time.
 */
object PluginInstaller {

    const val API_VERSION = 1

    val CAPABILITIES = listOf(
        "reader.selection",
        "reader.text",
        "reader.controls",
        "ui.panel",
        "storage",
    )

    private val ID_PATTERN = Regex("[a-z0-9][a-z0-9._-]{2,63}")

    fun install(context: Context, uri: Uri, root: File): Result<Plugin> {
        val temp = File.createTempFile("plugin", ".mktp", context.cacheDir)
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            } ?: return Result.failure(IllegalArgumentException("تعذّر فتح الملف"))

            ZipFile(temp).use { zip ->
                val manifestEntry = zip.getEntry("plugin.json")
                    ?: return Result.failure(IllegalArgumentException("الملف ليس إضافةً: ليس فيه plugin.json"))
                val manifest = zip.getInputStream(manifestEntry).use { it.readBytes().toString(Charsets.UTF_8) }
                val json = JSONObject(manifest)

                val id = json.optString("id")
                if (!ID_PATTERN.matches(id)) {
                    return Result.failure(IllegalArgumentException("معرّف الإضافة غير صالح"))
                }
                if (json.optInt("api", 0) != API_VERSION) {
                    return Result.failure(IllegalArgumentException("هذه الإضافة لنسخة أخرى من البرنامج"))
                }
                val entry = json.optString("entry", "main.js")
                if (zip.getEntry(entry) == null) {
                    return Result.failure(IllegalArgumentException("ملف التشغيل $entry غير موجود"))
                }

                val declared = json.optJSONArray("capabilities")
                val capabilities = ArrayList<String>()
                if (declared != null) {
                    for (i in 0 until declared.length()) {
                        val name = declared.optString(i)
                        if (name !in CAPABILITIES) {
                            return Result.failure(IllegalArgumentException("صلاحية غير معروفة: $name"))
                        }
                        capabilities.add(name)
                    }
                }

                val target = File(root, id)
                if (target.exists()) target.deleteRecursively()
                target.mkdirs()
                val targetPath = target.canonicalPath

                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory) continue
                    val out = File(target, entry.name).canonicalFile
                    if (!out.path.startsWith(targetPath + File.separator)) continue
                    out.parentFile?.mkdirs()
                    zip.getInputStream(entry).use { input ->
                        out.outputStream().use { output -> input.copyTo(output) }
                    }
                }

                return Result.success(
                    Plugin(
                        id = id,
                        name = json.optString("name", id),
                        version = json.optString("version", "1.0"),
                        description = json.optString("description", ""),
                        entry = entry,
                        capabilities = capabilities.joinToString(","),
                        enabled = true,
                        installedAt = System.currentTimeMillis(),
                        dirName = id,
                    )
                )
            }
        } catch (e: Exception) {
            return Result.failure(e)
        } finally {
            temp.delete()
        }
    }
}
