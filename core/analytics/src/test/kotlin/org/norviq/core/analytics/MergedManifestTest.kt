package org.norviq.core.analytics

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
            val everything = GET_PROVIDERS or GET_PERMISSIONS or GET_SERVICES or GET_RECEIVERS or GET_META_DATA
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
