package org.norviq.core.analytics.sinks

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.telemetrydeck.sdk.PersistentStorage
import com.telemetrydeck.sdk.SignalTransform
import com.telemetrydeck.sdk.TelemetryDeckSessionManagerProvider
import com.telemetrydeck.sdk.TelemetryDeckSignalProcessor
import com.telemetrydeck.sdk.TelemetryStorage
import com.telemetrydeck.sdk.providers.SessionTrackingSignalProvider
import java.io.File
import java.util.UUID
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import org.norviq.core.analytics.attempt

/** After this long without an answer Android takes an app for stuck. */
private const val MAX_WAIT_MILLIS = 5_000L

/**
 * What TelemetryDeck remembers of whoever uses the app: an anonymous ID, and when and how long they did. It can forget
 * the ID alone. So its files are in [folder], where nothing else is, and [sessions] can start over.
 */
internal class TelemetryDeckState(
    private val folder: File,
    log: (String) -> Unit,
    maxWaitMillis: Long = MAX_WAIT_MILLIS
) {
    val storage: TelemetryStorage by lazy {
        folder.mkdirs()
        PersistentStorage(folder, logger = null)
    }

    val sessions = MainThreadSessions(log, maxWaitMillis)

    fun delete() = folder.listFiles().orEmpty().forEach { check(it.delete()) { "A file is still there" } }
}

/**
 * Sessions follow the app's lifecycle, which can be observed from the main thread alone. The class of the SDK keeps in
 * memory what it knows, so that starting over takes a new one.
 */
internal class MainThreadSessions(private val log: (String) -> Unit, private val maxWaitMillis: Long) :
    TelemetryDeckSessionManagerProvider {
    @Volatile
    private var current = SessionTrackingSignalProvider()

    /** Only touched on the main thread, like the lifecycle. */
    private var register: (SessionTrackingSignalProvider) -> Unit = {}

    override fun register(ctx: Context?, client: TelemetryDeckSignalProcessor) = onMainThread {
        register = { it.register(ctx, client) }
        register(current)
    }

    override fun stop() = onMainThread {
        register = {}
        current.stop()
    }

    /**
     * Ends the session, calls [forget] and starts the first session of somebody new. If that fails, none follows. Waits
     * until it is done and throws what went wrong, also if the main thread had no time for it.
     */
    fun startOver(forget: () -> Unit) {
        val task =
            FutureTask {
                current.stop()
                forget()
                current = SessionTrackingSignalProvider()
                register(current)
            }
        val main = Looper.getMainLooper()
        if (main.isCurrentThread) task.run() else Handler(main).post(task)
        try {
            task.get(maxWaitMillis, TimeUnit.MILLISECONDS)
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }
    }

    override fun getCurrentSessionID(): UUID? = current.getCurrentSessionID()

    override fun startNewSession(sessionID: UUID) = current.startNewSession(sessionID)

    override fun setFirstSessionID(sessionID: UUID) = current.setFirstSessionID(sessionID)

    override fun enrich(signalType: String, clientUser: String?, additionalPayload: Map<String, String>) =
        current.enrich(signalType, clientUser, additionalPayload)

    override fun transform(signalTransform: SignalTransform) = current.transform(signalTransform)

    private fun onMainThread(block: () -> Unit) {
        Handler(Looper.getMainLooper()).post { attempt("TelemetryDeck", log, block) }
    }
}
