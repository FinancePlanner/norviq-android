import com.android.build.api.dsl.CommonExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.getByType
import org.norviq.buildlogic.configureAndroidCompose
import org.norviq.buildlogic.configureComposeReports

/** `norviq.compose`: Jetpack Compose for an Android module. Apply after an Android plugin. */
class ComposeConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            apply(plugin = "org.jetbrains.kotlin.plugin.compose")
            configureAndroidCompose(extensions.getByType<CommonExtension>())
            configureComposeReports()
        }
    }
}
