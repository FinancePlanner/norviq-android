package org.norviq.app.start

/** Everything the app has saved on this phone. */
internal fun interface AppData {
    /** Deletes it and ends the app, as Android's settings can. False if Android refused. */
    fun clear(): Boolean
}
