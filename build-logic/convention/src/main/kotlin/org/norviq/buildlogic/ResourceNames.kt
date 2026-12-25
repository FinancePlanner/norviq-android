package org.norviq.buildlogic

import CheckResourceNamesTask
import org.gradle.api.Project
import org.gradle.api.artifacts.component.ComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.type.ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE
import org.gradle.kotlin.dsl.register

/** The module that holds the imported strings, 2,688 of them under names nobody chose by hand. */
private const val STRINGS = ":core:ui"

/** Runs `checkResourceNames` as part of `check`. Debug has every library of the other build types, and its tools. */
internal fun Project.configureResourceNameCheck() {
    val appPath = path
    val checkResourceNames =
        tasks.register<CheckResourceNamesTask>("checkResourceNames") {
            group = "verification"
            description = "Fails when a resource name of $STRINGS is also used elsewhere in the app."
            val libraries =
                configurations.named("debugRuntimeClasspath").map { classpath ->
                    classpath.incoming.artifactView {
                        attributes.attribute(ARTIFACT_TYPE_ATTRIBUTE, "android-res")
                    }.artifacts
                }
            val ours = layout.projectDirectory.dir("src").asFile.listFiles().orEmpty().map { it.resolve("res") }
            ownPath.set(STRINGS)
            resources.from(libraries.map { it.artifactFiles }, ours)
            owners.set(
                libraries.flatMap { it.resolvedArtifacts }.map { artifacts ->
                    ours.filter { it.isDirectory }.associate { it.path to appPath } +
                        artifacts.associate { it.file.path to it.id.componentIdentifier.owner() }
                }
            )
        }
    tasks.named("check") { dependsOn(checkResourceNames) }
}

private fun ComponentIdentifier.owner() = (this as? ProjectComponentIdentifier)?.projectPath ?: displayName
