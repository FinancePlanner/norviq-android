plugins {
    alias(libs.plugins.norviq.jvm.library)
}

dependencies {
    // detekt supplies its own API at run time.
    compileOnly(libs.detekt.api)

    testImplementation(libs.detekt.api)
    testImplementation(libs.detekt.test)
    testImplementation(libs.detekt.test.utils)
}
