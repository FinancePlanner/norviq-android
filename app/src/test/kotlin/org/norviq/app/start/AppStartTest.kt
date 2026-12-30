package org.norviq.app.start

import dagger.Lazy
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.norviq.app.ALICE
import org.norviq.app.FakeAnalytics
import org.norviq.app.FakeProcess
import org.norviq.app.FakeSession
import org.norviq.app.FakeSettings
import org.norviq.app.OneDispatcher
import org.norviq.app.accessTo
import org.norviq.app.sessionOf
import org.norviq.core.analytics.CrashReporter
import org.robolectric.RobolectricTestRunner

/** Robolectric is here for the log alone. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class AppStartTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val analytics = FakeAnalytics()

    /** What the app made and did, in order. */
    private val steps = mutableListOf<String>()

    private val crashReporter =
        object : CrashReporter {
            override fun start() {
                steps += "crash reports"
            }

            override fun setUser(userId: String?) = true

            override fun record(throwable: Throwable) = Unit

            override fun breadcrumb(message: String) = Unit
        }

    /** Where the lifecycle of the app is followed. */
    @Before
    fun replaceMain() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun restoreMain() = Dispatchers.resetMain()

    private fun <T> made(name: String, make: () -> T): Lazy<T> {
        val value by lazy {
            steps += name
            make()
        }
        return Lazy { value }
    }

    private fun TestScope.appStart(session: FakeSession): AppStart {
        val dispatchers = OneDispatcher(StandardTestDispatcher(testScheduler))
        val note = IdentityNote(File(folder.root, "note"))
        return AppStart(
            crashReporter = crashReporter,
            followers = SessionFollowers(
                environment = made("settings") { SessionEnvironment(session, session, FakeSettings()) },
                notices = made("notices") { SessionNotices(session, session) },
                observers = made("observers") {
                    SessionObservers(emptySet(), session, session, FakeProcess(), backgroundScope)
                }
            ),
            session = made("session") { accessTo(session, backgroundScope) },
            identity = made("identity") { SessionIdentity(analytics, session, session, note, dispatchers) },
            analytics = made("analytics") { analytics },
            scope = backgroundScope
        )
    }

    @Test
    fun crashReportsComeBeforeAnythingElseIsEvenMade() = runTest {
        val session = FakeSession()
        appStart(session).onCreate()

        assertEquals(listOf("crash reports", "session"), steps)
        assertEquals("Not on the thread that starts the app", 0, session.reads)
        runCurrent()
        assertEquals(listOf("crash reports", "session", "settings", "notices", "observers", "identity"), steps)
        assertEquals(1, session.reads)
    }

    @Test
    fun analyticsStartOnceAfterTheFirstFrame() = runTest {
        val start = appStart(FakeSession(sessionOf(ALICE)))
        start.onCreate()
        advanceTimeBy(60_000)
        assertEquals(listOf("identify $ALICE"), analytics.calls)

        repeat(3) { start.onFirstFrame() }
        runCurrent()

        assertEquals(listOf("identify $ALICE", "start", "track App Launched"), analytics.calls)
    }

    /** The services remember whoever was in last. Until it is clear whether they still are, nothing may be sent. */
    @Test
    fun analyticsWaitForASlowStore() = runTest {
        val before = appStart(FakeSession(sessionOf(ALICE)))
        before.onCreate()
        runCurrent()
        analytics.calls.clear()

        val start = appStart(FakeSession().apply { readMillis = 5_000 })
        start.onCreate()
        start.onFirstFrame()
        advanceTimeBy(4_999)
        assertEquals(emptyList<String>(), analytics.calls)
        advanceTimeBy(2)

        assertEquals(listOf("reset", "start", "track App Launched"), analytics.calls)
    }

    @Test
    fun aStoreThatCannotBeReadDoesNotKeepAnalyticsOff() = runTest {
        val start = appStart(FakeSession().apply { readFailure = IOException("busy") })
        start.onCreate()
        start.onFirstFrame()
        runCurrent()

        assertEquals(listOf("start", "track App Launched"), analytics.calls)
    }

    /** After 15 seconds the user can go on. Under whom the services would report is as open as before. */
    @Test
    fun analyticsWaitForAStuckStoreToo() = runTest {
        val start = appStart(FakeSession(sessionOf(ALICE)).apply { readMillis = 60_000 })
        start.onCreate()
        start.onFirstFrame()
        advanceTimeBy(59_999)
        assertEquals(emptyList<String>(), analytics.calls)
        advanceTimeBy(2)

        assertEquals(listOf("identify $ALICE", "start", "track App Launched"), analytics.calls)
    }
}
