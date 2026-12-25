plugins {
    alias(libs.plugins.norviq.android.library)
    alias(libs.plugins.norviq.compose)
    alias(libs.plugins.norviq.screenshot)
}

android {
    defaultConfig {
        // Only an emulator or a phone has Android's own currency data.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    // ThemeTokensTest compares the generated Kotlin with tokens.json.
    sourceSets.named("test") { resources.srcDir("tokens") }
}

dependencies {
    // Appearance and AppLanguage are in the API of the theme.
    api(projects.core.common)

    implementation(libs.androidx.compose.material3)

    testImplementation(libs.kotlinx.serialization.json)

    androidTestImplementation(testFixtures(projects.core.common))
    androidTestImplementation(libs.androidx.test.monitor)
    androidTestImplementation(libs.junit4)
    androidTestRuntimeOnly(libs.androidx.test.runner)
}
