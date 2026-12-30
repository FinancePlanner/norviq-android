package org.norviq.core.model.onboarding

import java.time.Instant
import kotlinx.serialization.serializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.norviq.core.model.NorviqJson

private const val STATE =
    """{"funnelStep":"budget","funnelCompletedAt":null,"addHoldingCompleted":true,""" +
        """"firstHoldingAt":"2026-09-24T10:00:00Z","setBudgetCompleted":false,"firstBudgetAt":null,""" +
        """"setGoalCompleted":false,"firstGoalAt":null,"guidedStartDismissedAt":null}"""

/** The cases of `OnboardingDTOsTests.swift`, and the wire of the answers and of the guided-start order. */
class OnboardingDtosTest {
    private fun state(body: String) = NorviqJson.decodeFromString(serializer<OnboardingStateDto>(), body)

    private fun sent(patch: OnboardingPatchRequest) =
        NorviqJson.encodeToString(serializer<OnboardingPatchRequest>(), patch)

    private fun sent(answers: OnboardingAnswersRequest) =
        NorviqJson.encodeToString(serializer<OnboardingAnswersRequest>(), answers)

    @Test
    fun theStateIsRead() {
        val expected = OnboardingStateDto(
            funnelStep = "budget",
            addHoldingCompleted = true,
            firstHoldingAt = Instant.parse("2026-09-24T10:00:00Z")
        )

        assertEquals(expected, state(STATE))
        assertNull(state(STATE).guidedStartOrder)
    }

    @Test
    fun everyFieldOfTheStateIsReadByItsName() {
        val body =
            """{"funnelStep":"done","funnelCompletedAt":"2026-01-01T00:00:00Z","addHoldingCompleted":true,""" +
                """"firstHoldingAt":"2026-01-02T00:00:00Z","setBudgetCompleted":true,""" +
                """"firstBudgetAt":"2026-01-03T00:00:00Z","setGoalCompleted":true,""" +
                """"firstGoalAt":"2026-01-04T00:00:00Z","guidedStartDismissedAt":"2026-01-05T00:00:00Z"}"""

        val expected = OnboardingStateDto(
            funnelStep = "done",
            funnelCompletedAt = Instant.parse("2026-01-01T00:00:00Z"),
            addHoldingCompleted = true,
            firstHoldingAt = Instant.parse("2026-01-02T00:00:00Z"),
            setBudgetCompleted = true,
            firstBudgetAt = Instant.parse("2026-01-03T00:00:00Z"),
            setGoalCompleted = true,
            firstGoalAt = Instant.parse("2026-01-04T00:00:00Z"),
            guidedStartDismissedAt = Instant.parse("2026-01-05T00:00:00Z")
        )
        assertEquals(expected, state(body))
    }

    @Test
    fun theOrderOfTheGuidedStartIsKeptAsSent() {
        val order = listOf("set_budget", "a_new_step", "set_goal", "add_holding")
        val body = STATE.dropLast(1) +
            ""","guidedStartOrder":["set_budget","a_new_step","set_goal","add_holding"]}"""

        assertEquals(order, state(body).guidedStartOrder)
    }

    /** It says what the goal is, which is an answer of the user. */
    @Test
    fun theOrderOfTheGuidedStartIsNotPrinted() {
        val printed = OnboardingStateDto(funnelStep = "budget", guidedStartOrder = listOf("set_budget")).toString()

        assertFalse(printed, "set_budget" in printed)
        assertTrue(printed, "funnelStep=budget" in printed)
    }

    @Test
    fun aStateWithoutItsOptionalKeysHasTheDefaults() {
        assertEquals(OnboardingStateDto(), state("{}"))
        assertEquals(
            OnboardingStateDto(setBudgetCompleted = true),
            state("""{"addHoldingCompleted":false,"setBudgetCompleted":true,"setGoalCompleted":false}""")
        )
    }

    @Test
    fun aPatchSendsOnlyWhatIsSet() {
        assertEquals(
            """{"guidedStartDismissed":true}""",
            sent(OnboardingPatchRequest(guidedStartDismissed = true))
        )
        assertEquals("""{"funnelStep":"import"}""", sent(OnboardingPatchRequest(funnelStep = "import")))
        assertEquals("""{"funnelCompleted":true}""", sent(OnboardingPatchRequest(funnelCompleted = true)))
    }

    @Test
    fun theStepsOfTheFunnelHaveTheNamesOfTheServer() {
        assertEquals(
            listOf("questionnaire", "paywall", "welcome", "import", "budget", "done"),
            OnboardingFunnelStep.entries.map { it.wire }
        )
        OnboardingFunnelStep.entries.forEach { assertEquals(it, OnboardingFunnelStep.fromWire(it.wire)) }
        assertNull(OnboardingFunnelStep.fromWire("later"))
        assertNull(OnboardingFunnelStep.fromWire(null))
    }

    @Test
    fun answersAreSentWithoutReplace() {
        val answers = OnboardingAnswersRequest(
            goal = "seeWhereMoneyGoes",
            painPoints = listOf("scattered", "forgetExpenses"),
            holdingsPreference = listOf("indexFunds", "bonds"),
            spendingPreference = listOf("dining", "travel")
        )

        assertEquals(
            """{"goal":"seeWhereMoneyGoes","painPoints":["scattered","forgetExpenses"],""" +
                """"holdingsPreference":["indexFunds","bonds"],"spendingPreference":["dining","travel"]}""",
            sent(answers)
        )
    }

    @Test
    fun emptyListsOfAnswersAreSent() {
        assertEquals(
            """{"goal":"justLooking","painPoints":[],"holdingsPreference":[],"spendingPreference":[]}""",
            sent(OnboardingAnswersRequest(goal = "justLooking"))
        )
    }

    @Test
    fun answersAreEmptyWithoutAnAnswer() {
        assertTrue(OnboardingAnswersRequest().isEmpty)
        listOf(
            OnboardingAnswersRequest(goal = "justLooking"),
            OnboardingAnswersRequest(painPoints = listOf("scattered")),
            OnboardingAnswersRequest(holdingsPreference = listOf("bonds")),
            OnboardingAnswersRequest(spendingPreference = listOf("dining"))
        ).forEach { assertFalse(it.toString(), it.isEmpty) }
    }

    @Test
    fun storedAnswersAreRead() {
        val body =
            """{"goal":"control_spending","painPoints":["scattered"],"holdingsPreference":[],""" +
                """"spendingPreference":[],"updatedAt":"2026-12-01T09:00:00Z"}"""

        val expected = OnboardingAnswersDto(
            goal = "control_spending",
            painPoints = listOf("scattered"),
            updatedAt = Instant.parse("2026-12-01T09:00:00Z")
        )
        assertEquals(expected, NorviqJson.decodeFromString(serializer<OnboardingAnswersDto>(), body))
    }

    /** As the server answers when nothing is stored: no goal and no date. */
    @Test
    fun noStoredAnswersAreRead() {
        val body = """{"painPoints":[],"holdingsPreference":[],"spendingPreference":[]}"""

        assertEquals(
            OnboardingAnswersDto(),
            NorviqJson.decodeFromString(serializer<OnboardingAnswersDto>(), body)
        )
    }

    /** A request prints its body, for Retrofit keeps the arguments of a call on it. So a log can have all of this. */
    @Test
    fun noAnswerIsPrinted() {
        listOf(
            OnboardingAnswersRequest("secret-1", listOf("secret-2"), listOf("secret-3"), listOf("secret-4")),
            OnboardingAnswersDto("secret-1", listOf("secret-2"), listOf("secret-3"), listOf("secret-4"))
        ).forEach {
            assertFalse("$it", "secret" in "$it")
        }
    }
}
