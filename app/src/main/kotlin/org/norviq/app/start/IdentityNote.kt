package org.norviq.app.start

import android.util.Log
import java.io.File
import java.io.IOException

/**
 * Remembers across launches that analytics and crash reports were told about a session, by its random ID, until all of
 * them have forgotten its user again.
 */
internal class IdentityNote(private val file: File) {
    /** The session they were told about, or null for none. Empty if they were, but nobody can say of which. */
    @Synchronized
    fun read(): String? = if (file.exists()) attempt { file.readText() }.orEmpty() else null

    /** False if it could not be written. */
    @Synchronized
    fun write(sessionId: String): Boolean = attempt { file.writeText(sessionId) } != null

    /** Unless they have been told about another session by now. */
    @Synchronized
    fun remove(sessionId: String) {
        if (read() == sessionId) file.delete()
    }

    private fun <T> attempt(block: () -> T): T? = try {
        block()
    } catch (e: IOException) {
        Log.w("Session", "No note of the session: ${e.javaClass.name}")
        null
    }
}
