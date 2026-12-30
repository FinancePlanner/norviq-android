plugins {
    alias(libs.plugins.norviq.android.library)
    alias(libs.plugins.norviq.compose)
    alias(libs.plugins.norviq.screenshot)
}

dependencies {
    // ToastStyle and OAuthProvider are in the signatures of the components.
    api(projects.core.designsystem)
    api(projects.core.model)

    implementation(libs.androidx.compose.material3)

    testImplementation(testFixtures(projects.core.designsystem))
}
