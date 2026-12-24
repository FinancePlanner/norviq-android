package org.norviq.buildlogic

import dev.detekt.gradle.extensions.DetektExtension
import dev.detekt.gradle.extensions.FailOnSeverity
import org.gradle.api.Project
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies

private const val RULES_PROJECT = ":tools:detekt-rules"

/**
 * detekt for a module, with the Compose rules and Norviq's own.
 *
 * In detekt 2 the plain `detekt` task runs without type resolution and silently skips the rules
 * that need it, unused variables and private properties among them. `detektMain` and `detektTest`
 * run them, so `detekt` depends on both.
 */
internal fun Project.configureDetekt() {
    applyDetekt()
    extensions.configure<DetektExtension> {
        // The variants share their sources; one with type resolution is enough.
        ignoredBuildTypes.set(listOf(BETA_BUILD_TYPE, "release"))
    }
    dependencies {
        add("detektPlugins", libs.findLibrary("compose-rules-detekt").get())
        // The rules cannot be their own plugin.
        if (path != RULES_PROJECT) add("detektPlugins", project(RULES_PROJECT))
    }
    tasks.named("detekt") {
        dependsOn("detektMain", "detektTest")
    }
}

/** detekt for build-logic, an included build that the module plugins do not reach. */
internal fun Project.configureRootDetekt() {
    applyDetekt()
    extensions.configure<DetektExtension> {
        source.setFrom(fileTree("build-logic") { include("*/src/**/*.kt") })
    }
    dependencies {
        // detekt.yml configures the Compose rules, so they must be loaded for it to validate.
        add("detektPlugins", libs.findLibrary("compose-rules-detekt").get())
    }
}

private fun Project.applyDetekt() {
    apply(plugin = "dev.detekt")
    extensions.configure<DetektExtension> {
        config.setFrom(rootProject.file("config/detekt/detekt.yml"))
        buildUponDefaultConfig.set(true)
        allRules.set(false)
        parallel.set(true)
        basePath.set(rootProject.layout.projectDirectory)
        // Any finding fails, whatever severity its rule has (`maxIssues: 0` in detekt 1).
        failOnSeverity.set(FailOnSeverity.Info)
    }
}
