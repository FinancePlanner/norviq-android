package org.norviq.app.oauth

import android.net.Uri
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.norviq.app.di.AppScope
import org.norviq.core.data.auth.oauth.OAuthException
import org.norviq.core.data.auth.oauth.OAuthException.Kind

/** The server keeps a flow for as long. Without one, an address is of no use to anybody. */
private val MAX_AGE = 10.minutes

/**
 * Brings an address from [OAuthRedirectActivity] to whoever it is for. Any app and any web page can have sent it.
 *
 * It goes to the call that waits. Only if there is none it stays, for the flow of a process that is gone: until it is
 * taken, which can be once, until the next call begins, and never for longer than [MAX_AGE].
 */
@Singleton
internal class OAuthRedirectBus @Inject constructor(@param:AppScope private val scope: CoroutineScope) {
    /** A call that waits for an address with this [scheme]. */
    class Call(val scheme: String) {
        val address = CompletableDeferred<Uri>()
    }

    private val lock = Any()
    private var call: Call? = null
    private var left: Uri? = null

    /** Has the address too, so it is stopped as soon as that is not left any more. */
    private var timer: Job? = null

    /** One has come while nobody waited. */
    val hasAddress: Boolean get() = synchronized(lock) { left != null }

    fun post(address: Uri) {
        val waiting = synchronized(lock) {
            if (call == null) leave(address)
            call
        }
        if (waiting != null && address.scheme == waiting.scheme) waiting.address.complete(address)
    }

    /** Whoever waited before gets `CANCELLED`, and what has come until now is for nobody any more. */
    fun begin(scheme: String): Call {
        val next = Call(scheme)
        val before = synchronized(lock) {
            leave(null)
            call.also { call = next }
        }
        before?.address?.completeExceptionally(OAuthException(Kind.CANCELLED))
        return next
    }

    /** Has to be called however the wait has ended. */
    fun end(over: Call) = synchronized(lock) { if (call === over) call = null }

    fun take(): Uri? = synchronized(lock) { left.also { leave(null) } }

    /** For whoever has the [lock]. */
    private fun leave(address: Uri?) {
        timer?.cancel()
        left = address
        timer = address?.let {
            scope.launch {
                delay(MAX_AGE)
                // One that was stopped can be past its delay, and another address there by now.
                synchronized(lock) { if (left === it) leave(null) }
            }
        }
    }
}
