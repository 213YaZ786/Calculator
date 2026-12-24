package com.yaz.calculator.data.advanced

import android.util.Log
import androidx.datastore.core.DataStore
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** One of the Y= functions: its expression in x (the app's form) and whether it is drawn. */
@Serializable
data class Function(val expression: String = "", val on: Boolean = true)

/** A TI-Basic program the user wrote. */
@Serializable
data class UserProgram(val name: String, val source: String)

/** The graph's window, as the TI's WINDOW screen. */
@Serializable
data class Window(val xMin: Double = -10.0, val xMax: Double = 10.0, val yMin: Double = -10.0, val yMax: Double = 10.0)

@Serializable
data class AdvancedData(
    val functions: List<Function> = List(FUNCTIONS) { Function() },
    val window: Window = Window(),
    val tableStart: Double = 0.0,
    val tableStep: Double = 1.0,
    /** STAT's lists L1 and L2, as typed (the app's form). */
    val l1: List<String> = emptyList(),
    val l2: List<String> = emptyList(),
    /** The user's own TI-Basic programs. */
    val userPrograms: List<UserProgram> = emptyList()
) {
    companion object {
        /** Y1 to Y6, as many as the TI-82's function screen. */
        const val FUNCTIONS = 6
    }
}

/** The advanced mode's functions, window and table, in one file sealed by the Keystore (Vault). */
class AdvancedStore(private val userPreferences: DataStore<AdvancedData>, private val scope: CoroutineScope) {

    private val _data = MutableStateFlow(AdvancedData())
    val data: StateFlow<AdvancedData> = _data.asStateFlow()
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    /** The file was read: only then is it written. */
    private var readable = false
    private var pending: Job? = null

    init {
        // https://raw.githubusercontent.com/android/nowinandroid/main/core/datastore/src/main/kotlin/com/google/samples/apps/nowinandroid/core/datastore/NiaPreferencesDataSource.kt#userData
        scope.launch {
            try {
                val read = userPreferences.data.first()
                _data.value = read.copy(functions = (read.functions + List(AdvancedData.FUNCTIONS) { Function() }).take(AdvancedData.FUNCTIONS))
                readable = true
            } catch (ioException: IOException) {
                Log.e("AdvancedStore", "Failed to read user preferences", ioException)
            }
            _loaded.value = true
        }
    }

    fun update(transform: (AdvancedData) -> AdvancedData) {
        val next = transform(_data.value)
        if (next == _data.value) return
        _data.value = next
        pending?.cancel()
        // https://raw.githubusercontent.com/android/nowinandroid/main/core/datastore/src/main/kotlin/com/google/samples/apps/nowinandroid/core/datastore/NiaPreferencesDataSource.kt#setTopicIdFollowed
        pending = scope.launch {
            delay(500)
            if (!readable) return@launch
            try {
                userPreferences.updateData { _data.value }
            } catch (ioException: IOException) {
                Log.e("AdvancedStore", "Failed to update user preferences", ioException)
            }
        }
    }
}
