package org.norviq.core.analytics.sinks

import android.content.Context
import com.posthog.PersonProfiles
import com.posthog.PostHog
import com.posthog.PostHogConfig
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
}

/** The one service that gets every event, its properties and the user. */
internal class PostHogSink(
    context: Context,
    key: String,
    private val client: PostHogInterface = PostHog,
    private val setUp: (PostHogAndroidConfig) -> Unit = { PostHogAndroid.setup(context, it) }
) : AnalyticsSink {
    override val name = "PostHog"
    override val accepts = Accepts(event = { true }, properties = true, identity = true)

    private val config = postHogConfig(key)

    override fun start() = setUp(config)

    override fun track(event: String, properties: Map<String, Any>) = client.capture(event, properties = properties)

    /** While it knows somebody else, the SDK ignores the new user and books their events under the old one. */
    override fun identify(userId: String) {
        client.identify(userId)
        if (client.distinctId() != userId) {
            reset()
            client.identify(userId)
        }
    }

    /** The SDK would keep the ID of the device: the first anonymous ID here, whoever that was. */
    override fun reset() {
        config.cachePreferences?.remove(PostHogPreferences.DEVICE_ID)
        client.reset()
    }
}
