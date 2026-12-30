package org.norviq.core.data.auth.oauth

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import org.norviq.core.datastore.PendingOAuthFlow
import org.norviq.core.datastore.PendingOAuthFlowStore

/** Nobody waits longer than this for a storage, which can hang until the next restart. */
private val MAX_WAIT = 5.seconds

/**
 * The saved flow, for somebody who holds a lock meanwhile: every call ends within [MAX_WAIT], and none throws. What
 * takes longer can still happen after that.
 *
 * The storage is called in [scope] and not by the caller, who could not leave it otherwise: a call to a storage that
 * hangs need not end when it is cancelled.
 */
internal class FlowStorage(
    private val store: PendingOAuthFlowStore,
    private val scope: CoroutineScope,
    /** Told the class of an error, never anything of a flow. */
    private val log: (String) -> Unit
) {
    suspend fun save(flow: PendingOAuthFlow): Boolean = ask("saved") {
        store.save(flow)
        true
    } ?: false

    suspend fun load(): PendingOAuthFlow? = ask("looked up") { store.load() }

    suspend fun clear() {
        ask("forgotten") { store.clear() }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun <T : Any> ask(what: String, call: suspend () -> T?): T? {
        val asked = scope.async(start = CoroutineStart.UNDISPATCHED) {
            try {
                call()
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                log("Flow not $what: ${e.javaClass.name}")
                null
            }
        }
        var isAnswered = false
        val answer = try {
            withTimeoutOrNull(MAX_WAIT) { asked.await().also { isAnswered = true } }
        } finally {
            asked.cancel()
        }
        if (!isAnswered) log("Flow not $what: no answer")
        return answer
    }
}
