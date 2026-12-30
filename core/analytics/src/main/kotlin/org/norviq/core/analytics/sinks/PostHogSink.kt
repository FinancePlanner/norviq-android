package org.norviq.core.analytics.sinks

import android.annotation.SuppressLint
import android.content.Context
import com.posthog.PersonProfiles
import com.posthog.PostHog
import com.posthog.PostHogConfig
import com.posthog.PostHogEvent
import com.posthog.PostHogInterface
import com.posthog.android.PostHogAndroid
import com.posthog.android.PostHogAndroidConfig
import com.posthog.internal.PostHogPreferences

/** Our own events and the four of the app's lifecycle. Every switch that collects something else is off here. */
internal fun postHogConfig(key: String) = PostHogAndroidConfig(
    projectToken = key,
    host = PostHogConfig.DEFAULT_EU_HOST,
    captureApplicationLifecycleEvents = true,
    captureDeepLinks = false,
    captureScreenViews = false,
    capturePushNotificationSubscriptions = false,
    capturePushNotificationOpened = false
).apply {
    captureElementInteractions = false
    captureRageClicks = false
    captureDeadClicks = false
    surveys = false
    sessionReplay = false
    sessionReplayConfig.captureLogcat = false
    sessionReplayConfig.captureTouches = false
    errorTrackingConfig.autoCapture = false
    errorTrackingConfig.captureNativeCrashes = false
    errorTrackingConfig.exceptionSteps.enabled = false
    preloadFeatureFlags = false
    sendFeatureFlagEvent = false
    setDefaultPersonProperties = false
    disableGeoIp = true
    personProfiles = PersonProfiles.IDENTIFIED_ONLY
    reuseAnonymousId = false
    debug = false
    addBeforeSend { it.listedFieldsOnly() }
}

/** The one service that gets every event, its properties and the user. */
internal class PostHogSink(
    private val context: Context,
    key: String,
    private val client: PostHogInterface = PostHog,
    private val setUp: (PostHogAndroidConfig) -> Unit = { PostHogAndroid.setup(context, it) }
) : AnalyticsSink {
    override val name = "PostHog"
    override val accepts = Accepts(event = { true }, properties = true, lists = true, identity = true)

    /** Whether the user who signed out before the start is not forgotten yet. The SDK sends from several threads. */
    @Volatile
    private var forgetting = false

    /** The ID they had. An event can still be on its way with it. */
    @Volatile
    private var forgotten: String? = null

    private val config =
        postHogConfig(key).apply {
            addBeforeSend { event -> event.takeUnless { forgetting || it.distinctId == forgotten } }
        }

    /**
     * The SDK reports by itself that the app was opened, as it starts and from the main thread, and can forget a user
     * only once it runs. So nothing leaves until it has, and nothing under the old ID after that.
     */
    override fun start(signedOut: Boolean) {
        forgetting = signedOut
        setUp(config)
        if (signedOut) {
            forgotten = client.distinctId()
            reset()
            forgetting = false
        }
    }

    override fun track(event: String, properties: Map<String, Any>) =
        client.capture(event, properties = ours(properties))

    /** While it knows somebody else, the SDK ignores the new user and books their events under the old one. */
    override fun identify(userId: String) {
        if (userId == forgotten) forgotten = null
        client.identify(userId)
        if (client.distinctId() != userId) {
            reset()
            client.identify(userId)
        }
    }

    /** The SDK would keep the ID of the device: the first anonymous ID here, whoever that was. */
    override fun reset() {
        val before = client.distinctId()
        config.cachePreferences?.remove(PostHogPreferences.DEVICE_ID)
        client.reset()
        // An SDK that could not start ignores all this, and would know the user again at the next launch.
        check(client.distinctId() != before) { "The user is still known" }
        check(isSaved()) { "The user is still in the file" }
    }

    /**
     * Waits for what the SDK left to another thread to write: in Android all changes of one file take turns. The KTX
     * function would not say whether it worked.
     */
    @SuppressLint("UseKtx")
    private fun isSaved() =
        context.getSharedPreferences("posthog-android-${config.projectToken}", Context.MODE_PRIVATE).edit().commit()
}
