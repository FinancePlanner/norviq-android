plugins {
    alias(libs.plugins.norviq.jvm.library)
    // The money fixtures: the tests here and the device tests of core/designsystem run the same rows.
    `java-test-fixtures`
}

dependencies {
    // DispatcherProvider exposes CoroutineDispatcher.
    api(libs.kotlinx.coroutines.core)
    // The @Qualifier on BuildType, which Hilt reads in the modules that use it.
    api(libs.javax.inject)

    testFixturesImplementation(libs.kotlinx.serialization.json)
}
