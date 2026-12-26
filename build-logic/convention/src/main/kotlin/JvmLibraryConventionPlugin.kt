import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.dependencies
import org.norviq.buildlogic.configureAndroidApiCheck
import org.norviq.buildlogic.configureKotlinToolchain
import org.norviq.buildlogic.libs

/** `norviq.jvm.library`: a plain Kotlin/JVM module with no Android dependency. */
class JvmLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            apply(plugin = "org.jetbrains.kotlin.jvm")
            apply(plugin = "norviq.quality")
            configureKotlinToolchain()
            configureAndroidApiCheck()

            dependencies {
                add("testImplementation", libs.findLibrary("junit4").get())
            }
        }
    }
}
