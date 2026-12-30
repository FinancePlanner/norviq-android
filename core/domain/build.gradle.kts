plugins {
    alias(libs.plugins.norviq.jvm.library)
}

dependencies {
    // OnboardingFunnelRouting takes the state as the server sends it.
    api(projects.core.model)
}
