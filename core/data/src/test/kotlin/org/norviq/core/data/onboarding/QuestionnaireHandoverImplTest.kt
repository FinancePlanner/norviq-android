package org.norviq.core.data.onboarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.norviq.core.data.atOnce
import org.norviq.core.model.onboarding.OnboardingAnswersRequest

private const val ALICE = "0F8FAD5B-D9CB-469F-A165-70867728950E"
private const val BOB = "7C9E6679-7425-40DE-944B-E07FC1F90AE7"

private val ANSWERS = OnboardingAnswersRequest(goal = "planLongTerm")
private val OTHER_ANSWERS = OnboardingAnswersRequest(goal = "saveSpendSmarter")
private val SUMMARY = QuestionnaireSummary("planLongTerm", 1, 2, 3, listOf("VTI", "AAPL"))
private val OTHER_SUMMARY = QuestionnaireSummary("saveSpendSmarter", 3, 2, 1, emptyList())

class QuestionnaireHandoverImplTest {
    private val handover = QuestionnaireHandoverImpl()

    @Test
    fun withoutAnOfferThereIsNothing() {
        assertNull(handover.bind(ALICE))
        assertFalse(handover.isFor(ALICE))
        assertNull(handover.take(ALICE))
    }

    @Test
    fun anOfferIsNobodysBeforeItIsBound() {
        handover.offer(ANSWERS, SUMMARY)

        assertFalse(handover.isFor(ALICE))
        assertNull(handover.take(ALICE))
    }

    @Test
    fun theOfferGoesToWhoeverSignsIn() {
        handover.offer(ANSWERS, SUMMARY)

        assertEquals(ANSWERS, handover.bind(ALICE))

        assertTrue(handover.isFor(ALICE))
        assertFalse(handover.isFor(BOB))
        assertNull(handover.take(BOB))
        assertEquals("Bob has not used it up", SUMMARY, handover.take(ALICE))
    }

    @Test
    fun theSummaryIsTakenOnce() {
        handover.offer(ANSWERS, SUMMARY)
        handover.bind(ALICE)

        assertEquals(SUMMARY, handover.take(ALICE))

        assertNull(handover.take(ALICE))
        assertFalse(handover.isFor(ALICE))
    }

    @Test
    fun aSecondOfferReplacesTheFirst() {
        handover.offer(ANSWERS, SUMMARY)
        handover.offer(OTHER_ANSWERS, OTHER_SUMMARY)

        assertEquals(OTHER_ANSWERS, handover.bind(ALICE))
        assertEquals(OTHER_SUMMARY, handover.take(ALICE))
    }

    @Test
    fun aClearedOfferIsGone() {
        handover.offer(ANSWERS, SUMMARY)
        handover.clear()

        assertNull(handover.bind(ALICE))
        assertFalse(handover.isFor(ALICE))
    }

    @Test
    fun clearLeavesWhatIsBound() {
        handover.offer(ANSWERS, SUMMARY)
        handover.bind(ALICE)
        handover.clear()

        assertEquals(SUMMARY, handover.take(ALICE))
    }

    @Test
    fun theEndOfASessionDropsWhatIsBoundAndLeavesAnOffer() {
        handover.offer(ANSWERS, SUMMARY)
        handover.bind(ALICE)
        handover.offer(OTHER_ANSWERS, OTHER_SUMMARY)

        handover.onDidInvalidate()

        assertFalse(handover.isFor(ALICE))
        assertNull(handover.take(ALICE))
        assertEquals(OTHER_ANSWERS, handover.bind(BOB))
    }

    /** Alice's session was never said to be over. */
    @Test
    fun theNextUserTakesThePlaceOfTheOneBefore() {
        handover.offer(ANSWERS, SUMMARY)
        handover.bind(ALICE)
        handover.offer(OTHER_ANSWERS, OTHER_SUMMARY)

        assertEquals(OTHER_ANSWERS, handover.bind(BOB))

        assertFalse(handover.isFor(ALICE))
        assertNull(handover.take(ALICE))
        assertEquals(OTHER_SUMMARY, handover.take(BOB))
    }

    @Test
    fun anOfferIsBoundOnceAndTheFirstUserKeepsIt() {
        handover.offer(ANSWERS, SUMMARY)
        handover.bind(ALICE)

        assertNull(handover.bind(BOB))

        assertFalse(handover.isFor(BOB))
        assertEquals(SUMMARY, handover.take(ALICE))
    }

    @Test
    fun askedFromManyThreadsItGivesEverythingOnce() {
        repeat(100) {
            handover.offer(ANSWERS, SUMMARY)

            assertEquals(listOf(ANSWERS), atOnce(List(4) { { handover.bind(ALICE) } }).filterNotNull())
            assertEquals(listOf(SUMMARY), atOnce(List(4) { { handover.take(ALICE) } }).filterNotNull())
        }
    }

    @Test
    fun aSummaryCanBeLogged() {
        assertEquals(
            "QuestionnaireSummary(goal=***, painCount=***, holdingsCount=***, leakCount=***, demoPicks=***)",
            SUMMARY.toString()
        )
    }
}
