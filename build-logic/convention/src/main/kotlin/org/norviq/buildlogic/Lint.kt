package org.norviq.buildlogic

import com.android.build.api.dsl.CommonExtension
import com.android.build.api.dsl.Lint
import org.gradle.api.Project
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.getByType

/**
 * Android Lint for a module. `check` runs the release-like `lintBeta` as well as AGP's default,
 * `lintDebug`. A plain JVM module gets the standalone lint plugin: without it, `checkDependencies`
 * in the app would silently skip the module.
 */
internal fun Project.configureLint() {
    listOf("com.android.application", "com.android.library").forEach { androidPlugin ->
        pluginManager.withPlugin(androidPlugin) {
            configureLintOptions(extensions.getByType<CommonExtension>().lint)
            tasks.named("check") { dependsOn("lintBeta") }
        }
    }
    pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
        apply(plugin = "com.android.lint")
        extensions.configure<Lint> { configureLintOptions(this) }
    }
}

/** Warnings are errors and there is no baseline. Single checks are tuned in `config/lint/lint.xml`. */
private fun Project.configureLintOptions(lint: Lint) {
    lint.apply {
        lintConfig = rootProject.file("config/lint/lint.xml")
        abortOnError = true
        warningsAsErrors = true
        checkDependencies = true
        error += "HardcodedText"
        informational += "MissingTranslation"
    }
}
