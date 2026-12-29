package org.norviq.core.datastore

import java.io.IOException
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The rules of `AuthService.swift`. */
class OnboardingFlagsStoreTest {
    @get:Rule
    internal val fixture = StoreFileFixture("onboarding_flags.preferences_pb")

    /** As a new process makes it. */
    private fun start(): OnboardingFlagsStore =
        DataStoreOnboardingFlagsStore(fixture.openPreferences(ONBOARDING_FLAGS), fixture.log::add)

    private fun <T> OnboardingFlagsStore.run(block: suspend OnboardingFlagsStore.() -> T): T = fixture.run { block() }

    /** Every question, about one user. */
    private suspend fun OnboardingFlagsStore.answers(user: String) = listOf(
        hasCompletedInitialImport(user),
        hasCompletedQuestionnaire(user),
        requiresQuestionnaire(user),
        hasPendingSignup(user)
    )

    private suspend fun OnboardingFlagsStore.markAll(user: String) {
        markInitialImportCompleted(user)
        markQuestionnaireRequired(user)
        markPendingSignup(user)
    }

    @Test
    fun aSignUpIsFoundByItsEmailHoweverItIsWritten() {
        start().run { markPendingSignup(" New.User@Example.COM ") }

        start().run {
            assertTrue(hasPendingSignup("new.user@example.com"))
            assertTrue(hasPendingSignup(" NEW.USER@example.com "))
            assertFalse(hasPendingSignup("other@example.com"))
        }
    }

    @Test
    fun aSignUpIsForgottenByItsEmailHoweverItIsWritten() {
        start().run {
            markPendingSignup("new.user@example.com")
            markPendingSignup("other@example.com")
            clearPendingSignup(" New.User@Example.COM ")
            clearPendingSignup("nobody@example.com")
        }

        start().run {
            assertFalse(hasPendingSignup("new.user@example.com"))
            assertTrue(hasPendingSignup("other@example.com"))
        }
    }

    @Test
    fun aQuestionnaireIsRequiredUntilItIsCompleted() {
        start().run {
            markQuestionnaireRequired(" user-1\n")
            assertTrue(requiresQuestionnaire("user-1"))
            assertTrue(requiresQuestionnaire("\tuser-1 "))
            assertFalse(hasCompletedQuestionnaire("user-1"))
            assertFalse(requiresQuestionnaire("user-2"))

            markQuestionnaireCompleted("user-1 ")
            assertFalse(requiresQuestionnaire("user-1"))
        }

        start().run {
            assertFalse(requiresQuestionnaire("user-1"))
            assertTrue(hasCompletedQuestionnaire(" user-1"))
            assertFalse(hasCompletedQuestionnaire("user-2"))
        }
    }

    @Test
    fun aCompletedQuestionnaireIsNeverRequiredAgain() {
        start().run { markQuestionnaireCompleted("user-1") }
        val saved = fixture.file.readBytes().toList()

        start().run {
            markQuestionnaireRequired("user-1")

            assertFalse(requiresQuestionnaire("user-1"))
            assertTrue(hasCompletedQuestionnaire("user-1"))
        }
        assertEquals("Nothing was changed", saved, fixture.file.readBytes().toList())
    }

    @Test
    fun anImportIsFoundByTheIdAsItIsGiven() {
        start().run { markInitialImportCompleted("USER-1") }

        start().run {
            assertTrue(hasCompletedInitialImport("USER-1"))
            listOf(" USER-1", "user-1", "USER-2").forEach { assertFalse(it, hasCompletedInitialImport(it)) }
        }
    }

    @Test
    fun onlyTheImportsAreForgottenForATest() {
        start().run {
            listOf("user-1", "user-2").forEach { markAll(it) }
            markQuestionnaireCompleted("user-2")
            clearInitialImport()
        }

        start().run {
            assertEquals(listOf(false, false, true, true), answers("user-1"))
            assertEquals(listOf(false, true, false, true), answers("user-2"))
        }
    }

    @Test
    fun nothingIsKnownOrSavedAboutABlankName() {
        start().run {
            listOf("", " ", "\t\n").forEach {
                markAll(it)
                markQuestionnaireCompleted(it)
                clearPendingSignup(it)

                assertEquals(List(4) { false }, answers(it))
            }
        }
        assertFalse(fixture.file.exists())
    }

    @Test
    fun marksMadeAtTheSameTimeAreAllKept() {
        val users = List(20) { "user-$it" }
        val store = start()

        fixture.run { users.map { launch { store.markAll(it) } }.joinAll() }

        start().run { users.forEach { assertEquals(it, listOf(true, false, true, true), answers(it)) } }
    }

    @Test
    fun aDamagedFileKnowsNobodyAndCanBeWrittenAgain() {
        fixture.damage()
        start().run {
            assertEquals(List(4) { false }, answers("user-1"))
            markAll("user-1")
        }

        start().run { assertEquals(listOf(true, false, true, true), answers("user-1")) }
        assertEquals(listOf("onboarding_flags damaged: androidx.datastore.core.CorruptionException"), fixture.log)
    }

    @Test
    fun aFileThatCannotBeReadKnowsNobodyAndLosesNothing() {
        start().run { markAll("user-1") }
        val store = start()

        fixture.whileUnreadable {
            store.run { assertEquals(List(4) { false }, answers("user-1")) }
            assertThrows(IOException::class.java) { store.run { markPendingSignup("user-2") } }
        }

        assertEquals(List(4) { "onboarding_flags not read: java.io.IOException" }, fixture.log)
        store.run { assertEquals(listOf(true, false, true, true), answers("user-1")) }
    }
}
