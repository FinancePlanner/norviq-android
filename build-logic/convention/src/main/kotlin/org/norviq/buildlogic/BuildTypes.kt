package org.norviq.buildlogic

import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.dsl.LibraryExtension

/** Name of the release-like build type for testers, declared by every Android module. */
internal const val BETA_BUILD_TYPE = "beta"

/**
 * `debug` (`.debug`), `beta` (`.beta`, release-like, not debuggable) and `release`.
 *
 * Release shrinks code and resources with R8. R8 full mode is AGP's default since 8.0,
 * so it is not switched on explicitly.
 */
internal fun ApplicationExtension.configureAppBuildTypes() {
    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".debug"
        }
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
        create(BETA_BUILD_TYPE) {
            initWith(getByName("release"))
            applicationIdSuffix = ".beta"
            isDebuggable = false
        }
    }
}

/** The same three build types as the app, so variant and task names (`lintBeta`) match. */
internal fun LibraryExtension.configureLibraryBuildTypes() {
    buildTypes {
        create(BETA_BUILD_TYPE) {
            initWith(getByName("release"))
        }
    }
}
