package org.norviq.core.data.auth.oauth

/**
 * A sign-in with a provider, or linking one, that ended before the server was asked for its result.
 * `OAuthWebAuthenticationError` on iOS.
 */
class OAuthException(val kind: Kind) : Exception(kind.name) {
    enum class Kind {
        UNABLE_TO_START,

        /** By the user, or because the session or the environment that it began in is over. */
        CANCELLED,

        /** The address that the browser came back to is not ours. */
        INVALID_CALLBACK,
        MISSING_CODE,
        MISSING_STATE,
        INVALID_AUTHORIZATION_URL,

        /** The provider says that nobody has signed in. iOS shows it as [MISSING_CODE]. */
        DENIED
    }
}
