package org.norviq.buildlogic

import com.diffplug.gradle.spotless.SpotlessExtension
import org.gradle.api.Project
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.configure

/** ktlint for a module's Kotlin sources and build script. Its settings are in `.editorconfig`. */
internal fun Project.configureSpotless() {
    configureKtlint(sources = listOf("src/**/*.kt"), scripts = listOf("*.kts"))
}

/**
 * ktlint for the Kotlin that belongs to no module (build-logic and the root scripts), and
 * whitespace for every Markdown, TOML and XML file in the repository.
 */
internal fun Project.configureRootSpotless() {
    configureKtlint(
        sources = listOf("build-logic/*/src/**/*.kt"),
        scripts = listOf("*.kts", "build-logic/*.kts", "build-logic/*/*.kts")
    )
    extensions.configure<SpotlessExtension> {
        format("misc") {
            target(
                fileTree(rootDir) {
                    include("**/*.md", "**/*.toml", "**/*.xml")
                    // Dot directories hold caches, IDE state and agent notes.
                    exclude("**/build/**", "**/.*/**")
                    // Written by Gradle, which would undo the formatting.
                    exclude("gradle/verification-metadata.xml")
                }
            )
            trimTrailingWhitespace()
            endWithNewline()
        }
    }
}

private fun Project.configureKtlint(sources: List<String>, scripts: List<String>) {
    apply(plugin = "com.diffplug.spotless")
    val ktlint = libs.version("ktlint")
    extensions.configure<SpotlessExtension> {
        kotlin {
            target(sources)
            ktlint(ktlint)
        }
        kotlinGradle {
            target(scripts)
            ktlint(ktlint)
        }
    }
}
