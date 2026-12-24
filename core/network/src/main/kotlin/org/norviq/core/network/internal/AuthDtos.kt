package org.norviq.core.network.internal

import kotlinx.serialization.Serializable

// Plain classes, not data classes: a generated toString would print the tokens.

/** Body of `POST /v1/auth/refresh`. */
@Serializable
internal class AuthRefreshRequest(val refreshToken: String)

/** The part of the auth reply a refresh needs. [expiresIn] is the access token's lifetime in seconds. */
@Serializable
internal class AuthResponse(val token: String, val refreshToken: String, val expiresIn: Int)
