package org.norviq.core.analytics

import android.content.Context
import android.content.pm.PackageInfo
import io.sentry.Breadcrumb
import io.sentry.EventProcessor
import io.sentry.Hint
import io.sentry.MainEventProcessor
import io.sentry.Scope
import io.sentry.Scopes
import io.sentry.Sentry
import io.sentry.SentryClient
import io.sentry.SentryEnvelope
import io.sentry.SentryEvent
import io.sentry.SpanContext
import io.sentry.SpanId
import io.sentry.android.core.BuildInfoProvider
import io.sentry.android.core.SentryAndroidOptions
import io.sentry.protocol.Contexts
import io.sentry.protocol.Device
import io.sentry.protocol.Message
import io.sentry.protocol.Request
import io.sentry.protocol.SentryId
import io.sentry.protocol.SentrySpan
import io.sentry.protocol.SentryTransaction
import io.sentry.protocol.TransactionInfo
import io.sentry.protocol.User
import io.sentry.transport.ITransport
import io.sentry.transport.RateLimiter
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.StringWriter
import java.net.MalformedURLException
import java.net.URI
import java.net.URISyntaxException
import java.net.URL
import java.text.ParseException
import java.time.LocalDate
import java.util.Date
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request.Builder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.core.common.SafeToReport
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

private const val INSTALLATION = "0123456789abcdef0123456789abcdef"
private const val AMOUNT = "1234.56"
private const val EMAIL = "someone@example.org"
private const val SHOP = "com.android.vending"
private val TRACE_ID = Regex("\"trace_id\":\"([0-9a-f]{32})\"")

/** Reports go through Sentry's own client and event processors, and end in [sent] and not on the network. */
@RunWith(RobolectricTestRunner::class)
class SentryCrashReporterTest {
    private val context = RuntimeEnvironment.getApplication()
    private val settings = SentrySettings("https://dummy@localhost/1", "beta")
    private val sent = mutableListOf<String>()
    private val log = mutableListOf<String>()
    private val options = SentryAndroidOptions()

    /** Where the SDK keeps the user, and from where native crashes take it. */
    private val isolationScope: Scope
    private val reporter: CrashReporter

    init {
        options.distinctId = INSTALLATION
        settings.configure(options)
        options.setTransportFactory { _, _ -> Transport() }
        options.addEventProcessor(MainEventProcessor(options))
        options.addEventProcessor(androidEventProcessor())
        isolationScope = Scope(options)
        val scope = Scope(options).apply { bindClient(SentryClient(options)) }
        val scopes = Scopes(scope, isolationScope, Scope(options), "test")
        reporter = SentryCrashReporter(settings, log::add, init = {}, scopes = { scopes })
    }

    /** The one that adds the device, and the ID of the installation where there is no user. */
    private fun androidEventProcessor(options: SentryAndroidOptions = this.options): EventProcessor =
        Class.forName("io.sentry.android.core.DefaultAndroidEventProcessor")
            .getDeclaredConstructor(Context::class.java, BuildInfoProvider::class.java, options.javaClass)
            .apply { isAccessible = true }
            .newInstance(context, BuildInfoProvider(options.logger), options) as EventProcessor

    private inner class Transport : ITransport {
        override fun send(envelope: SentryEnvelope, hint: Hint) {
            sent += ByteArrayOutputStream().also { options.serializer.serialize(envelope, it) }.toString()
        }

        override fun flush(timeoutMillis: Long) = Unit

        override fun getRateLimiter(): RateLimiter? = null

        override fun close(isRestarting: Boolean) = Unit

        override fun close() = Unit
    }

    /** What leaves for [throwable]. It must have held the [secrets], or their absence would prove nothing. */
    private fun assertReportedWithout(throwable: Throwable, vararg secrets: String): String {
        val raw = throwable.stackTraceToString()
        secrets.forEach { assertTrue("$it should be in $raw", it in raw) }

        reporter.record(throwable)

        val report = sent.single()
        secrets.forEach { assertFalse("$it is in $report", it in report) }
        return report
    }

    private fun decodingFailure(): SerializationException {
        val body = """{"quantity":"$AMOUNT","owner":"$EMAIL"}"""
        try {
            Json.decodeFromString(MapSerializer(String.serializer(), Int.serializer()), body)
        } catch (failure: SerializationException) {
            return failure
        }
        throw AssertionError("decoded")
    }

    @Test
    fun aDecodingFailureDoesNotQuoteTheBody() {
        val failure = decodingFailure()

        val report = assertReportedWithout(failure, AMOUNT, EMAIL)

        assertTrue("the class tells what went wrong", "\"value\":\"${failure.javaClass.name}\"" in report)
        assertTrue("and the stack trace where", "\"function\":\"decodingFailure\"" in report)
    }

    @Test
    fun aDecodingFailureDoesNotQuoteTheBodyFromInsideAnotherError() {
        assertReportedWithout(RuntimeException(IOException(decodingFailure())), AMOUNT, EMAIL)
    }

    /** Its message quotes the value in the middle too, where no rule for texts would find it. */
    private fun decodingFailureQuotingEarly(): SerializationException {
        val failure = runCatching { Json.decodeFromString(Boolean.serializer(), "\"$AMOUNT\"") }.exceptionOrNull()
        val quote = checkNotNull(failure?.message).substringBefore("JSON input")
        assertTrue(quote, AMOUNT in quote)
        return failure as SerializationException
    }

    @Test
    fun anErrorThatRepeatsTheMessageOfADecodingFailureDoesNotQuoteTheBody() {
        val failure = decodingFailureQuotingEarly()

        assertReportedWithout(IllegalStateException("Could not read: ${failure.message}", failure), AMOUNT)
    }

    @Test
    fun aSuppressedDecodingFailureDoesNotQuoteTheBody() {
        val failure = IllegalStateException("closed").apply { addSuppressed(decodingFailureQuotingEarly()) }

        assertReportedWithout(failure, AMOUNT)
    }

    @Test
    fun aNumberOrDateThatDidNotParseIsNotQuoted() {
        val amount = runCatching { AMOUNT.toInt() }.exceptionOrNull()
        val date = runCatching { LocalDate.parse("born 1990-01-02") }.exceptionOrNull()

        assertReportedWithout(checkNotNull(amount), AMOUNT)
        sent.clear()
        assertReportedWithout(checkNotNull(date), "1990-01-02")
    }

    /** A URL that does not parse is quoted whole, whatever somebody typed into it. */
    @Test
    fun aUrlThatDidNotParseIsNotQuoted() {
        val typed =
            listOf(
                "https://a.org/s?note=sell all&amount=$AMOUNT",
                "https://a.org/s?note=it's 500 euros&amount=$AMOUNT",
                "https://a.org/s?note=sell\nall&amount=$AMOUNT",
                "https://a.org/sell all $AMOUNT"
            )
        typed.forEach { url ->
            val syntax = assertThrows(URISyntaxException::class.java) { URI(url) }
            assertReportedWithout(syntax, AMOUNT)
            sent.clear()
            val wrapped = assertThrows(IllegalArgumentException::class.java) { URI.create(url) }
            val report = assertReportedWithout(wrapped, AMOUNT)
            assertTrue(report, "\"value\":\"java.net.URISyntaxException\"" in report)
            sent.clear()
        }
        val noProtocol = assertThrows(MalformedURLException::class.java) { URL("sell all $AMOUNT") }
        assertReportedWithout(noProtocol, AMOUNT)
    }

    @Test
    fun aTextThatDidNotParseIsNotQuoted() {
        assertReportedWithout(ParseException("Unparseable amount: $AMOUNT", 0), AMOUNT)
    }

    /** What a server says can hold anything. The error knows which part of it is safe. */
    @Test
    fun anErrorThatSaysWhatIsSafeToReportIsReportedByThatAlone() {
        class ServerFailure :
            IOException("No $AMOUNT for $EMAIL"),
            SafeToReport {
            override val report = "HTTP 422 LOW_CASH"
        }

        val direct = assertReportedWithout(ServerFailure(), AMOUNT)
        assertTrue(direct, "\"value\":\"HTTP 422 LOW_CASH\"" in direct)
        sent.clear()
        val failure = ServerFailure()
        assertReportedWithout(IllegalStateException("Could not buy: ${failure.message}", failure), AMOUNT)
    }

    private class ServerSaid(text: String?, override val report: String, cause: Throwable? = null) :
        IOException(text, cause),
        SafeToReport

    /** Repeated, for the order in which errors were looked at once was random. */
    @Test
    fun ofTwoErrorsWithTheSameMessageTheClassNameWins() {
        repeat(50) {
            val url = assertThrows(MalformedURLException::class.java) { URL("sell all $AMOUNT") }
            val message = checkNotNull(url.message)
            val name = "\"value\":\"java.net.MalformedURLException\""

            listOf(message, "HTTP 500", "Failed: $message").forEach { report ->
                val sentReport = assertReportedWithout(ServerSaid(message, report, url), AMOUNT)
                assertEquals(report, 2, sentReport.split(name).size - 1)
                sent.clear()
            }
        }
    }

    /** One of them says that its message is safe, the other does not. */
    @Test
    fun anErrorThatRepeatsItsMessageDoesNotSpeakForAnother() {
        val message = "No $AMOUNT left"
        val reports = listOf(message, "HTTP 422")

        listOf(reports, reports.reversed()).forEach { (outer, inner) ->
            val report = assertReportedWithout(ServerSaid(message, outer, ServerSaid(message, inner)), AMOUNT)
            assertEquals(2, report.split("\"value\":\"HTTP 422\"").size - 1)
            sent.clear()
        }
    }

    /** "in" is a word of a server and a part of "main". */
    @Test
    fun aShortMessageIsOnlyReplacedWhereItIsTheMessage() {
        reporter.breadcrumb("opened main in the error state")
        reporter.record(IllegalStateException("closed in main", ServerSaid("in", "HTTP 500")))

        val report = sent.single()
        assertTrue(report, "opened main in the error state" in report)
        assertTrue(report, "\"value\":\"closed in main\"" in report)
        assertTrue(report, "\"value\":\"HTTP 500\"" in report)
    }

    /** "5" is no word of its own in "15", but an amount next to a sign or a currency is one. */
    @Test
    fun aShortAmountIsReplacedWhereAWrapperQuotesIt() {
        reporter.breadcrumb("bad amount: 1234.56, 91234.56, 1234.567")
        reporter.record(IllegalStateException("bad amount: 1234.56", ServerSaid("1234.56", "HTTP 422")))
        val report = sent.single()
        assertTrue(report, "\"value\":\"bad amount: HTTP 422\"" in report)
        assertTrue(report, "bad amount: HTTP 422, 91234.56, 1234.567" in report)

        reporter.breadcrumb("5 of 15, \u20ac5")
        reporter.record(ServerSaid("5", "HTTP 422"))
        assertTrue(sent.last(), "HTTP 422 of 15, \u20acHTTP 422" in sent.last())

        // Letters next to it are a currency or a unit.
        reporter.breadcrumb("bad amounts: 1234.56EUR, EUR1234.56, x_1234.56_x, 1234.561EUR")
        reporter.record(ServerSaid("1234.56", "HTTP 422"))
        val expected = "bad amounts: HTTP 422EUR, EURHTTP 422, x_HTTP 422_x, 1234.561EUR"
        assertTrue(sent.last(), expected in sent.last())
    }

    @Test
    fun aLongMessageIsReplacedWhateverStandsNextToIt() {
        listOf("insufficient" to true, "insufficien" to false).forEach { (message, replaced) ->
            reporter.breadcrumb("unsaid: $message, Got ${message}s, x$message")
            reporter.record(ServerSaid(message, "HTTP 500"))

            val expected = if (replaced) "HTTP 500" else message
            assertTrue(sent.last(), "unsaid: $expected, Got ${expected}s, x$expected" in sent.last())
        }
        reporter.breadcrumb("it said(no cash: 5)now")
        reporter.record(ServerSaid("(no cash: 5)", "HTTP 422"))
        assertTrue(sent.last(), "it saidHTTP 422now" in sent.last())
    }

    /** The class in front makes the text long. The message is still the short word, and "in" starts "insufficient". */
    @Test
    fun aShortMessageAfterItsClassIsStillAWord() {
        val name = ServerSaid::class.java.name
        reporter.breadcrumb("$name: in, $name: insufficient")
        reporter.record(ServerSaid("in", "HTTP 500"))

        assertTrue(sent.single(), "$name: HTTP 500, $name: insufficient" in sent.single())
    }

    /** An error made from another one alone repeats its class and message, however short that is. */
    @Test
    fun aShortMessageIsNotRepeatedByTheErrorAroundIt() {
        val server = ServerSaid(AMOUNT, "HTTP 500")

        val report = assertReportedWithout(RuntimeException(server), AMOUNT)

        assertTrue(report, "ServerSaid: HTTP 500\"" in report)
        sent.clear()
        assertReportedWithout(RuntimeException(ParseException(AMOUNT, 0)), AMOUNT)
    }

    /** It gives up by itself: a timeout of JUnit only interrupts the thread, which a loop does not notice. */
    @Test
    fun aCauseThatLoopsIsReportedOnce() {
        var asked = 0
        val first =
            object : IllegalStateException("first") {
                val second = IllegalStateException("second", this)
                override val cause: Throwable
                    get() = if (++asked < 1_000) second else error("went round in circles")
            }

        reporter.record(first)

        assertEquals(1, sent.size)
        assertTrue("asked $asked times", asked < 1_000)
    }

    @Test
    fun aFailedRequestLosesItsQueryAndItsToken() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse(code = 500))
            server.start()
            val request =
                Builder()
                    .url(server.url("/v1/stocks/search?q=my+private+note&limit=77"))
                    .header("Authorization", "Bearer secret-token-1")
                    .build()
            val failure =
                OkHttpClient().newCall(request).execute().use { response ->
                    IOException("Unexpected code $response for ${request.headers.toMultimap()}")
                }

            val report = assertReportedWithout(failure, "my+private+note", "limit=77", "secret-token-1")

            assertTrue("/v1/stocks/search" in report)
        }
    }

    @Test
    fun aBreadcrumbIsCleanedToo() {
        reporter.breadcrumb("opened https://norviq.org/reset?token=abc123")
        reporter.breadcrumb("sent Authorization: Bearer secret-token-1")
        reporter.breadcrumb("signed in as $EMAIL")
        reporter.record(IllegalStateException("closed"))

        val report = sent.single()
        assertTrue("opened https://norviq.org/reset\"" in report)
        listOf("abc123", "secret-token-1", EMAIL).forEach { assertFalse(it, it in report) }
    }

    /** Before it is kept: the SDK also writes it to disk, for a native crash that no hook sees in time. */
    @Test
    fun aBreadcrumbIsCleanedWhenItIsLeft() {
        val crumb = Breadcrumb("https://norviq.org/?token=abc123").apply { setData("to", "$EMAIL opened") }

        val kept = checkNotNull(checkNotNull(options.beforeBreadcrumb).execute(crumb, Hint()))

        assertEquals("https://norviq.org/", kept.message)
        assertEquals(mapOf("to" to "[removed] opened"), kept.data.toMap())
    }

    /** Not from here: from the SDK's own crumbs, or a crash of an earlier run that is sent now. */
    @Test
    fun everyTextOfAnEventIsCleaned() {
        val secret = "https://norviq.org/?token=abc123"
        val event =
            SentryEvent().apply {
                message =
                    Message().apply {
                        message = secret
                        formatted = secret
                        params = listOf(secret)
                    }
                transaction = secret
                setTag("tag", secret)
                setExtra("extra", secret)
                setExtra("object", listOf(secret))
                request = Request().apply { url = secret }
                serverName = "host-of-somebody"
                breadcrumbs = listOf(Breadcrumb(secret).apply { setData("url", secret) })
            }

        val clean = checkNotNull(options.beforeSend).execute(event, Hint())

        val json = StringWriter().also { options.serializer.serialize(checkNotNull(clean), it) }.toString()
        assertFalse(json, "abc123" in json)
        assertFalse(json, "host-of-somebody" in json)
    }

    /** What somebody did just before signing in is still theirs, and part of the same trace. */
    @Test
    fun signingInKeepsWhatWasLeftBefore() {
        reporter.breadcrumb("opened the sign-in screen")
        reporter.record(IllegalStateException("one"))
        reporter.setUser(ALICE)
        reporter.record(IllegalStateException("two"))

        assertTrue("opened the sign-in screen" in sent.last())
        assertEquals(1, sent.flatMap { report -> TRACE_ID.findAll(report).map { it.groupValues[1] } }.toSet().size)
    }

    @Test
    fun theUserIsAUuidAndNothingElse() {
        reporter.setUser(ALICE)
        reporter.record(IllegalStateException("one"))

        assertTrue(sent.single(), "\"user\":{\"id\":\"$ALICE_UPPER\"}" in sent.single())
    }

    @Test
    fun anythingButAUuidIsNobody() {
        reporter.setUser(ALICE)
        assertEquals(ALICE_UPPER, isolationScope.user?.id)
        reporter.setUser(EMAIL)
        assertNull(isolationScope.user)
        reporter.record(IllegalStateException("one"))

        assertFalse("\"user\"" in sent.single())
        assertFalse(EMAIL in sent.single())
    }

    /** Neither by their ID, nor by their crumbs, nor by an ID of the phone both of them use. */
    @Test
    fun afterSigningOutNothingLinksToTheUserBefore() {
        reporter.setUser(ALICE)
        reporter.breadcrumb("hers")
        reporter.setUser(null)
        reporter.record(IllegalStateException("one"))
        reporter.setUser(BOB)
        reporter.record(IllegalStateException("two"))

        val installation = checkNotNull(installationOfTheSdk())
        sent.forEach {
            assertFalse(it, it.contains(ALICE, ignoreCase = true))
            assertFalse(it, "hers" in it)
            assertFalse(it, installation in it)
            assertFalse(it, "boot_time" in it)
        }
        assertTrue("\"device\"" in sent.first())
        assertTrue(BOB in sent.last())
    }

    @Test
    fun saysWhetherItCouldForgetTheUser() {
        assertTrue(reporter.setUser(ALICE))
        assertTrue(reporter.setUser(null))

        val broken = SentryCrashReporter(settings, log::add, init = {}, scopes = { throw NoClassDefFoundError("x") })
        assertFalse(broken.setUser(null))
        assertEquals(listOf("Sentry: java.lang.NoClassDefFoundError"), log)
    }

    /** Every report carries the ID of a trace, which stays the same until something starts a new one. */
    @Test
    fun signingOutStartsANewTrace() {
        reporter.setUser(ALICE)
        repeat(2) { reporter.record(IllegalStateException("hers")) }
        reporter.setUser(null)
        reporter.record(IllegalStateException("nobody's"))

        val traces = sent.map { report -> TRACE_ID.findAll(report).map { it.groupValues[1] }.toSet() }
        assertEquals("one trace in a report: $traces", listOf(1, 1, 1), traces.map { it.size })
        assertEquals("the same user", traces[0], traces[1])
        assertNotEquals("signed out", traces[1], traces[2])
    }

    /** What the SDK made up, for this test or one before. */
    private fun installationOfTheSdk() =
        Class.forName("io.sentry.android.core.Installation").getDeclaredField("deviceId")
            .apply { isAccessible = true }
            .get(null) as String?

    @Test
    fun aTraceIsCleanedToo() {
        val crumb = Breadcrumb("https://norviq.org/?token=abc123")
        val trace =
            SentryTransaction("MainActivity", 1.0, 2.0, emptyList(), emptyMap(), TransactionInfo("component")).apply {
                user = User().apply { id = INSTALLATION }
                contexts.setDevice(phone())
                breadcrumbs = listOf(crumb)
            }

        val clean = checkNotNull(checkNotNull(options.beforeSendTransaction).execute(trace, Hint()))

        assertNull(clean.user)
        assertAnonymous(clean.contexts)
        assertEquals("https://norviq.org/", clean.breadcrumbs?.single()?.message)
    }

    /** Sideloaded or not, which shop, which permissions: the SDK says it of every error and every trace. */
    @Test
    fun howTheAppWasInstalledAndWhatItMayDoIsNotTold() {
        val info = shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName)
        info.requestedPermissions = arrayOf("android.permission.POST_NOTIFICATIONS")
        info.requestedPermissionsFlags = intArrayOf(PackageInfo.REQUESTED_PERMISSION_GRANTED)
        context.packageManager.setInstallerPackageName(context.packageName, SHOP)
        // The SDK reads the shop once for each object with options.
        val processor = androidEventProcessor(SentryAndroidOptions())
        val event = checkNotNull(processor.process(SentryEvent(), Hint()))
        val trace = checkNotNull(processor.process(trace("MainActivity"), Hint()))
        listOf(event, trace).forEach {
            it.setTag("ours", "kept")
            assertEquals(setOf("isSideLoaded", "installerStore", "ours"), it.tags?.keys)
            assertEquals(mapOf("POST_NOTIFICATIONS" to "granted"), it.contexts.app?.permissions)
        }

        val clean =
            listOf(
                checkNotNull(options.beforeSend).execute(event, Hint()),
                checkNotNull(options.beforeSendTransaction).execute(trace, Hint())
            )

        clean.map { checkNotNull(it) }.forEach {
            assertEquals(mapOf("ours" to "kept"), it.tags)
            val app = checkNotNull(it.contexts.app)
            assertNull(app.permissions)
            assertEquals("the rest of the app stays", context.packageName, app.appIdentifier)
        }
    }

    private fun trace(name: String, vararg spans: SentrySpan) =
        SentryTransaction(name, 1.0, 2.0, spans.toList(), emptyMap(), TransactionInfo("custom")).apply {
            contexts.setTrace(SpanContext("ui.load"))
        }

    private fun span(description: String?, data: Map<String, Any>? = null, tags: Map<String, String> = emptyMap()) =
        SentrySpan(
            1.0,
            2.0,
            SentryId(),
            SpanId(),
            null,
            "http.client",
            description,
            null,
            null,
            tags.toMutableMap(),
            emptyMap(),
            data
        )

    private fun json(value: Any) = StringWriter().also { options.serializer.serialize(value, it) }.toString()

    /** The SDK offers no way to change one, and repeats it in the envelope around the trace. */
    @Test
    fun aTraceWithSomethingPrivateInItsNameIsNotSent() {
        val hook = checkNotNull(options.beforeSendTransaction)

        assertNull(hook.execute(trace("GET https://a.org/s?note=sell"), Hint()))
        assertNull(hook.execute(trace("plan of $EMAIL"), Hint()))
        assertNotNull(hook.execute(trace("MainActivity"), Hint()))
    }

    @Test
    fun theSpansOfATraceAreCleaned() {
        val secret = "https://a.org/s?note=abc123"
        val trace =
            trace(
                "MainActivity",
                span("GET $secret"),
                span("GET https://a.org/s", mapOf("url" to secret, "status" to 200, "object" to listOf(secret))),
                span(null, tags = mapOf("tag" to secret))
            )
        checkNotNull(trace.contexts.trace).apply {
            description = secret
            setData("url", secret)
            setData("object", listOf(secret))
            setTag("tag", secret)
        }
        assertTrue("abc123" in json(trace))

        val clean = checkNotNull(checkNotNull(options.beforeSendTransaction).execute(trace, Hint()))

        assertFalse(json(clean), "abc123" in json(clean))
        val root = checkNotNull(clean.contexts.trace).data
        assertEquals("https://a.org/s", root["url"])
        assertFalse("nobody can tell what an object says", "object" in root)
        assertEquals(
            "the span whose text cannot be changed is gone",
            listOf("GET https://a.org/s", null),
            clean.spans.map { it.description }
        )
        assertEquals(mapOf("url" to "https://a.org/s", "status" to 200), clean.spans.first().data)
    }

    private fun phone() = Device().apply {
        id = INSTALLATION
        name = "Phone of Somebody"
        bootTime = Date(1)
        model = "Pixel"
    }

    private fun assertAnonymous(contexts: Contexts) {
        val device = checkNotNull(contexts.device)
        assertNull(device.id)
        assertNull(device.name)
        assertNull(device.bootTime)
        assertEquals("Pixel", device.model)
    }

    @Test
    fun startGivesTheSdkItsSettings() {
        val given = mutableListOf<Sentry.OptionsConfiguration<SentryAndroidOptions>>()

        SentryCrashReporter(settings, log::add, init = given::add).start()

        assertEquals(listOf(settings), given)
    }

    /** A DSN with a typo throws, and its message quotes the DSN. */
    @Test
    fun anSdkThatDoesNotStartDoesNotStopTheApp() {
        val broken = SentryCrashReporter(settings, log::add, init = { throw IllegalArgumentException("dsn") })

        broken.start()
        broken.setUser(ALICE)
        broken.breadcrumb("one")
        broken.record(IllegalStateException("one"))

        assertEquals(listOf("Sentry: java.lang.IllegalArgumentException"), log)
        if (Sentry.isEnabled()) fail("started")
    }
}
