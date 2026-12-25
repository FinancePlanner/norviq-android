package org.norviq.core.analytics

import android.content.Context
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
import io.sentry.android.core.BuildInfoProvider
import io.sentry.android.core.SentryAndroidOptions
import io.sentry.protocol.Contexts
import io.sentry.protocol.Device
import io.sentry.protocol.Message
import io.sentry.protocol.Request
import io.sentry.protocol.SentryTransaction
import io.sentry.protocol.TransactionInfo
import io.sentry.protocol.User
import io.sentry.transport.ITransport
import io.sentry.transport.RateLimiter
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.StringWriter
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private const val INSTALLATION = "0123456789abcdef0123456789abcdef"
private const val AMOUNT = "1234.56"
private const val EMAIL = "someone@example.org"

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
    private fun androidEventProcessor(): EventProcessor =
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
            assertTrue("code=500" in report)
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

    @Test
    fun theUserIsAUuidAndNothingElse() {
        reporter.setUser(ALICE)
        reporter.record(IllegalStateException("one"))

        assertTrue(sent.single(), "\"user\":{\"id\":\"$ALICE\"}" in sent.single())
    }

    @Test
    fun anythingButAUuidIsNobody() {
        reporter.setUser(ALICE)
        assertEquals(ALICE, isolationScope.user?.id)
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
            assertFalse(it, ALICE in it)
            assertFalse(it, "hers" in it)
            assertFalse(it, installation in it)
            assertFalse(it, "boot_time" in it)
        }
        assertTrue("\"device\"" in sent.first())
        assertTrue(BOB in sent.last())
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
