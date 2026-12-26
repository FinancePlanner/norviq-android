package org.norviq.buildlogic

import com.android.build.api.dsl.CommonExtension
import com.android.build.api.variant.AndroidComponentsExtension
import dev.detekt.gradle.Detekt
import dev.detekt.gradle.extensions.DetektExtension
import dev.detekt.gradle.extensions.FailOnSeverity
import org.gradle.api.Project
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.named
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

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
    tasks.named("detekt") {
        dependsOn("detektMain", "detektTest")
    }
    pluginManager.withPlugin("com.android.base") { showBuildConfigToDetekt() }
}

/** AGP writes `BuildConfig` in Java, which detekt cannot read: it needs the compiled class. */
private fun Project.showBuildConfigToDetekt() {
    extensions.configure<AndroidComponentsExtension<*, *, *>>("androidComponents") {
        onVariants(selector().withBuildType("debug")) {
            if (extensions.getByType<CommonExtension>().buildFeatures.buildConfig != true) return@onVariants
            tasks.withType<Detekt>().configureEach {
                if (name != "detektDebug") return@configureEach
                val kotlin = tasks.named<KotlinJvmCompile>("compileDebugKotlin")
                val java = tasks.named<JavaCompile>("compileDebugJavaWithJavac")
                // Adding to the class path drops detekt's own, which is the first two.
                classpath.from(kotlin.flatMap { it.destinationDirectory }, kotlin.map { it.libraries })
                classpath.from(java.flatMap { it.destinationDirectory })
            }
        }
    }
}

/** detekt for build-logic, an included build that the module plugins do not reach. */
internal fun Project.configureRootDetekt() {
    applyDetekt()
    extensions.configure<DetektExtension> {
        source.setFrom(fileTree("build-logic") { include("*/src/**/*.kt") })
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
    // Every project loads both rule sets, tools/detekt-rules and build-logic included: detekt then
    // knows every section of detekt.yml, and a rule set that fails to load fails the build.
    dependencies {
        add("detektPlugins", libs.findLibrary("compose-rules-detekt").get())
        add("detektPlugins", project(RULES_PROJECT))
    }
}
