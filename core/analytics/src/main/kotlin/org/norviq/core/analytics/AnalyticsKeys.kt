package org.norviq.core.analytics

/** The key of each service, provided by `:app`. A service whose key is null or blank never starts. */
data class AnalyticsKeys(
    val sentryDsn: String?,
    val postHogKey: String?,
    val amplitudeKey: String?,
    val telemetryDeckAppId: String?
) {
    /** Which keys there are. Their values belong in no log. */
    override fun toString(): String {
        val services =
            listOf(
                "Sentry" to sentryDsn,
                "PostHog" to postHogKey,
                "Amplitude" to amplitudeKey,
                "TelemetryDeck" to telemetryDeckAppId
            )
        return services.filterNot { (_, key) -> key.isNullOrBlank() }
            .joinToString(prefix = "AnalyticsKeys(", postfix = ")") { (service, _) -> service }
    }
}
