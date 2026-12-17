package app.maktaba.reader.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.maktaba.reader.data.WaraqaModels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * «وارقة»'s two models on their way, held by the app rather than by the screen that started them:
 * leaving «النصّاص» — or turning the phone — no longer throws the transfer away, and what a dropped
 * connection reached stays on disk for the next attempt to carry on from (see
 * [`WaraqaModels.download`]). The screen only reads these.
 */
object OcrDownloads {

    /** The app's own, so a transfer outlives the screen that asked for it. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    var running by mutableStateOf(false)
        private set

    /** Bytes of the pair that are on disk now: what arrived, plus what was already installed. */
    var done by mutableStateOf(0L)
        private set

    /** The last failure, in the words the screen shows; null once something succeeds. */
    var failure by mutableStateOf<String?>(null)
        private set

    /** What arrived last, so the screen can say it once. */
    var finished by mutableStateOf(false)
        private set

    val total: Long get() = WaraqaModels.totalBytes

    /** Fetches what is missing, carrying on from any part already there. Safe to call twice. */
    fun start(context: Context) {
        if (running) return
        val app = context.applicationContext
        running = true
        failure = null
        finished = false
        done = WaraqaModels.MODELS.filter { WaraqaModels.installed(app, it) }.sumOf { it.bytes }
        scope.launch {
            try {
                for (model in WaraqaModels.MODELS) {
                    if (WaraqaModels.installed(app, model)) {
                        done = WaraqaModels.MODELS
                            .filter { WaraqaModels.installed(app, it) }
                            .sumOf { it.bytes }
                        continue
                    }
                    val already = WaraqaModels.MODELS
                        .filter { WaraqaModels.installed(app, it) }
                        .sumOf { it.bytes }
                    val outcome = WaraqaModels.download(app, model) { onDisk ->
                        done = already + onDisk
                    }
                    val error = outcome.exceptionOrNull()
                    if (error != null) {
                        failure = error.message ?: "سبب غير معروف"
                        return@launch
                    }
                    done = WaraqaModels.MODELS.filter { WaraqaModels.installed(app, it) }.sumOf { it.bytes }
                }
                finished = true
            } finally {
                running = false
            }
        }
    }
}
