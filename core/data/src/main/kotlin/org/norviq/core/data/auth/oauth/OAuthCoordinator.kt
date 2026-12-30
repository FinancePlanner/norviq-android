package org.norviq.core.data.auth.oauth

import android.net.Uri
import org.norviq.core.data.auth.AuthAnswer
import org.norviq.core.data.auth.SignInOrigin
import org.norviq.core.datastore.PendingOAuthFlow
import org.norviq.core.model.auth.AuthLoginOutcome
import org.norviq.core.model.auth.OAuthLinkResponse
import org.norviq.core.model.auth.OAuthProvider

/**
 * Signs in with a provider, or links one to the account, through the browser. `AuthService.oauthSignIn` on iOS.
 *
 * It gives the answer of the server and starts no session: that is up to the caller, with `SessionStarter`.
 *
 * There is one flow at a time, and it is exchanged once at most. A new one takes the place of the one before, whose
 * caller gets `CANCELLED`, unless its exchange has begun by then: that caller still gets the answer. A flow outlives
 * the process, for [resumePending], and nothing else: not its caller, and not the session it began in.
 *
 * [signIn] and [link] throw an [OAuthException], or an [org.norviq.core.model.ApiException] if the server refuses.
 */
interface OAuthCoordinator {
    /** [origin] is kept with the flow, for a process that has to finish it. */
    suspend fun signIn(provider: OAuthProvider, origin: SignInOrigin): AuthAnswer<AuthLoginOutcome>

    /** Links [provider] to the account that is signed in. */
    suspend fun link(provider: OAuthProvider): OAuthLinkResponse

    /**
     * What the flow of a process that is gone is for, or null if there is none that [resumePending] would finish.
     *
     * @throws java.io.IOException if the storage fails, or does not answer in time: there may be one then.
     */
    suspend fun pendingPurpose(): PendingOAuthFlow.Purpose?

    /**
     * Finishes the flow of a process that is gone, with the address that the browser came back to. While a [signIn] or
     * a [link] waits in this process, the flow is theirs and there is none here.
     *
     * An address that is not ours, or has no code or state in it, leaves the flow as it is: the real one may follow.
     * A caller who is cancelled leaves none.
     */
    suspend fun resumePending(callback: Uri): ResumeResult
}

sealed interface ResumeResult {
    data class SignedIn(
        val answer: AuthAnswer<AuthLoginOutcome>,
        val origin: SignInOrigin,
        val provider: OAuthProvider
    ) : ResumeResult

    data class Linked(val response: OAuthLinkResponse) : ResumeResult

    /** [error] is one that [OAuthCoordinator.signIn] would have thrown, and [provider] the one that was asked. */
    data class Failed(val error: Throwable, val provider: OAuthProvider) : ResumeResult

    /** None, one that is too old, or one that somebody else finishes. */
    data object NoPendingFlow : ResumeResult
}
