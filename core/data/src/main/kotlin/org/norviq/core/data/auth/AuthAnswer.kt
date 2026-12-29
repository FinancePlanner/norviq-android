package org.norviq.core.data.auth

import org.norviq.core.common.AppEnvironment

/** An answer and the environment whose server gave it, which a session is saved with. */
data class AuthAnswer<T>(val value: T, val environment: AppEnvironment) {
    /** Leaves the answer out, whatever that prints: this can end up in a log or a crash report. */
    override fun toString(): String = "AuthAnswer(value=***, environment=$environment)"
}
