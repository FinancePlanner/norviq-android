package org.norviq.core.data.auth

import org.norviq.core.network.SessionTokens

/** Runs before the tokens of a sign-out that the user chose are cleared, within a time limit. Bound `@IntoSet`. */
fun interface SessionEndStep {
    suspend fun beforeEnd(tokens: SessionTokens)
}
