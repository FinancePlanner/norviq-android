package org.norviq.core.analytics.sinks

import android.content.Context
import android.content.SharedPreferences
import android.telephony.TelephonyManager
import com.posthog.PersonProfiles
import com.posthog.PostHogEvent
import com.posthog.PostHogInterface
import com.posthog.android.PostHogAndroidConfig
import com.posthog.internal.PostHogContext
import com.posthog.internal.PostHogPreferences
import com.posthog.internal.PostHogSerializer
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import java.io.File
import java.util.concurrent.Executor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.core.analytics.ALICE
import org.norviq.core.analytics.ALICE_UPPER
import org.norviq.core.analytics.BOB
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class PostHogSinkTest {
    /** Who the SDK takes the user for. It makes up somebody new when it is reset. */
    private var known = "anonymous"
    private val client =
        mockk<PostHogInterface>(relaxed = true) {
            every { distinctId() } answers { known }
            every { reset() } answers { known = "anonymous after $known" }
        }
    private val preferences = mockk<PostHogPreferences>(relaxed = true)
    private val context = RuntimeEnvironment.getApplication()
    private lateinit var config: PostHogAndroidConfig
    private val sink =
        PostHogSink(context, "dummy", client) {
            config = it
            it.cachePreferences = preferences
        }

    /** What the SDK would send of [event], or null if a hook drops it. An error in a hook is for the SDK to catch. */
    private fun PostHogAndroidConfig.sends(event: PostHogEvent) =
        beforeSendList.fold<_, PostHogEvent?>(event) { before, hook -> before?.let(hook::run) }

    private fun event(name: String, properties: Map<String, Any>, distinctId: String = "somebody") =
        PostHogEvent(name, distinctId, properties.toMutableMap())

    /** Everything the SDK can say about this phone, from its own class. No public way leads there without a start. */
    private fun sdkContext(): Map<String, Any> {
        shadowOf(context.getSystemService(TelephonyManager::class.java)).setNetworkOperatorName("Carrier")
        System.setProperty("http.agent", "Dalvik/2.1.0 (Linux; U; Android 16; Pixel Build/BP2A)")
        val made =
            Class.forName("com.posthog.android.internal.PostHogAndroidContext").declaredConstructors
                .single { it.parameterCount == 5 }
                .apply { isAccessible = true }
                .newInstance(
                    context,
                    postHogConfig("dummy"),
                    { context.packageManager.getPackageInfo(context.packageName, 0).apply { versionName = "0.1.0" } },
                    { mapOf("\$network_wifi" to true, "\$network_cellular" to false) },
                    Executor(Runnable::run)
                ) as PostHogContext
        return made.getStaticContext() + made.getDynamicContext() + made.getSdkInfo()
    }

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
        assertTrue(sink.accepts.lists)
        assertTrue(sink.accepts.identity)
    }

    @Test
    fun startsWithItsSettings() {
        sink.start(signedOut = false)

        assertEquals("https://eu.i.posthog.com", config.host)
        assertFalse(config.surveys)
        verify(exactly = 0) { client.reset() }
    }

    @After
    fun forgetTheUserAgent() {
        System.clearProperty("http.agent")
    }

    /** The properties the SDK is given for an event of ours. */
    private fun captured(event: String, properties: Map<String, Any>): Map<String, Any> {
        val given = slot<Map<String, Any>>()
        sink.track(event, properties)
        verify { client.capture(event, properties = capture(given)) }
        return given.captured
    }

    @Test
    fun ofWhatTheSdkAddsOnlyTheListedFieldsLeave() {
        val phone = sdkContext()
        val dropped =
            setOf(
                "\$app_name",
                "\$app_namespace",
                "\$device_name",
                "\$is_emulator",
                "\$is_sideloaded",
                "\$network_carrier",
                "\$network_cellular",
                "\$network_wifi",
                "\$raw_user_agent",
                "\$screen_density",
                "\$user_agent"
            )
        val kept =
            setOf(
                "\$app_build",
                "\$app_version",
                "\$device_manufacturer",
                "\$device_model",
                "\$device_type",
                "\$lib",
                "\$lib_version",
                "\$locale",
                "\$os_name",
                "\$os_version",
                "\$screen_height",
                "\$screen_width",
                "\$timezone"
            )
        assertEquals("a field of the SDK that nobody decided on", dropped + kept, phone.keys)

        val sent = checkNotNull(postHogConfig("dummy").sends(event("one of ours", phone)))

        assertEquals(phone.filterKeys { it in kept }, sent.properties)
    }

    @Test
    fun whatPostHogNeedsToWorkLeaves() {
        val needed =
            mapOf(
                "\$session_id" to "s",
                "\$is_identified" to true,
                "\$anon_distinct_id" to "a",
                "\$geoip_disable" to true
            )
        val unknown =
            mapOf(
                "\$set" to mapOf("a" to 1),
                "\$set_once" to mapOf("a" to 1),
                "\$screen_name" to "Main",
                "\$sdk_debug_pending_queue_size" to 3,
                "invented_later" to "x"
            )
        val event = event("\$identify", needed + unknown)
        event.options = mutableMapOf("process_person_profile" to false, "invented_later" to "x")

        val sent = checkNotNull(postHogConfig("dummy").sends(event))

        assertEquals(needed, sent.properties)
        assertEquals(mapOf("process_person_profile" to false), sent.options)
        assertEquals("the rest is the same event", event.copy(properties = null), sent.copy(properties = null))
    }

    @Test
    fun theLifecycleEventsTellTheVersionAndWhetherTheAppCameBack() {
        val told =
            mapOf(
                "version" to "2",
                "build" to 2L,
                "previous_version" to "1",
                "previous_build" to 1L,
                "from_background" to true
            )

        listOf(
            "Application Installed",
            "Application Updated",
            "Application Opened",
            "Application Backgrounded"
        ).forEach {
            val sent = postHogConfig("dummy").sends(event(it, told + ("invented_later" to "x")))

            assertEquals(it, told, sent?.properties)
        }
    }

    /** Whatever they are called, also as the SDK's own. */
    @Test
    fun ourOwnPropertiesLeaveAsTheyAre() {
        val ours = mapOf("symbol" to "NVDA", "count" to 3, "from_background" to true, "\$locale" to "mine")
        val sdk = mapOf("\$locale" to "en-US", "\$timezone" to "Europe/Lisbon", "invented_later" to "x")

        val sent = postHogConfig("dummy").sends(event("viewed", sdk + captured("viewed", ours)))

        assertEquals(ours + ("\$timezone" to "Europe/Lisbon"), sent?.properties)
    }

    /** As the SDK writes an event to its queue and to the server, with its own serializer. */
    @Test
    fun aListLeavesAsAJsonArrayInItsOrder() {
        val config = postHogConfig("dummy")
        val ours = mapOf("values" to listOf("scattered", "overweight"), "none" to emptyList<String>())

        val sent = checkNotNull(config.sends(event("onboarding.answered", captured("onboarding.answered", ours))))
        // By name: the SDK brings Gson along for the runtime alone.
        val serializer = PostHogSerializer(config)
        val gson = checkNotNull(serializer.javaClass.getMethod("getGson").invoke(serializer))
        val written = gson.javaClass.getMethod("toJson", Any::class.java).invoke(gson, sent) as String

        assertTrue(written, """"values":["scattered","overweight"]""" in written)
        assertTrue(written, """"none":[]""" in written)
    }

    /** The SDK drops an event whose hook throws. One that caught its own error would let the event pass. */
    @Test
    fun anErrorInTheHookReachesTheSdk() {
        val broken = mockk<MutableMap<String, Any>>(relaxed = true) {
            every { entries } throws
                IllegalStateException("x")
        }

        assertThrows(IllegalStateException::class.java) {
            postHogConfig("dummy").sends(PostHogEvent("viewed", "somebody", broken))
        }
    }

    /** The SDK reports that the app was opened as it starts, or a moment later from the main thread. */
    @Test
    fun whoSignedOutBeforeTheStartIsNotReported() {
        known = ALICE_UPPER
        val opened = event("Application Opened", emptyMap(), ALICE_UPPER)
        val sentMeanwhile = mutableListOf<PostHogEvent?>()
        every { client.reset() } answers {
            sentMeanwhile += config.sends(opened)
            known = "anonymous after $known"
        }
        val sink =
            PostHogSink(context, "dummy", client) {
                config = it
                it.cachePreferences = preferences
                sentMeanwhile += it.sends(opened)
            }

        sink.start(signedOut = true)

        verifyOrder {
            preferences.remove("deviceId")
            client.reset()
        }
        assertEquals(listOf(null, null), sentMeanwhile)
        assertNull("still on its way when the reset was done", config.sends(opened))
        assertNotNull("the next one", config.sends(event("Application Opened", emptyMap(), "new and anonymous")))

        sink.identify(BOB)
        assertNull("still on its way when somebody else signed in", config.sends(opened))
        sink.identify(ALICE_UPPER)
        assertNotNull("she signed in again", config.sends(opened))
    }

    /** Then nobody knows under whom the SDK would report. */
    @Test
    fun ifTheUserCannotBeForgottenNothingIsReported() {
        every { client.reset() } throws IllegalStateException("x")

        runCatching { sink.start(signedOut = true) }

        assertNull(config.sends(event("Application Opened", emptyMap())))
    }

    @Test
    fun identifiesTheUser() {
        known = ALICE

        sink.identify(ALICE)

        verify { client.identify(ALICE) }
        verify(exactly = 0) { client.reset() }
    }

    /** The SDK ignores `identify` while it knows somebody else, and would book Bob's events under Alice. */
    @Test
    fun aUserNeverInheritsTheIdentityOfTheOneBefore() {
        known = ALICE

        sink.identify(BOB)

        verifyOrder {
            client.reset()
            client.identify(BOB)
        }
    }

    /** The SDK keeps the ID of the device, which is the first anonymous ID of whoever used the phone first. */
    @Test
    fun resetForgetsTheUserAndTheDevice() {
        sink.start(signedOut = false)

        sink.reset()

        verifyOrder {
            preferences.remove("deviceId")
            client.reset()
        }
    }

    /** The preferences as the SDK makes them, so that the name of their file is the SDK's too. */
    private fun sinkWithRealPreferences(): PostHogSink {
        val sink = PostHogSink(context, "dummy", client) {
            config = it
            it.cachePreferences =
                Class.forName("com.posthog.android.internal.PostHogSharedPreferences")
                    .getConstructor(
                        Context::class.java,
                        PostHogAndroidConfig::class.java,
                        SharedPreferences::class.java
                    )
                    .newInstance(context, it, null) as PostHogPreferences
        }
        sink.start(signedOut = false)
        val real = checkNotNull(config.cachePreferences)
        real.setValue("distinctId", ALICE)
        every { client.reset() } answers {
            real.clear(emptyList())
            known = "anonymous after $known"
        }
        return sink
    }

    private val savedPreferences = File(context.dataDir, "shared_prefs/posthog-android-dummy.xml")

    /** Waiting for another file than the SDK's would prove nothing, and leave that file behind. */
    @Test
    fun onceResetIsDoneTheUserIsGoneFromTheFileOfTheSdk() {
        val sink = sinkWithRealPreferences()

        sink.reset()

        assertFalse(ALICE in savedPreferences.readText())
        assertEquals(listOf(savedPreferences), savedPreferences.parentFile?.listFiles()?.toList())
    }

    /** The SDK leaves the writing to another thread. A process that ends before it did starts again as the old user. */
    @Test
    fun resetFailsIfItCannotBeSaved() {
        val sink = sinkWithRealPreferences()
        val folder = checkNotNull(savedPreferences.parentFile).apply { mkdirs() }
        assertTrue(folder.setWritable(false))
        assumeFalse("Root writes there all the same", folder.canWrite())
        try {
            assertThrows(IllegalStateException::class.java) { sink.reset() }
        } finally {
            folder.setWritable(true)
        }
        sink.reset()
    }

    /** It ignores the call when it could not start, and at the next launch it would go on as before. */
    @Test
    fun resetFailsIfTheSdkKeepsTheUser() {
        known = ALICE
        every { client.reset() } answers {}

        assertThrows(IllegalStateException::class.java) { sink.reset() }
    }
}
