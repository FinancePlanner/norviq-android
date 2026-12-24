plugins {
    alias(libs.plugins.norviq.android.library)
    alias(libs.plugins.norviq.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    // BUILD_TYPE decides which environments the app may use. Libraries have the same build types as the app.
    buildFeatures.buildConfig = true

    defaultConfig {
        // Only an emulator or a phone has a Keystore.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
}

dependencies {
    // AppSettings exposes AppLanguage, Appearance and AppEnvironment.
    api(projects.core.common)
    // The store is a TokenStore.
    api(projects.core.network)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.robolectric)

    androidTestImplementation(libs.androidx.test.monitor)
    androidTestImplementation(libs.junit4)
    androidTestRuntimeOnly(libs.androidx.test.runner)
}
