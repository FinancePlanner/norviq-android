plugins {
    alias(libs.plugins.norviq.android.library)
    alias(libs.plugins.norviq.hilt)
}

dependencies {
    // AuthAnswer exposes AppEnvironment.
    api(projects.core.common)
    // AuthRepository exposes the types of a sign-in.
    api(projects.core.model)
    // SessionEndStep exposes SessionTokens.
    api(projects.core.network)

    testImplementation(testFixtures(projects.core.network))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}
