package org.norviq.core.analytics.sinks

import android.content.Context
import com.amplitude.android.Amplitude
import com.amplitude.core.RestrictedAmplitudeFeature
import com.amplitude.core.ServerZone
import com.amplitude.core.diagnostics.DiagnosticsClient
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.core.analytics.ALICE
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@OptIn(RestrictedAmplitudeFeature::class)
@RunWith(RobolectricTestRunner::class)
class AmplitudeSinkTest {
    private val context = RuntimeEnvironment.getApplication()
    private val ownReports = mockk<DiagnosticsClient>(relaxed = true)
    private val client = mockk<Amplitude>(relaxed = true) { every { diagnosticsClient } returns ownReports }
    private val sink = AmplitudeSink(context, "dummy") { client }

    @Test
    fun theSdkCollectsNothingByItself() {
        val configuration = amplitudeConfiguration(context, "dummy")

        assertEquals("dummy", configuration.apiKey)
        assertSame(context, configuration.context)
        assertEquals(ServerZone.EU, configuration.serverZone)
        assertTrue("sessions, screens, taps", configuration.autocapture.isEmpty())
        assertFalse("autocapture switched on by the server", configuration.enableAutocaptureRemoteConfig)
        assertFalse("its own errors", configuration.enableDiagnostics)
        assertFalse("advertising ID", configuration.useAdvertisingIdForDeviceId)
        assertFalse("app set ID", configuration.useAppSetIdForDeviceId)
        assertFalse("location", configuration.locationListening)
        assertFalse(configuration.migrateLegacyData)
        assertNull(configuration.deviceId)
    }

    @Test
    fun eventsDoNotSayWhereOrOnWhichNetworkThePhoneIs() {
        val tracked = amplitudeConfiguration(context, "dummy").trackingOptions

        assertFalse("advertising ID", tracked.shouldTrackAdid())
        assertFalse("app set ID", tracked.shouldTrackAppSetId())
        assertFalse("position", tracked.shouldTrackLatLng())
        assertFalse("IP address", tracked.shouldTrackIpAddress())
        assertFalse("city", tracked.shouldTrackCity())
        assertFalse("region", tracked.shouldTrackRegion())
        assertFalse("metropolitan area", tracked.shouldTrackDma())
        assertFalse("country", tracked.shouldTrackCountry())
        assertFalse("carrier", tracked.shouldTrackCarrier())
    }

    @Test
    fun takesTwoEventsByNameAndNothingElse() {
        assertTrue(sink.accepts.event("App Launched"))
        assertTrue(sink.accepts.event("discord_link_clicked"))
        assertFalse(sink.accepts.event("stock_detail_viewed"))
        assertFalse(sink.accepts.event("app launched"))
        assertFalse(sink.accepts.properties)
        assertFalse(sink.accepts.identity)
    }

    @Test
    fun passesTheNameOnAndNothingElse() {
        sink.start()
        sink.track("App Launched", emptyMap())
        sink.identify(ALICE)

        verify { client.track("App Launched") }
        verify { client.diagnosticsClient }
        confirmVerified(client)
    }

    /** The server can switch the SDK's own crash reports on, over [amplitudeConfiguration]. They hold the message. */
    @Test
    fun theServerCannotSwitchItsCrashReportsOn() {
        val store =
            Class.forName("com.amplitude.android.crash.CrashTrackingEnabledStore")
                .getConstructor(Context::class.java, String::class.java)
                .newInstance(context, amplitudeConfiguration(context, "dummy").instanceName)
        val setEnabled = store.javaClass.getMethod("setEnabled", Boolean::class.java)
        val isEnabled = store.javaClass.getMethod("isEnabled")
        setEnabled(store, true)
        assertEquals("what an earlier run was told", true, isEnabled(store))
        var enabledWhenCreated: Any? = null
        val sink =
            AmplitudeSink(context, "dummy") {
                enabledWhenCreated = isEnabled(store)
                client
            }

        sink.start()

        assertEquals("before the SDK reads it", false, enabledWhenCreated)
        verify { ownReports.close() }
    }

    @Test
    fun resetTakesANewDeviceId() {
        sink.start()

        sink.reset()

        verify { client.reset() }
    }
}
