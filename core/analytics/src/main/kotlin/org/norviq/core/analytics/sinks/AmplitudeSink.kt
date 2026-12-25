package org.norviq.core.analytics.sinks

import android.content.Context
import androidx.core.content.edit
import com.amplitude.android.Amplitude
import com.amplitude.android.Configuration
import com.amplitude.android.TrackingOptions
import com.amplitude.core.RestrictedAmplitudeFeature
import com.amplitude.core.ServerZone

private val EVENTS = setOf("App Launched", "discord_link_clicked")

/** Our own events only, with the phone's model and system and not where or whose it is. */
internal fun amplitudeConfiguration(context: Context, key: String) = Configuration(
    apiKey = key,
    context = context,
    serverZone = ServerZone.EU,
    autocapture = emptySet(),
    enableAutocaptureRemoteConfig = false,
    enableDiagnostics = false,
    useAdvertisingIdForDeviceId = false,
    useAppSetIdForDeviceId = false,
    locationListening = false,
    migrateLegacyData = false,
    trackingOptions =
        TrackingOptions()
            .disableAdid()
            .disableAppSetId()
            .disableLatLng()
            .disableIpAddress()
            .disableCity()
            .disableRegion()
            .disableDma()
            .disableCountry()
            .disableCarrier()
)

/** Gets two events by their name, and never learns who the user is. */
internal class AmplitudeSink(
    private val context: Context,
    key: String,
    private val create: () -> Amplitude = { Amplitude(amplitudeConfiguration(context, key)) }
) : AnalyticsSink {
    override val name = "Amplitude"
    override val accepts = Accepts(event = EVENTS::contains)

    private lateinit var client: Amplitude

    /**
     * Amplitude's servers can switch on crash reports of the SDK's own, over [amplitudeConfiguration]. Those hold the
     * message of the error, which nothing here has cleaned. Two locks: the SDK never finds the switch that an earlier
     * run stored, so it does not write such reports, and the client that would send them is closed.
     */
    @OptIn(RestrictedAmplitudeFeature::class)
    override fun start() {
        context.getSharedPreferences("amplitude_crash_tracking", Context.MODE_PRIVATE).edit(commit = true) { clear() }
        client = create()
        client.diagnosticsClient.close()
    }

    override fun track(event: String, properties: Map<String, Any>) {
        client.track(event)
    }

    /** Takes a new device ID. */
    override fun reset() {
        client.reset()
    }
}
