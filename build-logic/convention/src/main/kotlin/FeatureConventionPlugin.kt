import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.apply

/**
 * `norviq.feature`: a feature module, an Android library with Compose and Hilt.
 * Core-module dependencies are added here once the core modules exist.
 */
class FeatureConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            apply(plugin = "norviq.android.library")
            apply(plugin = "norviq.compose")
            apply(plugin = "norviq.hilt")
        }
    }
}
