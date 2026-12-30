plugins {
    alias(libs.plugins.norviq.android.library)
    alias(libs.plugins.norviq.hilt)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    // AuthAnswer exposes AppEnvironment.
    api(projects.core.common)
    // AuthRepository exposes the types of a sign-in.
    api(projects.core.model)
    // SessionEndStep exposes SessionTokens.
    api(projects.core.network)
    // Both are in what Hilt makes for SessionStarter, SignInQuestionnaire and DataObservers, which the app compiles
    // against.
    api(projects.core.analytics)
    api(projects.core.datastore)

    implementation(libs.kotlinx.serialization.json)

    testImplementation(testFixtures(projects.core.network))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    // For android.net.Uri.
    testImplementation(libs.robolectric)

    // Only an emulator or a phone counts its starts.
    androidTestImplementation(libs.androidx.test.monitor)
    androidTestImplementation(libs.junit4)
    androidTestRuntimeOnly(libs.androidx.test.runner)
}
