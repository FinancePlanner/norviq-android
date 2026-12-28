// Takes the libraries that lie in a folder from there, and everything else from the network as always. For the files
// that Maven Central refuses (429) to whoever has downloaded much, in a run with an empty Gradle home. The recipe is in
// docs/dependencies.md. Gradle checks them against verification-metadata.xml as it does any other.
settingsEvaluated {
    val folder = File(requireNotNull(System.getenv("NORVIQ_LOCAL_MAVEN")) { "NORVIQ_LOCAL_MAVEN names no folder" })
    // As Maven lays them out: org/robolectric/annotations/4.18.1/annotations-4.18.1.pom.
    val versions = folder.walk().filter { it.isFile && it.extension == "pom" }.map { it.parentFile }.toList()
    require(versions.isNotEmpty()) { "No library with its .pom in $folder" }
    with(dependencyResolutionManagement.repositories) {
        exclusiveContent {
            forRepository { maven(folder.toURI()) }
            filter {
                versions.forEach { version ->
                    val library = version.parentFile
                    val group = library.parentFile.relativeTo(folder).invariantSeparatorsPath.replace('/', '.')
                    includeVersion(group, library.name, version.name)
                }
            }
        }
    }
}
