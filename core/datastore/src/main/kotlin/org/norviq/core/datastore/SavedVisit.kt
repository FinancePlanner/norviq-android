package org.norviq.core.datastore

import java.io.File
import java.io.IOException

/** Where the id of a visit is kept for the next process. Both functions block. Neither throws when the disk fails. */
internal interface SavedVisit {
    /** Null if none is saved, or it cannot be read. */
    fun read(): String?

    fun save(id: String)
}

/** Keeps it as text in [file]: it is no secret. [log] is told the class of an error, never the id. */
internal class VisitFile(private val file: File, private val log: (String) -> Unit) : SavedVisit {
    override fun read(): String? = try {
        file.readText().ifEmpty { null }
    } catch (_: IOException) {
        null
    }

    override fun save(id: String) {
        try {
            file.parentFile?.mkdirs()
            // First of all: if the rest fails or never happens, the next process finds no id rather than the last one.
            file.delete()
            file.writeText(id)
        } catch (e: IOException) {
            log("Visit not saved: ${e.javaClass.name}")
        }
    }
}
