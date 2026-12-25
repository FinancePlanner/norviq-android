package org.norviq.core.analytics.sinks

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.telemetrydeck.sdk.TelemetryDeck
import com.telemetrydeck.sdk.TelemetryDeckIdentityProvider
import com.telemetrydeck.sdk.TelemetryDeckSessionManagerProvider
import com.telemetrydeck.sdk.TelemetryDeckSignalProcessor
import com.telemetrydeck.sdk.providers.CalendarParameterProvider
import com.telemetrydeck.sdk.providers.DisplayParameterProvider
import com.telemetrydeck.sdk.providers.EnvironmentParameterProvider
import com.telemetrydeck.sdk.providers.FileUserIdentityProvider
import com.telemetrydeck.sdk.providers.PlatformContextProvider
import com.telemetrydeck.sdk.providers.SessionTrackingSignalProvider
import org.norviq.core.analytics.attempt

/** Its session signals, and with them the phone, the screen, the language and the time: all but accessibility. */
internal fun telemetryDeckBuilder(appId: String, identity: TelemetryDeckIdentityProvider, log: (String) -> Unit) =
    TelemetryDeck.Builder()
        .appID(appId)
        .providers(
            listOf(
                EnvironmentParameterProvider(),
                PlatformContextProvider(),
                CalendarParameterProvider(),
                DisplayParameterProvider()
            )
        )
        .identityProvider(identity)
        .sessionProvider(mainThreadSessions(log))
        .sendNewSessionBeganSignal(true)
        .testMode(false)
        .showDebugLogs(false)

/** Sessions follow the app's lifecycle, which can be observed from the main thread alone. */
internal fun mainThreadSessions(log: (String) -> Unit): TelemetryDeckSessionManagerProvider {
    val sessions = SessionTrackingSignalProvider()
    return object : TelemetryDeckSessionManagerProvider by sessions {
        override fun register(ctx: Context?, client: TelemetryDeckSignalProcessor) {
            Handler(Looper.getMainLooper()).post {
                attempt("TelemetryDeck", log) { sessions.register(ctx, client) }
            }
        }
    }
}

/** Counts sessions by itself and gets no event and no user. */
internal class TelemetryDeckSink(
    context: Context,
    appId: String,
    log: (String) -> Unit,
    private val identity: TelemetryDeckIdentityProvider = FileUserIdentityProvider(),
    private val setUp: () -> Unit = { TelemetryDeck.start(context, telemetryDeckBuilder(appId, identity, log)) }
) : AnalyticsSink {
    override val name = "TelemetryDeck"
    override val accepts = Accepts()

    override fun start() = setUp()

    /** Takes a new anonymous ID, so that the next account on this phone does not go on with this one's. */
    override fun reset() = identity.resetIdentity()
}
