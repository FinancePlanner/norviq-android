import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.configure
import org.norviq.buildlogic.configureAppBuildTypes
import org.norviq.buildlogic.configureKotlinAndroid
import org.norviq.buildlogic.configureResourceNameCheck
import org.norviq.buildlogic.intVersion
import org.norviq.buildlogic.libs

/** `norviq.android.application`: the `app` module. */
class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            apply(plugin = "com.android.application")
            apply(plugin = "norviq.android.test")
            apply(plugin = "norviq.quality")

            extensions.configure<ApplicationExtension> {
                configureKotlinAndroid(this)
                defaultConfig.targetSdk = libs.intVersion("targetSdk")
                configureAppBuildTypes()
            }
            configureResourceNameCheck()
        }
    }
}
