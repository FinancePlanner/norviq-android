package org.norviq.app.start

import android.util.Log
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.norviq.core.datastore.SessionMonitor
import org.norviq.core.datastore.SessionState
import org.norviq.core.datastore.SettingsRepository
import org.norviq.core.network.TokenStore

/**
 * Keeps the app in the environment of the session, for no other takes its tokens. The two can only part if saving a
 * new environment took too long: then somebody can have signed in to the old one before the new one is saved after all.
 */
@Singleton
internal class SessionEnvironment @Inject constructor(
    private val monitor: SessionMonitor,
    private val store: TokenStore,
    private val settings: SettingsRepository
) {
    /** Until the process ends. */
    suspend fun follow() {
        val environment = settings.settings.map { it.environment }.distinctUntilChanged()
        combine(monitor.state, environment, ::Pair).collect { (session, current) ->
            if (session !is SessionState.SignedIn) return@collect
            // Of whoever is in now. A change of the environment ends the session before it is saved.
            val own = store.read()?.environment ?: return@collect
            if (own == current) return@collect
            try {
                settings.setEnvironment(own)
            } catch (e: IOException) {
                Log.w("Session", "Not back in its environment: ${e.javaClass.name}")
            }
        }
    }
}
