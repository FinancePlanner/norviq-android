plugins {
    alias(libs.plugins.norviq.android.library)
    alias(libs.plugins.norviq.hilt)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    // AppSettings exposes AppLanguage, Appearance and AppEnvironment.
    api(projects.core.common)
    // PendingOAuthFlow exposes OAuthProvider.
    api(projects.core.model)
    // The store is a TokenStore.
    api(projects.core.network)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.robolectric)

    // Only an emulator or a phone has a Keystore.
    androidTestImplementation(libs.androidx.test.monitor)
    androidTestImplementation(libs.junit4)
    androidTestRuntimeOnly(libs.androidx.test.runner)
}
