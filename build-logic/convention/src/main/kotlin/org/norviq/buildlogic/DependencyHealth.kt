package org.norviq.buildlogic

import com.autonomousapps.DependencyAnalysisExtension

/**
 * Dependencies the convention plugins add to every module of a kind, whether or not that module
 * uses them yet. Advice about them is advice about the convention, not the module.
 */
private val CONVENTION_DEPENDENCIES =
    arrayOf(
        "androidx.compose.ui:ui",
        "androidx.compose.ui:ui-tooling",
        "androidx.compose.ui:ui-tooling-preview",
        "com.google.dagger:hilt-android",
        "com.google.dagger:hilt-core",
        "junit:junit"
    )

/** `buildHealth`: fails on a dependency that is unused or in the wrong configuration. */
internal fun DependencyAnalysisExtension.configureDependencyHealth() {
    issues {
        all {
            onAny { severity("fail") }
            onUnusedDependencies { exclude(*CONVENTION_DEPENDENCIES) }
            onIncorrectConfiguration { exclude(*CONVENTION_DEPENDENCIES) }
            // Declaring every transitive artifact would list Hilt's and Compose's internals in
            // each module.
            onUsedTransitiveDependencies { severity("ignore") }
        }
    }
}
