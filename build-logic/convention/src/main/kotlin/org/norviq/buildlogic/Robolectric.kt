package org.norviq.buildlogic

import org.gradle.api.Project
import org.gradle.api.file.Directory
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType

private const val ANDROID_JARS = "robolectricAndroid"

/**
 * The Android jars Robolectric runs, one for each SDK the tests ask for. By itself it would download them past
 * Gradle's checksums, to `~/.m2`. Here they are dependencies like any other, and are put in one folder for all modules,
 * where Robolectric looks for them by name. A test that asks for another SDK fails and names the jar it misses.
 */
internal fun Project.configureRobolectricAndroid() {
    // They are versions of one library, and a configuration would keep only the newest.
    val jars = listOf("robolectric-android-sdk30", "robolectric-android-sdk36").map { alias ->
        val android = dependencies.create(libs.findLibrary(alias).get().get())
        configurations.create(alias) {
            isTransitive = false
            dependencies.add(android)
        }
    }
    tasks.register<Sync>(ANDROID_JARS) {
        from(jars)
        into(robolectricAndroidJars())
    }
}

/** Robolectric in a module: offline, with the jars of [configureRobolectricAndroid]. */
internal fun Project.useRobolectricAndroid() {
    val jars = rootProject.robolectricAndroidJars()
    tasks.withType<Test>().configureEach {
        dependsOn(":$ANDROID_JARS")
        inputs.files(jars).withPropertyName(ANDROID_JARS).withPathSensitivity(PathSensitivity.RELATIVE)
        systemProperty("robolectric.offline", "true")
        val folder = jars.get().asFile.path
        jvmArgumentProviders.add { listOf("-Drobolectric.dependency.dir=$folder") }
    }
}

private fun Project.robolectricAndroidJars(): Provider<Directory> = layout.buildDirectory.dir("robolectric")
