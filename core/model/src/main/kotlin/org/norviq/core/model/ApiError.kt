package org.norviq.core.model

import java.io.IOException
import org.norviq.core.common.SafeToReport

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
class ApiException(val error: ApiError) :
    IOException(error.message),
    SafeToReport {
    override val report: String get() = error.report()
}

/** The code comes from the server like its words do. This is what one looks like, and an amount or a name does not. */
private val CODE = Regex("[A-Za-z_-]{1,50}")

private fun ApiError.report(): String = when (this) {
    is ApiError.Http -> listOfNotNull("HTTP $status", code?.takeIf(CODE::matches)).joinToString(" ")

    is ApiError.UpgradeRequired -> "Upgrade required"

    is ApiError.AiConsentRequired -> "AI consent required"

    is ApiError.Unauthorized -> "Unauthorized"

    // Our own words, or those of the network library.
    is ApiError.Network, is ApiError.Decoding -> message
}
