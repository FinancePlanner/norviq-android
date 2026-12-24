package org.norviq.buildlogic

import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.getByType

/** The `libs` version catalog, which holds every version in the build. */
val Project.libs: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

/** A version from the catalog's `[versions]` table. */
internal fun VersionCatalog.version(alias: String): String = findVersion(alias).get().requiredVersion

/** The same as an Int (SDK levels). */
internal fun VersionCatalog.intVersion(alias: String): Int = version(alias).toInt()
