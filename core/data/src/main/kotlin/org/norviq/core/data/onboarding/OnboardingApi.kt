package org.norviq.core.data.onboarding

import org.norviq.core.model.onboarding.OnboardingAnswersDto
import org.norviq.core.model.onboarding.OnboardingAnswersRequest
import org.norviq.core.model.onboarding.OnboardingPatchRequest
import org.norviq.core.model.onboarding.OnboardingStateDto
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.PUT

/** The onboarding of the signed-in user (`internal/features/identity` in the backend). */
internal interface OnboardingApi {
    @GET("v1/onboarding")
    suspend fun state(): OnboardingStateDto

    /** The answer is the whole state, as the write left it. */
    @PATCH("v1/onboarding")
    suspend fun patch(@Body request: OnboardingPatchRequest): OnboardingStateDto

    /**
     * Stores the answers if the account has none yet (201). If it has, they stay as they are and are the answer (200),
     * unless the request says to replace them.
     */
    @PUT("v1/onboarding/answers")
    suspend fun saveAnswers(@Body request: OnboardingAnswersRequest): OnboardingAnswersDto
}
