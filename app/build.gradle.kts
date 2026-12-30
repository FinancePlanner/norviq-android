import com.android.build.api.artifact.SingleArtifact
import java.util.Properties

plugins {
    alias(libs.plugins.norviq.android.application)
    alias(libs.plugins.norviq.compose)
    alias(libs.plugins.norviq.hilt)
    alias(libs.plugins.norviq.screenshot)
}

val localProperties =
    Properties().apply {
        val file = isolated.rootProject.projectDirectory.file("local.properties")
        providers.fileContents(file).asText.orNull?.let { load(it.reader()) }
    }

/** From the environment, which CI fills, or else from local.properties. Blank leaves the service off. */
fun key(name: String): String = providers.environmentVariable(name).orNull?.takeIf { it.isNotBlank() }
    ?: localProperties.getProperty(name).orEmpty()

android {
    namespace = "org.norviq.app"

    defaultConfig {
        applicationId = "org.norviq.app"
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        listOf("NORVIQ_SENTRY_DSN", "NORVIQ_POSTHOG_KEY", "NORVIQ_TELEMETRYDECK_APP_ID").forEach { name ->
            val value = key(name).trim()
            require(value.none { it == '"' || it == '\\' || it.isISOControl() }) { "$name is no key" }
            buildConfigField("String", name, "\"$value\"")
        }
    }

    // What the server calls each build. It has the address to send a browser back to under that name.
    mapOf("debug" to "android-debug", "beta" to "android-beta", "release" to "android").forEach { (name, client) ->
        buildTypes.getByName(name) {
            val scheme = defaultConfig.applicationId + applicationIdSuffix.orEmpty()
            manifestPlaceholders["oauthScheme"] = scheme
            buildConfigField("String", "OAUTH_SCHEME", "\"$scheme\"")
            buildConfigField("String", "OAUTH_APP_CLIENT", "\"$client\"")
        }
    }

    buildFeatures.buildConfig = true

    // The app's language need not be the phone's, so Google Play has to deliver both.
    bundle.language.enableSplit = false
}

// Unit tests run on the debug build alone, but the manifest matters most in the others.
val mergedManifests = mutableMapOf<String, Provider<RegularFile>>()
androidComponents {
    onVariants { mergedManifests[it.name] = it.artifacts.get(SingleArtifact.MERGED_MANIFEST) }
}
tasks.withType<Test>().configureEach {
    val manifests = mergedManifests.toMap()
    inputs.files(manifests.values).withPropertyName("mergedManifests").withPathSensitivity(PathSensitivity.NONE)
    inputs.files(fileTree("src") { include("*/res/xml/*.xml") }).withPropertyName("xmlResources")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    jvmArgumentProviders.add(
        CommandLineArgumentProvider {
            manifests.map { (buildType, file) -> "-Dnorviq.manifest.$buildType=${file.get().asFile}" }
        }
    )
}

dependencies {
    implementation(projects.core.analytics)
    implementation(projects.core.common)
    implementation(projects.core.data)
    implementation(projects.core.datastore)
    implementation(projects.core.designsystem)
    implementation(projects.core.navigation)
    implementation(projects.core.network)
    implementation(projects.core.ui)

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.annotation)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.kotlinx.coroutines.core)
    // Dispatchers.Main.
    runtimeOnly(libs.kotlinx.coroutines.android)

    // Starts by itself. Debug builds only.
    debugRuntimeOnly(libs.leakcanary)
    // The empty activity that Compose tests draw in.
    debugRuntimeOnly(libs.androidx.compose.ui.test.manifest)

    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    testImplementation(libs.hilt.android.testing)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.turbine)
    // For @HiltAndroidTest.
    kspTest(libs.hilt.compiler)

    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.monitor)
    androidTestImplementation(libs.junit4)
    androidTestRuntimeOnly(libs.androidx.test.runner)
}
