package org.norviq.core.data.auth

import org.norviq.core.common.AppEnvironment
import org.norviq.core.model.auth.AuthResponse

/** Where somebody signs in. */
enum class SignInOrigin {
    LOGIN,

    /** At the end of the questionnaire. Its answers belong to whoever signs in there. */
    QUESTIONNAIRE
}

/** Saves the session after a sign-in, whichever way that went. Nothing else in a release starts one. */
interface SessionStarter {
    /**
     * Signs the user of [auth] in, to the [environment] whose server gave it. When this returns, the session is saved.
     *
     * If it cannot be saved, this throws what the store threw, nobody new is signed in, and it can be called again.
     * That is the only failure: whatever else goes wrong is not worth a sign-in.
     *
     * The caller's screen goes when the session begins. Cancelled before it begins to be saved, nobody is signed in.
     * After that everything that belongs to a sign-in is done all the same.
     */
    suspend fun start(auth: AuthResponse, environment: AppEnvironment, origin: SignInOrigin)
}
