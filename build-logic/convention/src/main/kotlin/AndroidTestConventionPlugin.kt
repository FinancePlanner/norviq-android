import com.android.build.api.dsl.CommonExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.withType
import org.norviq.buildlogic.libs

/**
 * `norviq.android.test`: local (JVM) unit-test setup, applied by the application and library
 * plugins after AGP.
 *
 * Robolectric downloads its `android-all` jars to the local Maven repository, `~/.m2` by
 * default. They go under the Gradle user home instead, so nothing is cached in `~`.
 */
class AndroidTestConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            extensions.getByType<CommonExtension>().testOptions.unitTests.isIncludeAndroidResources = true

            val robolectricRepository = gradle.gradleUserHomeDir.resolve("robolectric").absolutePath
            val testSources = fileTree("src") { include("test*/**/*.kt") }
            tasks.withType<Test>().configureEach {
                systemProperty("maven.repo.local", robolectricRepository)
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
