package org.norviq.core.data.onboarding

import org.norviq.core.model.onboarding.OnboardingAnswersRequest

/** What the events of the paywall say about the questionnaire before it. */
data class QuestionnaireSummary(
    val goal: String?,
    val painCount: Int,
    val holdingsCount: Int,
    val leakCount: Int,
    val demoPicks: List<String>
) {
    /** Leaves the answers out: this can end up in a log or a crash report. */
    override fun toString(): String =
        "QuestionnaireSummary(goal=***, painCount=***, holdingsCount=***, leakCount=***, demoPicks=***)"
}

/**
 * Takes the answers of the questionnaire over a sign-in. They are given while nobody is signed in, and the visit that
 * holds them ends with the sign-in. iOS has no such step, because there the questionnaire outlives it.
 *
 * In memory only. Every method may be called from any thread. A `userId` is the UUID in upper case.
 */
interface QuestionnaireHandover {
    /** Holds the answers for whoever signs in next, in place of an earlier offer. */
    fun offer(request: OnboardingAnswersRequest, summary: QuestionnaireSummary)

    /** Drops the offer, for a sign-in that did not come out of the questionnaire. What is bound stays. */
    fun clear()

    /**
     * Gives the offer to [userId], who is signing in, and returns what to send. Null if there is none, and then what
     * is bound stays. Only for whoever starts the session.
     */
    fun bind(userId: String): OnboardingAnswersRequest?

    /** Whether something is bound to [userId] that [take] has not returned yet. */
    fun isFor(userId: String): Boolean

    /** The summary bound to [userId], once. Null after that, and for anybody else. Only for the paywall. */
    fun take(userId: String): QuestionnaireSummary?
}
