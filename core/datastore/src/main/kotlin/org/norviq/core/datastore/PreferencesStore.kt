package org.norviq.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope

/**
 * A file of preferences. A damaged one is replaced by an empty one, so every store on such a file has to say what it
 * means that nothing is saved. [log] is told [name] and the class of the error, never a value.
 */
internal fun preferencesStore(
    name: String,
    scope: CoroutineScope,
    log: (String) -> Unit,
    produceFile: () -> File
): DataStore<Preferences> = PreferenceDataStoreFactory.create(
    corruptionHandler =
        ReplaceFileCorruptionHandler {
            log("$name damaged: ${it.javaClass.name}")
            emptyPreferences()
        },
    scope = scope,
    produceFile = produceFile
)

/** What is in the file, or nothing if it cannot be read this time. It stays as it is then, for the next call. */
internal suspend fun DataStore<Preferences>.savedOrNothing(name: String, log: (String) -> Unit): Preferences = try {
    saved()
} catch (e: IOException) {
    log("$name not read: ${e.javaClass.name}")
    emptyPreferences()
}
