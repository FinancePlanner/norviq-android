package org.norviq.core.network

import okhttp3.Interceptor
import okhttp3.Response

/** Header that tells the server which optional behaviours this client understands. */
const val CAPABILITY_HEADER = "X-StockPlan-Client-Capabilities"

private const val AI_CONSENT = "ai-consent-v1"
private const val MFA_AUTH = "mfa-auth-v1"

/** What the app calls itself. Android does not promise that an app has a [version]. */
internal fun userAgentOf(version: String?): String = "Norviq-Android/${version ?: "unknown"}"

/** Adds the headers every request carries: who is asking, in which language, and what the client can do. */
internal class HeadersInterceptor(private val userAgent: String, private val languages: LanguageProvider) :
    Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        return chain.proceed(
            request
                .newBuilder()
                .header("User-Agent", userAgent)
                .header("Accept-Language", languages.current().tag)
                .header(CAPABILITY_HEADER, if (request.isMarked<MfaCapable>()) "$AI_CONSENT, $MFA_AUTH" else AI_CONSENT)
                .build()
        )
    }
}
