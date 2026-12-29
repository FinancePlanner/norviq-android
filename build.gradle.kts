// Puts the plugins the convention plugins apply on the build classpath, once, at the
// catalog's versions. build-logic compiles against them but does not ship them.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.android.lint) apply false
    alias(libs.plugins.spotless) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.kover) apply false
    alias(libs.plugins.dependency.analysis) apply false
    alias(libs.plugins.roborazzi) apply false
    alias(libs.plugins.animalsniffer) apply false
    alias(libs.plugins.norviq.root.quality)
}
