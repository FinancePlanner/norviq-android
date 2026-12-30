package org.norviq.core.data.auth

/**
 * Signs the user out because they, or a rule of the app, want it. The app implements it.
 *
 * It ends the session of whoever is signed in at that moment, who need not be the one that a button was shown to. A
 * screen that the app hosts asks `MainViewModel.signOut(sessionId, source)` instead, which leaves the next user alone.
 */
interface SignOutUseCase {
    /** What asked for it. */
    enum class Source { SETTINGS, LOCK_OVERLAY, IMPORT_MENU, TOO_MANY_CODES }

    /**
     * False if the tokens could not be cleared: the user is then still signed in. It goes on without the caller, and
     * whoever asks while it does gets the same sign-out.
     */
    suspend operator fun invoke(source: Source): Boolean
}
