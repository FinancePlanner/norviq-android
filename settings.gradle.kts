pluginManagement {
    includeBuild("build-logic")
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
        // Before Maven Central, which does not have the plugins that only Gradle publishes.
        gradlePluginPortal()
        mavenCentral()
    }
}

plugins {
    // A settings plugins block cannot read the version catalog, so this is the one
    // version kept outside gradle/libs.versions.toml. Keep it equal to build-logic's.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        // Google's copy of Maven Central, asked first: Maven Central refuses (429) whoever downloads much, and GitHub's
        // machines share their addresses. What the copy does not have yet comes from Maven Central. The checksums in
        // gradle/verification-metadata.xml hold for both.
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
        mavenCentral()
    }
}

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

rootProject.name = "norviq-android"

include(":app")
include(":core:analytics")
include(":core:common")
include(":core:data")
include(":core:datastore")
include(":core:designsystem")
include(":core:domain")
include(":core:model")
include(":core:navigation")
include(":core:network")
include(":core:ui")
include(":tools:detekt-rules")
