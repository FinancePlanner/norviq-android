plugins {
    alias(libs.plugins.norviq.jvm.library)
}

dependencies {
    // DispatcherProvider exposes CoroutineDispatcher.
    api(libs.kotlinx.coroutines.core)
}
