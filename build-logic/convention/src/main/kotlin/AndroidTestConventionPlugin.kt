import com.android.build.api.dsl.CommonExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.withType
import org.norviq.buildlogic.configureRobolectricAndroid
import org.norviq.buildlogic.libs
import org.norviq.buildlogic.useRobolectricAndroid

/**
 * `norviq.android.test`: local (JVM) unit-test setup, applied by the application and library
 * plugins after AGP.
 *
 * Robolectric runs offline, on the Android jars of [configureRobolectricAndroid].
 */
class AndroidTestConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            extensions.getByType<CommonExtension>().testOptions.unitTests.isIncludeAndroidResources = true

            useRobolectricAndroid()

            val testSources = fileTree("src") { include("test*/**/*.kt") }
            tasks.withType<Test>().configureEach {
                // Hilt packs a library's own classes as test classes, so Gradle takes a module with no
                // tests for one whose tests were not found. Fail only when there are test sources.
                failOnNoDiscoveredTests.set(testSources.elements.map { it.isNotEmpty() })
            }

            dependencies {
                add("testImplementation", libs.findLibrary("junit4").get())
            }
        }
    }
}
