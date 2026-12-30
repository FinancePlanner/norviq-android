package org.norviq.app.oauth

import android.net.Uri
import android.util.Log
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.norviq.core.data.auth.AlreadySignedInException
import org.norviq.core.data.auth.SessionStarter
import org.norviq.core.data.auth.oauth.OAuthCoordinator
import org.norviq.core.data.auth.oauth.ResumeResult
import org.norviq.core.datastore.PendingOAuthFlow.Purpose
import org.norviq.core.datastore.SessionMonitor
import org.norviq.core.datastore.SessionState
import org.norviq.core.model.auth.AuthLoginOutcomeStatus
import org.norviq.core.model.auth.AuthResponse
import org.norviq.core.model.auth.OAuthLinkResponse

private const val SOMEBODY_IS_IN = "somebody has signed in"

/**
 * Finishes what the user has begun in a process that is gone, once the browser has come back.
 *
 * Each of the two leaves the address and the flow alone if they are for the other one. Neither throws: what fails is
 * dropped, and the user starts again.
 */
@Singleton
internal class OAuthResume @Inject constructor(
    private val redirects: OAuthRedirectBus,
    private val monitor: SessionMonitor,
    private val coordinator: OAuthCoordinator,
    private val starter: SessionStarter
) {
    private val isNobodyIn get() = monitor.state.value == SessionState.SignedOut

    /** For the signed-out screens. No session takes the place of another here, so nobody may be signed in. */
    suspend fun resumeSignIn() = attempt {
        val result = if (isNobodyIn) finishThe(Purpose.LOGIN) as? ResumeResult.SignedIn else null
        if (result != null) {
            val outcome = result.answer.value
            val auth = outcome.auth.takeIf { outcome.status == AuthLoginOutcomeStatus.AUTHENTICATED }
            when {
                auth == null -> warn("the server wants more")

                // The form is there while the server is asked, and the user can have signed in with that.
                !isNobodyIn -> warn(SOMEBODY_IS_IN)

                else -> start(auth, result)
            }
        }
    }

    private suspend fun start(auth: AuthResponse, result: ResumeResult.SignedIn) = try {
        starter.start(auth, result.answer.environment, result.origin)
    } catch (_: AlreadySignedInException) {
        // The same a moment later, when only the starter can still see it.
        warn(SOMEBODY_IS_IN)
    }

    /** For the settings of the account that is signed in. Null if there was nothing to finish, or it has failed. */
    suspend fun resumeLink(): OAuthLinkResponse? {
        var linked: OAuthLinkResponse? = null
        attempt {
            val isSomebodyIn = monitor.state.value is SessionState.SignedIn
            if (isSomebodyIn) linked = (finishThe(Purpose.LINK) as? ResumeResult.Linked)?.response
        }
        return linked
    }

    /** Null if there is no address, or it is for something else. */
    private suspend fun finishThe(purpose: Purpose): ResumeResult? {
        val result = takeFor(purpose)?.let { coordinator.resumePending(it) }
        if (result is ResumeResult.Failed) warn(result.error.javaClass.name)
        return result
    }

    /** Without any flow an address is for nobody, and goes. If nobody can say whether there is one, it stays. */
    private suspend fun takeFor(purpose: Purpose): Uri? {
        if (!redirects.hasAddress) return null
        return when (coordinator.pendingPurpose()) {
            purpose -> redirects.take()

            null -> {
                redirects.take()
                null
            }

            else -> null
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun attempt(step: suspend () -> Unit) = try {
        step()
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        warn(e.javaClass.name)
    }

    /** Told the class of an error, never its message. */
    private fun warn(why: String) {
        Log.w("OAuth", "Not finished after the return: $why")
    }
}
