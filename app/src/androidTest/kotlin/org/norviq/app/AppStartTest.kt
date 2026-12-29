package org.norviq.app

import android.os.Looper
import android.security.NetworkSecurityPolicy
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppLanguage
import org.norviq.core.network.SessionTokens

/** What only a phone can show: the main thread, the Keystore, and the app as it starts. */
@OptIn(ExperimentalTestApi::class)
class AppStartTest {
    @get:Rule
    val compose = createEmptyComposeRule()
    private val session = SessionTokens("access-1", "refresh-1", null, "session-1", AppEnvironment.LOCAL)

    @Before
    fun startSignedOutInEnglish() = runBlocking {
        graph.tokenStore().clear()
        graph.settings().setLanguage(AppLanguage.ENGLISH)
    }

    @After
    fun signOut() = runBlocking { graph.tokenStore().clear() }

    /** Without kotlinx-coroutines-android the first use of it throws. */
    @Test
    fun theMainDispatcherIsTheMainThread() = runBlocking {
        val looper = withContext(graph.dispatchers().main) { Looper.myLooper() }

        assertSame(Looper.getMainLooper(), looper)
    }

    @Test
    fun aSessionGoesThroughTheRealStoreAndTheScreenFollows() {
        launchApp().use {
            compose.waitUntilExactlyOneExists(hasText("Signed out"), WAIT_MILLIS)

            runBlocking { graph.tokenStore().write(session) }
            compose.waitUntilExactlyOneExists(hasText("Coming in a later build"), WAIT_MILLIS)
            assertEquals(session, runBlocking { graph.tokenStore().read() })
            val saved = File(app.filesDir, "session/session.bin")
            assertTrue("${saved.length()} bytes", saved.length() > 0)
            assertFalse("access-1" in saved.readBytes().toString(Charsets.ISO_8859_1))

            runBlocking { graph.tokenStore().clear() }
            compose.waitUntilExactlyOneExists(hasText("Signed out"), WAIT_MILLIS)
            assertNull(runBlocking { graph.tokenStore().read() })
            assertEquals(0, saved.length())
        }
    }

    @Test
    fun theLockupShowsUnlessTheTestSkipsIt() {
        launchApp(skipSplash = false).use {
            compose.waitUntilExactlyOneExists(hasContentDescription("Norviq"), WAIT_MILLIS)
            compose.onNodeWithText("Signed out").assertDoesNotExist()
            compose.waitUntilExactlyOneExists(hasText("Signed out"), WAIT_MILLIS)
        }
    }

    @Test
    fun onlyTheDevelopmentMachineIsReachedWithoutTls() {
        val policy = NetworkSecurityPolicy.getInstance()

        assertTrue(policy.isCleartextTrafficPermitted("10.0.2.2"))
        val thePhoneItself = listOf("localhost", "ip6-localhost", "127.0.0.1", "::1")
        (thePhoneItself + listOf("10.0.2.3", "sub.10.0.2.2", "api.norviq.org")).forEach {
            assertFalse(it, policy.isCleartextTrafficPermitted(it))
        }
    }
}
