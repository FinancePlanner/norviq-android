package org.norviq.core.analytics.sinks

import android.os.Looper
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ProcessLifecycleOwner
import com.telemetrydeck.sdk.InMemoryStorage
import com.telemetrydeck.sdk.TelemetryDeck
import com.telemetrydeck.sdk.TelemetryDeckIdentityProvider
import com.telemetrydeck.sdk.TelemetryDeckProvider
import com.telemetrydeck.sdk.TelemetryDeckSignalProcessor
import com.telemetrydeck.sdk.providers.AccessibilityProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.util.UUID
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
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
    private val identity = mockk<TelemetryDeckIdentityProvider>(relaxed = true)
    private val log = mutableListOf<String>()
    private val sink = TelemetryDeckSink(context, APP_ID, log::add, identity) {}

    /** The builder has no getters. */
    private fun setting(name: String): Any? {
        val builder = telemetryDeckBuilder(APP_ID, identity, log::add)
        return TelemetryDeck.Builder::class.java.getDeclaredField(name).apply { isAccessible = true }.get(builder)
    }

    @Test
    fun sendsItsSessionsAndNoTestSignals() {
        assertEquals(UUID.fromString(APP_ID), setting("appID"))
        assertEquals(true, setting("sendNewSessionBeganSignal"))
        assertEquals("a debuggable app would send test signals", false, setting("testMode"))
        assertEquals(false, setting("showDebugLogs"))
        assertSame(identity, setting("identityProvider"))
        assertEquals("nobody", null, setting("defaultUser"))
    }

    /** Bold text, font size, inverted colours: how somebody sees is nobody's business. */
    @Test
    fun accessibilitySettingsStayOnThePhone() {
        val providers = setting("providers") as List<*>

        assertTrue(providers.isNotEmpty())
        assertTrue(providers.all { it is TelemetryDeckProvider })
        assertFalse(providers.any { it is AccessibilityProvider })
    }

    @Test
    fun aMalformedAppIdIsRefused() {
        assertThrows(IllegalArgumentException::class.java) { telemetryDeckBuilder("dummy", identity, log::add) }
    }

    @Test
    fun takesNoEventAndNoUser() {
        assertFalse(sink.accepts.event("App Launched"))
        assertFalse(sink.accepts.properties)
        assertFalse(sink.accepts.identity)
    }

    @Test
    fun startsWithItsSetUp() {
        var started = 0

        TelemetryDeckSink(context, APP_ID, log::add, identity) { started++ }.start()

        assertEquals(1, started)
    }

    /** The lifecycle takes observers on the main thread alone, and the SDK hides that it refused this one. */
    @Test
    fun sessionsAreCountedAlthoughTheSdkStartsInTheBackground() {
        val lifecycle = ProcessLifecycleOwner.get().lifecycle as LifecycleRegistry
        val before = lifecycle.observerCount
        val client = mockk<TelemetryDeckSignalProcessor>(relaxed = true) { every { storage } returns InMemoryStorage() }
        val sessions = mainThreadSessions(log::add)

        thread { runCatching { sessions.register(context, client) } }.join()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(before + 1, lifecycle.observerCount)
        assertEquals(emptyList<String>(), log)
    }

    @Test
    fun resetTakesANewAnonymousId() {
        sink.reset()

        verify { identity.resetIdentity() }
    }

    private companion object {
        const val APP_ID = "00000000-0000-4000-8000-000000000000"
    }
}
