package com.yaz.calculator.data.history

import android.util.Log
import androidx.datastore.core.DataStore
import com.yaz.calculator.engine.Sym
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

/**
 * A result kept for its exact value: the expression that gave it and the
 * angle unit it was worked out in. In an expression it stands as one
 * character of Unicode's private area, so √2 taken back from the history
 * is still √2, not 1.4142135.
 */
@Serializable
data class Stored(val source: String, val degrees: Boolean)

/** One line of the history. [result] is the result as kept (digits, or a stored result's character). */
@Serializable
data class Entry(val expression: String, val result: String, val shown: String, val degrees: Boolean, val at: Long)

@Serializable
data class LedgerData(
    val entries: List<Entry> = emptyList(),
    val stored: Map<Int, Stored> = emptyMap(),
    val memory: String? = null,
    /** The expression on screen when the app was left. */
    val expression: String = "",
    /** The result last copied, as kept, and the name its clip is tagged with: a paste here takes it back exact. */
    val saved: String? = null,
    val savedName: String? = null
)

/**
 * The calculator's memory of the user: history, memory, stored results and
 * the expression left on screen. One file sealed by the Keystore (Vault),
 * written a moment after each change, off the main thread.
 */
class Ledger(private val userPreferences: DataStore<LedgerData>, private val scope: CoroutineScope) {

    private val _data = MutableStateFlow(LedgerData())
    val data: StateFlow<LedgerData> = _data.asStateFlow()
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    /** The file was read: only then is it written. */
    private var readable = false
    private var pending: Job? = null

    init {
        // https://raw.githubusercontent.com/android/nowinandroid/main/core/datastore/src/main/kotlin/com/google/samples/apps/nowinandroid/core/datastore/NiaPreferencesDataSource.kt#userData
        scope.launch {
            try {
                _data.value = userPreferences.data.first()
                readable = true
            } catch (ioException: IOException) {
                Log.e("Ledger", "Failed to read user preferences", ioException)
            }
            _loaded.value = true
        }
    }

    fun update(change: (LedgerData) -> LedgerData) {
        _data.value = change(_data.value)
        pending?.cancel()
        // https://raw.githubusercontent.com/android/nowinandroid/main/core/datastore/src/main/kotlin/com/google/samples/apps/nowinandroid/core/datastore/NiaPreferencesDataSource.kt#setTopicIdFollowed
        pending = scope.launch {
            delay(400)
            if (!readable) return@launch
            try {
                userPreferences.updateData { compact(_data.value) }
            } catch (ioException: IOException) {
                Log.e("Ledger", "Failed to update user preferences", ioException)
            }
        }
    }

    /** A new character for [stored], the lowest one free. */
    fun store(stored: Stored): Char {
        val used = _data.value.stored.keys
        val free = (FIRST..LAST).firstOrNull { it !in used } ?: run {
            // Full: keep only what is still in use, then take a free one.
            update { compact(it) }
            (FIRST..LAST).first { it !in _data.value.stored.keys }
        }
        update { it.copy(stored = it.stored + (free to stored)) }
        return free.toChar()
    }

    companion object {
        private const val FIRST = 0xE000
        private const val LAST = 0xF8FF
        /** Past this many lines, the oldest leave the history. */
        const val MAX_ENTRIES = 500

        /** Only the stored results still reached from the history, the memory or the screen. */
        fun compact(data: LedgerData): LedgerData {
            val reached = HashSet<Int>()
            fun walk(text: String) {
                for (c in text) if (Sym.isRef(c) && reached.add(c.code)) data.stored[c.code]?.let { walk(it.source) }
            }
            data.entries.forEach { walk(it.expression); walk(it.result) }
            data.memory?.let(::walk)
            walk(data.expression)
            data.saved?.let(::walk)
            return data.copy(stored = data.stored.filterKeys { it in reached })
        }
    }
}
