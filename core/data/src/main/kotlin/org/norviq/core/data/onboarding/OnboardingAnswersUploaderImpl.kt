package org.norviq.core.data.onboarding

import java.io.IOException
import java.net.HttpURLConnection.HTTP_CLIENT_TIMEOUT
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import org.norviq.core.common.SafeToReport
import org.norviq.core.data.auth.SessionLifecycleObserver
import org.norviq.core.model.ApiError
import org.norviq.core.model.ApiException
import org.norviq.core.model.onboarding.OnboardingAnswersDto
import org.norviq.core.model.onboarding.OnboardingAnswersRequest
import org.norviq.core.network.TokenStore
import org.norviq.core.network.userId

private const val HTTP_TOO_MANY_REQUESTS = 429
private val CLIENT_ERRORS = 400..499
private val SERVER_ERRORS = 500..599

/**
 * `OnboardingAnswersUploader.swift` on iOS.
 *
 * - A sign-in at the end of the questionnaire can be one to an account that has answers already. So this never asks to
 *   replace them, and the server keeps the first ones.
 * - The answers are those of one user. Before every attempt the store has to say that this user is still signed in, and
 *   the end of the session calls the upload off.
 */
internal class OnboardingAnswersUploaderImpl(
    private val repository: OnboardingStateRepository,
    private val tokenStore: TokenStore,
    /** Has no handler for an exception, so none may get there: it would end the app. */
    private val scope: CoroutineScope,
    /** Told why an upload has failed, and never what the answers were or whose. */
    private val log: (String) -> Unit
) : OnboardingAnswersUploader,
    SessionLifecycleObserver {
    /** How an upload ended. */
    sealed interface Outcome {
        /** What the server has now: the answers sent, or those that the account had before. */
        data class Stored(val answers: OnboardingAnswersDto) : Outcome

        data object NothingToSend : Outcome

        /** The server does not take the answers, and would not the next time. */
        data object Rejected : Outcome

        data object GaveUp : Outcome

        /** Somebody else is signed in, or nobody. */
        data object NotThisUser : Outcome
    }

    private class Attempt(val outcome: Outcome, val failure: Exception? = null)

    private val lock = Any()
    private var running: Job? = null

    override fun submit(request: OnboardingAnswersRequest, userId: String) = synchronized(lock) {
        running?.cancel()
        running = scope.launch { upload(request, userId) }
    }

    override suspend fun onWillInvalidate() = stop()

    override fun onDidInvalidate() = stop()

    private fun stop() = synchronized(lock) {
        running?.cancel()
        running = null
    }

    /** The upload itself: one attempt, and one more after each of [delays] while the failure is one that can pass. */
    internal suspend fun upload(
        request: OnboardingAnswersRequest,
        userId: String,
        delays: List<Duration> = RETRY_DELAYS
    ): Outcome {
        if (request.isEmpty) return Outcome.NothingToSend
        val answers = request.copy(replace = null)
        var last = attempt(answers, userId)
        for (wait in delays) {
            if (last.failure?.mayPass != true) break
            delay(wait)
            last = attempt(answers, userId)
        }
        last.failure?.let { log("Answers not uploaded: ${it.inOwnWords}") }
        if (last.outcome is Outcome.Stored) readStateAgain()
        return last.outcome
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun attempt(request: OnboardingAnswersRequest, userId: String): Attempt = try {
        val isSignedIn = tokenStore.read()?.userId?.toString().equals(userId, ignoreCase = true)
        // The store need not have suspended, and a session that ended meanwhile must not be asked for anything.
        currentCoroutineContext().ensureActive()
        // Nothing else may come between the look at the store and the call: a session that began there would not be
        // noticed. Once the call is made, the HTTP client sends it in the session that it was made in, or not at all.
        Attempt(if (isSignedIn) Outcome.Stored(repository.saveAnswers(request)) else Outcome.NotThisUser)
    } catch (e: Exception) {
        // A cancellation is a failure like any other, unless it is this upload that is cancelled.
        currentCoroutineContext().ensureActive()
        Attempt(if (e.isRefusal) Outcome.Rejected else Outcome.GaveUp, e)
    }

    /** The server takes the order of the guided start from the goal it has just stored. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun readStateAgain() {
        try {
            repository.refresh()
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            log("State not read after the answers: ${e.inOwnWords}")
        }
    }

    companion object {
        val RETRY_DELAYS = listOf(2.seconds, 8.seconds, 30.seconds)
    }
}

/** Without the message, unless it is known to be ours: that of the server can quote an answer. */
private val Exception.inOwnWords: String get() = (this as? SafeToReport)?.report ?: javaClass.name

/** Whether the next attempt may get further. A plain [IOException] is of the store, or of a call that was cut off. */
private val Exception.mayPass: Boolean
    get() = if (this is ApiException) error.mayPass else this is IOException

private val Exception.isRefusal: Boolean get() = this is ApiException && error.isRefusal

private val ApiError.mayPass: Boolean
    get() = when (this) {
        is ApiError.Network -> true

        is ApiError.Http ->
            status in SERVER_ERRORS || status == HTTP_CLIENT_TIMEOUT || status == HTTP_TOO_MANY_REQUESTS

        is ApiError.Unauthorized, is ApiError.UpgradeRequired, is ApiError.AiConsentRequired -> false

        // The server would say the same again. If it was the answer to ours, it has them. It can also be that to a
        // refresh of the session, and then they were never sent.
        is ApiError.Decoding -> false
    }

/** Whether the server said no, for good. */
private val ApiError.isRefusal: Boolean
    get() = when (this) {
        is ApiError.Http -> status in CLIENT_ERRORS && !mayPass
        is ApiError.Unauthorized, is ApiError.UpgradeRequired, is ApiError.AiConsentRequired -> true
        is ApiError.Network, is ApiError.Decoding -> false
    }
