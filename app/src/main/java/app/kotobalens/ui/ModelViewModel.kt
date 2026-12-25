package app.kotobalens.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.kotobalens.App
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** State of the translation model: installed or not, and import progress. */
class ModelViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as App
    val memoryGb = app.models.memoryGb

    var installed by mutableStateOf(app.models.installed)
        private set
    var sizeMb by mutableStateOf(app.models.sizeBytes / 1_000_000)
        private set
    var freeMb by mutableStateOf(app.models.freeBytes / 1_000_000)
        private set
    var progress by mutableStateOf<Float?>(null)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    private fun refresh() {
        installed = app.models.installed
        sizeMb = app.models.sizeBytes / 1_000_000
        freeMb = app.models.freeBytes / 1_000_000
    }

    fun import(uri: Uri) {
        if (progress != null) return
        progress = 0f
        message = null
        viewModelScope.launch {
            try {
                app.engine.unload()
                message = app.models.import(uri) { progress = it }
                app.translation.forget()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.message ?: "The import failed. Try again."
            } finally {
                progress = null
                refresh()
            }
        }
    }

    fun delete() {
        viewModelScope.launch {
            app.engine.unload()
            app.models.delete()
            app.translation.forget()
            message = "Model deleted."
            refresh()
        }
    }
}
