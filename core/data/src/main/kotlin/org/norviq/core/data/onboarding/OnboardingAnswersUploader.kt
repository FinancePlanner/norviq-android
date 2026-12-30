package org.norviq.core.data.onboarding

import org.norviq.core.model.onboarding.OnboardingAnswersRequest

/** Sends the answers of the questionnaire once there is an account for them. */
interface OnboardingAnswersUploader {
    /**
     * Sends [request] for [userId], the UUID in upper case, who has just signed in. Returns at once, may be called
     * from any thread, and never fails: without the answers the server falls back to its default order of the guided
     * start. An upload that is still under way is called off.
     */
    fun submit(request: OnboardingAnswersRequest, userId: String)
}
