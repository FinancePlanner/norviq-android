package org.norviq.core.data.auth.oauth

import android.net.Uri
import java.io.IOException
import javax.inject.Inject
import javax.inject.Named
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import org.norviq.core.common.NowProvider
import org.norviq.core.data.auth.AuthAnswer
import org.norviq.core.data.auth.SignInOrigin
import org.norviq.core.data.auth.oauth.OAuthException.Kind
import org.norviq.core.data.security.AppLockManager
import org.norviq.core.datastore.PendingOAuthFlow
import org.norviq.core.datastore.PendingOAuthFlow.Purpose
import org.norviq.core.model.auth.AuthLoginOutcome
import org.norviq.core.model.auth.OAuthLinkResponse
import org.norviq.core.model.auth.OAuthProvider

/** Steps 1 to 7 of a flow. [PendingFlows] says who may do them, and [OAuthServer] what is sent. */
internal class OAuthCoordinatorImpl @Inject constructor(
    private val server: OAuthServer,
    private val flows: PendingFlows,
    private val browser: OAuthBrowser,
    private val appLock: AppLockManager,
    private val now: NowProvider,
    @param:Named("oauthScheme") private val scheme: String
) : OAuthCoordinator {
    override suspend fun signIn(provider: OAuthProvider, origin: SignInOrigin): AuthAnswer<AuthLoginOutcome> =
        run(provider, Purpose.LOGIN, fromQuestionnaire = origin == SignInOrigin.QUESTIONNAIRE, server::signIn)

    override suspend fun link(provider: OAuthProvider): OAuthLinkResponse =
        run(provider, Purpose.LINK, fromQuestionnaire = false, server::link)

    private suspend fun <T> run(
        provider: OAuthProvider,
        purpose: Purpose,
        fromQuestionnaire: Boolean,
        exchange: suspend (PendingOAuthFlow, OAuthGrant) -> T
    ): T {
        val attempt = flows.begin(purpose)
        try {
            // Before the server is asked, whose own time for the flow begins later.
            val startedAt = now.now().epochSecond
            val start = server.start(provider, purpose)
            val flow = PendingOAuthFlow(
                flowId = start.flowId.toString(),
                provider = provider,
                redirectUri = start.redirectUri,
                purpose = purpose,
                startedAtEpochSec = startedAt,
                fromQuestionnaire = fromQuestionnaire
            )
            flows.save(attempt, flow)
            // The user leaves the app for this, and is not to come back to a locked one.
            val callback = appLock.suppressingBackgroundLock { browser.authenticate(start.authorizationUrl, scheme) }
            val grant = grantFrom(callback, scheme)
            flows.take(attempt)
            return exchange(flow, grant)
        } finally {
            flows.end(attempt)
        }
    }

    override suspend fun pendingPurpose(): PendingOAuthFlow.Purpose? = flows.savedPurpose()

    override suspend fun resumePending(callback: Uri): ResumeResult = try {
        flows.saved()?.let { finish(it, callback) } ?: ResumeResult.NoPendingFlow
    } finally {
        // The address goes with the caller, so nobody could finish the flow any more.
        if (!currentCoroutineContext().isActive) flows.forgetSaved()
    }

    /** Null if somebody else does. */
    private suspend fun finish(flow: PendingOAuthFlow, callback: Uri): ResumeResult? = try {
        exchange(flow, callback)
    } catch (e: IOException) {
        ResumeResult.Failed(e, flow.provider)
    } catch (e: OAuthException) {
        ResumeResult.Failed(e, flow.provider)
    }

    private suspend fun exchange(flow: PendingOAuthFlow, callback: Uri): ResumeResult? {
        val grant = try {
            grantFrom(callback, scheme)
        } catch (e: OAuthException) {
            // Any address may be some other app's, and the real one still to come. One with an error in it is taken for
            // the provider's all the same: if it was not, the user starts again.
            if (e.kind == Kind.DENIED) flows.takeSaved(flow)
            throw e
        }
        if (!flows.takeSaved(flow)) return null
        return when (flow.purpose) {
            Purpose.LOGIN -> ResumeResult.SignedIn(
                server.signIn(flow, grant),
                if (flow.fromQuestionnaire) SignInOrigin.QUESTIONNAIRE else SignInOrigin.LOGIN,
                flow.provider
            )

            Purpose.LINK -> ResumeResult.Linked(server.link(flow, grant))
        }
    }
}
