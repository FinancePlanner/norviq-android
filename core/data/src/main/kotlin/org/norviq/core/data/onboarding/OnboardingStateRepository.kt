package org.norviq.core.data.onboarding

import kotlinx.coroutines.flow.StateFlow
import org.norviq.core.model.onboarding.OnboardingAnswersDto
import org.norviq.core.model.onboarding.OnboardingAnswersRequest
import org.norviq.core.model.onboarding.OnboardingFunnelStep
import org.norviq.core.model.onboarding.OnboardingPatchRequest
import org.norviq.core.model.onboarding.OnboardingStateDto

/**
 * What the server keeps of the signed-in user's onboarding: where they are in the funnel, and how far the guided start
 * is. `OnboardingStateStore.swift` on iOS.
 *
 * [state] is that of one session. An answer that arrives after [reset] is not kept.
 */
interface OnboardingStateRepository {
    /**
     * The last state that the server gave. Null before the first one, and after [reset].
     *
     * Whoever collects it on `Main.immediate`, or undispatched, can run inside the lock of whoever changes it, and that
     * can be the end of a session. So a collector must not block, and must not call back to this repository or to
     * whatever begins or ends a session.
     */
    val state: StateFlow<OnboardingStateDto?>

    /** The state as it is now, or null if it could not be read. What was known before is then kept. */
    suspend fun refresh(): OnboardingStateDto?

    /**
     * Writes what [request] sets. Throws an [java.io.IOException] if that failed, nearly always an
     * [org.norviq.core.model.ApiException].
     */
    suspend fun patch(request: OnboardingPatchRequest)

    /** Best effort, as on the web: a write that failed costs a resume, not the flow. */
    suspend fun recordFunnelStep(step: OnboardingFunnelStep)

    /** Says that the funnel is over, which cannot be taken back. Best effort. */
    suspend fun completeFunnel()

    /**
     * Sends the answers of the questionnaire, and gives those that the account has stored, which may be earlier ones.
     * Leaves [state] as it is. Throws an [java.io.IOException] if that failed, nearly always an
     * [org.norviq.core.model.ApiException].
     */
    suspend fun saveAnswers(request: OnboardingAnswersRequest): OnboardingAnswersDto

    /** Forgets [state]. For the end of a session. */
    fun reset()
}
