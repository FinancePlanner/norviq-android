package org.norviq.core.data.auth.oauth

import android.net.Uri
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.core.data.auth.AuthServer
import org.norviq.core.data.auth.SignInOrigin.LOGIN
import org.norviq.core.data.auth.SignInOrigin.QUESTIONNAIRE
import org.norviq.core.data.auth.oauth.OAuthException.Kind
import org.norviq.core.datastore.PendingOAuthFlow.Purpose
import org.norviq.core.datastore.SessionState
import org.norviq.core.model.auth.OAuthProvider.APPLE
import org.norviq.core.model.auth.OAuthProvider.GOOGLE
import org.robolectric.RobolectricTestRunner

private const val CALLERS = 4
private const val ROUNDS = 25
private const val MAX_WAIT_MILLIS = 10_000L

/** Who may finish a flow, and when it is forgotten. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PendingFlowsTest {
    @get:Rule
    internal val server = AuthServer()
    private val app by lazy { OAuthProcess(server) }
    private val callback = Uri.parse(CALLBACK)

    private suspend fun until(condition: () -> Boolean) = withTimeout(MAX_WAIT_MILLIS) {
        while (!condition()) delay(1)
    }

    private suspend fun kindOf(call: suspend () -> Any): Kind? = try {
        call()
        null
    } catch (e: OAuthException) {
        e.kind
    }

    /** A call whose user is in the browser, until [comesBack] is completed. */
    private class Visit<T>(val call: Deferred<T>, val comesBack: CompletableDeferred<Uri>)

    /** Makes [call], and returns when it has opened the browser. */
    private suspend fun <T> CoroutineScope.toBrowser(call: suspend () -> T): Visit<T> {
        val comesBack = CompletableDeferred<Uri>()
        val opened = app.browser.opened.size
        app.browser.user = { comesBack.await() }
        val asked = async(otherThreads) { call() }
        until { app.browser.opened.size > opened }
        return Visit(asked, comesBack)
    }

    /** The answer is held back until each of them has sent its exchange or given up. */
    @Test
    fun ofManyWhoResumeAtOnceOneExchanges() {
        repeat(ROUNDS) {
            val app = OAuthProcess(server)
            app.store.flow = flowOf(Purpose.LOGIN)
            app.store.during = { yield() }
            val sentBefore = server.requests
            val given = AtomicInteger()

            val results = server.run {
                val callers = List(CALLERS) {
                    async(otherThreads) {
                        app.coordinator.resumePending(callback).also { given.incrementAndGet() }
                    }
                }
                until { server.requests - sentBefore + given.get() == CALLERS }
                assertEquals("Exchanges", 1, server.requests - sentBefore)
                server.answer(200, SIGNED_IN)
                callers.awaitAll()
            }

            assertEquals(1, results.filterIsInstance<ResumeResult.SignedIn>().size)
            assertEquals(CALLERS - 1, results.filterIsInstance<ResumeResult.NoPendingFlow>().size)
        }
    }

    /** The address can reach both: whoever waits for it, and whoever starts the screen it opens. */
    @Test
    fun theFlowOfALiveCallIsNotFinishedByAnybodyElse() {
        app.store.during = { yield() }
        repeat(ROUNDS) {
            val sentBefore = server.requests
            val given = AtomicInteger()
            server.answer(200, STARTED)

            val results = server.run {
                val signIn = toBrowser { app.coordinator.signIn(APPLE, LOGIN) }
                val others = List(CALLERS - 1) {
                    async(otherThreads) {
                        app.coordinator.resumePending(callback).also { given.incrementAndGet() }
                    }
                }
                signIn.comesBack.complete(callback)
                until { server.requests - sentBefore - 1 + given.get() == CALLERS }
                assertEquals("The start and one exchange", 2, server.requests - sentBefore)
                server.answer(200, SIGNED_IN)
                assertNotNull(signIn.call.await().value.auth)
                others.awaitAll()
            }

            assertEquals(List(CALLERS - 1) { ResumeResult.NoPendingFlow }, results)
        }
    }

    /** The process can die before the answer. The server takes a code only once. */
    @Test
    fun aFlowIsNoLongerSavedWhenItIsExchanged() {
        val next = OAuthProcess(server)
        next.store.flow = flowOf(Purpose.LOGIN)
        server.answer(200, STARTED)

        server.run {
            val signIn = async(otherThreads) { app.coordinator.signIn(APPLE, LOGIN) }
            until { server.requests == 2 }
            assertNull(app.store.flow)
            server.answer(200, SIGNED_IN)
            signIn.await()

            val resume = async(otherThreads) { next.coordinator.resumePending(callback) }
            until { server.requests == 3 }
            assertNull(next.store.flow)
            server.answer(200, SIGNED_IN)
            resume.await()
        }
    }

    @Test
    fun aNewSignInTakesThePlaceOfTheOneBefore() {
        repeat(2) { server.answer(200, STARTED) }

        server.run {
            val first = toBrowser { kindOf { app.coordinator.signIn(APPLE, LOGIN) } }
            val second = toBrowser { app.coordinator.signIn(GOOGLE, QUESTIONNAIRE) }

            first.comesBack.complete(callback)
            assertEquals(Kind.CANCELLED, first.call.await())
            assertEquals("Only the starts", 2, server.requests)
            assertEquals(GOOGLE, app.store.flow?.provider)

            server.answer(200, SIGNED_IN)
            second.comesBack.complete(callback)
            assertNotNull(second.call.await().value.auth)
        }
    }

    /** One that an earlier process has left. The next is not to find it if this one dies during the start. */
    @Test
    fun aNewSignInForgetsTheSavedFlowBeforeItStarts() {
        app.store.flow = flowOf(Purpose.LINK)

        server.run {
            val signIn = async(otherThreads) { runCatching { app.coordinator.signIn(APPLE, LOGIN) } }
            until { server.requests == 1 }
            assertNull(app.store.flow)

            server.answer(400, """{"error":true,"reason":"Unknown OAuth app client"}""")
            signIn.await()
        }

        assertNull(app.store.flow)
    }

    /** Cancels [call] once [isThere] is true, and gives what it has thrown. */
    private fun whenCalledOff(call: suspend () -> Any, isThere: () -> Boolean): Throwable? = server.run {
        var thrown: Throwable? = null
        val asked = async(otherThreads, CoroutineStart.UNDISPATCHED) {
            @Suppress("TooGenericExceptionCaught")
            try {
                call()
            } catch (e: Throwable) {
                thrown = e
                throw e
            }
        }
        until(isThere)
        asked.cancelAndJoin()
        thrown
    }

    /** The storage takes its time, and would stop at once for whoever is cancelled. */
    @Test
    fun aCallThatIsCancelledForgetsItsFlow() {
        val calls = listOf<suspend () -> Any>(
            { app.coordinator.signIn(APPLE, LOGIN) },
            { app.coordinator.link(GOOGLE) }
        )
        calls.forEach { call ->
            app.store.during = { if (it == "clear") delay(1) }
            app.browser.user = { awaitCancellation() }

            var sent = server.requests
            val inStart = whenCalledOff(call) { server.requests == sent + 1 }
            assertTrue("$inStart", inStart is CancellationException)
            assertNull(app.store.flow)
            server.answer(204)

            sent = app.browser.opened.size
            server.answer(200, STARTED)
            val inBrowser = whenCalledOff(call) { app.browser.opened.size == sent + 1 }
            assertTrue("$inBrowser", inBrowser is CancellationException)
            assertNull(app.store.flow)

            app.browser.user = { callback }
            sent = server.requests
            server.answer(200, STARTED)
            val inExchange = whenCalledOff(call) { server.requests == sent + 2 }
            assertTrue("$inExchange", inExchange is CancellationException)
            assertNull(app.store.flow)
            server.answer(204)
        }
    }

    /** Neither the answer that a cancelled user will not see, nor a failure. */
    @Test
    fun aResumeThatIsCancelledForgetsTheFlow() {
        app.store.flow = flowOf(Purpose.LOGIN)
        app.store.during = { if (it == "clear") delay(1) }

        val thrown = whenCalledOff({ app.coordinator.resumePending(callback) }) { server.requests == 1 }

        assertTrue("$thrown", thrown is CancellationException)
        assertNull(app.store.flow)
    }

    @Test
    fun aResumeThatIsCancelledBeforeTheExchangeSendsNothing() {
        app.store.flow = flowOf(Purpose.LOGIN)
        val clearing = CompletableDeferred<Unit>()
        val cleared = CompletableDeferred<Unit>()
        app.store.during = {
            if (it == "clear") {
                clearing.complete(Unit)
                cleared.await()
            }
        }

        server.run {
            val asked = async(otherThreads) { app.coordinator.resumePending(callback) }
            clearing.await()
            asked.cancel()
            cleared.complete(Unit)
            asked.join()
        }

        assertNull("Forgotten all the same", app.store.flow)
        assertEquals(0, server.requests)
    }

    /** Whoever is cancelled before the flow is theirs leaves it to nobody either. */
    @Test
    fun aResumeThatIsCancelledWhileItLooksForgetsTheFlow() {
        app.store.flow = flowOf(Purpose.LOGIN)
        val isLooking = AtomicBoolean()
        app.store.during = {
            if (it == "load") {
                isLooking.set(true)
                awaitCancellation()
            }
        }

        val thrown = whenCalledOff({ app.coordinator.resumePending(callback) }) { isLooking.get() }

        assertTrue("$thrown", thrown is CancellationException)
        assertNull(app.store.flow)
        assertEquals(0, server.requests)
    }

    @Test
    fun aResumeThatIsCancelledWhileItWaitsForItsTurnForgetsTheFlow() {
        app.store.flow = flowOf(Purpose.LOGIN)
        val isSlow = CompletableDeferred<Unit>()
        app.store.during = { if (it == "load") isSlow.await() }

        server.run {
            // Has the turn. The address is of some other app, so this one leaves the flow alone.
            val first = async(otherThreads, CoroutineStart.UNDISPATCHED) {
                app.coordinator.resumePending(Uri.parse("$SCHEME://oauth/callback"))
            }
            val second = async(otherThreads, CoroutineStart.UNDISPATCHED) { app.coordinator.resumePending(callback) }
            second.cancel()
            isSlow.complete(Unit)
            first.await()
            second.join()
        }

        assertNull(app.store.flow)
        assertEquals(0, server.requests)
    }

    @Test
    fun aResumeThatIsCancelledLeavesTheFlowOfALiveCall() {
        val isSlow = CompletableDeferred<Unit>()
        val isSaving = CompletableDeferred<Unit>()
        app.store.during = {
            if (it == "save") {
                isSaving.complete(Unit)
                isSlow.await()
            }
        }
        val comesBack = CompletableDeferred<Uri>()
        app.browser.user = { comesBack.await() }
        server.answer(200, STARTED)

        server.run {
            val signIn = async(otherThreads) { app.coordinator.signIn(APPLE, LOGIN) }
            isSaving.await()
            val resume = async(otherThreads, CoroutineStart.UNDISPATCHED) { app.coordinator.resumePending(callback) }
            resume.cancel()
            isSlow.complete(Unit)
            resume.join()
            assertEquals(APPLE, app.store.flow?.provider)

            server.answer(200, SIGNED_IN)
            comesBack.complete(callback)
            assertNotNull(signIn.await().value.auth)
        }
    }

    /** The case that the review of the store has found. */
    @Test
    fun theLinkOfOneUserIsNotThereForTheNext() {
        server.answer(200, STARTED)
        app.startSession("a")
        server.run {
            val link = toBrowser { app.coordinator.link(GOOGLE) }
            // The process dies: nobody is told of anything, and the file stays as it is.
            val saved = app.store.flow
            link.call.cancelAndJoin()
            app.store.flow = saved
        }
        assertNotNull(app.store.flow)

        val next = OAuthProcess(server, app.store)
        next.monitor.state.value = SessionState.SignedIn("a")
        next.monitor.state.value = SessionState.SignedOut
        next.observers.onDidInvalidate()
        next.startSession("b")

        server.run { until { next.store.flow == null } }
        assertEquals(ResumeResult.NoPendingFlow, server.run { next.coordinator.resumePending(callback) })
        assertEquals("Only the start of the link", 1, server.requests)
    }

    /** Every thread of the app can be busy. */
    @Test
    fun whoeverAsksRightAfterTheEndFindsNoFlow() {
        val app = OAuthProcess(server, scope = CoroutineScope(StandardTestDispatcher()))
        app.store.flow = flowOf(Purpose.LINK)

        app.observers.beforeStart()

        assertEquals(ResumeResult.NoPendingFlow, server.run { app.coordinator.resumePending(callback) })
        assertEquals(0, server.requests)
    }

    /** The app hears of the end in its own time. The user can have pressed the next button by then. */
    @Test
    fun aLateWordOfTheEndTakesNothingFromASignInThatHasBegunSince() {
        app.startSession("a")
        app.monitor.state.value = SessionState.SignedOut
        server.answer(200, STARTED)

        server.run {
            val signIn = toBrowser { app.coordinator.signIn(APPLE, LOGIN) }
            app.observers.onDidInvalidate()
            // Whatever the word has set off is over when somebody else has had their turn.
            assertEquals(ResumeResult.NoPendingFlow, app.coordinator.resumePending(callback))
            delay(20)
            assertEquals(APPLE, app.store.flow?.provider)

            server.answer(200, SIGNED_IN)
            signIn.comesBack.complete(callback)
            assertNotNull(signIn.call.await().value.auth)
        }
    }

    /** The word came first, and the storage is still at it when the user presses the button. */
    @Test
    fun aSignInThatBeginsWhileTheOldFlowIsForgottenIsKept() {
        app.store.flow = flowOf(Purpose.LINK)
        val forgetting = CompletableDeferred<Unit>()
        val isFirst = AtomicBoolean(true)
        app.store.during = { if (it == "clear" && isFirst.getAndSet(false)) forgetting.await() }
        app.observers.onDidInvalidate()
        server.answer(200, STARTED)

        server.run {
            launch {
                delay(200)
                forgetting.complete(Unit)
            }
            val signIn = toBrowser { app.coordinator.signIn(APPLE, LOGIN) }
            forgetting.await()
            delay(20)
            assertEquals(APPLE, app.store.flow?.provider)

            server.answer(200, SIGNED_IN)
            signIn.comesBack.complete(callback)
            assertNotNull(signIn.call.await().value.auth)
        }
    }

    @Test
    fun aLinkEndsWithItsSession() {
        app.startSession("a")
        server.answer(200, STARTED)

        server.run {
            val link = toBrowser { kindOf { app.coordinator.link(GOOGLE) } }
            app.monitor.state.value = SessionState.SignedOut
            app.observers.onDidInvalidate()
            until { app.store.flow == null }

            link.comesBack.complete(callback)
            assertEquals(Kind.CANCELLED, link.call.await())
        }

        assertEquals("Only the start", 1, server.requests)
    }

    /** Before there is anything to save. */
    @Test
    fun aLinkWhoseSessionEndsDuringTheStartOpensNoBrowser() {
        app.startSession("a")

        server.run {
            val link = async(otherThreads) { kindOf { app.coordinator.link(GOOGLE) } }
            until { server.requests == 1 }
            app.monitor.state.value = SessionState.SignedOut
            app.observers.onDidInvalidate()
            server.answer(200, STARTED)

            assertEquals(Kind.CANCELLED, link.await())
        }

        assertEquals(emptyList<String>(), app.browser.opened)
        assertNull(app.store.flow)
    }

    @Test
    fun aLateWordTakesNothingFromALinkOfTheNextSession() {
        app.startSession("a")
        app.monitor.state.value = SessionState.SignedOut
        app.startSession("b")
        server.answer(200, STARTED)

        server.run {
            val link = toBrowser { app.coordinator.link(GOOGLE) }
            app.observers.onDidInvalidate()
            delay(20)
            assertEquals(Purpose.LINK, app.store.flow?.purpose)

            server.answer(200, LINKED)
            link.comesBack.complete(callback)
            assertTrue(link.call.await().connected)
        }
    }

    /** The answer is what the user waits for. The flow is used up, whatever the file says. */
    @Test
    fun aStorageThatCannotForgetCostsNoSignIn() {
        app.store.failOn("clear")
        server.answer(200, STARTED)
        server.answer(200, SIGNED_IN)

        assertNotNull(server.run { app.coordinator.signIn(APPLE, LOGIN) }.value.auth)

        assertNotNull("Still in the file", app.store.flow)
        assertEquals(ResumeResult.NoPendingFlow, server.run { app.coordinator.resumePending(callback) })
        assertEquals(2, server.requests)
        assertSaysNoSecret()
    }

    /** Only the next process could not finish it. */
    @Test
    fun aStorageThatCannotSaveCostsNoSignIn() {
        app.store.failOn("save")
        server.answer(200, STARTED)
        server.answer(200, SIGNED_IN)

        assertNotNull(server.run { app.coordinator.signIn(APPLE, LOGIN) }.value.auth)

        assertEquals(listOf("Flow not saved: java.io.IOException"), app.log)
        assertSaysNoSecret()
    }

    /** It has no handler, so an exception there would end the app. */
    @Test
    fun aStorageThatFailsAtTheEndOfASessionHarmsNobody() {
        app.store.flow = flowOf(Purpose.LINK)
        app.store.during = { error("broken $FLOW") }

        app.observers.onDidInvalidate()

        server.run { until { app.log.isNotEmpty() } }
        assertEquals(listOf("Flow not forgotten: java.lang.IllegalStateException"), app.log)
        assertEquals(ResumeResult.NoPendingFlow, server.run { app.coordinator.resumePending(callback) })
    }

    /** A call to it does not end when it is cancelled, so nobody may wait for that. */
    @Test
    fun aStorageThatHangsHoldsNobodyUp() = runTest {
        val log = mutableListOf<String>()
        val store = FakeFlowStore()
        // Not those of the test, which would wait for a call that hangs.
        val callers = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val flows = PendingFlows(store, callers, log::add)

        suspend fun <T> inTime(call: suspend () -> T): T = withTimeout(6.seconds) { callers.async { call() }.await() }

        store.flow = flowOf(Purpose.LOGIN)
        store.during = { withContext(NonCancellable) { awaitCancellation() } }
        assertNull(inTime { flows.saved() })
        val attempt = inTime { flows.begin(Purpose.LOGIN) }
        inTime { flows.save(attempt, flowOf(Purpose.LOGIN)) }
        inTime { flows.end(attempt) }
        flows.onDidInvalidate()
        store.during = {}

        assertNull("Nothing of it counts in this process", inTime { flows.saved() })
        assertEquals(
            listOf("looked up", "forgotten", "saved", "forgotten", "forgotten").map { "Flow not $it: no answer" },
            log
        )
        assertEquals(25.seconds.inWholeMilliseconds, currentTime)
    }

    /** Whoever asks what to do with an address must not take "I cannot say" for "there is none". */
    @Test
    fun whetherAFlowIsThereIsSaidOrNotKnown() = runTest {
        val store = FakeFlowStore()
        val log = mutableListOf<String>()
        val callers = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val flows = PendingFlows(store, callers, log::add)
        suspend fun ask() = withTimeout(6.seconds) { callers.async { runCatching { flows.savedPurpose() } }.await() }

        assertEquals(Result.success(null), ask())
        store.flow = flowOf(Purpose.LINK)
        assertEquals(Result.success(Purpose.LINK), ask())

        store.during = { withContext(NonCancellable) { awaitCancellation() } }
        assertTrue("Hangs", ask().exceptionOrNull() is IOException)
        assertEquals(5.seconds.inWholeMilliseconds, currentTime)
        store.during = { error("broken $FLOW") }
        assertTrue("Fails", ask().exceptionOrNull() is IOException)
        assertEquals(
            listOf("no answer", "java.lang.IllegalStateException").map { "Flow not looked up: $it" },
            log
        )

        store.during = {}
        assertEquals("It is left as it is", Result.success(Purpose.LINK), ask())
        val attempt = flows.begin(Purpose.LOGIN)
        store.flow = flowOf(Purpose.LOGIN)
        assertEquals("That is of a call under way", Result.success(null), ask())
        flows.end(attempt)
        store.flow = flowOf(Purpose.LOGIN)
        assertEquals("What could not be removed does not count", Result.success(null), ask())
    }

    /** Between the two somebody can begin anew, and the file can still have the old one if it could not be removed. */
    @Test
    fun aFlowThatNoLongerCountsIsNotTaken() = runTest {
        val left = flowOf(Purpose.LOGIN)
        val store = FakeFlowStore().apply { flow = left }
        val flows = PendingFlows(store, backgroundScope) {}
        assertEquals(left, flows.saved())

        val attempt = flows.begin(Purpose.LOGIN)
        store.flow = left
        assertFalse("A call is under way", flows.takeSaved(left))
        flows.end(attempt)
        store.flow = left
        assertFalse("It is void", flows.takeSaved(left))
    }

    /** The caller leaves at once, however long the storage takes, and nothing is lost. */
    @Test
    fun whoeverAsksWhetherAFlowIsThereCanBeCancelled() = runTest {
        val store = FakeFlowStore().apply {
            flow = flowOf(Purpose.LINK)
            during = { withContext(NonCancellable) { awaitCancellation() } }
        }
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val flows = PendingFlows(store, scope) {}
        val asked = scope.async { flows.savedPurpose() }
        runCurrent()

        asked.cancel()
        runCurrent()

        assertTrue(asked.getCompletionExceptionOrNull() is CancellationException)
        assertEquals(0, currentTime)
        assertEquals(Purpose.LINK, store.flow?.purpose)
    }

    /** Nobody waits for it any more, and nobody would catch it. */
    @Test
    fun aStorageThatFailsAfterAllHarmsNobody() = runTest {
        val uncaught = mutableListOf<Throwable>()
        val scope = CoroutineScope(
            SupervisorJob() + StandardTestDispatcher(testScheduler) +
                CoroutineExceptionHandler { _, e -> uncaught += e }
        )
        val store = FakeFlowStore()
        val log = mutableListOf<String>()
        val flows = PendingFlows(store, scope, log::add)
        store.during = {
            withContext(NonCancellable) { delay(1.minutes) }
            error("broken $FLOW")
        }

        flows.begin(Purpose.LINK)
        flows.onDidInvalidate()
        advanceTimeBy(5.minutes)

        assertEquals(emptyList<Throwable>(), uncaught)
        assertEquals("Told once each", List(2) { "Flow not forgotten: no answer" }, log)
    }

    private fun assertSaysNoSecret() {
        assertFalse("${app.log}", app.log.isEmpty())
        SECRETS.forEach { secret -> assertTrue("${app.log}", app.log.none { secret in it }) }
    }
}
