plugins {
    alias(libs.plugins.norviq.jvm.library)
    // The money fixtures: the tests here and the device tests of core/designsystem run the same rows.
    `java-test-fixtures`
}

dependencies {
    // DispatcherProvider exposes CoroutineDispatcher.
    api(libs.kotlinx.coroutines.core)

    testFixturesImplementation(libs.kotlinx.serialization.json)
}
