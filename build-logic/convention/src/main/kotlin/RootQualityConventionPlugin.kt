import com.autonomousapps.DependencyAnalysisExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType
import org.norviq.buildlogic.configureDependencyHealth
import org.norviq.buildlogic.configureMergedCoverage
import org.norviq.buildlogic.configureRobolectricAndroid
import org.norviq.buildlogic.configureRootDetekt
import org.norviq.buildlogic.configureRootSpotless

/**
 * `norviq.root.quality`: the gates that need the whole build, for the root project only. Module
 * boundaries, dependency health, the merged coverage report, the files that belong to no module,
 * and build-logic's own checks all hang off the root `check` task.
 */
class RootQualityConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        require(target == target.rootProject) { "norviq.root.quality belongs on the root project" }
        with(target) {
            apply(plugin = "base")
            configureRootSpotless()
            configureRootDetekt()
            configureMergedCoverage()
            configureRobolectricAndroid()

            apply(plugin = "com.autonomousapps.dependency-analysis")
            extensions.configure<DependencyAnalysisExtension> { configureDependencyHealth() }

            val checkModuleBoundaries =
                tasks.register<CheckModuleBoundariesTask>("checkModuleBoundaries") {
                    group = "verification"
                    description = "Fails when a module other than :app depends on a feature module."
                    projectDependencies.set(provider { projectDependencyPaths() })
                }

            tasks.named("check") {
                dependsOn(checkModuleBoundaries, "buildHealth")
                dependsOn(gradle.includedBuild("build-logic").task(":convention:check"))
            }
        }
    }

    /** Read when the task graph is stored, after every module has been configured. */
    private fun Project.projectDependencyPaths(): Map<String, List<String>> = subprojects.associate { module ->
        module.path to
            module.configurations
                .flatMap { it.dependencies.withType<ProjectDependency>() }
                .map { it.path }
                .distinct()
                .sorted()
    }
}
