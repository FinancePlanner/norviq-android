package org.norviq.core.model.onboarding

import java.time.Instant
import kotlinx.serialization.Serializable
import org.norviq.core.model.serializers.LenientInstantSerializer

/** Where a user is in the first-run funnel. */
enum class OnboardingFunnelStep(val wire: String) {
    QUESTIONNAIRE("questionnaire"),
    PAYWALL("paywall"),
    WELCOME("welcome"),
    IMPORT("import"),
    BUDGET("budget"),
    DONE("done");

    companion object {
        /** Null for no step, and for a step that this build does not know. */
        fun fromWire(wire: String?): OnboardingFunnelStep? = entries.firstOrNull { it.wire == wire }
    }
}

/** How far a user is with onboarding, as the server keeps it. Printed without what gives an answer of theirs away. */
@Serializable
data class OnboardingStateDto(
    /** A string, so that a step that a newer client wrote does not fail the decode. */
    val funnelStep: String? = null,
    @Serializable(LenientInstantSerializer::class)
    val funnelCompletedAt: Instant? = null,
    val addHoldingCompleted: Boolean = false,
    @Serializable(LenientInstantSerializer::class)
    val firstHoldingAt: Instant? = null,
    val setBudgetCompleted: Boolean = false,
    @Serializable(LenientInstantSerializer::class)
    val firstBudgetAt: Instant? = null,
    val setGoalCompleted: Boolean = false,
    @Serializable(LenientInstantSerializer::class)
    val firstGoalAt: Instant? = null,
    @Serializable(LenientInstantSerializer::class)
    val guidedStartDismissedAt: Instant? = null,
    /**
     * The ids of the guided-start steps in the order to show them, which the server takes from the user's goal.
     * Null from an older server. Strings, so that an id that is not known does not fail the decode.
     */
    val guidedStartOrder: List<String>? = null
) {
    override fun toString(): String = "OnboardingStateDto(funnelStep=$funnelStep, " +
        "funnelCompletedAt=$funnelCompletedAt, addHoldingCompleted=$addHoldingCompleted, " +
        "firstHoldingAt=$firstHoldingAt, setBudgetCompleted=$setBudgetCompleted, firstBudgetAt=$firstBudgetAt, " +
        "setGoalCompleted=$setGoalCompleted, firstGoalAt=$firstGoalAt, " +
        "guidedStartDismissedAt=$guidedStartDismissedAt, guidedStartOrder=***)"
}

/**
 * What a client may write of the state. What is null is not sent: the server refuses a field that it sets itself,
 * and [funnelCompleted] cannot go back to false.
 */
@Serializable
data class OnboardingPatchRequest(
    val funnelStep: String? = null,
    val funnelCompleted: Boolean? = null,
    val guidedStartDismissed: Boolean? = null
)

/**
 * The answers of the questionnaire, as they are sent: names that the server knows, never free text.
 *
 * They say something about the person, and Retrofit keeps the arguments of a call on its request, so neither this nor
 * [OnboardingAnswersDto] prints them.
 */
@Serializable
data class OnboardingAnswersRequest(
    val goal: String? = null,
    val painPoints: List<String> = emptyList(),
    val holdingsPreference: List<String> = emptyList(),
    val spendingPreference: List<String> = emptyList(),
    /** Overwrites what is stored. Without it the server keeps the first answers of an account. */
    val replace: Boolean? = null
) {
    val isEmpty: Boolean
        get() = goal == null && painPoints.isEmpty() && holdingsPreference.isEmpty() && spendingPreference.isEmpty()

    override fun toString(): String = "OnboardingAnswersRequest(goal=***, painPoints=***, holdingsPreference=***, " +
        "spendingPreference=***, replace=$replace)"
}

/**
 * The answers that the server has stored. Strings, for the web offers other options: a value that is not known
 * counts as no answer.
 */
@Serializable
data class OnboardingAnswersDto(
    val goal: String? = null,
    val painPoints: List<String> = emptyList(),
    val holdingsPreference: List<String> = emptyList(),
    val spendingPreference: List<String> = emptyList(),
    @Serializable(LenientInstantSerializer::class)
    val updatedAt: Instant? = null
) {
    override fun toString(): String = "OnboardingAnswersDto(goal=***, painPoints=***, holdingsPreference=***, " +
        "spendingPreference=***, updatedAt=$updatedAt)"
}
