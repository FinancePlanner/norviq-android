package org.norviq.buildlogic

import kotlinx.kover.gradle.plugin.dsl.KoverProjectExtension
import org.gradle.api.Project
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies

/** Minimum line coverage, in percent, of each module under `:core`. */
private const val CORE_LINE_COVERAGE = 70

/** Coverage for a module. Modules under `:core` fail `koverVerify` below [CORE_LINE_COVERAGE]. */
internal fun Project.configureCoverage() {
    applyKover()
    if (path.startsWith(":core:")) {
        extensions.configure<KoverProjectExtension> {
            reports.verify.rule("Line coverage of $path") {
                minBound(CORE_LINE_COVERAGE)
            }
        }
    }
}

/** One report over every module that ships, from the root: `koverHtmlReport`, `koverXmlReport`. */
internal fun Project.configureMergedCoverage() {
    applyKover()
    dependencies {
        subprojects
            .filter { it.buildFile.exists() && !it.path.startsWith(":tools:") }
            .forEach { add("kover", project(it.path)) }
    }
}

/**
 * Coverage measures hand-written logic: generated code is left out, and so are composables, which
 * screenshot tests cover.
 */
private fun Project.applyKover() {
    apply(plugin = "org.jetbrains.kotlinx.kover")
    extensions.configure<KoverProjectExtension> {
        reports.filters.excludes {
            androidGeneratedClasses()
            packages("*.di", "dagger.hilt.internal.aggregatedroot.codegen", "hilt_aggregated_deps")
            classes(
                "*.Hilt_*",
                "*_HiltModules*",
                "*_HiltComponents*",
                "*_GeneratedInjector",
                "*_MembersInjector*",
                "*Factory\$InstanceHolder",
                "*.Dagger*",
                "*_ComponentTreeDeps",
                "*ComposableSingletons$*"
            )
            annotatedBy(
                // Factories and members injectors, which no name pattern tells from hand-written ones.
                "dagger.internal.DaggerGenerated",
                "androidx.compose.runtime.Composable",
                "androidx.compose.ui.tooling.preview.Preview"
            )
        }
    }
}
