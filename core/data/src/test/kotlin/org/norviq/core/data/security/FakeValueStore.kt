package org.norviq.core.data.security

import org.norviq.core.datastore.SecureValueStore

/** In memory. */
internal class FakeValueStore : SecureValueStore {
    val saved = mutableMapOf<String, String>()

    /** Runs first in every call, and is told which: `get`, `set` or `remove`. Can take long, or fail. */
    var during: suspend (String) -> Unit = {}

    override suspend fun get(key: String): String? {
        during("get")
        return saved[key]
    }

    override suspend fun set(key: String, value: String) {
        during("set")
        saved[key] = value
    }

    override suspend fun remove(key: String) {
        during("remove")
        saved -= key
    }
}
