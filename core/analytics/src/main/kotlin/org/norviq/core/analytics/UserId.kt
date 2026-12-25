package org.norviq.core.analytics

/** `UUID.fromString` also takes "1-1-1-1-1". */
private val UUID = Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")

/** Whether this can be the ID of a user, and not their email or name. */
internal fun String.isUuid() = UUID.matches(this)
