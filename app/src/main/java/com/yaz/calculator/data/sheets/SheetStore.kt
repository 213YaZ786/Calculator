package com.yaz.calculator.data.sheets

import android.util.Log
import androidx.datastore.core.DataStore
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
data class Sheet(val id: String, val text: String, val updated: Long) {
    /** The sheet's name: its first line with words. */
    val title: String get() = text.lineSequence().map { it.trim().trimStart('#').trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
}

/** The sheets, newest first, in one file sealed by the Keystore (Vault). */
class SheetStore(private val userPreferences: DataStore<List<Sheet>>, private val scope: CoroutineScope) {

    private val _sheets = MutableStateFlow<List<Sheet>>(emptyList())
    val sheets: StateFlow<List<Sheet>> = _sheets.asStateFlow()

    /** The first read is over, whatever it gave. */
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    /** The last read gave nothing: the page says so and offers to try again. */
    private val _isError = MutableStateFlow(false)
    val isError: StateFlow<Boolean> = _isError.asStateFlow()

    /** The file was read: only then is anything made or written. */
    private var readable = false
    private var pending: Job? = null

    init {
        refresh()
    }

    /** The file read, or read once more, through the same DataStore. */
    // https://raw.githubusercontent.com/android/architecture-samples/main/app/src/main/java/com/example/android/architecture/blueprints/todoapp/tasks/TasksViewModel.kt#refresh
    fun refresh() {
        _loaded.value = false
        // https://raw.githubusercontent.com/android/nowinandroid/main/core/datastore/src/main/kotlin/com/google/samples/apps/nowinandroid/core/datastore/NiaPreferencesDataSource.kt#userData
        scope.launch {
            try {
                _sheets.value = userPreferences.data.first()
                readable = true
                _isError.value = false
            } catch (ioException: IOException) {
                Log.e("SheetStore", "Failed to read user preferences", ioException)
                _isError.value = true
            }
            _loaded.value = true
        }
    }

    fun create(): Sheet {
        val sheet = Sheet(UUID.randomUUID().toString(), "", System.currentTimeMillis())
        change { listOf(sheet) + it }
        return sheet
    }

    fun write(id: String, text: String) = change { list ->
        val sheet = list.firstOrNull { it.id == id } ?: return@change list
        if (sheet.text == text) return@change list
        listOf(sheet.copy(text = text, updated = System.currentTimeMillis())) + list.filter { it.id != id }
    }

    fun delete(id: String) = change { list -> list.filter { it.id != id } }

    /** A sheet deleted by a swipe, put back where it was. */
    fun restore(sheet: Sheet, at: Int) = change { list -> if (list.any { it.id == sheet.id }) list else list.toMutableList().apply { add(at.coerceIn(0, size), sheet) } }

    /** A copy, first in the list, its name marked as a copy. */
    fun duplicate(id: String, copyWord: String) = change { list ->
        val sheet = list.firstOrNull { it.id == id } ?: return@change list
        val lines = sheet.text.lines().toMutableList()
        val first = lines.indexOfFirst { it.isNotBlank() }
        if (first >= 0) lines[first] = lines[first].trimEnd() + " ($copyWord)"
        listOf(Sheet(UUID.randomUUID().toString(), lines.joinToString("\n"), System.currentTimeMillis())) + list
    }

    /** The name is the first line: a heading put first, or the first line written over. */
    fun rename(id: String, name: String) = change { list ->
        val sheet = list.firstOrNull { it.id == id } ?: return@change list
        val lines = sheet.text.lines().toMutableList()
        val first = lines.indexOfFirst { it.isNotBlank() }
        val heading = "# " + name.trim()
        if (first >= 0 && lines[first].trimStart().startsWith("#")) lines[first] = heading else lines.add(0, heading)
        list.map { if (it.id == id) it.copy(text = lines.joinToString("\n"), updated = System.currentTimeMillis()) else it }
    }

    /** A sheet left empty goes when it is closed. */
    fun dropIfEmpty(id: String) = change { list -> list.filter { it.id != id || it.text.isNotBlank() } }

    private fun change(transform: (List<Sheet>) -> List<Sheet>) {
        if (!readable) return
        val next = transform(_sheets.value)
        if (next === _sheets.value) return
        _sheets.value = next
        pending?.cancel()
        // https://raw.githubusercontent.com/android/nowinandroid/main/core/datastore/src/main/kotlin/com/google/samples/apps/nowinandroid/core/datastore/NiaPreferencesDataSource.kt#setTopicIdFollowed
        pending = scope.launch {
            delay(500)
            try {
                userPreferences.updateData { _sheets.value }
            } catch (ioException: IOException) {
                Log.e("SheetStore", "Failed to update user preferences", ioException)
            }
        }
    }
}
