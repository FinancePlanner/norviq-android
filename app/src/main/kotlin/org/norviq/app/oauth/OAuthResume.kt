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
import org.norviq.core.model.ApiError
import org.norviq.core.model.ApiException
import org.norviq.core.model.auth.AuthLoginOutcomeStatus
import org.norviq.core.model.auth.AuthResponse
import org.norviq.core.model.auth.OAuthLinkResponse
import org.norviq.core.model.auth.OAuthProvider

/** What has become of a sign-in that an earlier process began. */
internal sealed interface ResumedSignIn {
    /**
     * There is nothing to show. There was no sign-in to finish, as at nearly every start, or none to finish now: nobody
     * knows yet who is in, or somebody is. That also holds if they have signed in while the provider's answer was on
     * its way. They stay, their session is on the screen, and the other sign-in is dropped.
     */
    data object NothingToFinish : ResumedSignIn

    data object SignedIn : ResumedSignIn

    /**
     * The user has to begin again. [error] is what `OAuthCoordinator.signIn` or `SessionStarter.start` would have
     * thrown, so a screen shows it as it does theirs: also that the account exists and has to be linked first. An
     * answer that is no session, in which the server wants more, counts as unreadable: no provider's sign-in has more.
     *
     * [provider] is null if nobody can say which it was. If that is because the storage failed, all is left, and
     * whoever asks again can still finish it.
     */
    data class Failed(val error: Throwable, val provider: OAuthProvider?) : ResumedSignIn
}

/**
 * Finishes what the user has begun in a process that is gone, once the browser has come back.
 *
 * Each of the two leaves the address and the flow alone if they are for the other one. Neither throws, except when its
 * caller is cancelled: what fails is dropped, and the user starts again.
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
    suspend fun resumeSignIn(): ResumedSignIn = attempt({ ResumedSignIn.Failed(it, provider = null) }) {
        when (val result = if (isNobodyIn) finishThe(Purpose.LOGIN) else null) {
            is ResumeResult.SignedIn -> attempt({ ResumedSignIn.Failed(it, result.provider) }) { begin(result) }
            is ResumeResult.Failed -> ResumedSignIn.Failed(result.error, result.provider)
            is ResumeResult.Linked, ResumeResult.NoPendingFlow, null -> ResumedSignIn.NothingToFinish
        }
    }

    private suspend fun begin(result: ResumeResult.SignedIn): ResumedSignIn {
        val outcome = result.answer.value
        val auth = outcome.auth.takeIf { outcome.status == AuthLoginOutcomeStatus.AUTHENTICATED }
        return when {
            // The form is there while the server is asked, and the user can have signed in with that.
            !isNobodyIn -> somebodyIsIn()

            auth == null -> {
                warn("the server wants more")
                ResumedSignIn.Failed(ApiException(ApiError.Decoding("No session in the answer")), result.provider)
            }

            else -> start(auth, result)
        }
    }

    private suspend fun start(auth: AuthResponse, result: ResumeResult.SignedIn): ResumedSignIn = try {
        starter.start(auth, result.answer.environment, result.origin)
        ResumedSignIn.SignedIn
    } catch (_: AlreadySignedInException) {
        // The same a moment later, when only the starter can still see it.
        somebodyIsIn()
    }

    private fun somebodyIsIn(): ResumedSignIn {
        warn("somebody has signed in")
        return ResumedSignIn.NothingToFinish
    }

    /** For the settings of the account that is signed in. Null if there was nothing to finish, or it has failed. */
    suspend fun resumeLink(): OAuthLinkResponse? = attempt({ null }) {
        val isSomebodyIn = monitor.state.value is SessionState.SignedIn
        if (isSomebodyIn) (finishThe(Purpose.LINK) as? ResumeResult.Linked)?.response else null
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

    /** What [step] gives, or what [ifFailed] makes of an error. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun <T> attempt(ifFailed: (Exception) -> T, step: suspend () -> T): T = try {
        step()
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        warn(e.javaClass.name)
        ifFailed(e)
    }

    /** Told the class of an error, never its message. */
    private fun warn(why: String) {
        Log.w("OAuth", "Not finished after the return: $why")
    }
}
