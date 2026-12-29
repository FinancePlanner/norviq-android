package org.norviq.buildlogic

import com.android.build.api.dsl.CommonExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.dsl.KotlinBaseExtension

/** The JDK every module compiles with and targets. */
internal const val JDK_VERSION = 21

/**
 * SDK levels, Java level and the Kotlin toolchain shared by application and library modules.
 * Kotlin itself is compiled by AGP's built-in Kotlin support (no `kotlin-android` plugin).
 */
internal fun Project.configureKotlinAndroid(commonExtension: CommonExtension) {
    commonExtension.apply {
        compileSdk = libs.intVersion("compileSdk")
        compileSdkMinor = libs.intVersion("compileSdkMinor")
        defaultConfig.minSdk = libs.intVersion("minSdk")
        compileOptions.sourceCompatibility = JavaVersion.toVersion(JDK_VERSION)
        compileOptions.targetCompatibility = JavaVersion.toVersion(JDK_VERSION)
    }
    configureKotlinToolchain()
}

/** The Kotlin/JVM toolchain, for both Android and plain JVM modules. */
internal fun Project.configureKotlinToolchain() {
    extensions.configure<KotlinBaseExtension> {
        jvmToolchain(JDK_VERSION)
    }
}
