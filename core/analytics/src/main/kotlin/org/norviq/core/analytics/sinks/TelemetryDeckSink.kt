package org.norviq.core.analytics.sinks

import android.content.Context
import com.telemetrydeck.sdk.TelemetryDeck
import com.telemetrydeck.sdk.providers.CalendarParameterProvider
import com.telemetrydeck.sdk.providers.DisplayParameterProvider
import com.telemetrydeck.sdk.providers.EnvironmentParameterProvider
import com.telemetrydeck.sdk.providers.FileUserIdentityProvider
import com.telemetrydeck.sdk.providers.PlatformContextProvider
import java.io.File

/** Its session signals, and with them the phone, the screen, the language and the time: all but accessibility. */
internal fun telemetryDeckBuilder(appId: String, state: TelemetryDeckState) = TelemetryDeck.Builder()
    .appID(appId)
    .providers(
        listOf(
            EnvironmentParameterProvider(),
            PlatformContextProvider(),
            CalendarParameterProvider(),
            DisplayParameterProvider()
        )
    )
    .identityProvider(FileUserIdentityProvider())
    .storage(state.storage)
    .sessionProvider(state.sessions)
    .sendNewSessionBeganSignal(true)
    .testMode(false)
    .showDebugLogs(false)

/** Counts sessions by itself and gets no event and no user. */
internal class TelemetryDeckSink(
    context: Context,
    appId: String,
    log: (String) -> Unit,
    private val state: TelemetryDeckState = TelemetryDeckState(File(context.filesDir, "telemetrydeck"), log),
    private val setUp: () -> Unit = { TelemetryDeck.start(context, telemetryDeckBuilder(appId, state)) }
) : AnalyticsSink {
    override val name = "TelemetryDeck"
    override val accepts = Accepts()

    override fun start(signedOut: Boolean) {
        if (signedOut) state.delete()
        setUp()
    }

    /**
     * The next account on this phone starts from nothing: a new anonymous ID and session, no earlier ones and none of
     * their lengths. TelemetryDeck counts it as a new installation.
     */
    override fun reset() = state.sessions.startOver(state::delete)
}
