package org.norviq.core.model

import kotlinx.serialization.json.Json

/** The one JSON configuration for the Norviq API. */
val NorviqJson: Json =
    Json {
        ignoreUnknownKeys = true
        // Without it a field equal to its default is dropped, and the server answers 400 for a
        // missing required field.
        encodeDefaults = true
        explicitNulls = false
        isLenient = false
        coerceInputValues = true
    }
