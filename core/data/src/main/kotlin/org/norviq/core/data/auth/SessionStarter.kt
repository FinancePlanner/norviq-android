package org.norviq.core.data.auth

import org.norviq.core.common.AppEnvironment
import org.norviq.core.model.auth.AuthResponse

/** Where somebody signs in. */
enum class SignInOrigin {
    LOGIN,

    /** At the end of the questionnaire. Its answers belong to whoever signs in there. */
    QUESTIONNAIRE
}

/**
 * Somebody is signed in, so nobody else was. It says nothing about the store, which has answered: whatever that throws
 * is something else.
 */
class AlreadySignedInException : IllegalStateException("Somebody is signed in")

/** Saves the session after a sign-in, whichever way that went. Nothing else in a release starts one. */
interface SessionStarter {
    /**
     * Signs the user of [auth] in, to the [environment] whose server gave it. When this returns, the session is saved.
     *
     * A session never takes the place of another. While somebody is in, also if that is the same user, this throws an
     * [AlreadySignedInException] and changes nothing: they stay in, with all that is theirs, and [auth] is not used.
     * To call it again helps only after they have signed out. A caller need not look first: of two sign-ins at once,
     * one gets the session and the other this exception.
     *
     * If the store cannot say whether somebody is in, or cannot save the session, this throws what the store threw,
     * nobody new is signed in, and it can be called again. Whatever else goes wrong is not worth a sign-in.
     *
     * The caller's screen goes when the session begins. Cancelled before it begins to be saved, nobody is signed in.
     * After that everything that belongs to a sign-in is done all the same.
     */
    suspend fun start(auth: AuthResponse, environment: AppEnvironment, origin: SignInOrigin)
}
