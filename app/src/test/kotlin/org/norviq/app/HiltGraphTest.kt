package org.norviq.app

import android.content.Context
import dagger.hilt.android.EntryPointAccessors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.app.di.DebugDataGraph
import org.norviq.app.di.DebugGraph
import org.norviq.core.common.AppEnvironment
import org.norviq.core.datastore.SessionState
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The app as it is, on the JVM. That beta and release have a graph too is up to the compiler: Hilt fails their build
 * if something is missing.
 */
@RunWith(RobolectricTestRunner::class)
class HiltGraphTest {
    private val app: Context = RuntimeEnvironment.getApplication()
    private val graph get() = EntryPointAccessors.fromApplication<DebugGraph>(app)
    private val data get() = EntryPointAccessors.fromApplication<DebugDataGraph>(app)

    @Test
    fun everythingCanBeMade() {
        assertEquals(NorviqApplication::class.java, app.javaClass)
        listOf(
            graph.now(),
            graph.analytics(),
            graph.crashReporter(),
            graph.retrofit(),
            graph.derivedCalls(),
            data.authRepository()
        ).forEach { assertNotNull(it) }
        assertEquals(AppEnvironment.LOCAL, graph.settings().settings.value.environment)
        assertSame("One store for all", graph.tokenStore(), graph.sessionMonitor())
        assertSame(graph.client(), graph.client())
        assertSame(graph.dispatchers(), graph.dispatchers())
    }

    /**
     * One of those told is the very one that the app reads, or the state of a session would outlive it. The other two
     * keep the answers of the questionnaire, and send them. No step is bound yet.
     */
    @Test
    fun theEndOfASessionIsToldToTheStateOfOnboarding() {
        val observers = data.sessionObservers()
        assertEquals(3, observers.size)
        assertTrue(observers.any { it === data.onboardingState() })
        assertEquals(emptySet<Any>(), data.sessionEndSteps())
    }

    /** Nobody but the application has read it here. */
    @Test
    fun theAppReadsTheSessionWhenItStarts() = runBlocking {
        val state =
            withTimeout(TimeUnit.SECONDS.toMillis(10)) {
                graph.sessionMonitor().state.first { it != SessionState.Unknown }
            }

        assertEquals(SessionState.SignedOut, state)
        assertNull(graph.tokenStore().read())
    }
}
