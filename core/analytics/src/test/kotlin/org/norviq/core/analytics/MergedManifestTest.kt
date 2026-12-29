package org.norviq.core.analytics

import android.content.pm.PackageManager.GET_ACTIVITIES
import android.content.pm.PackageManager.GET_META_DATA
import android.content.pm.PackageManager.GET_PERMISSIONS
import android.content.pm.PackageManager.GET_PROVIDERS
import android.content.pm.PackageManager.GET_RECEIVERS
import android.content.pm.PackageManager.GET_SERVICES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** What the SDKs leave in the app's manifest. An upgrade that adds something fails here, and is then decided on. */
@RunWith(RobolectricTestRunner::class)
class MergedManifestTest {
    private val app =
        RuntimeEnvironment.getApplication().run {
            val parts = GET_PROVIDERS or GET_ACTIVITIES or GET_SERVICES or GET_RECEIVERS
            val everything = parts or GET_PERMISSIONS or GET_META_DATA
            packageManager.getPackageInfo(packageName, everything)
        }

    /** A provider runs at every launch, before the app does and whatever the keys say. */
    @Test
    fun noSdkStartsByItself() {
        assertEquals(
            listOf("androidx.startup.InitializationProvider"),
            app.providers.orEmpty().map { it.name }.filterNot { it.startsWith("androidx.test.") }
        )
        val metaData = checkNotNull(app.applicationInfo?.metaData)
        assertEquals(true, metaData.containsKey("io.sentry.auto-init"))
        assertFalse(metaData.getBoolean("io.sentry.auto-init"))
    }

    /** The one provider that is left starts whatever is named inside it. These are libraries the SDKs use. */
    @Test
    fun noSdkStartsThroughAndroidxStartup() {
        val startup = checkNotNull(app.providers).single { it.name == "androidx.startup.InitializationProvider" }

        assertEquals(
            setOf(
                "androidx.emoji2.text.EmojiCompatInitializer",
                "androidx.lifecycle.ProcessLifecycleInitializer",
                "androidx.profileinstaller.ProfileInstallerInitializer",
                "okhttp3.internal.platform.PlatformInitializer"
            ),
            checkNotNull(startup.metaData).keySet()
        )
    }

    @Test
    fun theSdksAddNoScreen() {
        assertEquals(emptyList<String>(), app.activities.orEmpty().map { it.name })
    }

    @Test
    fun theSdksAskForTheNetworkAlone() {
        assertEquals(
            setOf("android.permission.ACCESS_NETWORK_STATE", "android.permission.INTERNET"),
            app.requestedPermissions.orEmpty().filterNot { it.startsWith(app.packageName) }.toSet()
        )
    }

    @Test
    fun theSdksAddNoServiceAndNoReceiverOfTheirOwn() {
        assertEquals(emptyList<String>(), app.services.orEmpty().map { it.name })
        assertEquals(
            listOf("androidx.profileinstaller.ProfileInstallReceiver"),
            app.receivers.orEmpty().map { it.name }
        )
    }
}
