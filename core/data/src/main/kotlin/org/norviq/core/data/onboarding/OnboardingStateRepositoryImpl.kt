package org.norviq.core.data.onboarding

import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.norviq.core.data.auth.SessionLifecycleObserver
import org.norviq.core.model.onboarding.OnboardingAnswersDto
import org.norviq.core.model.onboarding.OnboardingAnswersRequest
import org.norviq.core.model.onboarding.OnboardingFunnelStep
import org.norviq.core.model.onboarding.OnboardingPatchRequest
import org.norviq.core.model.onboarding.OnboardingStateDto

/**
 * A failed call is an [IOException]: an [org.norviq.core.model.ApiException] almost always, and a bare one for a call
 * that OkHttp cancelled by itself. A cancelled coroutine is no such thing, and goes on to the caller.
 */
@Singleton
internal class OnboardingStateRepositoryImpl @Inject constructor(private val api: OnboardingApi) :
    OnboardingStateRepository,
    SessionLifecycleObserver {
    private val lock = Any()

    /** How often [reset] was called. An answer is kept only if that has not changed since the call was made. */
    private var resets = 0

    private val current = MutableStateFlow<OnboardingStateDto?>(null)
    override val state: StateFlow<OnboardingStateDto?> = current.asStateFlow()

    override suspend fun refresh(): OnboardingStateDto? = try {
        keep { api.state() }
    } catch (_: IOException) {
        null
    }

    override suspend fun patch(request: OnboardingPatchRequest) {
        keep { api.patch(request) }
    }

    override suspend fun recordFunnelStep(step: OnboardingFunnelStep) =
        patchIfPossible(OnboardingPatchRequest(funnelStep = step.wire))

    override suspend fun completeFunnel() = patchIfPossible(OnboardingPatchRequest(funnelCompleted = true))

    override suspend fun saveAnswers(request: OnboardingAnswersRequest): OnboardingAnswersDto = api.saveAnswers(request)

    override fun reset() = synchronized(lock) {
        resets++
        current.value = null
    }

    override fun onDidInvalidate() = reset()

    private suspend fun patchIfPossible(request: OnboardingPatchRequest) {
        try {
            patch(request)
        } catch (_: IOException) {
            // The server may keep the earlier step, and the funnel then resumes there.
        }
    }

    /** The answer of [call], now the [state]. Null if [reset] was called while it was under way. */
    private suspend fun keep(call: suspend () -> OnboardingStateDto): OnboardingStateDto? {
        val askedAfter = synchronized(lock) { resets }
        val answer = call()
        return synchronized(lock) {
            answer.takeIf { resets == askedAfter }?.also { current.value = it }
        }
    }
}
