plugins {
    alias(libs.plugins.norviq.android.library)
    alias(libs.plugins.norviq.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    defaultConfig {
        consumerProguardFiles("consumer-rules.pro")
    }
    // HttpStack: what the modules with an API of their own test it on.
    testFixtures.enable = true
}

dependencies {
    // SessionTokens and the providers expose AppEnvironment and AppLanguage.
    api(projects.core.common)
    // SessionEvents exposes SharedFlow.
    api(libs.kotlinx.coroutines.core)

    // NetworkModule provides Json, OkHttpClient and Retrofit to whoever injects them.
    api(libs.kotlinx.serialization.json)
    api(libs.okhttp)
    api(libs.retrofit)

    implementation(projects.core.model)
    implementation(libs.retrofit.kotlinx.serialization)

    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.turbine)
    // Turbine alone would bring an older version, which has no checksum here.
    testRuntimeOnly(libs.kotlinx.coroutines.test)
    // The session tests run on the app's own store too. It depends on this module, but not on its tests.
    testImplementation(projects.core.datastore)
}
