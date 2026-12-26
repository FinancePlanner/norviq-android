plugins {
    alias(libs.plugins.norviq.android.library)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    // @StringRes on the titles.
    api(libs.androidx.annotation)

    implementation(projects.core.ui)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.robolectric)
}
