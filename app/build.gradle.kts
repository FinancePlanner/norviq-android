plugins {
    alias(libs.plugins.norviq.android.application)
    alias(libs.plugins.norviq.compose)
    alias(libs.plugins.norviq.hilt)
}

android {
    namespace = "org.norviq.app"

    defaultConfig {
        applicationId = "org.norviq.app"
        versionCode = 1
        versionName = "0.1.0"
    }
}

dependencies {
    implementation(libs.androidx.activity.compose)
}
