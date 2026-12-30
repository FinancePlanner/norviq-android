package org.norviq.core.data.security

/** What came of asking the user for the phone's own unlock. */
enum class DeviceAuthResult {
    AUTHENTICATED,

    /** Cancelled by whoever has the phone or by the system, or tried too often. */
    FAILED,

    /** The question could not be shown. */
    UNAVAILABLE
}

/**
 * The phone's own unlock: a finger, a face, or the PIN, pattern or password of its lock screen. The app has it, for the
 * question needs a screen of the app to stand on.
 */
interface DeviceAuthenticator {
    enum class Availability {
        AVAILABLE,

        /** The phone has no screen lock. */
        NO_CREDENTIAL,

        /** It is known that this phone cannot be asked. */
        HARD_ERROR
    }

    /** Does not wait for anything: the lock is decided with it before the app is drawn. */
    fun availability(): Availability

    /** Asks, with [title] on the question. One question at a time. */
    suspend fun authenticate(title: String): DeviceAuthResult
}
