import com.android.build.api.dsl.LibraryExtension
import com.android.build.api.variant.LibraryAndroidComponentsExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.configure
import org.norviq.buildlogic.configureKotlinAndroid
import org.norviq.buildlogic.configureLibraryBuildTypes
import org.norviq.buildlogic.intVersion
import org.norviq.buildlogic.libs

/**
 * `norviq.android.library`: every Android library module.
 *
 * The namespace defaults to the module path, so `:core:network` is `org.norviq.core.network`.
 */
class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            apply(plugin = "com.android.library")
            apply(plugin = "norviq.android.test")
            apply(plugin = "norviq.quality")

            extensions.configure<LibraryExtension> {
                configureKotlinAndroid(this)
                namespace = "org.norviq." + path.removePrefix(":").replace(':', '.').replace('-', '_')
                defaultConfig.testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
                lint.targetSdk = libs.intVersion("targetSdk")
                testOptions.targetSdk = libs.intVersion("targetSdk")
                configureLibraryBuildTypes()
            }
            // Without tests of its own, a module would install an app on the device that crashes at once.
            val hasDeviceTests = file("src/androidTest").exists()
            extensions.configure<LibraryAndroidComponentsExtension> {
                beforeVariants { it.androidTest.enable = it.androidTest.enable && hasDeviceTests }
            }
        }
    }
}
