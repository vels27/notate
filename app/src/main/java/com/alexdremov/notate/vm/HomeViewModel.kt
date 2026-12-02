package com.alexdremov.notate.vm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.alexdremov.notate.data.CanvasItem
import com.alexdremov.notate.data.CanvasType
import com.alexdremov.notate.data.ProjectRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ViewModel for the single notes list.
 *
 * The app always has exactly one notes list stored in app-private storage.
 * There are no projects, tags, folders, sync or settings — only the list.
 */
class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val _browserItems = MutableStateFlow<List<CanvasItem>>(emptyList())
    val browserItems: StateFlow<List<CanvasItem>> = _browserItems.asStateFlow()

    private val repository = ProjectRepository(application)

    init {
        refresh()
    }

    /** (Re)loads the notes list from storage. */
    fun refresh() {
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) {
                repository.getItems(null).filterIsInstance<CanvasItem>()
            }
            _browserItems.value = items.sortedByDescending { it.lastModified }
        }
    }

    /**
     * Creates a new note with a unique name and opens it via [onSuccess].
     * The note is created in the single notes list.
     */
    fun createCanvas(name: String, onSuccess: (path: String) -> Unit) {
        val baseName = if (name.isBlank()) "Заметка" else name
        viewModelScope.launch {
            val uniqueName = uniqueNoteName(baseName)
            val path = withContext(Dispatchers.IO) {
                repository.createCanvas(uniqueName, null, CanvasType.INFINITE, 0f, 0f)
            }
            if (path != null) {
                refresh()
                onSuccess(path)
            } else {
                // File already exists (race condition), retry with a suffixed name
                val retryName = "$baseName (${System.currentTimeMillis() % 10000})"
                val retryPath = withContext(Dispatchers.IO) {
                    repository.createCanvas(retryName, null, CanvasType.INFINITE, 0f, 0f)
                }
                if (retryPath != null) {
                    refresh()
                    onSuccess(retryPath)
                }
            }
        }
    }

    /** Renames a note. */
    fun renameItem(item: CanvasItem, newName: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            val uniqueName = uniqueNoteName(newName)
            val success = withContext(Dispatchers.IO) {
                repository.renameItem(item.path, uniqueName)
            }
            if (success) {
                refresh()
                onSuccess()
            }
        }
    }

    /** Deletes a note from the list and from storage. */
    fun deleteItem(item: CanvasItem) {
        viewModelScope.launch {
            repository.deleteItem(item.path)
            refresh()
        }
    }

    private fun uniqueNoteName(base: String): String {
        val existing = _browserItems.value.map { it.name }.toMutableSet()
        var name = base
        var counter = 1
        while (name in existing) {
            name = "$base ($counter)"
            counter++
        }
        return name
    }
}
