package org.norviq.core.data.onboarding

import java.io.IOException
import java.util.Base64
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.norviq.core.common.AppEnvironment.STAGING
import org.norviq.core.data.atOnce
import org.norviq.core.data.onboarding.OnboardingAnswersUploaderImpl.Outcome
import org.norviq.core.model.ApiError
import org.norviq.core.model.ApiException
import org.norviq.core.model.onboarding.OnboardingAnswersDto
import org.norviq.core.model.onboarding.OnboardingAnswersRequest
import org.norviq.core.model.onboarding.OnboardingFunnelStep
import org.norviq.core.model.onboarding.OnboardingPatchRequest
import org.norviq.core.model.onboarding.OnboardingStateDto
import org.norviq.core.model.parseApiError
import org.norviq.core.network.SessionTokens
import org.norviq.core.network.TokenStore

/** As a sign-in gives them. */
private const val ALICE = "0F8FAD5B-D9CB-469F-A165-70867728950E"
private const val BOB = "7C9E6679-7425-40DE-944B-E07FC1F90AE7"

private val ANSWERS = OnboardingAnswersRequest(
    goal = "seeWhereMoneyGoes",
    painPoints = listOf("scattered", "forgetExpenses"),
    holdingsPreference = listOf("indexFunds", "bonds"),
    spendingPreference = listOf("dining", "travel")
)
private val OTHER_ANSWERS = OnboardingAnswersRequest(goal = "planLongTerm")
private val STORED = OnboardingAnswersDto(goal = "seeWhereMoneyGoes", painPoints = listOf("scattered"))

/** What an account had before. */
private val EXISTING = OnboardingAnswersDto(goal = "planLongTerm", holdingsPreference = listOf("bonds"))

/** What a log must not give away. */
private val PRIVATE = with(ANSWERS) { painPoints + holdingsPreference + spendingPreference + checkNotNull(goal) } +
    listOf(ALICE, ALICE.lowercase())

private val OFFLINE = ApiException(ApiError.Network("No connection"))

private fun status(code: Int, body: String? = null) = ApiException(parseApiError(code, body))

/** A session as the server makes it, with or without a user in its token. */
private fun sessionOf(userId: String?): SessionTokens {
    val payload = if (userId == null) "{}" else """{"userId":"$userId"}"""
    val token = "h.${Base64.getUrlEncoder().withoutPadding().encodeToString(payload.encodeToByteArray())}.s"
    return SessionTokens(token, "refresh", null, "session", STAGING)
}

private class FakeStore(var saved: SessionTokens?) : TokenStore {
    /** Runs in the middle of every read. */
    var duringRead: suspend () -> Unit = {}
    override val generation = 0L

    override suspend fun read(): SessionTokens? {
        duringRead()
        return saved
    }

    override suspend fun write(tokens: SessionTokens) {
        saved = tokens
    }

    override suspend fun clear() {
        saved = null
    }

    override suspend fun replace(expectedRefreshToken: String, tokens: SessionTokens) = error("not used")

    override suspend fun clearIf(expectedRefreshToken: String) = error("not used")
}

private class FakeRepository(private val now: () -> Long) : OnboardingStateRepository {
    /** What the server says to each request, in this order. The last one stays. */
    var answers: List<suspend () -> OnboardingAnswersDto> = listOf({ STORED })
    var refreshFailure: Exception? = null
    val sent = mutableListOf<OnboardingAnswersRequest>()

    /** In milliseconds since the test began. */
    val sentAt = mutableListOf<Long>()

    /** Every call by its name. */
    val calls = mutableListOf<String>()

    override val state: StateFlow<OnboardingStateDto?> = MutableStateFlow(null)

    override suspend fun saveAnswers(request: OnboardingAnswersRequest): OnboardingAnswersDto {
        calls += "saveAnswers"
        sent += request
        sentAt += now()
        return answers[minOf(sent.size, answers.size) - 1]()
    }

    override suspend fun refresh(): OnboardingStateDto? {
        calls += "refresh"
        refreshFailure?.let { throw it }
        return null
    }

    override suspend fun patch(request: OnboardingPatchRequest) = error("not used")

    override suspend fun recordFunnelStep(step: OnboardingFunnelStep) = error("not used")

    override suspend fun completeFunnel() = error("not used")

    override fun reset() = error("not used")
}

/** The names of the iOS tests are kept where there is one. */
@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingAnswersUploaderImplTest {
    @get:Rule
    internal val server = OnboardingServer()

    /** What nobody caught, which would end the app. */
    private val uncaught = mutableListOf<Throwable>()

    /** An uploader in the time of [test], with [ALICE] signed in. */
    private inner class Setup(private val test: TestScope, session: SessionTokens? = sessionOf(ALICE)) {
        val store = FakeStore(session)
        val repository = FakeRepository { test.currentTime }
        val logged = mutableListOf<String>()

        /** Like the real one, but for the handler. */
        val scope = CoroutineScope(
            SupervisorJob() +
                StandardTestDispatcher(test.testScheduler) +
                CoroutineExceptionHandler { _, e -> uncaught += e }
        )
        val uploader = OnboardingAnswersUploaderImpl(repository, store, scope) { logged += it }

        fun answer(vararg answers: Any) {
            repository.answers = answers.map { answer ->
                suspend { if (answer is Exception) throw answer else answer as OnboardingAnswersDto }
            }
        }

        fun submit(request: OnboardingAnswersRequest = ANSWERS) {
            uploader.submit(request, ALICE)
            test.runCurrent()
        }

        /** With the two waits of the iOS tests. */
        suspend fun upload(request: OnboardingAnswersRequest = ANSWERS): Outcome =
            uploader.upload(request, ALICE, listOf(2.seconds, 8.seconds))

        /** Longer than all the waits together. */
        fun letAMinutePass() {
            test.advanceTimeBy(60.seconds)
            test.runCurrent()
        }
    }

    @After
    fun nothingEndsTheApp() = assertEquals(emptyList<Throwable>(), uncaught)

    @Test
    fun uploadsAfterSignup() = runTest {
        val setup = Setup(this)

        setup.submit()
        setup.letAMinutePass()

        assertEquals(listOf(ANSWERS), setup.repository.sent)
        assertEquals(listOf("saveAnswers", "refresh"), setup.repository.calls)
        assertEquals(emptyList<String>(), setup.logged)
        assertEquals(Outcome.Stored(STORED), Setup(this).upload())
    }

    @Test
    fun submitDoesNotBlock() = runTest {
        val setup = Setup(this)
        val answer = CompletableDeferred<OnboardingAnswersDto>()
        setup.repository.answers = listOf({ answer.await() })

        setup.uploader.submit(ANSWERS, ALICE)
        assertEquals("It has returned, and nothing has run", emptyList<String>(), setup.repository.calls)

        runCurrent()
        assertEquals(listOf("saveAnswers"), setup.repository.calls)

        answer.complete(STORED)
        runCurrent()
        assertEquals(listOf("saveAnswers", "refresh"), setup.repository.calls)
    }

    /** A sign-in to an account that has answers: they stay, and are what comes back, whatever the request says. */
    @Test
    fun neverSendsReplace() = runTest {
        val setup = Setup(this)
        setup.answer(EXISTING)

        assertEquals(Outcome.Stored(EXISTING), setup.upload(ANSWERS.copy(replace = true)))

        assertEquals(listOf(ANSWERS), setup.repository.sent)
        assertEquals(listOf("saveAnswers", "refresh"), setup.repository.calls)
    }

    /** With the app's own repository and HTTP client, for only they know the one from the other. */
    @Test
    fun aFirstWriteAndOneThatChangedNothingAreBothStored() {
        listOf(201, 200).forEach { status ->
            server.answer(status, """{"goal":"seeWhereMoneyGoes","painPoints":["scattered"]}""")
            server.answer(200, """{"guidedStartOrder":["set_budget","add_holding","set_goal"]}""")

            val outcome = server.run {
                OnboardingAnswersUploaderImpl(server.repository, FakeStore(sessionOf(ALICE)), this) {}
                    .upload(ANSWERS, ALICE, emptyList())
            }

            assertEquals("$status", Outcome.Stored(STORED), outcome)
            assertEquals("PUT", server.request().method)
            assertEquals("GET", server.request().method)
            assertEquals("set_budget", server.repository.state.value?.guidedStartOrder?.first())
            server.repository.reset()
        }
    }

    @Test
    fun retriesTransportFailures() = runTest {
        val setup = Setup(this)
        setup.answer(OFFLINE, status(503), STORED)

        assertEquals(Outcome.Stored(STORED), setup.upload())

        assertEquals("After 2 s, and 8 s more", listOf(0L, 2_000L, 10_000L), setup.repository.sentAt)
        assertEquals(1, setup.repository.calls.count { it == "refresh" })
        assertEquals("It has worked in the end", emptyList<String>(), setup.logged)
    }

    @Test
    fun givesUp() = runTest {
        val setup = Setup(this)
        setup.answer(OFFLINE)

        assertEquals(Outcome.GaveUp, setup.upload())

        assertEquals(List(3) { "saveAnswers" }, setup.repository.calls)
        assertEquals(listOf("Answers not uploaded: No connection"), setup.logged)
    }

    @Test
    fun doesNotRetryRejections() = runTest {
        val upgrade = status(402, """{"error":"Pro only","code":"upgrade_required"}""")
        val consent = status(403, """{"error":true,"reason":"AI_CONSENT_REQUIRED"}""")
        (listOf(400, 401, 403, 404).map { status(it) } + upgrade + consent).forEach { failure ->
            val setup = Setup(this)
            setup.answer(failure)

            assertEquals("${failure.error}", Outcome.Rejected, setup.upload())

            assertEquals("${failure.error}", listOf("saveAnswers"), setup.repository.calls)
            assertEquals("${failure.error}", 1, setup.logged.size)
        }
    }

    @Test
    fun skipsEmptyAnswers() = runTest {
        val setup = Setup(this)

        val outcome = setup.uploader.upload(OnboardingAnswersRequest(), ALICE)

        assertEquals(Outcome.NothingToSend, outcome)
        assertEquals(emptyList<String>(), setup.repository.calls)
    }

    @Test
    fun aServerThatIsBusyIsAskedAgain() = runTest {
        // The last is a call that OkHttp has cut off by itself.
        (listOf(408, 429, 500, 502, 504, 599).map { status(it) } + IOException("Canceled")).forEach { failure ->
            val setup = Setup(this)
            setup.answer(failure, STORED)

            assertEquals("$failure", Outcome.Stored(STORED), setup.upload())

            assertEquals("$failure", 2, setup.repository.sent.size)
        }
    }

    /** They are stored by then. */
    @Test
    fun anAnswerThatCannotBeReadIsNotAskedForAgain() = runTest {
        val setup = Setup(this)
        setup.answer(ApiException(ApiError.Decoding("Unreadable reply")))

        assertEquals(Outcome.GaveUp, setup.upload())

        assertEquals(listOf("saveAnswers"), setup.repository.calls)
    }

    @Test
    fun itTriesFourTimesInAll() = runTest {
        val setup = Setup(this)
        setup.answer(OFFLINE)

        setup.submit()
        setup.letAMinutePass()
        setup.letAMinutePass()

        assertEquals("Waits of 2 s, 8 s and 30 s", listOf(0L, 2_000L, 10_000L, 40_000L), setup.repository.sentAt)
        assertEquals(listOf("Answers not uploaded: No connection"), setup.logged)
    }

    @Test
    fun aNewerSubmitEndsTheWaitOfTheFirst() = runTest {
        val setup = Setup(this)
        setup.answer(OFFLINE, STORED)
        setup.submit(ANSWERS)
        advanceTimeBy(1.seconds)

        setup.submit(OTHER_ANSWERS)
        setup.letAMinutePass()

        assertEquals(listOf(ANSWERS, OTHER_ANSWERS), setup.repository.sent)
    }

    @Test
    fun aNewerSubmitCallsOffTheFirst() = runTest {
        val setup = Setup(this)
        val answer = CompletableDeferred<OnboardingAnswersDto>()
        setup.repository.answers = listOf({ answer.await() }, { STORED })
        setup.submit(ANSWERS)

        setup.submit(OTHER_ANSWERS)
        answer.complete(EXISTING)
        setup.letAMinutePass()

        assertEquals(listOf("saveAnswers", "saveAnswers", "refresh"), setup.repository.calls)
        assertEquals("Being called off is no failure", emptyList<String>(), setup.logged)
    }

    /** The server quotes what it does not know, and an exception can say anything. */
    @Test
    fun theLogHasNeitherTheAnswersNorTheUser() = runTest {
        val words = PRIVATE.joinToString(" ")
        mapOf(
            status(400, """{"error":true,"code":"bad_request","reason":"Unknown $words"}""") to "HTTP 400 bad_request",
            status(401, """{"error":true,"reason":"$words"}""") to "Unauthorized",
            IllegalStateException(words) to "java.lang.IllegalStateException"
        ).forEach { (failure, said) ->
            val setup = Setup(this)
            setup.answer(failure)

            setup.submit()
            setup.letAMinutePass()

            assertEquals(listOf("Answers not uploaded: $said"), setup.logged)
        }
    }

    @Test
    fun anOutcomeCanBeLogged() {
        val stored = with(ANSWERS) { OnboardingAnswersDto(goal, painPoints, holdingsPreference, spendingPreference) }

        val printed = Outcome.Stored(stored).toString()

        PRIVATE.forEach { assertFalse("\"$it\" is in $printed", it in printed) }
    }

    @Test
    fun nothingIsSentForSomebodyWhoIsNotSignedIn() = runTest {
        listOf(null, sessionOf(BOB), sessionOf(null)).forEach { session ->
            val setup = Setup(this, session)

            assertEquals(Outcome.NotThisUser, setup.upload())

            assertEquals(emptyList<String>(), setup.repository.calls)
        }
    }

    /** `UUID` prints small letters, whatever the token has. */
    @Test
    fun aUserIsTheSameInSmallLetters() = runTest {
        listOf(ALICE, ALICE.lowercase()).forEach {
            assertEquals(Outcome.Stored(STORED), Setup(this, sessionOf(it)).upload())
        }
    }

    @Test
    fun aSessionOfSomebodyElseEndsTheUpload() = runTest {
        val setup = Setup(this)
        setup.answer(OFFLINE, STORED)
        setup.submit()
        advanceTimeBy(1.seconds)

        setup.store.clear()
        setup.store.write(sessionOf(BOB))
        setup.letAMinutePass()

        assertEquals(listOf("saveAnswers"), setup.repository.calls)
    }

    /** The store still has the user: a sign-out is told before it is done, and can fail. */
    @Test
    fun theEndOfTheSessionEndsTheWait() = runTest {
        listOf<suspend OnboardingAnswersUploaderImpl.() -> Unit>({ onWillInvalidate() }, { onDidInvalidate() })
            .forEach { end ->
                val setup = Setup(this)
                setup.answer(OFFLINE, STORED)
                setup.submit()
                advanceTimeBy(1.seconds)

                setup.uploader.end()
                setup.letAMinutePass()

                assertEquals(listOf("saveAnswers"), setup.repository.calls)
                assertEquals(emptyList<String>(), setup.logged)
            }
    }

    @Test
    fun aSessionThatEndsWhileTheStoreIsReadSendsNothing() = runTest {
        val setup = Setup(this)
        setup.store.duringRead = { setup.uploader.onDidInvalidate() }

        setup.submit()
        setup.letAMinutePass()

        assertEquals(emptyList<String>(), setup.repository.calls)
    }

    @Test
    fun theNextUploadRunsAfterTheEndOfASession() = runTest {
        val setup = Setup(this)
        setup.uploader.onDidInvalidate()

        setup.submit()

        assertEquals(listOf("saveAnswers", "refresh"), setup.repository.calls)
    }

    @Test
    fun aStoreThatFailsSendsNothingAndIsAskedAgain() = runTest {
        val setup = Setup(this)
        setup.store.duringRead = { throw IOException("$ALICE cannot be read") }
        setup.submit()
        advanceTimeBy(1.seconds)
        assertEquals(emptyList<String>(), setup.repository.calls)

        setup.store.duringRead = {}
        setup.letAMinutePass()

        assertEquals(listOf(2_000L), setup.repository.sentAt)
        assertEquals(emptyList<String>(), setup.logged)
    }

    /** The scope has no handler, so what gets out of the upload ends the app. */
    @Test
    fun whateverIsThrownIsAnOutcome() = runTest {
        val failures = mapOf(
            IOException("disk full") to 4,
            IllegalStateException("no key") to 1,
            // A time limit inside the store. The upload itself was not cancelled.
            CancellationException("too slow") to 1
        )
        failures.forEach { (failure, attempts) ->
            val name = failure.javaClass.name
            var reads = 0
            val badStore = Setup(this)
            badStore.store.duringRead = {
                reads++
                throw failure
            }
            badStore.submit()
            badStore.letAMinutePass()
            assertEquals(name, attempts, reads)
            assertEquals(name, emptyList<String>(), badStore.repository.calls)
            assertEquals(listOf("Answers not uploaded: $name"), badStore.logged)

            val badCall = Setup(this)
            badCall.answer(failure)
            badCall.submit()
            badCall.letAMinutePass()
            assertEquals(name, attempts, badCall.repository.sent.size)
            assertEquals(listOf("Answers not uploaded: $name"), badCall.logged)
        }
    }

    @Test
    fun aStateThatCannotBeReadAgainChangesNothing() = runTest {
        val setup = Setup(this)
        setup.repository.refreshFailure = IllegalStateException(ALICE)

        assertEquals(Outcome.Stored(STORED), setup.upload())

        assertEquals(listOf("saveAnswers", "refresh"), setup.repository.calls)
        assertEquals(listOf("State not read after the answers: java.lang.IllegalStateException"), setup.logged)
    }

    @Test
    fun aCancelledUploadStaysCancelled() = runTest {
        val setup = Setup(this)
        setup.repository.answers = listOf({ CompletableDeferred<OnboardingAnswersDto>().await() })
        var thrown: CancellationException? = null

        val upload = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                setup.upload()
            } catch (e: CancellationException) {
                thrown = e
                throw e
            }
        }
        upload.cancel()
        upload.join()

        assertNotNull(thrown)
        assertEquals(listOf("saveAnswers"), setup.repository.calls)
        assertEquals(emptyList<String>(), setup.logged)
    }

    /** Nothing runs here before the threads are done, so what is still active is what was not called off. */
    @Test
    fun submitsFromManyThreadsLeaveOneUpload() = runTest {
        repeat(100) {
            val setup = Setup(this)
            fun active() = setup.scope.coroutineContext.job.children.count { upload -> upload.isActive }

            atOnce(List(4) { { setup.uploader.submit(ANSWERS, ALICE) } })
            assertEquals(1, active())

            setup.uploader.onDidInvalidate()
            assertEquals(0, active())
        }
    }
}
