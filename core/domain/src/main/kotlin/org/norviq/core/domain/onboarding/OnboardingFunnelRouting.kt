package org.norviq.core.domain.onboarding

import org.norviq.core.model.onboarding.OnboardingFunnelStep
import org.norviq.core.model.onboarding.OnboardingStateDto

/**
 * What a signed-in user still has to do. [repairCompletion] says that the device finished the funnel before the server
 * kept count of it: the user goes Home, and the caller tells the server, so that the web stops asking too.
 */
data class FunnelRoute(val requiresQuestionnaire: Boolean, val requiresImport: Boolean, val repairCompletion: Boolean)

/**
 * Where a signed-in user lands, as `OnboardingFunnelRouting.swift` has it. The app resumes at a flow, not at a screen:
 * part of the funnel runs before sign-in, when the server can store nothing.
 */
object OnboardingFunnelRouting {
    /** [server] is null when the state could not be read. Then only what the device remembers is left. */
    fun route(
        server: OnboardingStateDto?,
        localRequiresQuestionnaire: Boolean,
        localHasImported: Boolean,
        hasUserId: Boolean
    ): FunnelRoute = when {
        server == null -> FunnelRoute(
            requiresQuestionnaire = localRequiresQuestionnaire,
            requiresImport = !hasUserId || !localHasImported,
            repairCompletion = false
        )

        server.funnelCompletedAt != null ->
            FunnelRoute(requiresQuestionnaire = false, requiresImport = false, repairCompletion = false)

        server.funnelStep == null && localHasImported && !localRequiresQuestionnaire ->
            FunnelRoute(requiresQuestionnaire = false, requiresImport = false, repairCompletion = true)

        else -> FunnelRoute(
            requiresQuestionnaire = owesPaywall(server.funnelStep, localRequiresQuestionnaire),
            requiresImport = true,
            repairCompletion = false
        )
    }

    private fun owesPaywall(step: String?, localRequiresQuestionnaire: Boolean): Boolean =
        when (OnboardingFunnelStep.fromWire(step)) {
            OnboardingFunnelStep.QUESTIONNAIRE, OnboardingFunnelStep.PAYWALL -> true

            // No step, or one that a newer client wrote.
            null -> localRequiresQuestionnaire

            OnboardingFunnelStep.WELCOME,
            OnboardingFunnelStep.IMPORT,
            OnboardingFunnelStep.BUDGET,
            OnboardingFunnelStep.DONE -> false
        }
}
