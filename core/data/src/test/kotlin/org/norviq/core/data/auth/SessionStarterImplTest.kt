package org.norviq.core.data.auth

import java.io.IOException
import java.security.SecureRandom
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.norviq.core.analytics.Analytics
import org.norviq.core.common.AppEnvironment.STAGING
import org.norviq.core.data.auth.SignInOrigin.LOGIN
import org.norviq.core.data.auth.SignInOrigin.QUESTIONNAIRE
import org.norviq.core.data.onboarding.OnboardingAnswersUploader
import org.norviq.core.data.onboarding.OnboardingApi
import org.norviq.core.data.onboarding.OnboardingStateRepositoryImpl
import org.norviq.core.data.onboarding.QuestionnaireHandover
import org.norviq.core.data.onboarding.QuestionnaireHandoverImpl
import org.norviq.core.data.onboarding.QuestionnaireSummary
import org.norviq.core.data.security.FakeValueStore
import org.norviq.core.data.security.SecurityCodeManagerImpl
import org.norviq.core.datastore.OnboardingFlagsStore
import org.norviq.core.datastore.SessionMonitor
import org.norviq.core.datastore.SessionState
import org.norviq.core.model.auth.AuthResponse
import org.norviq.core.model.onboarding.OnboardingAnswersDto
import org.norviq.core.model.onboarding.OnboardingAnswersRequest
import org.norviq.core.model.onboarding.OnboardingPatchRequest
import org.norviq.core.model.onboarding.OnboardingStateDto
import org.norviq.core.network.SessionTokens
import org.norviq.core.network.TokenStore

private const val ALICE = "0F8FAD5B-D9CB-469F-A165-70867728950E"
private const val BOB = "7C9E6679-7425-40DE-944B-E07FC1F90AE7"
private const val EMAIL = "user@example.com"
private const val NOW = 1_800_000_000L
private const val CODE = "123456"
private const val CODE_OF_BOB = "654321"

private val ANSWERS = OnboardingAnswersRequest(goal = "planLongTerm")
private val SUMMARY = QuestionnaireSummary("planLongTerm", 1, 2, 3, listOf("VTI"))
private val STATE = OnboardingStateDto(funnelStep = "paywall")

private fun answerFor(userId: String) = AuthResponse(
    token = " token-123 ",
    userId = UUID.fromString(userId),
    expiresIn = 3_600,
    refreshToken = " refresh-123 ",
    refreshExpiresIn = 2_592_000,
    username = " valid_user ",
    email = EMAIL
)

/** Tells of a session as the real store does: once it is saved, and before [write] returns. */
private class FakeStore(private val steps: MutableList<String>) :
    TokenStore,
    SessionMonitor {
    override val generation = 0L
    override val state = MutableStateFlow<SessionState>(SessionState.SignedOut)
    override val visit: StateFlow<String> = MutableStateFlow("visit")
    val written = mutableListOf<SessionTokens>()
    var failure: Exception? = null
    var readFailure: Exception? = null

    /** The session that is there now. */
    private var session: SessionTokens? = null

    /** Before anything is saved. */
    var duringWrite: suspend () -> Unit = {}

    override suspend fun write(tokens: SessionTokens) {
        steps += "write"
        duringWrite()
        failure?.let { throw it }
        written += tokens
        session = tokens
        state.value = SessionState.SignedIn(tokens.sessionId)
    }

    override suspend fun read(): SessionTokens? {
        readFailure?.let { throw it }
        return session
    }

    /** The session ends, by a sign-out or by the server. */
    fun end() {
        session = null
        state.value = SessionState.SignedOut
    }

    override suspend fun clear() = error("not used")

    override suspend fun replace(expectedRefreshToken: String, tokens: SessionTokens) = error("not used")

    override suspend fun clearIf(expectedRefreshToken: String) = error("not used")
}

private class FakeFlags(private val steps: MutableList<String>) : OnboardingFlagsStore {
    private val required = mutableSetOf<String>()
    private val signups = mutableSetOf<String>()

    /** The disk is full. */
    var failure: Exception? = null
    var duringChange: suspend () -> Unit = {}

    override suspend fun requiresQuestionnaire(userId: String) = userId in required

    override suspend fun markQuestionnaireRequired(userId: String) {
        steps += "required $userId"
        duringChange()
        failure?.let { throw it }
        required += userId
    }

    override suspend fun markPendingSignup(email: String) {
        signups += email.lowercase()
    }

    override suspend fun hasPendingSignup(email: String) = email.lowercase() in signups

    override suspend fun clearPendingSignup(email: String) {
        failure?.let { throw it }
        signups -= email.lowercase()
    }

    override suspend fun hasCompletedInitialImport(userId: String) = error("not used")

    override suspend fun markInitialImportCompleted(userId: String) = error("not used")

    override suspend fun hasCompletedQuestionnaire(userId: String) = error("not used")

    override suspend fun markQuestionnaireCompleted(userId: String) = error("not used")

    override suspend fun clearInitialImport() = error("not used")
}

/** The real one, which also writes down what a sign-in does with it. */
private class RecordedHandover(private val real: QuestionnaireHandoverImpl, private val steps: MutableList<String>) :
    QuestionnaireHandover by real {
    var failure: Exception? = null

    override fun bind(userId: String): OnboardingAnswersRequest? {
        failure?.let { throw it }
        steps += "bind $userId"
        return real.bind(userId)
    }

    override fun clear() {
        steps += "clear"
        real.clear()
    }
}

/** An upload goes on until the end of the session calls it off. */
private class FakeUploader(private val steps: MutableList<String>) :
    OnboardingAnswersUploader,
    SessionLifecycleObserver {
    var running: Pair<OnboardingAnswersRequest, String>? = null

    override fun submit(request: OnboardingAnswersRequest, userId: String) {
        steps += "submit $userId"
        running = request to userId
    }

    override fun onDidInvalidate() {
        running = null
    }
}

private class FakeAnalytics(private val steps: MutableList<String>) : Analytics {
    override fun start() = error("not used")

    override fun track(event: String, properties: Map<String, Any?>) {
        steps += if (properties.isEmpty()) event else "$event with properties"
    }

    override fun identify(userId: String) = error("That is up to the app")

    override fun reset(onForgotten: () -> Unit) = error("That is up to the app")
}

private object Server : OnboardingApi {
    override suspend fun state() = STATE

    override suspend fun patch(request: OnboardingPatchRequest) = STATE

    override suspend fun saveAnswers(request: OnboardingAnswersRequest) = OnboardingAnswersDto()
}

@OptIn(ExperimentalCoroutinesApi::class)
class SessionStarterImplTest {
    /** What happened, in order. */
    private val steps = mutableListOf<String>()
    private val log = mutableListOf<String>()
    private val store = FakeStore(steps)
    private val flags = FakeFlags(steps)
    private val realHandover = QuestionnaireHandoverImpl()
    private val handover = RecordedHandover(realHandover, steps)
    private val uploader = FakeUploader(steps)
    private val onboarding = OnboardingStateRepositoryImpl(Server)
    private val values = FakeValueStore()

    /** Its work goes on only when the test says so, however late that is. */
    private val background = TestScope()
    private val securityCode = SecurityCodeManagerImpl(values, SecureRandom(), background, log::add)
    private val observers = DataObservers(store, setOf(onboarding, realHandover, uploader, securityCode), log::add)
    private val starter = SessionStarterImpl(
        store,
        SignInQuestionnaire(flags, handover, uploader, log::add),
        observers,
        securityCode,
        FakeAnalytics(steps)
    ) { Instant.ofEpochSecond(NOW) }

    private suspend fun signIn(userId: String = ALICE, origin: SignInOrigin = LOGIN) =
        starter.start(answerFor(userId), STAGING, origin)

    private suspend fun failureOfSignIn(origin: SignInOrigin, userId: String = ALICE) =
        checkNotNull(runCatching { signIn(userId, origin) }.exceptionOrNull()) { "It has worked" }

    @Test
    fun theSessionIsSavedAsTheServerGaveIt() = runTest {
        signIn()

        val saved = store.written.single()
        assertEquals("token-123", saved.accessToken)
        assertEquals("refresh-123", saved.refreshToken)
        assertEquals(Instant.ofEpochSecond(NOW + 3_600), saved.accessExpiresAt)
        assertEquals(STAGING, saved.environment)
        assertEquals("valid_user", saved.username)
        assertEquals(saved.sessionId, UUID.fromString(saved.sessionId).toString())
    }

    @Test
    fun everySignInIsASessionOfItsOwn() = runTest {
        repeat(2) {
            signIn()
            store.end()
        }

        assertNotEquals(store.written[0].sessionId, store.written[1].sessionId)
    }

    @Test
    fun aSignInOnTheLoginScreenTakesNoAnswersAlong() = runTest {
        handover.offer(ANSWERS, SUMMARY)

        signIn()

        assertEquals(listOf("clear", "write", "user_logged_in"), steps)
        assertNull(handover.bind(ALICE))
        assertFalse(flags.requiresQuestionnaire(ALICE))
    }

    @Test
    fun aSignInFromTheQuestionnaireSendsItsAnswers() = runTest {
        handover.offer(ANSWERS, SUMMARY)

        signIn(origin = QUESTIONNAIRE)

        assertEquals(
            listOf("required $ALICE", "bind $ALICE", "write", "user_logged_in", "submit $ALICE"),
            steps
        )
        assertEquals(ANSWERS to ALICE, uploader.running)
        assertEquals(SUMMARY, handover.take(ALICE))
    }

    @Test
    fun withoutAnswersNothingIsSent() = runTest {
        signIn(origin = QUESTIONNAIRE)

        assertEquals(listOf("required $ALICE", "bind $ALICE", "write", "user_logged_in"), steps)
    }

    @Test
    fun whoSignedUpBeforeOwesTheQuestionnaire() = runTest {
        flags.markPendingSignup("User@Example.com")

        signIn()

        assertTrue(flags.requiresQuestionnaire(ALICE))
        assertFalse(flags.hasPendingSignup(EMAIL))
    }

    /** The answers are the user's work of some minutes. The second attempt still has them. */
    @Test
    fun aSessionThatCannotBeSavedIsAFailureThatCanBeTriedAgain() = runTest {
        handover.offer(ANSWERS, SUMMARY)
        store.failure = IOException("disk full")

        val failure = failureOfSignIn(QUESTIONNAIRE)

        assertTrue("$failure", failure is IOException && failure.message == "disk full")
        assertEquals("write", steps.last())
        assertNull(uploader.running)
        assertFalse("Nobody is in", handover.isFor(ALICE))

        store.failure = null
        signIn(BOB, QUESTIONNAIRE)
        assertEquals(ANSWERS to BOB, uploader.running)
        assertEquals(SUMMARY, handover.take(BOB))
    }

    /** The word is held until the sign-in has failed, and passed on then. The answers must be safe by that time. */
    @Test
    fun aLateWordThatAliceIsOutDoesNotCostBobHisSecondAttempt() = runTest {
        signIn(ALICE)
        store.end()
        handover.offer(ANSWERS, SUMMARY)
        store.duringWrite = { observers.onDidInvalidate() }
        store.failure = IOException("disk full")

        failureOfSignIn(QUESTIONNAIRE, BOB)
        assertFalse("Nobody is in", handover.isFor(BOB))

        store.duringWrite = {}
        store.failure = null
        signIn(BOB, QUESTIONNAIRE)
        assertEquals(ANSWERS to BOB, uploader.running)
        assertEquals(SUMMARY, handover.take(BOB))
    }

    @Test
    fun afterAnyFailureTheEndOfASessionIsStillHeard() = runTest {
        signIn()
        store.end()
        handover.failure = IllegalStateException("broken")
        failureOfSignIn(QUESTIONNAIRE)
        onboarding.refresh()

        observers.onDidInvalidate()

        assertNull(onboarding.state.value)
    }

    @Test
    fun aScreenThatGoesWhileTheSessionIsSavedCutsNothingOff() = runTest {
        handover.offer(ANSWERS, SUMMARY)
        val saving = CompletableDeferred<Unit>()
        store.duringWrite = saving::await
        val screen = CoroutineScope(coroutineContext + Job())
        screen.launch { signIn(origin = QUESTIONNAIRE) }
        runCurrent()

        screen.cancel()
        runCurrent()
        assertEquals("write", steps.last())
        saving.complete(Unit)
        runCurrent()

        assertEquals(1, store.written.size)
        assertEquals(listOf("write", "user_logged_in", "submit $ALICE"), steps.takeLast(3))
        assertEquals(ANSWERS to ALICE, uploader.running)
    }

    @Test
    fun aScreenThatGoesBeforeThatSignsNobodyIn() = runTest {
        handover.offer(ANSWERS, SUMMARY)
        val noting = CompletableDeferred<Unit>()
        flags.duringChange = noting::await
        val screen = CoroutineScope(coroutineContext + Job())
        screen.launch { signIn(origin = QUESTIONNAIRE) }
        runCurrent()

        screen.cancel()
        noting.complete(Unit)
        runCurrent()

        assertEquals(listOf("required $ALICE"), steps)
        assertEquals("Still there for the next one", ANSWERS, handover.bind(BOB))
    }

    /** It costs a screen of the onboarding at the worst. */
    @Test
    fun flagsThatCannotBeSavedDoNotStopASignIn() = runTest {
        flags.markPendingSignup(EMAIL)
        flags.failure = IOException("no space for $EMAIL")
        handover.offer(ANSWERS, SUMMARY)

        signIn(origin = QUESTIONNAIRE)

        assertEquals(1, store.written.size)
        assertEquals(ANSWERS to ALICE, uploader.running)
        assertTrue("The next sign-in tries again", flags.hasPendingSignup(EMAIL))
        assertEquals(List(2) { "Questionnaire not noted: java.io.IOException" }, log)
    }

    /** The form, and a provider's answer that comes back meanwhile. */
    @Test
    fun ofTwoSignInsAtOnceTheSecondIsRefused() = runTest {
        handover.offer(ANSWERS, SUMMARY)
        val saving = CompletableDeferred<Unit>()
        store.duringWrite = saving::await
        val first = async { signIn(ALICE, QUESTIONNAIRE) }
        val second = async { runCatching { signIn(BOB) }.exceptionOrNull() }
        runCurrent()
        assertFalse("It waits until it is known whether the first is in", second.isCompleted)
        saving.complete(Unit)
        first.await()

        assertTrue("${second.await()}", second.await() is AlreadySignedInException)
        assertEquals(
            listOf("required $ALICE", "bind $ALICE", "write", "user_logged_in", "submit $ALICE"),
            steps
        )
        assertEquals("One session", store.written.single(), store.read())
        assertEquals(ANSWERS to ALICE, uploader.running)
        assertEquals(SUMMARY, handover.take(ALICE))
    }

    /** Whoever it is, and wherever they sign in. Nothing of the session that is there may change. */
    @Test
    fun aSignInWhileSomebodyIsInChangesNothing() = runTest {
        handover.offer(ANSWERS, SUMMARY)
        signIn(ALICE, QUESTIONNAIRE)
        securityCode.setCode(CODE)
        onboarding.refresh()
        flags.markPendingSignup(EMAIL)
        steps.clear()

        listOf(BOB to LOGIN, BOB to QUESTIONNAIRE, ALICE to LOGIN, ALICE to QUESTIONNAIRE).forEach { (user, origin) ->
            val failure = failureOfSignIn(origin, user)

            assertTrue("$user, $origin: $failure", failure is AlreadySignedInException)
            assertFalse("A caller can tell it from a store that fails", failure is IOException)
        }
        background.runCurrent()

        assertEquals("No note, no observer, no write and no event", emptyList<String>(), steps)
        assertEquals(store.written.single(), store.read())
        assertEquals(ANSWERS to ALICE, uploader.running)
        assertEquals(STATE, onboarding.state.value)
        assertTrue(securityCode.verify(CODE))
        assertTrue(flags.hasPendingSignup(EMAIL))
        assertFalse(flags.requiresQuestionnaire(BOB))
        assertEquals(SUMMARY, handover.take(ALICE))
    }

    @Test
    fun aRefusedSignInDropsNoOffer() = runTest {
        signIn(ALICE)
        handover.offer(ANSWERS, SUMMARY)

        failureOfSignIn(LOGIN, BOB)

        store.end()
        signIn(BOB, QUESTIONNAIRE)
        assertEquals(ANSWERS to BOB, uploader.running)
    }

    /** To the observers a refused sign-in has not begun, so they are not left waiting for its end. */
    @Test
    fun afterARefusedSignInTheEndOfTheSessionIsStillHeard() = runTest {
        signIn(ALICE)
        onboarding.refresh()
        failureOfSignIn(LOGIN, BOB)

        observers.onDidInvalidate()
        assertEquals("Alice is in", STATE, onboarding.state.value)
        store.end()
        observers.onDidInvalidate()

        assertNull(onboarding.state.value)
    }

    @Test
    fun afterASignOutTheNextOneCanSignIn() = runTest {
        signIn(ALICE)
        failureOfSignIn(LOGIN, BOB)
        store.end()

        signIn(BOB)

        assertEquals(2, store.written.size)
        assertEquals(store.written.last(), store.read())
    }

    /** Then nobody knows whether somebody is in. */
    @Test
    fun ifTheStoreCannotBeReadNothingIsWritten() = runTest {
        handover.offer(ANSWERS, SUMMARY)
        securityCode.setCode(CODE)
        onboarding.refresh()
        store.readFailure = IOException("no answer")

        val failure = failureOfSignIn(QUESTIONNAIRE)

        assertSame("As the store threw it", store.readFailure, failure)
        assertEquals(emptyList<String>(), steps)
        assertEquals(STATE, onboarding.state.value)
        assertTrue(securityCode.verify(CODE))

        store.readFailure = null
        signIn(origin = QUESTIONNAIRE)
        assertEquals("The offer is still there", ANSWERS to ALICE, uploader.running)
    }

    /** Alice was in and has left. The app has not said so yet. */
    private fun TestScope.signInOfBobAfterAlice() = launch {
        signIn(ALICE, QUESTIONNAIRE)
        onboarding.refresh()
        store.end()
        handover.offer(ANSWERS, SUMMARY)
        signIn(BOB, QUESTIONNAIRE)
    }

    @Test
    fun aLateWordThatAliceIsOutTakesNothingFromBob() = runTest {
        signInOfBobAfterAlice()
        runCurrent()
        assertNull("What was known of Alice", onboarding.state.value)
        onboarding.refresh()

        observers.onDidInvalidate()

        assertEquals(ANSWERS to BOB, uploader.running)
        assertEquals(STATE, onboarding.state.value)
        assertEquals(SUMMARY, handover.take(BOB))
    }

    @Test
    fun aWordThatAliceIsOutInTheMiddleOfItTakesNothingFromBob() = runTest {
        signIn(ALICE)
        store.end()
        handover.offer(ANSWERS, SUMMARY)
        store.duringWrite = { observers.onDidInvalidate() }

        signIn(BOB, QUESTIONNAIRE)

        assertEquals(ANSWERS to BOB, uploader.running)
        assertTrue(handover.isFor(BOB))
    }

    @Test
    fun theEndOfBobIsHeardAgain() = runTest {
        signInOfBobAfterAlice()
        runCurrent()
        onboarding.refresh()
        store.end()

        observers.onDidInvalidate()

        assertNull(uploader.running)
        assertNull(onboarding.state.value)
        assertFalse(handover.isFor(BOB))
    }

    /** The process has ended before the code was removed, or the phone takes its time for that. */
    @Test
    fun theSessionIsSavedOnlyWhenTheCodeOfTheOneBeforeIsGone() = runTest {
        securityCode.setCode(CODE)
        val removing = CompletableDeferred<Unit>()
        values.during = { if (it == "remove") removing.await() }
        launch { signIn() }
        runCurrent()
        assertEquals("Not yet", emptyList<String>(), steps)

        removing.complete(Unit)
        background.runCurrent()
        runCurrent()

        assertEquals(1, store.written.size)
        assertEquals(emptyMap<String, String>(), values.saved)
    }

    /** Once by the observers, and once by the sign-in itself. */
    @Test
    fun aCodeThatCannotBeRemovedDoesNotStopASignIn() = runTest {
        securityCode.setCode(CODE)
        values.during = { throw IOException("disk full") }

        signIn()

        assertEquals(1, store.written.size)
        assertEquals(List(2) { "Security code not removed: java.io.IOException" }, log)
    }

    @Test
    fun theEndOfAliceTakesNoCodeOfBob() = runTest {
        signIn(ALICE)
        securityCode.setCode(CODE)
        store.end()
        observers.onDidInvalidate()

        signIn(BOB)
        securityCode.setCode(CODE_OF_BOB)
        observers.onDidInvalidate()
        background.runCurrent()

        assertTrue("There is one", securityCode.isEnabled())
        assertTrue(securityCode.verify(CODE_OF_BOB))
    }
}
