// Takes one file of Robolectric, 165 MB, from a folder instead of from Maven Central, which refuses it (429) to whoever
// has downloaded much. For a run with an empty Gradle home; docs/dependencies.md has the recipe. Gradle checks the file
// against verification-metadata.xml as it does any other.
settingsEvaluated {
    val folder = requireNotNull(System.getenv("NORVIQ_LOCAL_MAVEN")) { "NORVIQ_LOCAL_MAVEN names no folder" }
    require(File(folder, "org/robolectric/nativeruntime-dist-compat").isDirectory) { "The file is not in $folder" }
    with(dependencyResolutionManagement.repositories) {
        exclusiveContent {
            forRepository { maven(File(folder).toURI()) }
            filter { includeModule("org.robolectric", "nativeruntime-dist-compat") }
        }
    }
}
