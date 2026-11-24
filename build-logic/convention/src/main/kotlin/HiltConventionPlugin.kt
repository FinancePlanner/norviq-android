import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.dependencies
import org.norviq.buildlogic.libs

/**
 * `norviq.hilt`: Hilt with KSP. Android modules get the Hilt Gradle plugin and `hilt-android`;
 * plain JVM modules get `hilt-core`.
 */
class HiltConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            apply(plugin = "com.google.devtools.ksp")
            dependencies {
                add("ksp", libs.findLibrary("hilt-compiler").get())
            }

            pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
                dependencies {
                    add("implementation", libs.findLibrary("hilt-core").get())
                }
            }

            listOf("com.android.application", "com.android.library").forEach { androidPlugin ->
                pluginManager.withPlugin(androidPlugin) {
                    apply(plugin = "com.google.dagger.hilt.android")
                    dependencies {
                        add("implementation", libs.findLibrary("hilt-android").get())
                    }
                }
            }
        }
    }
}
