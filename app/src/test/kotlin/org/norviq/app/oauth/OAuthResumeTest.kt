package org.norviq.app.oauth

import android.net.Uri
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.core.common.AppEnvironment
import org.norviq.core.data.auth.AlreadySignedInException
import org.norviq.core.data.auth.AuthAnswer
import org.norviq.core.data.auth.SessionStarter
import org.norviq.core.data.auth.SignInOrigin
import org.norviq.core.data.auth.oauth.OAuthCoordinator
import org.norviq.core.data.auth.oauth.OAuthException
import org.norviq.core.data.auth.oauth.ResumeResult
import org.norviq.core.datastore.PendingOAuthFlow
import org.norviq.core.datastore.PendingOAuthFlow.Purpose
import org.norviq.core.datastore.SessionMonitor
import org.norviq.core.datastore.SessionState
import org.norviq.core.model.ApiError
import org.norviq.core.model.ApiException
import org.norviq.core.model.auth.AuthLoginOutcome
import org.norviq.core.model.auth.AuthLoginOutcomeStatus
import org.norviq.core.model.auth.AuthResponse
import org.norviq.core.model.auth.OAuthLinkResponse
import org.norviq.core.model.auth.OAuthProvider
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

private val AUTH = AuthResponse(
    token = "token",
    userId = UUID.fromString("11111111-1111-1111-1111-111111111111"),
    expiresIn = 1,
    refreshToken = "refresh",
    refreshExpiresIn = 2,
    username = "user",
    email = "user@example.com",
    dateOfBirth = null
)
private val NOTHING = ResumedSignIn.NothingToFinish
private val LINKED = OAuthLinkResponse(OAuthProvider.GOOGLE, connected = true, message = "Linked")

/** Finishes the saved flow, whatever it is for, as the real one does. */
private class FakeCoordinator : OAuthCoordinator {
    var flow: PendingOAuthFlow? = null
    var looks = 0

    /** The storage at work, which can fail. */
    var whileLooking: suspend () -> Unit = {}
    val callbacks = mutableListOf<Uri>()
    var status = AuthLoginOutcomeStatus.AUTHENTICATED
    var session: AuthResponse? = AUTH

    /** The server at work, which can fail. */
    var during: suspend () -> Unit = {}
    var failure: Throwable? = null

    override suspend fun signIn(provider: OAuthProvider, origin: SignInOrigin) = error("not used")

    override suspend fun link(provider: OAuthProvider) = error("not used")

    override suspend fun pendingPurpose(): Purpose? {
        looks++
        whileLooking()
        return flow?.purpose
    }

    override suspend fun resumePending(callback: Uri): ResumeResult {
        callbacks += callback
        val finished = flow
        flow = null
        during()
        return failure?.let { ResumeResult.Failed(it, OAuthProvider.GOOGLE) } ?: when (finished?.purpose) {
            null -> ResumeResult.NoPendingFlow

            Purpose.LINK -> ResumeResult.Linked(LINKED)

            Purpose.LOGIN -> ResumeResult.SignedIn(
                AuthAnswer(
                    AuthLoginOutcome(status, session),
                    AppEnvironment.STAGING
                ),
                if (finished.fromQuestionnaire) SignInOrigin.QUESTIONNAIRE else SignInOrigin.LOGIN,
                finished.provider
            )
        }
    }
}

private class FakeStarter(private val monitor: FakeSessionMonitor) : SessionStarter {
    val started = mutableListOf<Triple<AuthResponse, AppEnvironment, SignInOrigin>>()
    var failure: Exception? = null

    override suspend fun start(auth: AuthResponse, environment: AppEnvironment, origin: SignInOrigin) {
        failure?.let { throw it }
        started += Triple(auth, environment, origin)
        monitor.state.value = SessionState.SignedIn("new")
    }
}

private class FakeSessionMonitor : SessionMonitor {
    override val state = MutableStateFlow<SessionState>(SessionState.SignedOut)
    override val visit: StateFlow<String> = MutableStateFlow("visit")
}

/** What a process that has begun nothing itself does with an address. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class OAuthResumeTest {
    private val test = TestScope()
    private val redirects = OAuthRedirectBus(test.backgroundScope)
    private val monitor = FakeSessionMonitor()
    private val coordinator = FakeCoordinator()
    private val starter = FakeStarter(monitor)
    private val resume = OAuthResume(redirects, monitor, coordinator, starter)
    private val somebody = SessionState.SignedIn("somebody")

    private fun flowOf(purpose: Purpose, fromQuestionnaire: Boolean = false) =
        PendingOAuthFlow("flow", OAuthProvider.GOOGLE, "https://x/cb", purpose, 0, fromQuestionnaire)

    private fun warnings() = ShadowLog.getLogs().filter { it.tag == "OAuth" }.map { it.msg }

    /** Nothing was asked for, and all is there for whoever it is for. */
    private fun assertAllIsLeft(purpose: Purpose) {
        assertEquals(emptyList<Uri>(), coordinator.callbacks)
        assertEquals(purpose, coordinator.flow?.purpose)
        assertTrue(redirects.hasAddress)
        assertEquals(0, starter.started.size)
    }

    @Test
    fun aSignInIsFinishedOnce() = test.runTest {
        redirects.post(callback())
        coordinator.flow = flowOf(Purpose.LOGIN, fromQuestionnaire = true)

        assertEquals(ResumedSignIn.SignedIn, resume.resumeSignIn())
        assertEquals(NOTHING, resume.resumeSignIn())

        assertEquals(listOf(Triple(AUTH, AppEnvironment.STAGING, SignInOrigin.QUESTIONNAIRE)), starter.started)
        assertEquals(listOf(callback()), coordinator.callbacks)
        assertFalse(redirects.hasAddress)
        assertEquals(emptyList<String>(), warnings())
    }

    @Test
    fun aSignInFromTheFormIsOneFromTheForm() = test.runTest {
        redirects.post(callback())
        coordinator.flow = flowOf(Purpose.LOGIN)

        resume.resumeSignIn()

        assertEquals(SignInOrigin.LOGIN, starter.started.single().third)
    }

    /** The screen can ask twice, when it is made anew. */
    @Test
    fun ofTwoWhoAskAtOnceOneFinishes() = test.runTest {
        redirects.post(callback())
        coordinator.flow = flowOf(Purpose.LOGIN)

        val results = List(2) { async { resume.resumeSignIn() } }.awaitAll()

        assertEquals(setOf(ResumedSignIn.SignedIn, NOTHING), results.toSet())
        assertEquals(1, coordinator.callbacks.size)
        assertEquals(1, starter.started.size)
    }

    @Test
    fun aLinkIsFinishedOnce() = test.runTest {
        monitor.state.value = somebody
        redirects.post(callback())
        coordinator.flow = flowOf(Purpose.LINK)

        assertEquals(LINKED, resume.resumeLink())
        assertNull(resume.resumeLink())

        assertEquals(listOf(callback()), coordinator.callbacks)
        assertEquals(0, starter.started.size)
    }

    @Test
    fun aLinkIsLeftForTheSettings() = test.runTest {
        redirects.post(callback())
        coordinator.flow = flowOf(Purpose.LINK)

        assertEquals(NOTHING, resume.resumeSignIn())
        assertAllIsLeft(Purpose.LINK)

        monitor.state.value = somebody
        assertEquals(LINKED, resume.resumeLink())
    }

    @Test
    fun aSignInIsLeftByTheSettings() = test.runTest {
        monitor.state.value = somebody
        redirects.post(callback())
        coordinator.flow = flowOf(Purpose.LOGIN)

        assertNull(resume.resumeLink())

        assertAllIsLeft(Purpose.LOGIN)
    }

    /** One session must not take the place of another here. */
    @Test
    fun whileSomebodyIsInOrMayBeNoSignInIsFinished() = test.runTest {
        redirects.post(callback())
        coordinator.flow = flowOf(Purpose.LOGIN)

        listOf(somebody, SessionState.Unknown).forEach {
            monitor.state.value = it
            assertEquals("$it", NOTHING, resume.resumeSignIn())
            assertAllIsLeft(Purpose.LOGIN)
        }
    }

    @Test
    fun aLinkNeedsSomebody() = test.runTest {
        redirects.post(callback())
        coordinator.flow = flowOf(Purpose.LINK)

        listOf(SessionState.SignedOut, SessionState.Unknown).forEach {
            monitor.state.value = it
            assertNull(resume.resumeLink())
            assertAllIsLeft(Purpose.LINK)
        }
    }

    /** With the form, while the server was at it. */
    @Test
    fun whoSignsInMeanwhileStaysSignedIn() = test.runTest {
        redirects.post(callback())
        coordinator.flow = flowOf(Purpose.LOGIN)
        val answer = CompletableDeferred<Unit>()
        coordinator.during = { answer.await() }

        val asked = async { resume.resumeSignIn() }
        runCurrent()
        monitor.state.value = somebody
        answer.complete(Unit)

        assertEquals(NOTHING, asked.await())
        assertEquals(0, starter.started.size)
        assertEquals(listOf("Not finished after the return: somebody has signed in"), warnings())
    }

    /** After the last look that can be taken from outside. Only the starter knows, and it says so. */
    @Test
    fun whoSignsInAtTheLastMomentStaysSignedIn() = test.runTest {
        redirects.post(callback())
        coordinator.flow = flowOf(Purpose.LOGIN)
        starter.failure = AlreadySignedInException()

        assertEquals("As in the case before", NOTHING, resume.resumeSignIn())

        assertEquals(0, starter.started.size)
        assertEquals(listOf("Not finished after the return: somebody has signed in"), warnings())
    }

    @Test
    fun withoutAnAddressNothingHappens() = test.runTest {
        coordinator.flow = flowOf(Purpose.LOGIN)
        assertEquals(NOTHING, resume.resumeSignIn())
        monitor.state.value = somebody
        coordinator.flow = flowOf(Purpose.LINK)
        assertNull(resume.resumeLink())

        assertEquals(emptyList<Uri>(), coordinator.callbacks)
        assertEquals(Purpose.LINK, coordinator.flow?.purpose)
        assertEquals("That is every start of the app, and the file is encrypted", 0, coordinator.looks)
    }

    /** It has hung, say. There may be a flow, so nothing is lost, and the next who asks can still finish it. */
    @Test
    fun ifNobodyCanSayWhetherThereIsAFlowAllIsLeft() = test.runTest {
        listOf(SessionState.SignedOut to Purpose.LOGIN, somebody to Purpose.LINK).forEach { (state, purpose) ->
            monitor.state.value = state
            redirects.post(callback())
            coordinator.flow = flowOf(purpose)
            val failure = IOException("secret")
            coordinator.whileLooking = { throw failure }

            if (purpose == Purpose.LOGIN) {
                assertEquals(ResumedSignIn.Failed(failure, provider = null), resume.resumeSignIn())
            } else {
                assertNull(resume.resumeLink())
            }

            assertAllIsLeft(purpose)
        }
        assertEquals(List(2) { "Not finished after the return: java.io.IOException" }, warnings())

        coordinator.whileLooking = {}
        assertEquals(LINKED, resume.resumeLink())
    }

    @Test
    fun aCallerWhoLeavesWhileItIsLookedUpIsNoFailure() = test.runTest {
        redirects.post(callback())
        coordinator.flow = flowOf(Purpose.LOGIN)
        coordinator.whileLooking = { awaitCancellation() }

        val asked = async { resume.resumeSignIn() }
        runCurrent()
        asked.cancelAndJoin()

        assertTrue(asked.isCancelled)
        assertEquals(emptyList<String>(), warnings())
        assertAllIsLeft(Purpose.LOGIN)
    }

    /** Some other app has sent it, or it came too late. It is a secret all the same, and goes. */
    @Test
    fun anAddressWithoutAFlowGoes() = test.runTest {
        redirects.post(callback())
        assertEquals(NOTHING, resume.resumeSignIn())
        assertFalse(redirects.hasAddress)

        monitor.state.value = somebody
        redirects.post(callback())
        assertNull(resume.resumeLink())
        assertFalse(redirects.hasAddress)

        assertEquals(emptyList<Uri>(), coordinator.callbacks)
        assertEquals(emptyList<String>(), warnings())
    }

    @Test
    fun aFailureIsDroppedWithOneWarning() = test.runTest {
        redirects.post(callback())
        coordinator.flow = flowOf(Purpose.LOGIN)
        val failure = IOException("secret")
        coordinator.failure = failure

        assertEquals(ResumedSignIn.Failed(failure, OAuthProvider.GOOGLE), resume.resumeSignIn())

        assertEquals(0, starter.started.size)
        assertEquals(listOf("Not finished after the return: java.io.IOException"), warnings())

        ShadowLog.clear()
        monitor.state.value = somebody
        redirects.post(callback())
        coordinator.flow = flowOf(Purpose.LINK)
        coordinator.failure = OAuthException(OAuthException.Kind.DENIED)

        assertNull(resume.resumeLink())

        assertEquals(1, warnings().size)
    }

    /** The screen that asks has nothing to catch it with. */
    @Test
    fun whatIsThrownIsAFailureToo() = test.runTest {
        redirects.post(callback())
        coordinator.flow = flowOf(Purpose.LOGIN)
        val full = IOException("secret")
        starter.failure = full
        assertEquals(ResumedSignIn.Failed(full, OAuthProvider.GOOGLE), resume.resumeSignIn())

        redirects.post(callback())
        coordinator.flow = flowOf(Purpose.LOGIN)
        val broken = IllegalStateException("secret")
        coordinator.during = { throw broken }
        assertEquals(ResumedSignIn.Failed(broken, provider = null), resume.resumeSignIn())

        assertEquals(0, starter.started.size)
        assertEquals(
            listOf("java.io.IOException", "java.lang.IllegalStateException")
                .map { "Not finished after the return: $it" },
            warnings()
        )
    }

    /** No provider asks for a code of ours, but the answer has a place for it. */
    @Test
    fun anAnswerThatIsNoSessionStartsNone() = test.runTest {
        listOf(AuthLoginOutcomeStatus.MFA_REQUIRED to AUTH, AuthLoginOutcomeStatus.AUTHENTICATED to null)
            .forEach { (status, session) ->
                redirects.post(callback())
                coordinator.flow = flowOf(Purpose.LOGIN)
                coordinator.status = status
                coordinator.session = session

                val failed = resume.resumeSignIn() as ResumedSignIn.Failed

                assertTrue("$failed", (failed.error as? ApiException)?.error is ApiError.Decoding)
                assertEquals(OAuthProvider.GOOGLE, failed.provider)
            }

        assertEquals(0, starter.started.size)
        assertEquals(List(2) { "Not finished after the return: the server wants more" }, warnings())
    }

    @Test
    fun aCallerWhoIsGoneIsNoFailure() = test.runTest {
        redirects.post(callback())
        coordinator.flow = flowOf(Purpose.LOGIN)
        coordinator.during = { awaitCancellation() }

        val asked = async { resume.resumeSignIn() }
        runCurrent()
        asked.cancelAndJoin()

        assertTrue(asked.isCancelled)
        assertEquals(emptyList<String>(), warnings())
        assertEquals(0, starter.started.size)
    }
}
