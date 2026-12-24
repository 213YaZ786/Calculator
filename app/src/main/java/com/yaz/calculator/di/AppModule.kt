package com.yaz.calculator.di

import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import com.yaz.calculator.data.Aead
import com.yaz.calculator.data.AeadSerializer
import com.yaz.calculator.data.JsonSerializer
import com.yaz.calculator.data.VaultAead
import com.yaz.calculator.data.advanced.AdvancedData
import com.yaz.calculator.data.advanced.AdvancedStore
import com.yaz.calculator.data.history.Ledger
import com.yaz.calculator.data.history.LedgerData
import com.yaz.calculator.data.rates.Rates
import com.yaz.calculator.data.replaceFileCorruptionHandler
import com.yaz.calculator.data.settings.SettingsStore
import com.yaz.calculator.data.sheets.Sheet
import com.yaz.calculator.data.sheets.SheetStore
import com.yaz.calculator.feature.advanced.AdvancedViewModel
import com.yaz.calculator.feature.calc.CalcViewModel
import com.yaz.calculator.feature.convert.ConvertViewModel
import com.yaz.calculator.feature.settings.SettingsViewModel
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.builtins.ListSerializer
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/** Single composition root. */
val appModule = module {
    single { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }
    single { SettingsStore(androidContext()) }
    single { Ledger(ledgerDataStore(androidContext().filesDir, get()), get()) }
    single { SheetStore(sheetsDataStore(androidContext().filesDir, get()), get()) }
    single { Rates(androidContext(), get()) }
    single { AdvancedStore(advancedDataStore(androidContext().filesDir, get()), get()) }
    viewModelOf(::CalcViewModel)
    viewModelOf(::ConvertViewModel)
    viewModelOf(::AdvancedViewModel)
    viewModelOf(::SettingsViewModel)
}

// https://raw.githubusercontent.com/android/nowinandroid/main/core/datastore/src/main/kotlin/com/google/samples/apps/nowinandroid/core/datastore/di/DataStoreModule.kt#DataStoreModule
// not ported: migrations (platform: no earlier format)
private fun <T> providesUserPreferencesDataStore(
    file: File,
    ioDispatcher: CoroutineDispatcher,
    scope: CoroutineScope,
    userPreferencesSerializer: Serializer<T>,
): DataStore<T> =
    DataStoreFactory.create(
        serializer = userPreferencesSerializer,
        corruptionHandler = replaceFileCorruptionHandler(file) { userPreferencesSerializer.defaultValue },
        scope = CoroutineScope(scope.coroutineContext + ioDispatcher),
    ) {
        file
    }

// The three files and their Vault labels are those of 0.3.9.
internal fun sheetsDataStore(filesDir: File, scope: CoroutineScope, aead: Aead = VaultAead): DataStore<List<Sheet>> =
    providesUserPreferencesDataStore(File(filesDir, "sheets.bin"), Dispatchers.IO, scope, AeadSerializer(aead, JsonSerializer(ListSerializer(Sheet.serializer()), emptyList()), "sheets".toByteArray()))

internal fun ledgerDataStore(filesDir: File, scope: CoroutineScope, aead: Aead = VaultAead): DataStore<LedgerData> =
    providesUserPreferencesDataStore(File(filesDir, "ledger.bin"), Dispatchers.IO, scope, AeadSerializer(aead, JsonSerializer(LedgerData.serializer(), LedgerData()), "ledger".toByteArray()))

internal fun advancedDataStore(filesDir: File, scope: CoroutineScope, aead: Aead = VaultAead): DataStore<AdvancedData> =
    providesUserPreferencesDataStore(File(filesDir, "advanced.bin"), Dispatchers.IO, scope, AeadSerializer(aead, JsonSerializer(AdvancedData.serializer(), AdvancedData()), "advanced".toByteArray()))
