import io.github.takahirom.roborazzi.RoborazziExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.withType
import org.norviq.buildlogic.libs

/**
 * `norviq.screenshot`: Roborazzi tests of an Android library with Compose, drawn on the JVM by Robolectric.
 * `recordRoborazziDebug` writes the goldens to `src/test/snapshots`, and `check` compares with them.
 */
class ScreenshotConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            apply(plugin = "io.github.takahirom.roborazzi")
            extensions.configure<RoborazziExtension> {
                outputDir.set(layout.projectDirectory.dir("src/test/snapshots"))
            }
            tasks.withType<Test>().configureEach {
                // Draws through a hardware renderer, as a device does. A plain canvas ignores Modifier.blur.
                systemProperty("robolectric.pixelCopyRenderMode", "hardware")
            }
            tasks.named("check") { dependsOn("verifyRoborazziDebug") }

            dependencies {
                add("testImplementation", platform(libs.findLibrary("androidx-compose-bom").get()))
                add("testImplementation", libs.findLibrary("androidx-compose-ui-test-junit4").get())
                add("testRuntimeOnly", libs.findLibrary("androidx-compose-ui-test-manifest").get())
                add("testImplementation", libs.findLibrary("robolectric").get())
                add("testImplementation", libs.findLibrary("roborazzi").get())
            }
        }
    }
}
