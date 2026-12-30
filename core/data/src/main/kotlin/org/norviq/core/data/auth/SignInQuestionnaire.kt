package org.norviq.core.data.auth

import java.io.IOException
import org.norviq.core.data.auth.SignInOrigin.LOGIN
import org.norviq.core.data.auth.SignInOrigin.QUESTIONNAIRE
import org.norviq.core.data.onboarding.OnboardingAnswersUploader
import org.norviq.core.data.onboarding.QuestionnaireHandover
import org.norviq.core.datastore.OnboardingFlagsStore
import org.norviq.core.model.onboarding.OnboardingAnswersRequest

/** What a sign-in does about the questionnaire: whether it is still owed, whose the answers are, and their upload. */
internal class SignInQuestionnaire(
    private val flags: OnboardingFlagsStore,
    private val handover: QuestionnaireHandover,
    private val uploader: OnboardingAnswersUploader,
    /** Told the class of an error, never whose sign-in it was. */
    private val log: (String) -> Unit
) {
    /**
     * Notes that [userId] is still on the way through the questionnaire and what follows it: after a sign-up with
     * [email], and after a sign-in that came out of it. Before the session is saved, so that a process which ends right
     * after that still knows.
     *
     * What cannot be noted is left out. It costs a step of the onboarding if the process ends early, and no sign-in.
     */
    suspend fun note(email: String, userId: String, origin: SignInOrigin) {
        if (flags.hasPendingSignup(email)) {
            attempt {
                flags.markQuestionnaireRequired(userId)
                // Only if that has worked: if not, the next sign-in finds the sign-up and tries again.
                flags.clearPendingSignup(email)
            }
        }
        if (origin == QUESTIONNAIRE) attempt { flags.markQuestionnaireRequired(userId) }
    }

    /** The answers to send for [userId], if there are any. An offer that is not for this sign-in is dropped. */
    fun bind(userId: String, origin: SignInOrigin): OnboardingAnswersRequest? = when (origin) {
        QUESTIONNAIRE -> handover.bind(userId)

        LOGIN -> {
            handover.clear()
            null
        }
    }

    /** Offers the [answers] that were bound to [userId] anew: the sign-in has failed, and is tried again. */
    fun takeBack(answers: OnboardingAnswersRequest, userId: String) {
        handover.take(userId)?.let { handover.offer(answers, it) }
    }

    /** Sends the [answers] of [userId], who is signed in by now. It does not wait for the server. */
    fun send(answers: OnboardingAnswersRequest, userId: String) = uploader.submit(answers, userId)

    private suspend fun attempt(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: IOException) {
            log("Questionnaire not noted: ${e.javaClass.name}")
        }
    }
}
