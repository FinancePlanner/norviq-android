package org.norviq.core.data.onboarding

import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.serialization.json.jsonObject
import mockwebserver3.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.norviq.core.data.auth.SessionLifecycleObserver
import org.norviq.core.model.ApiError
import org.norviq.core.model.ApiException
import org.norviq.core.model.NorviqJson
import org.norviq.core.model.onboarding.OnboardingAnswersDto
import org.norviq.core.model.onboarding.OnboardingAnswersRequest
import org.norviq.core.model.onboarding.OnboardingFunnelStep
import org.norviq.core.model.onboarding.OnboardingPatchRequest
import org.norviq.core.model.onboarding.OnboardingStateDto

/** As the server writes it: what has no value is left out. */
private const val AT_IMPORT =
    """{"funnelStep":"import","funnelCompletedAt":null,"addHoldingCompleted":false,"setBudgetCompleted":false,""" +
        """"setGoalCompleted":false,"guidedStartDismissedAt":null,""" +
        """"guidedStartOrder":["add_holding","set_budget","set_goal"]}"""
private const val AT_BUDGET = """{"funnelStep":"budget","guidedStartOrder":["set_budget","add_holding","set_goal"]}"""

private val IMPORT_STATE = OnboardingStateDto(
    funnelStep = "import",
    guidedStartOrder = listOf("add_holding", "set_budget", "set_goal")
)

private val ANSWERS = OnboardingAnswersRequest(
    goal = "planLongTerm",
    painPoints = listOf("scattered"),
    holdingsPreference = listOf("bonds"),
    spendingPreference = listOf("dining")
)
private const val STORED =
    """{"goal":"planLongTerm","painPoints":["scattered"],"holdingsPreference":["bonds"],""" +
        """"spendingPreference":["dining"]}"""
private val STORED_ANSWERS = OnboardingAnswersDto(
    goal = "planLongTerm",
    painPoints = listOf("scattered"),
    holdingsPreference = listOf("bonds"),
    spendingPreference = listOf("dining")
)

/** The calls that give a state, which [OnboardingStateRepository.state] takes. */
private val STATE_CALLS: List<Pair<String, suspend OnboardingStateRepository.() -> Unit>> = listOf(
    "refresh" to { refresh() },
    "patch" to { patch(OnboardingPatchRequest(guidedStartDismissed = true)) },
    "recordFunnelStep" to { recordFunnelStep(OnboardingFunnelStep.BUDGET) },
    "completeFunnel" to { completeFunnel() }
)

class OnboardingStateRepositoryImplTest {
    @get:Rule
    internal val server = OnboardingServer()

    private val state get() = server.repository.state.value

    private fun RecordedRequest.assertIs(method: String, path: String, body: String?) {
        assertEquals(method, this.method)
        assertEquals(path, url.encodedPath)
        assertNull(url.query)
        assertEquals("Bearer token-123", headers["Authorization"])
        assertEquals(body, this.body?.utf8())
    }

    /** Leaves the repository with a state, as after the first read. */
    private fun knowTheState() {
        server.answer(200, AT_IMPORT)
        server.run { server.repository.refresh() }
        server.request()
    }

    @Test
    fun aFunnelStepIsWrittenAloneAndTheAnswerIsTheState() {
        server.answer(200, AT_IMPORT)

        server.run { server.repository.recordFunnelStep(OnboardingFunnelStep.IMPORT) }

        server.request().assertIs("PATCH", "/v1/onboarding", """{"funnelStep":"import"}""")
        assertEquals(IMPORT_STATE, state)
    }

    @Test
    fun theEndOfTheFunnelIsWritten() {
        server.answer(200, AT_IMPORT)

        server.run { server.repository.completeFunnel() }

        server.request().assertIs("PATCH", "/v1/onboarding", """{"funnelCompleted":true}""")
        assertEquals(IMPORT_STATE, state)
    }

    @Test
    fun theStateIsRead() {
        server.answer(200, AT_IMPORT)

        assertEquals(IMPORT_STATE, server.run { server.repository.refresh() })

        server.request().assertIs("GET", "/v1/onboarding", null)
        assertEquals(IMPORT_STATE, state)
    }

    @Test
    fun aStateThatCannotBeReadIsNullAndWhatWasKnownStays() {
        knowTheState()

        listOf(500 to """{"error":true,"reason":"Internal Server Error"}""", 200 to "not JSON").forEach {
            server.answer(it.first, it.second)

            assertNull(server.run { server.repository.refresh() })
            assertEquals(IMPORT_STATE, state)
        }
    }

    @Test
    fun aPatchThatFailsThrows() {
        knowTheState()
        server.answer(400, """{"error":true,"reason":"funnelCompleted is one-way"}""")

        val failure = assertThrows(ApiException::class.java) {
            server.run { server.repository.patch(OnboardingPatchRequest(funnelCompleted = false)) }
        }

        assertEquals("funnelCompleted is one-way", failure.message)
        assertEquals(IMPORT_STATE, state)
    }

    @Test
    fun aFailedWriteOfTheFunnelIsNotAnError() {
        knowTheState()
        val writes: List<suspend OnboardingStateRepository.() -> Unit> = listOf(
            { recordFunnelStep(OnboardingFunnelStep.BUDGET) },
            { completeFunnel() }
        )

        writes.forEach { write ->
            server.answer(400, """{"error":true,"reason":"Unknown funnel step budget"}""")
            server.run { server.repository.write() }
            server.disconnect()
            server.run { server.repository.write() }
        }

        assertEquals(IMPORT_STATE, state)
        assertEquals("One request each, after that of the read", 5, server.requests)
    }

    @Test
    fun resetForgetsTheState() {
        knowTheState()

        server.repository.reset()

        assertNull(state)
    }

    @Test
    fun theEndOfASessionForgetsTheState() {
        knowTheState()

        (server.repository as SessionLifecycleObserver).onDidInvalidate()

        assertNull(state)
    }

    /** The answer is that of the one who has just signed out. */
    @Test
    fun anAnswerThatComesAfterResetIsNotKept() {
        STATE_CALLS.forEach { (name, call) ->
            knowTheState()

            server.run {
                val asked = async(start = CoroutineStart.UNDISPATCHED) { server.repository.call() }
                server.request()
                server.repository.reset()
                server.answer(200, AT_BUDGET)
                asked.await()
            }

            assertNull(name, state)
        }
    }

    @Test
    fun aReadThatIsOvertakenByResetGivesNothing() {
        val read = server.run {
            val asked = async(start = CoroutineStart.UNDISPATCHED) { server.repository.refresh() }
            server.request()
            server.repository.reset()
            server.answer(200, AT_BUDGET)
            asked.await()
        }

        assertNull(read)
    }

    @Test
    fun theNextSessionHasItsOwnState() {
        knowTheState()
        server.repository.reset()

        server.answer(200, AT_BUDGET)
        server.run { server.repository.refresh() }

        assertEquals("budget", state?.funnelStep)
    }

    @Test
    fun aCancelledCallStaysCancelled() {
        val save: suspend OnboardingStateRepository.() -> Unit = { saveAnswers(ANSWERS) }
        (STATE_CALLS + ("saveAnswers" to save)).forEach { (name, call) ->
            var returned = false
            var thrown: Throwable? = null

            server.run {
                val asked = launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        server.repository.call()
                        returned = true
                    } catch (e: CancellationException) {
                        thrown = e
                        throw e
                    }
                }
                server.request()
                asked.cancel()
                asked.join()
            }

            assertFalse(name, returned)
            assertTrue(name, thrown != null)
        }
    }

    @Test
    fun theAnswersArePutAndTheStoredOnesComeBack() {
        knowTheState()

        listOf(201, 200).forEach { status ->
            server.answer(status, STORED)

            assertEquals(STORED_ANSWERS, server.run { server.repository.saveAnswers(ANSWERS) })

            val request = server.request()
            val sent = NorviqJson.parseToJsonElement(checkNotNull(request.body).utf8()).jsonObject
            assertEquals(
                listOf("goal", "holdingsPreference", "painPoints", "spendingPreference"),
                sent.keys.sorted()
            )
            request.assertIs("PUT", "/v1/onboarding/answers", STORED)
            assertEquals("The state is another matter", IMPORT_STATE, state)
        }
    }

    @Test
    fun answersThatTheServerRefusesSayWhy() {
        server.answer(400, """{"error":true,"reason":"Unknown goal x"}""")

        val failure = assertThrows(ApiException::class.java) {
            server.run { server.repository.saveAnswers(ANSWERS) }
        }

        assertEquals("Unknown goal x", failure.message)
        assertEquals(400, (failure.error as ApiError.Http).status)
        assertFalse("A report must not say what was answered", "Unknown goal" in failure.report)
    }

    @Test
    fun theAnswersAreSentOnce() {
        // The second is for a second attempt, which must not come.
        repeat(2) { server.answer(503) }

        assertThrows(ApiException::class.java) { server.run { server.repository.saveAnswers(ANSWERS) } }

        assertEquals(1, server.requests)
    }

    /** OkHttp prints what Retrofit keeps on a request, which is the method and its arguments. */
    @Test
    fun aRequestWithAnswersCanBeLogged() {
        server.answer(200, STORED)

        val sent = server.sentBy { saveAnswers(ANSWERS) }.toString()

        assertTrue(sent, "OnboardingApi.saveAnswers() [OnboardingAnswersRequest(" in sent)
        listOf("planLongTerm", "scattered", "bonds", "dining").forEach {
            assertFalse("\"$it\" is in $sent", it in sent)
        }
    }

    @Test
    fun theFunnelIsResumedOnce() {
        val once = FunnelResumedOnce()

        assertTrue(once.take())
        assertFalse(once.take())
        assertFalse(once.take())
    }
}
