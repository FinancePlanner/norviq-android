package org.norviq.core.analytics.sinks

import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ProcessLifecycleOwner
import com.telemetrydeck.sdk.TelemetryDeck
import com.telemetrydeck.sdk.TelemetryDeckProvider
import com.telemetrydeck.sdk.TelemetryDeckSignalProcessor
import com.telemetrydeck.sdk.providers.AccessibilityProvider
import com.telemetrydeck.sdk.providers.FileUserIdentityProvider
import com.telemetrydeck.sdk.providers.PlatformContextProvider
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeoutException
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class TelemetryDeckSinkTest {
    private val context = RuntimeEnvironment.getApplication()
    private val log = mutableListOf<String>()
    private val state = TelemetryDeckState(File(context.filesDir, "telemetrydeck"), log::add)
    private val lifecycle = ProcessLifecycleOwner.get().lifecycle as LifecycleRegistry
    private val signals = mutableListOf<String>()

    /** The SDK as the sessions see it: it keeps its state where the builder is told to. */
    private val client =
        mockk<TelemetryDeckSignalProcessor>(relaxed = true) {
            every { storage } returns state.storage
            every { processSignal(any(), any(), any(), any()) } answers { signals += firstArg<String>() }
        }

    @After
    fun stopObserving() {
        state.sessions.stop()
        idle()
        lifecycle.currentState = Lifecycle.State.CREATED
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** The builder has no getters. */
    private fun setting(name: String): Any? {
        val builder = telemetryDeckBuilder(APP_ID, state)
        return TelemetryDeck.Builder::class.java.getDeclaredField(name).apply { isAccessible = true }.get(builder)
    }

    @Test
    fun sendsItsSessionsAndNoTestSignals() {
        assertEquals(UUID.fromString(APP_ID), setting("appID"))
        assertEquals(true, setting("sendNewSessionBeganSignal"))
        assertEquals("a debuggable app would send test signals", false, setting("testMode"))
        assertEquals(false, setting("showDebugLogs"))
        assertEquals("what it keeps can be deleted", state.storage, setting("storage"))
        assertEquals(state.sessions, setting("sessionProvider"))
        assertNull("nobody", setting("defaultUser"))
    }

    /** Bold text, font size, inverted colours: how somebody sees is nobody's business. */
    @Test
    fun accessibilitySettingsStayOnThePhone() {
        val providers = setting("providers") as List<*>

        assertTrue(providers.isNotEmpty())
        assertTrue(providers.all { it is TelemetryDeckProvider })
        assertFalse(providers.any { it is AccessibilityProvider })
    }

    /** Asked in their order, as the SDK does. Whoever adds a field must stand before the one that takes it away. */
    @Test
    fun howTheAppWasInstalledStaysOnThePhone() {
        val shop = mapOf(MARKETPLACE to "com.android.vending")
        val phone = PlatformContextProvider().apply { register(context, client) }.enrich("any", null, shop)
        assertTrue("$phone", SIDELOADED in phone && MARKETPLACE in phone)

        val sent =
            (setting("providers") as List<*>).fold(shop) { payload, provider ->
                (provider as TelemetryDeckProvider).register(context, client)
                provider.enrich("any", null, payload)
            }

        assertEquals("nothing else is missing", setOf(SIDELOADED, MARKETPLACE), phone.keys - sent.keys)
    }

    @Test
    fun aMalformedAppIdIsRefused() {
        assertThrows(IllegalArgumentException::class.java) { telemetryDeckBuilder("dummy", state) }
    }

    @Test
    fun takesNoEventAndNoUser() {
        val sink = TelemetryDeckSink(context, APP_ID, log::add, state) {}

        assertFalse(sink.accepts.event("App Launched"))
        assertFalse(sink.accepts.properties)
        assertFalse(sink.accepts.identity)
    }

    /** The lifecycle takes observers on the main thread alone, and the SDK hides that it refused this one. */
    @Test
    fun sessionsAreCountedAlthoughTheSdkStartsInTheBackground() {
        val before = lifecycle.observerCount

        thread { runCatching { state.sessions.register(context, client) } }.join()
        idle()
        assertEquals(before + 1, lifecycle.observerCount)

        thread { runCatching { state.sessions.stop() } }.join()
        idle()
        assertEquals(before, lifecycle.observerCount)
        assertEquals(emptyList<String>(), log)
    }

    /** The anonymous ID the SDK sends, which it makes up if there is none. */
    private fun anonymousId() =
        FileUserIdentityProvider().apply { register(context, client) }.calculateIdentity(null, null)

    /** What the SDK adds to a signal about earlier use of the app. */
    private fun history() = state.sessions.enrich("any", null, emptyMap())

    private fun openAndClose(times: Int) = repeat(times) {
        lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        state.sessions.startNewSession(UUID.randomUUID())
    }

    /** What [TelemetryDeckSink.reset] throws there, while the main thread goes on. */
    private fun resetInTheBackground(sink: TelemetryDeckSink): Throwable? {
        var failure: Throwable? = null
        val caller = thread { failure = runCatching { sink.reset() }.exceptionOrNull() }
        while (caller.isAlive) {
            idle()
            caller.join(10)
        }
        return failure
    }

    @Test
    fun resetIsDoneOnlyWhenTheMainThreadIs() {
        val sink = TelemetryDeckSink(context, APP_ID, log::add, state) {}
        val id = anonymousId()
        var isDone = false

        val caller =
            thread {
                sink.reset()
                isDone = true
            }
        caller.join(300)
        assertFalse("The main thread has not even started on it", isDone)
        idle()
        caller.join()

        assertTrue(isDone)
        assertNotEquals(id, anonymousId())
    }

    @Test
    fun resetFailsIfTheFilesStay() {
        val sink = TelemetryDeckSink(context, APP_ID, log::add, state) {}
        File(context.filesDir, "telemetrydeck/no file/x").mkdirs()

        assertEquals(IllegalStateException::class.java, resetInTheBackground(sink)?.javaClass)
    }

    /** A main thread that is stuck must not hold up everything else for good. */
    @Test
    fun resetFailsIfTheMainThreadDoesNotAnswer() {
        val state = TelemetryDeckState(File(context.filesDir, "telemetrydeck"), log::add, maxWaitMillis = 50)
        val sink = TelemetryDeckSink(context, APP_ID, log::add, state) {}
        var failure: Throwable? = null

        thread { failure = runCatching { sink.reset() }.exceptionOrNull() }.join()

        assertEquals(TimeoutException::class.java, failure?.javaClass)
    }

    @Test(timeout = 10_000)
    fun resetOnTheMainThreadDoesNotWaitForItself() {
        val sink = TelemetryDeckSink(context, APP_ID, log::add, state) {}
        val id = anonymousId()

        sink.reset()

        assertNotEquals(id, anonymousId())
    }

    @Test
    fun resetLeavesNothingOfTheUserBefore() {
        val sink = TelemetryDeckSink(context, APP_ID, log::add, state) { state.sessions.register(context, client) }
        sink.start(signedOut = false)
        idle()
        openAndClose(times = 3)
        lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
        val id = anonymousId()
        val session = checkNotNull(state.sessions.getCurrentSessionID())
        assertEquals("4", history()[SESSIONS])
        assertNotNull(history()[PREVIOUS_LENGTH])
        val observers = lifecycle.observerCount

        assertNull(resetInTheBackground(sink))

        assertNotEquals(id, anonymousId())
        assertNotEquals(session, checkNotNull(state.sessions.getCurrentSessionID()))
        assertEquals("1", history()[SESSIONS])
        assertNull(history()[PREVIOUS_LENGTH])
        assertEquals("the sessions before are over", observers, lifecycle.observerCount)
        lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
        assertEquals("nor does the SDK write it back", "1", history()[SESSIONS])
        assertEquals(emptyList<String>(), log)
    }

    /** Otherwise the first session would still go out under the ID of who signed out. */
    @Test
    fun whoSignedOutBeforeTheStartIsForgottenFirst() {
        val id = anonymousId()
        assertEquals("it is kept", id, anonymousId())
        var atTheStart: String? = null
        val sink = TelemetryDeckSink(context, APP_ID, log::add, state) { atTheStart = anonymousId() }

        sink.start(signedOut = false)
        assertEquals(id, atTheStart)

        sink.start(signedOut = true)
        assertNotEquals(id, atTheStart)
    }

    /** Then the SDK would go on under their ID. */
    @Test
    fun ifTheUserCannotBeForgottenNothingStarts() {
        File(context.filesDir, "telemetrydeck/no file/x").mkdirs()
        var started = false
        val sink = TelemetryDeckSink(context, APP_ID, log::add, state) { started = true }

        assertThrows(IllegalStateException::class.java) { sink.start(signedOut = true) }

        assertFalse(started)
    }

    private companion object {
        const val APP_ID = "00000000-0000-4000-8000-000000000000"
        const val SESSIONS = "TelemetryDeck.Retention.totalSessionsCount"
        const val SIDELOADED = "TelemetryDeck.RunContext.isSideLoaded"
        const val MARKETPLACE = "TelemetryDeck.RunContext.sourceMarketplace"
        const val PREVIOUS_LENGTH = "TelemetryDeck.Retention.previousSessionSeconds"
    }
}
