package org.norviq.app

import android.content.Context
import android.net.Uri
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.app.di.DebugDataGraph
import org.norviq.app.di.DebugGraph
import org.norviq.app.di.DebugOAuthGraph
import org.norviq.core.common.AppEnvironment
import org.norviq.core.data.auth.oauth.ResumeResult
import org.norviq.core.data.onboarding.QuestionnaireSummary
import org.norviq.core.datastore.PendingOAuthFlow
import org.norviq.core.datastore.SessionState
import org.norviq.core.model.auth.OAuthProvider
import org.norviq.core.model.onboarding.OnboardingAnswersRequest
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The app as it is, on the JVM. That beta and release have a graph too is up to the compiler: Hilt fails their build
 * if something is missing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = NorviqApplication::class)
class HiltGraphTest {
    private val app: Context = RuntimeEnvironment.getApplication()
    private val graph get() = EntryPointAccessors.fromApplication<DebugGraph>(app)
    private val data get() = EntryPointAccessors.fromApplication<DebugDataGraph>(app)
    private val oauth get() = EntryPointAccessors.fromApplication<DebugOAuthGraph>(app)

    @Before
    fun awaitStart() = awaitStartOf(app)

    @Test
    fun everythingCanBeMade() {
        assertEquals(NorviqApplication::class.java, app.javaClass)
        listOf(
            graph.now(),
            graph.analytics(),
            graph.crashReporter(),
            graph.retrofit(),
            graph.derivedCalls(),
            data.authRepository(),
            data.onboardingState(),
            data.sessionStarter(),
            data.signOut(),
            oauth.coordinator(),
            oauth.accountLinking(),
            oauth.resume()
        ).forEach { assertNotNull(it) }
        assertEquals(AppEnvironment.LOCAL, graph.settings().settings.value.environment)
        assertSame("One store for all", graph.tokenStore(), graph.sessionMonitor())
        assertSame(graph.client(), graph.client())
        assertSame(graph.dispatchers(), graph.dispatchers())
    }

    /** Told is the very one that a sign-in fills, or what is of one user would outlive the session. */
    @Test
    fun theEndOfASessionIsToldToWhatIsKeptOfIt() {
        val questionnaire = data.questionnaire()
        val summary = QuestionnaireSummary("planLongTerm", 0, 0, 0, emptyList())
        questionnaire.offer(OnboardingAnswersRequest(goal = "planLongTerm"), summary)
        questionnaire.bind(ALICE)
        assertTrue(questionnaire.isFor(ALICE))

        data.sessionObservers().single().onDidInvalidate()

        assertFalse(questionnaire.isFor(ALICE))
    }

    /** The JVM has no Keystore to open the saved one with. So there may be a code, until it is removed unopened. */
    @Test
    fun theEndOfASessionRemovesTheSecurityCode() = runBlocking {
        val sealed = List(64) { 0 }
        File(app.filesDir, "security_code.bin").writeText("""{"app_security_code_hash":$sealed}""")
        withTimeout(TimeUnit.SECONDS.toMillis(10)) {
            assertTrue("There may be one", data.securityCode().isEnabled())

            data.sessionObservers().single().onDidInvalidate()

            assertFalse(data.securityCode().isEnabled())
        }
    }

    /** This phone has no screen lock. So it is the code that may be there, as above, that the app is locked for. */
    @Test
    fun theEndOfASessionOpensTheLock() = runBlocking {
        val sealed = List(64) { 0 }
        File(app.filesDir, "security_code.bin").writeText("""{"app_security_code_hash":$sealed}""")
        withTimeout(TimeUnit.SECONDS.toMillis(10)) {
            data.appLock().lockAtLaunch(hasRestoredSession = true, isEnabled = true)
        }
        assertTrue(data.appLock().isLocked.value)

        data.sessionObservers().single().onDidInvalidate()

        assertFalse(data.appLock().isLocked.value)
    }

    private fun linkFlow() = PendingOAuthFlow(
        flowId = "flow-1",
        provider = OAuthProvider.GOOGLE,
        redirectUri = "https://x/cb",
        purpose = PendingOAuthFlow.Purpose.LINK,
        startedAtEpochSec = graph.now().now().epochSecond
    )

    /** Of a process that is gone. Whoever comes next must not finish it. */
    @Test
    fun theEndOfASessionForgetsTheFlowWithAProvider() = runBlocking {
        val flow = linkFlow()
        withTimeout(TimeUnit.SECONDS.toMillis(10)) {
            oauth.pendingFlow().save(flow)
            assertEquals(flow, oauth.pendingFlow().load())

            data.sessionObservers().single().onDidInvalidate()

            while (oauth.pendingFlow().load() != null) delay(1)
        }
    }

    /**
     * That who is told of the end is also who the coordinator asks, or a link under way would go on in the next
     * session. Whatever is in the file after an end counts for nothing then, so there is no flow for the address. One
     * that is found would be `Failed`: the address has no code in it, so that nothing is sent here in any case.
     */
    @Test
    fun theEndOfASessionTakesTheFlowOfALinkFromTheCoordinator() = runBlocking {
        val address = Uri.parse("${BuildConfig.OAUTH_SCHEME}://oauth/callback?state=s")
        val coordinator = oauth.coordinator()
        withTimeout(TimeUnit.SECONDS.toMillis(10)) {
            oauth.pendingFlow().save(linkFlow())
            assertTrue("It is found", coordinator.resumePending(address) is ResumeResult.Failed)

            data.sessionObservers().single().onDidInvalidate()
            // Has its turn after the end.
            assertEquals(ResumeResult.NoPendingFlow, coordinator.resumePending(address))
            oauth.pendingFlow().save(linkFlow())

            assertEquals(ResumeResult.NoPendingFlow, coordinator.resumePending(address))
        }
    }

    /** `MainActivity` gives its screen to the one, and the way back its address to the other. */
    @Test
    fun aSignInWithAProviderHasOneBrowserAndOneWayBack() {
        assertSame(oauth.browser(), oauth.browser())
        assertSame(oauth.redirects(), oauth.redirects())
        assertEquals("org.norviq.app.debug", oauth.scheme())
        assertEquals("android-debug", oauth.appClient())
    }

    @Test
    fun beforeASignOutTheServerAndTheObserversAreTold() {
        assertEquals(
            setOf("RevokeSignIn", "SessionObservers"),
            data.sessionEndSteps().map { it.javaClass.simpleName }.toSet()
        )
    }

    /** Nobody but the application has read it here. */
    @Test
    fun theAppReadsTheSessionWhenItStarts() = runBlocking {
        val state =
            withTimeout(TimeUnit.SECONDS.toMillis(10)) {
                graph.sessionMonitor().state.first { it != SessionState.Unknown }
            }

        assertEquals(SessionState.SignedOut, state)
        assertNull(graph.tokenStore().read())
    }
}
