plugins {
    alias(libs.plugins.norviq.jvm.library)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    // NorviqJson and the serializers expose Json and KSerializer.
    api(libs.kotlinx.serialization.json)
}
