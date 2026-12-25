package org.norviq.core.analytics.sinks

import com.posthog.PersonProfiles
import com.posthog.PostHogInterface
import com.posthog.android.PostHogAndroidConfig
import com.posthog.internal.PostHogPreferences
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.core.analytics.ALICE
import org.norviq.core.analytics.BOB
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PostHogSinkTest {
    private val client = mockk<PostHogInterface>(relaxed = true)
    private val preferences = mockk<PostHogPreferences>(relaxed = true)
    private val sink =
        PostHogSink(RuntimeEnvironment.getApplication(), "dummy", client) { it.cachePreferences = preferences }

    @Test
    fun onlyLifecycleEventsAreCollectedByTheSdk() {
        val config = postHogConfig("dummy")

        assertEquals("dummy", config.projectToken)
        assertEquals("https://eu.i.posthog.com", config.host)
        assertTrue(config.captureApplicationLifecycleEvents)

        assertFalse("screens", config.captureScreenViews)
        assertFalse("deep links", config.captureDeepLinks)
        assertFalse("taps", config.captureElementInteractions)
        assertFalse("rage clicks", config.captureRageClicks)
        assertFalse("dead clicks", config.captureDeadClicks)
        assertFalse("push subscriptions", config.capturePushNotificationSubscriptions)
        assertFalse("opened pushes", config.capturePushNotificationOpened)
        assertFalse("surveys", config.surveys)
        assertFalse("replay", config.sessionReplay)
        assertFalse("replay of the log", config.sessionReplayConfig.captureLogcat)
        assertFalse("replay of touches", config.sessionReplayConfig.captureTouches)
        assertFalse("crashes", config.errorTrackingConfig.autoCapture)
        assertFalse("native crashes", config.errorTrackingConfig.captureNativeCrashes)
        assertFalse("steps before a crash", config.errorTrackingConfig.exceptionSteps.enabled)
    }

    @Test
    fun noFlagIsAskedForAndNobodyIsLookedUp() {
        val config = postHogConfig("dummy")

        assertFalse(config.preloadFeatureFlags)
        assertFalse(config.sendFeatureFlagEvent)
        assertFalse(config.setDefaultPersonProperties)
        assertTrue("no place from the IP address", config.disableGeoIp)
        assertEquals(PersonProfiles.IDENTIFIED_ONLY, config.personProfiles)
        assertFalse("a new anonymous ID after signing out", config.reuseAnonymousId)
        assertFalse(config.debug)
    }

    @Test
    fun takesEveryEventWithItsPropertiesAndTheUser() {
        listOf("App Launched", "discord_link_clicked", "whatever comes next").forEach {
            assertTrue(it, sink.accepts.event(it))
        }
        assertTrue(sink.accepts.properties)
        assertTrue(sink.accepts.identity)
    }

    @Test
    fun startsWithItsSettings() {
        val started = mutableListOf<PostHogAndroidConfig>()

        PostHogSink(RuntimeEnvironment.getApplication(), "dummy", client, started::add).start()

        assertEquals("https://eu.i.posthog.com", started.single().host)
        assertFalse(started.single().surveys)
    }

    @Test
    fun passesEventsOn() {
        sink.track("stock_detail_viewed", mapOf("symbol" to "NVDA"))

        verify { client.capture("stock_detail_viewed", properties = mapOf("symbol" to "NVDA")) }
    }

    @Test
    fun identifiesTheUser() {
        every { client.distinctId() } returns ALICE

        sink.identify(ALICE)

        verify { client.identify(ALICE) }
        verify(exactly = 0) { client.reset() }
    }

    /** The SDK ignores `identify` while it knows somebody else, and would book Bob's events under Alice. */
    @Test
    fun aUserNeverInheritsTheIdentityOfTheOneBefore() {
        every { client.distinctId() } returns ALICE

        sink.identify(BOB)

        verifyOrder {
            client.reset()
            client.identify(BOB)
        }
    }

    /** The SDK keeps the ID of the device, which is the first anonymous ID of whoever used the phone first. */
    @Test
    fun resetForgetsTheUserAndTheDevice() {
        sink.start()

        sink.reset()

        verifyOrder {
            preferences.remove("deviceId")
            client.reset()
        }
    }
}
