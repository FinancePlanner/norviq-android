package org.norviq.core.analytics

import java.util.Locale

/** `UUID.fromString` also takes "1-1-1-1-1". */
private val UUID = Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")

/**
 * This as the ID of a user, or null if it is something else, such as their email. In capitals, as the iOS app sends
 * it: the services take a UUID for a text, and would make two people of one who uses both apps.
 */
internal fun String.asUserId(): String? = takeIf(UUID::matches)?.uppercase(Locale.ROOT)
