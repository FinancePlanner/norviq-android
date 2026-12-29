import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.apply
import org.norviq.buildlogic.configureCoverage
import org.norviq.buildlogic.configureDetekt
import org.norviq.buildlogic.configureLint
import org.norviq.buildlogic.configureSpotless

/**
 * `norviq.quality`: formatting (Spotless with ktlint), static analysis (detekt, Android Lint) and
 * coverage (Kover) for one module, all part of its `check` task. The application, library and JVM
 * plugins apply it, so a module never has to.
 *
 * What needs the whole build (module boundaries, dependency health, the merged coverage report) is
 * in [RootQualityConventionPlugin].
 */
class QualityConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            configureSpotless()
            configureDetekt()
            configureLint()
            configureCoverage()
            // Writes this module's part of the root `buildHealth` report.
            apply(plugin = "com.autonomousapps.dependency-analysis")
        }
    }
}
