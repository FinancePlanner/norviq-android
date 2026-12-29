plugins {
    alias(libs.plugins.norviq.jvm.library)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    // ApiException is SafeToReport.
    api(projects.core.common)
    // NorviqJson and the serializers expose Json and KSerializer.
    api(libs.kotlinx.serialization.json)
}
