package org.norviq.core.model

import java.io.IOException

/** Why an API call failed. */
sealed interface ApiError {
    val message: String

    data class Http(
        val status: Int,
        val code: String?,
        override val message: String,
        val requestId: String?,
        val details: Map<String, String> = emptyMap()
    ) : ApiError

    /** The plan does not allow the call. [limit] and [current] are set only for counted features. */
    data class UpgradeRequired(
        override val message: String,
        val feature: String?,
        val plan: String?,
        val requiredPlan: String?,
        val limit: Int?,
        val current: Int?
    ) : ApiError

    data class AiConsentRequired(override val message: String) : ApiError

    data class Unauthorized(override val message: String) : ApiError

    data class Network(override val message: String) : ApiError

    data class Decoding(override val message: String) : ApiError
}

/** Carries an [ApiError] through code that expects an [IOException], such as OkHttp interceptors. */
class ApiException(val error: ApiError) : IOException(error.message)
