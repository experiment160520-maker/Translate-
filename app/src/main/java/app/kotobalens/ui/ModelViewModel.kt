package app.kotobalens.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.kotobalens.App
import app.kotobalens.translate.ModelKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** State of the two translation models: which is chosen, installed, and import progress. */
class ModelViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as App
    val memoryGb = app.models(ModelKind.ACCURATE).memoryGb

    var choice by mutableStateOf(app.preferences.model)
        private set
    private var sizes by mutableStateOf(readSizes())
    var freeMb by mutableStateOf(app.models(ModelKind.ACCURATE).freeBytes / 1_000_000)
        private set
    var progress by mutableStateOf<Float?>(null)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    /** Whether the chosen model is ready to use. */
    val installed: Boolean get() = sizeMb(choice) != null

    /** The installed size, or null when that model is not installed. */
    fun sizeMb(kind: ModelKind): Long? = sizes[kind]

    private fun readSizes() = ModelKind.entries.associateWith { kind ->
        app.models(kind).takeIf { it.installed }?.let { it.sizeBytes / 1_000_000 }
    }

    /** Also picks up a change made from the floating menu. */
    fun refresh() {
        choice = app.preferences.model
        sizes = readSizes()
        freeMb = app.models(ModelKind.ACCURATE).freeBytes / 1_000_000
    }

    fun choose(kind: ModelKind) {
        app.preferences.model = kind
        choice = kind
    }

    fun import(kind: ModelKind, uri: Uri) {
        if (progress != null) return
        progress = 0f
        message = null
        viewModelScope.launch {
            try {
                app.engine.unload()
                message = app.models(kind).import(uri) { progress = it }
                app.translation.forget()
                // If the chosen model is missing, switch to the one that was just added.
                if (!app.models(app.preferences.model).installed) choose(kind)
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

    fun delete(kind: ModelKind) {
        viewModelScope.launch {
            app.engine.unload()
            app.models(kind).delete()
            app.translation.forget()
            message = "${kind.label} model deleted."
            refresh()
        }
    }
}
