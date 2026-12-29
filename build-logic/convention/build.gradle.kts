plugins {
    `kotlin-dsl`
}

group = "org.norviq.buildlogic"

kotlin {
    jvmToolchain(21)
}

dependencies {
    compileOnly(libs.android.gradle.plugin)
    compileOnly(libs.kotlin.gradle.plugin)
    compileOnly(libs.compose.compiler.gradle.plugin)
    compileOnly(libs.ksp.gradle.plugin)
    compileOnly(libs.hilt.gradle.plugin)
    compileOnly(libs.spotless.gradle.plugin)
    compileOnly(libs.detekt.gradle.plugin)
    compileOnly(libs.kover.gradle.plugin)
    compileOnly(libs.dependency.analysis.gradle.plugin)
    compileOnly(libs.roborazzi.gradle.plugin)
    compileOnly(libs.animalsniffer.gradle.plugin)

    testImplementation(libs.junit4)
}

tasks {
    validatePlugins {
        enableStricterValidation = true
        failOnWarning = true
    }
}

gradlePlugin {
    plugins {
        register("androidApplication") {
            id = libs.plugins.norviq.android.application.get().pluginId
            implementationClass = "AndroidApplicationConventionPlugin"
        }
        register("androidLibrary") {
            id = libs.plugins.norviq.android.library.get().pluginId
            implementationClass = "AndroidLibraryConventionPlugin"
        }
        register("androidTest") {
            id = libs.plugins.norviq.android.test.get().pluginId
            implementationClass = "AndroidTestConventionPlugin"
        }
        register("compose") {
            id = libs.plugins.norviq.compose.get().pluginId
            implementationClass = "ComposeConventionPlugin"
        }
        register("feature") {
            id = libs.plugins.norviq.feature.get().pluginId
            implementationClass = "FeatureConventionPlugin"
        }
        register("hilt") {
            id = libs.plugins.norviq.hilt.get().pluginId
            implementationClass = "HiltConventionPlugin"
        }
        register("jvmLibrary") {
            id = libs.plugins.norviq.jvm.library.get().pluginId
            implementationClass = "JvmLibraryConventionPlugin"
        }
        register("quality") {
            id = libs.plugins.norviq.quality.get().pluginId
            implementationClass = "QualityConventionPlugin"
        }
        register("rootQuality") {
            id = libs.plugins.norviq.root.quality.get().pluginId
            implementationClass = "RootQualityConventionPlugin"
        }
        register("screenshot") {
            id = libs.plugins.norviq.screenshot.get().pluginId
            implementationClass = "ScreenshotConventionPlugin"
        }
    }
}
