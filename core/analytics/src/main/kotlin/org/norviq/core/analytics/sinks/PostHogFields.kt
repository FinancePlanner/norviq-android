package org.norviq.core.analytics.sinks

import com.posthog.PostHogEvent

/**
 * All that the SDK may add to an event by itself. The privacy page is written from this list. A field that a later
 * version adds is dropped until somebody decides on it here.
 */
private val FIELDS_OF_THE_SDK =
    setOf(
        // The app. The names without a "$" are in the events of its lifecycle.
        "\$app_version",
        "\$app_build",
        "version",
        "build",
        "previous_version",
        "previous_build",
        // Whether the app was started or came back: a yes or no that says nothing about the person.
        "from_background",
        // The phone.
        "\$os_name",
        "\$os_version",
        "\$device_manufacturer",
        "\$device_model",
        "\$device_type",
        "\$screen_width",
        "\$screen_height",
        "\$locale",
        "\$timezone",
        // What PostHog needs: the session, whom an event belongs to, the library, and no place from the IP address.
        "\$session_id",
        "\$is_identified",
        "\$anon_distinct_id",
        "\$lib",
        "\$lib_version",
        "\$geoip_disable"
    )

/** Not a field but an order to PostHog: false asks for no profile of somebody anonymous. */
private const val PROFILE_OPTION = "process_person_profile"

private const val OURS = "norviq"

/** Keeps the [properties] of our own event together, so that [listedFieldsOnly] can tell them from the SDK's. */
internal fun ours(properties: Map<String, Any>): Map<String, Any> = mapOf(OURS to properties)

/** This event with our own properties and the listed ones. It lets errors through: the SDK then drops the event. */
internal fun PostHogEvent.listedFieldsOnly(): PostHogEvent {
    val listed = properties.orEmpty().filterKeys { it in FIELDS_OF_THE_SDK }.toMutableMap()
    (properties?.get(OURS) as? Map<*, *>)?.forEach { (name, value) ->
        if (name is String && value != null) listed[name] = value
    }
    val clean = copy(properties = listed)
    clean.options = options?.filterKeys { it == PROFILE_OPTION }?.toMutableMap()
    return clean
}
