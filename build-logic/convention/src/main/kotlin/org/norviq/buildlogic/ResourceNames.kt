package org.norviq.buildlogic

import CheckResourceNamesTask
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import com.android.build.api.variant.ApplicationVariant
import org.gradle.api.Project
import org.gradle.api.artifacts.component.ComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.type.ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.register

/** The module that holds the imported strings, 2,688 of them under names nobody chose by hand. */
private const val STRINGS = ":core:ui"

/** Runs `checkResourceNames` as part of `check`, on all that goes into any variant of the app. */
internal fun Project.configureResourceNameCheck() {
    val appPath = path
    val checkResourceNames =
        tasks.register<CheckResourceNamesTask>("checkResourceNames") {
            group = "verification"
            description = "Fails when a resource name of $STRINGS is also used elsewhere in the app."
            ownPath.set(STRINGS)
        }
    tasks.named("check") { dependsOn(checkResourceNames) }
    extensions.configure<ApplicationAndroidComponentsExtension> {
        onVariants { variant -> checkResourceNames.configure { add(variant, appPath) } }
    }
}

/** Adds the resources of the app at [appPath] itself, also generated ones, and those of every library it takes in. */
private fun CheckResourceNamesTask.add(variant: ApplicationVariant, appPath: String) {
    val libraries =
        variant.runtimeConfiguration.incoming.artifactView {
            attributes.attribute(ARTIFACT_TYPE_ATTRIBUTE, "android-res")
        }.artifacts
    resources.from(libraries.artifactFiles)
    owners.putAll(
        libraries.resolvedArtifacts.map { found ->
            found.associate { it.file.path to it.id.componentIdentifier.owner() }
        }
    )
    variant.sources.res?.all?.let { layers ->
        val ours = layers.map { it.flatten() }
        resources.from(ours)
        owners.putAll(ours.map { directories -> directories.associate { it.asFile.path to appPath } })
    }
}

private fun ComponentIdentifier.owner() = (this as? ProjectComponentIdentifier)?.projectPath ?: displayName
