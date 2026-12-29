import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.provider.MapProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

private const val APP_PATH = ":app"
private const val FEATURE_PREFIX = ":feature:"

/**
 * The forbidden edges out of [projectPath], as `from -> to`.
 *
 * Only `:app` may depend on a feature module. Everything else, features and core modules included,
 * may not. A module's edge to itself is not a dependency on another module.
 */
fun findBoundaryViolations(projectPath: String, dependencyPaths: List<String>): List<String> =
    if (projectPath == APP_PATH) {
        emptyList()
    } else {
        dependencyPaths
            .distinct()
            .filter { it.startsWith(FEATURE_PREFIX) && it != projectPath }
            .map { "$projectPath -> $it" }
    }

/** `checkModuleBoundaries`: fails listing every forbidden project-to-project edge in the build. */
@DisableCachingByDefault(because = "Compares a few strings; there is no output to cache")
abstract class CheckModuleBoundariesTask : DefaultTask() {
    /** Project path to the paths of the projects it declares a dependency on, in any configuration. */
    @get:Input
    abstract val projectDependencies: MapProperty<String, List<String>>

    @TaskAction
    fun check() {
        val violations =
            projectDependencies.get().toSortedMap().flatMap { (path, dependencies) ->
                findBoundaryViolations(path, dependencies)
            }
        if (violations.isNotEmpty()) {
            throw GradleException(
                "Only $APP_PATH may depend on a feature module:\n" + violations.joinToString("\n") { "  $it" }
            )
        }
    }
}
