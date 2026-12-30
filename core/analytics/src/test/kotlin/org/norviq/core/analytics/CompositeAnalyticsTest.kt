package org.norviq.core.analytics

import java.math.BigDecimal
import java.math.BigInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.norviq.core.analytics.sinks.Accepts
import org.norviq.core.analytics.sinks.AnalyticsSink

@OptIn(ExperimentalCoroutinesApi::class)
class CompositeAnalyticsTest {
    private val scheduler = TestCoroutineScheduler()
    private val crashReporter = RecordingCrashReporter()
    private val log = mutableListOf<String>()
    private val sink = RecordingSink()

    private fun analytics(vararg sinks: AnalyticsSink = arrayOf(sink)) =
        CompositeAnalytics(sinks.toList(), crashReporter, StandardTestDispatcher(scheduler), log::add)

    private fun runBackground() = scheduler.advanceUntilIdle()

    @Test
    fun everySinkGetsEveryCallInOrder() {
        val other = RecordingSink("other")
        val analytics = analytics(sink, other)

        analytics.start()
        analytics.track("stock_detail_viewed", mapOf("symbol" to "NVDA"))
        analytics.identify(ALICE)
        analytics.reset()
        runBackground()

        val expected = listOf("start", "track stock_detail_viewed {symbol=NVDA}", "identify $ALICE_UPPER", "reset")
        assertEquals(expected, sink.calls)
        assertEquals(expected, other.calls)
        assertEquals(emptyList<String>(), log)
    }

    @Test
    fun startReturnsBeforeAnyServiceIsTouched() {
        analytics().start()

        assertEquals(emptyList<String>(), sink.calls)
    }

    @Test
    fun startingTwiceStartsOnce() {
        val analytics = analytics()

        analytics.start()
        runBackground()
        analytics.start()
        runBackground()

        assertEquals(listOf("start"), sink.calls)
    }

    @Test
    fun callsMadeBeforeStartAreKeptInOrderAndSentAfterIt() {
        val analytics = analytics()
        analytics.track("one")
        analytics.identify(ALICE)
        analytics.track("two")
        runBackground()
        assertEquals("nothing leaves before start()", emptyList<String>(), sink.calls)

        analytics.start()
        analytics.track("three")
        runBackground()

        assertEquals(listOf("start", "track one", "identify $ALICE_UPPER", "track two", "track three"), sink.calls)
    }

    @Test
    fun aCallMadeWhileTheKeptOnesAreSentComesAfterThem() {
        lateinit var analytics: Analytics
        val slow =
            object : AnalyticsSink by sink {
                override fun start(signedOut: Boolean) {
                    sink.start(signedOut)
                    analytics.track("during start")
                }
            }
        analytics = analytics(slow)
        analytics.track("before")

        analytics.start()
        runBackground()

        assertEquals(listOf("start", "track before", "track during start"), sink.calls)
    }

    @Test
    fun atMostAHundredCallsWait() {
        val analytics = analytics()
        repeat(150) { analytics.track("event $it") }

        analytics.start()
        runBackground()

        assertEquals(listOf("start") + List(100) { "track event $it" }, sink.calls)
    }

    @Test
    fun aFullQueueStillTakesTheUser() {
        val analytics = analytics()
        repeat(150) { analytics.track("event $it") }
        analytics.identify(ALICE)

        analytics.start()
        runBackground()

        assertEquals(listOf("start") + List(99) { "track event $it" } + "identify $ALICE_UPPER", sink.calls)
    }

    /** A service that starts first and is told later has already said something under the old identity. */
    @Test
    fun resetBeforeStartDropsWhatWaitedAndEverySinkStartsWithoutTheUserOfAnEarlierRun() {
        val analytics = analytics()
        analytics.identify(ALICE)
        analytics.track("hers")
        analytics.reset()
        analytics.identify(BOB)
        analytics.track("his")

        analytics.start()
        runBackground()

        assertEquals(listOf("start signed out", "identify $BOB", "track his"), sink.calls)
    }

    @Test
    fun resetAfterStartComesBetweenTheCallsOfTheTwoUsers() {
        val analytics = analytics()
        analytics.start()
        analytics.track("hers")
        analytics.reset()
        analytics.track("his")
        runBackground()

        assertEquals(listOf("start", "track hers", "reset", "track his"), sink.calls)
    }

    @Test
    fun resetSaysWhenEverybodyHasForgottenTheUser() {
        val analytics = analytics(sink, RecordingSink("other"))
        val forgotten = mutableListOf<String>()

        analytics.reset { forgotten += "before the start" }
        runBackground()
        assertEquals("The services are not even running", emptyList<String>(), forgotten)
        analytics.start()
        assertEquals(emptyList<String>(), forgotten)
        runBackground()
        assertEquals(listOf("before the start"), forgotten)

        analytics.reset { forgotten += "after" }
        assertEquals(listOf("before the start"), forgotten)
        runBackground()
        assertEquals(listOf("before the start", "after"), forgotten)
    }

    @Test
    fun resetSaysNothingIfSomebodyStillKnowsTheUser() {
        val failing =
            listOf(
                "start" to analytics(sink, RecordingSink(failsOn = setOf("start"))),
                "reset" to analytics(RecordingSink(failsOn = setOf("reset")), sink)
            )
        failing.forEach { (call, analytics) ->
            val forgotten = mutableListOf<String>()
            if (call == "start") analytics.reset { forgotten += "before the start" }
            analytics.start()
            analytics.reset { forgotten += "after" }
            runBackground()

            assertEquals(call, emptyList<String>(), forgotten)
        }
    }

    @Test
    fun resetSaysNothingIfTheCrashReporterStillKnowsTheUser() {
        listOf<() -> Boolean>({ false }, { error("no") }).forEach { answer ->
            val failing =
                object : CrashReporter by crashReporter {
                    override fun setUser(userId: String?) = answer()
                }
            val analytics = CompositeAnalytics(listOf(sink), failing, StandardTestDispatcher(scheduler), log::add)
            val forgotten = mutableListOf<String>()

            analytics.reset { forgotten += "before the start" }
            analytics.start()
            analytics.reset { forgotten += "after" }
            runBackground()

            assertEquals(emptyList<String>(), forgotten)
        }
    }

    @Test
    fun aBuildThatMeasuresNothingHasNothingToForget() {
        var forgotten = false
        NoOpAnalytics.reset { forgotten = true }
        assertTrue(forgotten)
    }

    @Test
    fun resetClearsTheUserOfTheCrashReporterAtOnce() {
        val analytics = analytics()

        analytics.reset()
        assertEquals(listOf("user null"), crashReporter.calls)

        analytics.start()
        analytics.reset()
        assertEquals(listOf("user null", "user null"), crashReporter.calls)
    }

    /** So that who signs somebody in has one call to make, as for signing out. */
    @Test
    fun identifyTellsTheCrashReporterAtOnce() {
        val analytics = analytics()

        analytics.identify(ALICE)
        analytics.identify("someone@example.org")

        assertEquals(listOf("user $ALICE_UPPER"), crashReporter.calls)
    }

    /** A sign-in can finish just as the server ends the session. Whoever comes last, all must know the same user. */
    @Test
    fun signingInAndOutAtTheSameTimeLeavesEverybodyWithTheSameUser() {
        val signIn: (Analytics) -> Unit = { it.identify(ALICE) }
        val signOut: (Analytics) -> Unit = { it.reset() }

        listOf(signIn to signOut, signOut to signIn).forEach { (first, second) ->
            sink.calls.clear()
            crashReporter.calls.clear()
            lateinit var analytics: Analytics
            var other: Thread? = null
            val interrupted =
                object : CrashReporter by crashReporter {
                    override fun setUser(userId: String?): Boolean {
                        crashReporter.setUser(userId)
                        // The other call comes here, and gets all the time it needs if nothing holds it back.
                        if (other == null) other = thread { second(analytics) }.apply { join(300) }
                        return true
                    }
                }
            analytics = CompositeAnalytics(listOf(sink), interrupted, StandardTestDispatcher(scheduler), log::add)
            analytics.start()

            first(analytics)
            checkNotNull(other).join()
            runBackground()

            val told = crashReporter.calls.map { if (it == "user null") "reset" else it.replace("user", "identify") }
            assertEquals(2, told.size)
            assertEquals(listOf("start") + told, sink.calls)
        }
    }

    @Test
    fun aSinkGetsNothingItDoesNotAccept() {
        val nothing = RecordingSink("nothing", Accepts())
        val names = RecordingSink("names", Accepts(event = { it == "App Launched" }))
        val analytics = analytics(nothing, names)

        analytics.start()
        analytics.identify(ALICE)
        analytics.track("App Launched", mapOf("symbol" to "NVDA"))
        analytics.track("a new event")
        runBackground()

        assertEquals(listOf("start"), nothing.calls)
        assertEquals(listOf("start", "track App Launched"), names.calls)
    }

    @Test
    fun aFailingSinkStopsNeitherTheAppNorTheOthers() {
        val failing = RecordingSink("failing", failsOn = setOf("track", "identify", "reset"))
        val analytics = analytics(failing, sink)

        analytics.start()
        analytics.track("one")
        analytics.identify(ALICE)
        analytics.reset()
        analytics.track("two")
        runBackground()

        val expected = listOf("start", "track one", "identify $ALICE_UPPER", "reset", "track two")
        assertEquals(expected, sink.calls)
        assertEquals("a failure is no reason to skip the next call", expected, failing.calls)
    }

    @Test
    fun aFailureIsLoggedByClassOnly() {
        val failing = RecordingSink("failing", failsOn = setOf("track"))
        val analytics = analytics(failing)

        analytics.start()
        analytics.track("one")
        runBackground()

        assertEquals(listOf("failing: java.lang.IllegalStateException"), log)
    }

    /** An SDK can also fail to load, for example when R8 took too much out of it. */
    @Test
    fun aSinkThatDoesNotStartIsLeftOut() {
        val broken = RecordingSink("broken", failsOn = setOf("start"), failure = { NoClassDefFoundError("x") })
        val analytics = analytics(broken, sink)

        analytics.start()
        analytics.track("one")
        runBackground()

        assertEquals(listOf("start"), broken.calls)
        assertEquals(listOf("start", "track one"), sink.calls)
        assertEquals(listOf("broken: java.lang.NoClassDefFoundError"), log)
    }

    @Test
    fun aFailingCrashReporterDoesNotKeepTheOthersFromForgettingTheUser() {
        val failing =
            object : CrashReporter by crashReporter {
                override fun setUser(userId: String?) = error("no")
            }
        val analytics = CompositeAnalytics(listOf(sink), failing, StandardTestDispatcher(scheduler), log::add)

        analytics.start()
        analytics.reset()
        runBackground()

        assertEquals(listOf("start", "reset"), sink.calls)
    }

    @Test
    fun onlyPlainValuesLeave() {
        val analytics = analytics()
        val properties =
            mapOf(
                "text" to "NVDA",
                "longest" to "x".repeat(200),
                "count" to 3,
                "big" to 3L,
                "ratio" to 0.5,
                "flag" to true,
                "decimal" to BigDecimal("1.5"),
                "big integer" to BigInteger("15"),
                "too long" to "x".repeat(201),
                "nan" to Double.NaN,
                "infinite" to Double.NEGATIVE_INFINITY,
                "float nan" to Float.NaN,
                "null" to null,
                "list of numbers" to listOf(1),
                "map" to mapOf("a" to 1),
                "object" to Any(),
                "char" to 'c'
            )

        analytics.start()
        analytics.track("event", properties)
        runBackground()

        val sent = sink.calls.last()
        listOf("text", "longest", "count", "big", "ratio", "flag").forEach {
            assertTrue(it, "$it=${properties[it]}" in sent)
        }
        val refused = properties.keys - setOf("text", "longest", "count", "big", "ratio", "flag")
        refused.forEach { assertFalse(it, "$it=" in sent) }
    }

    @Test
    fun aListOfStringsLeavesWholeAndInOrder() {
        val analytics = analytics()

        analytics.start()
        analytics.track(
            "onboarding.answered",
            mapOf("step" to "pain_points", "count" to 2, "values" to listOf("scattered", "overweight"))
        )
        analytics.track("event", mapOf("longest" to listOf("x".repeat(200)), "none" to emptyList<String>()))
        runBackground()

        assertEquals(
            listOf(
                "start",
                "track onboarding.answered {step=pain_points, count=2, values=[scattered, overweight]}",
                "track event {longest=[${"x".repeat(200)}], none=[]}"
            ),
            sink.calls
        )
    }

    /** A part of a list would say something that nobody answered. */
    @Test
    fun aListWithSomethingElseInItIsLeftOutWhole() {
        val analytics = analytics()
        val refused = mapOf(
            "number" to listOf("a", 1),
            "null" to listOf("a", null),
            "too long" to listOf("a", "x".repeat(201)),
            "nested" to listOf(listOf("a")),
            "amount" to listOf(BigDecimal("1.5")),
            "set" to setOf("a"),
            "array" to arrayOf("a"),
            "map" to mapOf("a" to "b")
        )

        analytics.start()
        analytics.track("event", refused + ("symbol" to "NVDA"))
        runBackground()

        assertEquals("track event {symbol=NVDA}", sink.calls.last())
    }

    @Test
    fun aSinkThatTakesNoListsGetsTheEventWithoutThem() {
        val scalars = RecordingSink("scalars", Accepts(event = { true }, properties = true))
        val analytics = analytics(scalars, sink)

        analytics.start()
        analytics.track("event", mapOf("symbol" to "NVDA", "values" to listOf("scattered")))
        analytics.track("lists only", mapOf("values" to emptyList<String>()))
        runBackground()

        assertEquals(listOf("start", "track event {symbol=NVDA}", "track lists only"), scalars.calls)
        assertEquals("track event {symbol=NVDA, values=[scattered]}", sink.calls[1])
    }

    /** A call waits for its turn, and the caller may go on filling its list. */
    @Test
    fun aListThatTheCallerChangesLaterIsSentAsItWas() {
        val analytics = analytics()
        val values = mutableListOf("scattered")
        analytics.track("event", mapOf("values" to values))
        values += "overweight"

        analytics.start()
        runBackground()

        assertEquals("track event {values=[scattered]}", sink.calls.last())
    }

    @Test
    fun whatTheCallerChangesLaterIsNotSent() {
        val analytics = analytics()
        val properties = mutableMapOf<String, Any?>("symbol" to "NVDA")
        analytics.track("event", properties)
        properties["symbol"] = "AAPL"

        analytics.start()
        runBackground()

        assertEquals("track event {symbol=NVDA}", sink.calls.last())
    }

    @Test
    fun onlyAUuidIsAUser() {
        val analytics = analytics()
        val refused =
            listOf(
                "",
                "someone@example.org",
                "1-1-1-1-1",
                "42",
                "$ALICE ",
                "$ALICE\n",
                "{$ALICE}",
                ALICE.replace("-", ""),
                ALICE.replace('0', 'g')
            )

        analytics.start()
        refused.forEach(analytics::identify)
        analytics.identify(ALICE)
        analytics.identify(BOB)
        runBackground()

        assertEquals(listOf("start", "identify $ALICE_UPPER", "identify $BOB"), sink.calls)
        assertEquals("the log does not say who", List(refused.size) { "identify: not a UUID" }, log)
    }
}
