plugins {
    alias(libs.plugins.norviq.android.library)
    alias(libs.plugins.norviq.hilt)
}

dependencies {
    api(projects.core.common)

    implementation(libs.kotlinx.coroutines.core)
    // The base class of the errors that quote the JSON they failed on.
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.posthog.android)
    // Not sentry-android, which brings session replay along: without it there is nothing to record the screen with.
    implementation(libs.sentry.android.core)
    implementation(libs.telemetrydeck)
    // Crashes in native code.
    runtimeOnly(libs.sentry.android.ndk)

    testImplementation(libs.androidx.lifecycle.process)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    testImplementation(libs.okhttp)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.robolectric)
}
