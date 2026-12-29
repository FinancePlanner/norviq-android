package org.norviq.app.start

import java.util.Base64
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.norviq.app.FakeSession
import org.norviq.app.FakeSettings
import org.norviq.core.common.AppEnvironment
import org.norviq.core.network.userId

class MadeUpSignInTest {
    private val session = FakeSession()
    private val settings = FakeSettings()

    private suspend fun signIn() = MadeUpSignIn(session, settings).run {
        signIn()
        checkNotNull(session.read())
    }

    @Test
    fun everySessionAndItsUserAreNew() = runTest {
        val first = signIn()
        val second = signIn()

        assertNotNull(first.userId)
        assertNotEquals(first.userId, second.userId)
        assertNotEquals(first.sessionId, second.sessionId)
    }

    @Test
    fun itBelongsToTheEnvironmentInUse() = runTest {
        settings.setEnvironment(AppEnvironment.STAGING)

        assertEquals(AppEnvironment.STAGING, signIn().environment)
    }

    @Test
    fun itCannotBeTakenForARealOne() = runTest {
        val tokens = signIn()
        val (header, payload, signature) =
            tokens.accessToken.split('.').map { Base64.getUrlDecoder().decode(it).decodeToString() }

        assertEquals("""{"alg":"none"}""", header)
        assertEquals("""{"userId":"${tokens.userId}","madeUp":true}""", payload)
        assertEquals("not signed", signature)
        assertEquals("made-up-refresh-token", tokens.refreshToken)
    }
}
