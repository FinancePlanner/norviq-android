package org.norviq.core.network

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.norviq.core.model.ApiError
import org.norviq.core.model.ApiException
import org.norviq.core.network.ClientFixture.Companion.NOW
import org.norviq.core.network.ClientFixture.Companion.tokens

/** Two things happening at once, held in place by a [Gate]. */
class SessionRaceTest {
    internal val fixture = ClientFixture()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(RepeatRule()).around(fixture)

    private val api get() = fixture.api
    private val otherAccount = SessionTokens("B1", "S1", NOW.plusSeconds(900), "session-2", tokens().environment)

    /** Starts a call that reports its [ApiError] instead of throwing. */
    private fun CoroutineScope.call(
        start: CoroutineStart = CoroutineStart.DEFAULT,
        block: suspend TestApi.() -> Any = { item() }
    ): Deferred<Any> = async(fixture.dispatchers.io, start) {
        try {
            fixture.service.block()
        } catch (e: ApiException) {
            e.error
        }
    }

    /** A refresh that waits at the returned gate before the server handles it. */
    private fun holdRefresh(): Gate = Gate().also { gate ->
        api.onRefresh = { request ->
            gate.pass()
            api.rotate(request)
        }
    }

    /**
     * Returns once the store has been read [reads] times in all, the last time by a caller of the refresher,
     * and that caller has the running refresh in hand. It reads and picks the refresh under one lock, so when
     * the lock is free again it has both.
     */
    private suspend fun awaitJoined(reads: Int) {
        fixture.store.reads.first { it >= reads }
        val nobody = tokens(sessionId = "nobody")
        assertEquals(RefreshOutcome.SessionChanged, fixture.refresher.refresh(nobody))
    }

    @Test
    fun signOutDuringARefreshStaysSignedOut() = fixture.run {
        api.expireAccessToken()
        val refresh = holdRefresh()
        val call = call()
        refresh.awaitArrival()

        fixture.store.clear()
        refresh.open()

        assertTrue("${call.await()}", call.await() is ApiError.Unauthorized)
        assertNull(fixture.store.current)
        assertEquals(1, api.calls.size)
        assertEquals(0, fixture.invalidations)
    }

    @Test
    fun anotherAccountSigningInDuringARefreshKeepsItsSession() = fixture.run {
        api.expireAccessToken()
        val refresh = holdRefresh()
        val call = call()
        refresh.awaitArrival()

        fixture.store.write(otherAccount)
        refresh.open()

        assertTrue("${call.await()}", call.await() is ApiError.Unauthorized)
        assertEquals(otherAccount, fixture.store.current)
        assertEquals(listOf("Bearer A1"), api.authorizations)
        assertEquals(0, fixture.invalidations)
    }

    @Test
    fun anotherAccountSigningInDuringARefusedRefreshKeepsItsSession() = fixture.run {
        api.expireAccessToken()
        val refresh = Gate()
        api.onRefresh = {
            refresh.pass()
            status(401)
        }
        val call = call()
        refresh.awaitArrival()

        fixture.store.write(otherAccount)
        refresh.open()

        assertTrue("${call.await()}", call.await() is ApiError.Unauthorized)
        assertEquals(otherAccount, fixture.store.current)
        assertEquals(0, fixture.invalidations)
    }

    @Test
    fun signOutDuringAnEarlyRefreshStopsTheCall() = fixture.run {
        fixture.store.write(tokens(expiresAt = NOW.plusSeconds(5)))
        val refresh = holdRefresh()
        val call = call()
        refresh.awaitArrival()

        fixture.store.clear()
        refresh.open()

        assertTrue("${call.await()}", call.await() is ApiError.Unauthorized)
        assertNull(fixture.store.current)
        assertEquals(0, api.calls.size)
    }

    @Test
    fun tenParallelCallsShareOneRefresh() = fixture.run {
        // OkHttp lets five calls per host out at a time, so five meet the 401 and the rest wait.
        // A refresh that needed one of those five places would never get it.
        tenCallsShareOneRefresh(rejected = 5)
    }

    @Test
    fun tenCallsRejectedTogetherShareOneRefresh() = fixture.run {
        fixture.client.dispatcher.maxRequestsPerHost = 10
        tenCallsShareOneRefresh(rejected = 10)
    }

    private suspend fun CoroutineScope.tenCallsShareOneRefresh(rejected: Int) {
        val gate = Gate(rejected)
        api.onCall = { request ->
            if (request.headers["Authorization"] == "Bearer A1") gate.pass()
            api.answerByToken(request).takeUnless { request.headers["Authorization"] == "Bearer A1" } ?: unauthorized()
        }
        val calls = List(10) { call() }
        gate.awaitArrival()
        gate.open()

        assertEquals(List(10) { Item(1) }, calls.awaitAll())
        assertEquals(1, api.refreshes.size)
        assertEquals(rejected, api.authorizations.count { it == "Bearer A1" })
        assertEquals(10, api.authorizations.count { it == "Bearer A2" })
        assertEquals(tokens(generation = 2), fixture.store.current)
        assertEquals(0, fixture.invalidations)
    }

    @Test
    fun parallelCallsWithARefusedRefreshEndTheSessionOnce() = fixture.run {
        val gate = Gate(expected = 5)
        api.onCall = {
            if (it.headers["Authorization"] != null) gate.pass()
            unauthorized()
        }
        api.onRefresh = { status(401) }
        val calls = List(10) { call() }
        gate.awaitArrival()
        gate.open()

        calls.awaitAll().forEach { assertTrue("$it", it is ApiError.Unauthorized) }
        assertNull(fixture.store.current)
        assertEquals(1, fixture.invalidations)
    }

    @Test
    fun cancelledCallerLeavesTheSharedRefreshToTheOthers() = fixture.run {
        val rejected = Gate(expected = 3)
        api.onCall = { request ->
            if (request.headers["Authorization"] == "Bearer A1") {
                rejected.pass()
                unauthorized()
            } else {
                api.answerByToken(request)
            }
        }
        val refresh = holdRefresh()
        val calls = List(3) { call() }
        rejected.awaitArrival()
        rejected.open()
        refresh.awaitArrival()
        // Each call reads the tokens for itself, again after its 401, and in the refresher.
        awaitJoined(reads = 9)

        calls.first().cancelAndJoin()
        refresh.open()

        assertEquals(listOf(Item(1), Item(1)), calls.drop(1).awaitAll())
        assertEquals(1, api.refreshes.size)
        assertEquals(tokens(generation = 2), fixture.store.current)
        assertEquals(0, fixture.invalidations)
    }

    @Test
    fun cancelledCallsWaitingAfterA401FreeTheirPlaces() = fixture.run {
        // Each call reads the tokens for itself, again after its 401, and in the refresher.
        cancelledCallsFreeTheirPlaces(reads = 15)
    }

    @Test
    fun cancelledCallsWaitingForAnEarlyRefreshFreeTheirPlaces() = fixture.run {
        fixture.store.write(tokens(expiresAt = NOW.plusSeconds(5)))
        cancelledCallsFreeTheirPlaces(reads = 10)
    }

    /** Five calls wait for one refresh, which are all the places OkHttp has for a host. */
    private suspend fun CoroutineScope.cancelledCallsFreeTheirPlaces(reads: Int) {
        api.onCall = { if (it.headers["Authorization"] == null) item() else unauthorized() }
        val refresh = holdRefresh()
        val calls = List(5) { call() }
        awaitJoined(reads)

        calls.forEach { it.cancelAndJoin() }
        // Well before the refresh would give up.
        assertEquals(Item(1), withTimeout(WAIT_SECONDS * 1_000 / 2) { fixture.service.open() })

        // The refresh goes on without them.
        refresh.open()
        fixture.refresher.refresh(tokens())
        assertEquals("R2", fixture.store.current?.refreshToken)
        assertEquals(1, api.refreshes.size)
        assertEquals(0, fixture.invalidations)
    }

    @Test
    fun refreshIsStoredEvenWhenItsOnlyCallerIsCancelled() = fixture.run {
        val refresh = holdRefresh()
        val outcomes = mutableListOf<RefreshOutcome>()
        val caller = async { outcomes += fixture.refresher.refresh(tokens()) }
        refresh.awaitArrival()

        caller.cancelAndJoin()
        assertEquals("A cancelled caller stops there", emptyList<RefreshOutcome>(), outcomes)
        refresh.open()

        // Joins the refresh that is still running, or finds its tokens in the store.
        fixture.refresher.refresh(tokens())
        assertEquals(tokens(generation = 2), fixture.store.current)
        assertEquals(1, api.refreshes.size)
    }

    @Test
    fun staleTokenIsReplacedByTheStoredOneWithoutARefresh() = fixture.run {
        val call = heldCall()

        fixture.store.replace("R1", tokens(generation = 2))
        api.onCall = { item() }
        call.open()

        assertEquals(Item(1), call.result.await())
        assertEquals(listOf("Bearer A1", "Bearer A2"), api.authorizations)
        assertEquals(0, api.refreshes.size)
    }

    @Test
    fun callOfOneAccountIsNeverSentAgainAsAnother() = fixture.run {
        val call = heldCall()

        fixture.store.write(otherAccount)
        call.open()

        assertTrue(call.result.await() is ApiError.Unauthorized)
        assertEquals(listOf("Bearer A1"), api.authorizations)
        assertEquals(0, api.refreshes.size)
        assertEquals(otherAccount, fixture.store.current)
        assertEquals(0, fixture.invalidations)
    }

    @Test
    fun signOutWhileACallIsOutIsNotAForcedOne() = fixture.run {
        val call = heldCall()

        fixture.store.clear()
        call.open()

        assertTrue(call.result.await() is ApiError.Unauthorized)
        assertEquals(1, api.calls.size)
        assertEquals(0, api.refreshes.size)
        assertEquals(0, fixture.invalidations)
    }

    @Test
    fun signOutBetweenTwoAttemptsStopsTheSecond() = fixture.run {
        api.onCall = { status(503) }
        fixture.onPause = { fixture.run { fixture.store.clear() } }

        assertTrue(call().await() is ApiError.Unauthorized)
        assertEquals(1, api.calls.size)
        assertEquals(0, fixture.invalidations)
    }

    @Test
    fun otherAccountBetweenTwoAttemptsStopsTheSecond() = fixture.run {
        api.onCall = { status(503) }
        fixture.onPause = { fixture.run { fixture.store.write(otherAccount) } }

        assertTrue(call().await() is ApiError.Unauthorized)
        assertEquals(listOf("Bearer A1"), api.authorizations)
        assertEquals(otherAccount, fixture.store.current)
    }

    @Test
    fun earlyAndForcedCallersShareARefusedRefresh() = fixture.run {
        // The first call is rejected while its token looks fine; the second finds it about to expire.
        val first = heldCall()
        val refresh = Gate()
        api.onRefresh = {
            refresh.pass()
            status(401)
        }
        first.open()
        refresh.awaitArrival()
        fixture.time = NOW.plusSeconds(895)
        val second = call()
        // Three reads by the first call, two by the second.
        awaitJoined(reads = 5)
        // The second goes out with the token that still works, or not at all if the session is over by then. Its
        // own 401 waits for the first to end the session: before that, it would ask for a refresh once more.
        val answer = Gate()
        api.onCall = {
            answer.pass()
            unauthorized()
        }
        refresh.open()

        assertTrue(first.result.await() is ApiError.Unauthorized)
        answer.open()
        assertTrue(second.await() is ApiError.Unauthorized)
        assertEquals(1, api.refreshes.size)
        assertNull(fixture.store.current)
        assertEquals(1, fixture.invalidations)
    }

    /** The other order: the second call gets its own 401 while the first is still about to end the session. */
    @Test
    fun callersOfARefusedRefreshEndTheSessionOnceInEitherOrder() = fixture.run {
        val first = heldCall()
        val refresh = Gate()
        api.onRefresh = {
            refresh.pass()
            status(401)
        }
        first.open()
        refresh.awaitArrival()
        fixture.time = NOW.plusSeconds(895)
        val second = call()
        awaitJoined(reads = 5)
        val end = Gate()
        val held = AtomicBoolean()
        fixture.store.beforeClearIf = { if (held.compareAndSet(false, true)) end.pass() }
        val answer = Gate()
        api.onCall = {
            answer.pass()
            unauthorized()
        }
        refresh.open()
        end.awaitArrival()
        answer.awaitArrival()
        assertEquals(tokens(), fixture.store.current)
        answer.open()

        assertTrue(second.await() is ApiError.Unauthorized)
        assertNull(fixture.store.current)
        assertEquals("One session end", 2, fixture.store.generation)
        assertEquals(1, fixture.invalidations)

        // The first is as late as it can be: somebody else has signed in by now.
        fixture.store.write(otherAccount)
        end.open()
        assertTrue(first.result.await() is ApiError.Unauthorized)
        assertEquals(otherAccount, fixture.store.current)
        assertEquals("One session end and one start", 4, fixture.store.generation)
        assertEquals(1, fixture.invalidations)
    }

    @Test
    fun queuedCallIsNotSentAsTheNextAccount() = fixture.run {
        val call = queuedCall { create(Item(42)) }

        fixture.store.clear()
        fixture.store.write(otherAccount)
        call.open()

        assertTrue("${call.result.await()}", call.result.await() is ApiError.Unauthorized)
        assertQueuedCallWasNotSent()
        assertEquals(otherAccount, fixture.store.current)
        assertEquals(0, fixture.invalidations)
    }

    @Test
    fun queuedCallIsNotSentAfterASignOut() = fixture.run {
        val call = queuedCall { create(Item(42)) }

        fixture.store.clear()
        call.open()

        assertTrue("${call.result.await()}", call.result.await() is ApiError.Unauthorized)
        assertQueuedCallWasNotSent()
        assertEquals(0, fixture.invalidations)
    }

    @Test
    fun callMadeSignedOutGetsNoTokenFromALaterSignIn() = fixture.run {
        fixture.store.clear()
        val call = queuedCall { create(Item(42)) }

        fixture.store.write(otherAccount)
        call.open()

        assertTrue("${call.result.await()}", call.result.await() is ApiError.Unauthorized)
        assertQueuedCallWasNotSent()
        assertEquals(otherAccount, fixture.store.current)
        assertEquals(0, fixture.invalidations)
    }

    @Test
    fun queuedCallGoesOutWithTheTokenRefreshedMeanwhile() = fixture.run {
        val call = queuedCall { create(Item(42)) }

        fixture.store.replace("R1", tokens(generation = 2))
        call.open()

        assertEquals(Item(1), call.result.await())
        assertEquals("Bearer A2", api.authorizations.last())
    }

    @Test
    fun queuedNoAuthCallIsSentWhoeverSignsIn() = fixture.run {
        val call = queuedCall { open() }

        fixture.store.write(otherAccount)
        call.open()

        assertEquals(Item(1), call.result.await())
        assertNull(api.authorizations.last())
    }

    @Test
    fun callMadeWhileTheSessionChangesBelongsToNeitherSide() {
        api.onCall = { item() }
        val errors = mutableListOf<ApiError>()
        // Loaded, or the calls would wait for the change and the change for them.
        fixture.run { fixture.store.read() }
        fixture.store.duringChange = { errors += fixture.errorOf { item() } }

        fixture.run { fixture.store.write(otherAccount) }
        val duringSignIn = errors.size
        fixture.run { fixture.store.clear() }

        assertTrue("None during the sign-in", duringSignIn > 0)
        assertTrue("None during the sign-out", errors.size > duringSignIn)
        errors.forEach { assertTrue("$it", it is ApiError.Unauthorized) }
        assertEquals(0, api.calls.size)
    }

    @Test
    fun accountSigningInWhileTheTokensAreReadDoesNotGetTheCall() = fixture.run {
        api.onCall = { item() }
        // Its token is due for a refresh, which must not go out for somebody else's call either.
        val signingIn = otherAccount.copy(accessExpiresAt = NOW.plusSeconds(5))
        fixture.store.beforeRead = { fixture.store.write(signingIn) }

        assertTrue("${call().await()}", call().await() is ApiError.Unauthorized)
        assertEquals(0, api.calls.size)
        assertEquals(0, api.refreshes.size)
    }

    @Test
    fun signOutDuringAFailedEarlyRefreshStopsTheCall() = fixture.run {
        fixture.store.write(tokens(expiresAt = NOW.plusSeconds(5)))
        val refresh = Gate()
        api.onRefresh = {
            refresh.pass()
            status(503)
        }
        val call = call()
        refresh.awaitArrival()

        fixture.store.clear()
        refresh.open()

        assertTrue("${call.await()}", call.await() is ApiError.Unauthorized)
        assertEquals(0, api.calls.size)
        assertEquals(0, fixture.invalidations)
    }

    /**
     * A call that waits in OkHttp's queue, because five others hold the places for its host. Made by the time
     * this returns, sent once opened.
     */
    private fun CoroutineScope.queuedCall(block: suspend TestApi.() -> Any): HeldCall {
        val places = Gate(expected = 5)
        val arrived = AtomicInteger()
        api.onCall = {
            if (arrived.incrementAndGet() <= 5) places.pass()
            item()
        }
        repeat(5) { call() }
        places.awaitArrival()
        val result = call(CoroutineStart.UNDISPATCHED, block)
        assertEquals(1, fixture.client.dispatcher.queuedCallsCount())
        return HeldCall(result, places)
    }

    private fun assertQueuedCallWasNotSent() = assertEquals(5, api.calls.size)

    private class HeldCall(val result: Deferred<Any>, private val gate: Gate) {
        fun open() = gate.open()
    }

    /** A call the server has received with A1 and will answer with a 401 once opened. */
    private fun CoroutineScope.heldCall(): HeldCall {
        val gate = Gate()
        api.onCall = {
            gate.pass()
            unauthorized()
        }
        val result = call()
        gate.awaitArrival()
        return HeldCall(result, gate)
    }
}
