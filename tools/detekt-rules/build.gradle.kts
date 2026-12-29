plugins {
    alias(libs.plugins.norviq.jvm.library)
}

dependencies {
    // detekt supplies its own API at run time.
    compileOnly(libs.detekt.api)

    testImplementation(libs.detekt.api)
    testImplementation(libs.detekt.core)
    testImplementation(libs.detekt.test)
    testImplementation(libs.detekt.test.utils)
}

tasks.test {
    // One test reads the configuration the build really uses.
    val config = rootProject.file("config/detekt/detekt.yml")
    inputs.file(config).withPropertyName("detektConfig").withPathSensitivity(PathSensitivity.NONE)
    systemProperty("norviq.detekt.config", config.path)
}
