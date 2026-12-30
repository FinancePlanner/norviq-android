package org.norviq.core.data.onboarding

import javax.inject.Inject
import javax.inject.Singleton
import org.norviq.core.data.auth.SessionLifecycleObserver
import org.norviq.core.model.onboarding.OnboardingAnswersRequest

@Singleton
internal class QuestionnaireHandoverImpl @Inject constructor() :
    QuestionnaireHandover,
    SessionLifecycleObserver {
    private class Offer(val request: OnboardingAnswersRequest, val summary: QuestionnaireSummary)

    private class Bound(val userId: String, val summary: QuestionnaireSummary)

    private val lock = Any()
    private var offered: Offer? = null
    private var bound: Bound? = null

    override fun offer(request: OnboardingAnswersRequest, summary: QuestionnaireSummary) = synchronized(lock) {
        offered = Offer(request, summary)
    }

    override fun clear() = synchronized(lock) {
        offered = null
    }

    override fun bind(userId: String): OnboardingAnswersRequest? = synchronized(lock) {
        offered?.let {
            offered = null
            bound = Bound(userId, it.summary)
            it.request
        }
    }

    override fun isFor(userId: String): Boolean = synchronized(lock) { bound?.userId == userId }

    override fun take(userId: String): QuestionnaireSummary? = synchronized(lock) {
        bound?.takeIf { it.userId == userId }?.summary?.also { bound = null }
    }

    /** Not the offer: that is of somebody who has yet to sign in. */
    override fun onDidInvalidate() = synchronized(lock) {
        bound = null
    }
}
