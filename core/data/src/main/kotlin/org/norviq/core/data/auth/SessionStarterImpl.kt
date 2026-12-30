package org.norviq.core.data.auth

import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.norviq.core.analytics.Analytics
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.NowProvider
import org.norviq.core.data.security.SecurityCodeManager
import org.norviq.core.model.auth.AuthResponse
import org.norviq.core.model.onboarding.OnboardingAnswersRequest
import org.norviq.core.network.SessionTokens
import org.norviq.core.network.TokenStore

/** `LoginViewModel.persistAuth` on iOS. Who the user is, analytics learns from the app when it sees the session. */
@Singleton
internal class SessionStarterImpl @Inject constructor(
    private val store: TokenStore,
    private val questionnaire: SignInQuestionnaire,
    private val observers: DataObservers,
    private val securityCode: SecurityCodeManager,
    private val analytics: Analytics,
    private val now: NowProvider
) : SessionStarter {
    /**
     * One sign-in at a time, or the answers of the one could go to the user of the other. So nobody else can begin a
     * session between the look at the store and the end of [begin].
     */
    private val turn = Mutex()

    override suspend fun start(auth: AuthResponse, environment: AppEnvironment, origin: SignInOrigin) = turn.withLock {
        // First of all: whoever is in keeps their answers, their upload and their code.
        if (store.read() != null) throw AlreadySignedInException()
        val userId = auth.userId.toString().uppercase()
        val tokens = SessionTokens(
            accessToken = auth.token.trim(),
            refreshToken = auth.refreshToken.trim(),
            accessExpiresAt = now.now().plusSeconds(auth.expiresIn.toLong()),
            sessionId = UUID.randomUUID().toString(),
            environment = environment,
            username = auth.username.trim()
        )
        questionnaire.note(auth.email, userId, origin)
        currentCoroutineContext().ensureActive()
        // From here on it is all or nothing. The screen that called goes as soon as the session is there.
        withContext(NonCancellable) { begin(tokens, userId, origin) }
    }

    private suspend fun begin(tokens: SessionTokens, userId: String, origin: SignInOrigin) {
        var answers: OnboardingAnswersRequest? = null
        var isSaved = false
        try {
            observers.beforeStart()
            // The observers were only told, which does not wait for the store. The code of whoever was in before has to
            // be gone before anybody else is in, also if the process ended before it was removed.
            securityCode.forget()
            answers = questionnaire.bind(userId, origin)
            store.write(tokens)
            isSaved = true
        } finally {
            try {
                // First: the observers can be told of an end below, and what is bound goes with that. An offer stays.
                if (!isSaved && answers != null) questionnaire.takeBack(answers, userId)
            } finally {
                // Whatever has failed: until this is called, the observers hear of no end.
                observers.afterStart(tokens.sessionId.takeIf { isSaved })
            }
        }
        analytics.track("user_logged_in")
        if (answers != null) questionnaire.send(answers, userId)
    }
}
