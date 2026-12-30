package org.norviq.core.domain.onboarding

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test
import org.norviq.core.model.onboarding.OnboardingStateDto

private val FINISHED = Instant.ofEpochSecond(1_800_000_000)

private val HOME = FunnelRoute(requiresQuestionnaire = false, requiresImport = false, repairCompletion = false)
private val PAYWALL = FunnelRoute(requiresQuestionnaire = true, requiresImport = true, repairCompletion = false)
private val PAYWALL_ALONE =
    FunnelRoute(requiresQuestionnaire = true, requiresImport = false, repairCompletion = false)
private val IMPORT = FunnelRoute(requiresQuestionnaire = false, requiresImport = true, repairCompletion = false)
private val HOME_AND_REPAIR =
    FunnelRoute(requiresQuestionnaire = false, requiresImport = false, repairCompletion = true)

/**
 * The cases of `OnboardingFunnelRoutingTests.swift`, except the one of `FunnelResumedOnce`, which is in `core/data`,
 * and some that iOS has no test of: a step that this build does not know, one that is done though the funnel is not,
 * and two more of the flags of the device.
 */
class OnboardingFunnelRoutingTest {
    private fun route(
        server: OnboardingStateDto?,
        questionnaire: Boolean,
        imported: Boolean,
        hasUserId: Boolean = true
    ) = OnboardingFunnelRouting.route(server, questionnaire, imported, hasUserId)

    private fun at(step: String?) = OnboardingStateDto(funnelStep = step)

    @Test
    fun aFinishedFunnelGoesHomeWhateverTheDeviceRemembers() {
        val finished = OnboardingStateDto(funnelStep = "budget", funnelCompletedAt = FINISHED)

        assertEquals(HOME, route(finished, questionnaire = true, imported = false))
    }

    @Test
    fun aFunnelLeftAtThePaywallResumesThere() {
        listOf("questionnaire", "paywall").forEach {
            assertEquals(it, PAYWALL, route(at(it), questionnaire = false, imported = true))
        }
    }

    @Test
    fun aFunnelLeftAfterThePaywallResumesInTheImport() {
        listOf("welcome", "import", "budget", "done").forEach {
            assertEquals(it, IMPORT, route(at(it), questionnaire = false, imported = true))
        }
    }

    @Test
    fun withoutAServerStepSomebodyWhoHasNotImportedGoesToTheImport() {
        assertEquals(IMPORT, route(at(null), questionnaire = false, imported = false))
    }

    @Test
    fun whoFinishedOnThisDeviceBeforeTheServerKeptCountGoesHomeAndRepairsIt() {
        assertEquals(HOME_AND_REPAIR, route(at(null), questionnaire = false, imported = true))
    }

    @Test
    fun withoutTheServerTheDeviceFlagsDecide() {
        assertEquals(HOME, route(null, questionnaire = false, imported = true))
        assertEquals(IMPORT, route(null, questionnaire = false, imported = true, hasUserId = false))
        assertEquals(IMPORT, route(null, questionnaire = false, imported = false))
        assertEquals(PAYWALL_ALONE, route(null, questionnaire = true, imported = true))
    }

    @Test
    fun aServerStepPastThePaywallOutranksAStaleFlagOfTheDevice() {
        assertEquals(IMPORT, route(at("import"), questionnaire = true, imported = true))
    }

    @Test
    fun aNewSignUpWithoutAServerStepStillOwesThePaywall() {
        assertEquals(PAYWALL, route(at(null), questionnaire = true, imported = true))
    }

    /** It is not the same as no step: nothing is repaired, though the device has imported. */
    @Test
    fun aStepThatIsNotKnownResumesInTheImport() {
        assertEquals(IMPORT, route(at("later"), questionnaire = false, imported = true))
    }
}
