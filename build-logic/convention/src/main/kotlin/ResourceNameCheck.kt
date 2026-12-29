import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import org.w3c.dom.Element

/** What the resources in [res], a `res` directory, are called: `string/cancel`, `drawable/ds_ic_lock`. */
fun resourceNames(res: File): Set<String> = res.listFiles().orEmpty().filter { it.isDirectory }.flatMap { directory ->
    val type = directory.name.substringBefore('-')
    val files = directory.listFiles().orEmpty()
    if (type == "values") {
        files.filter { it.extension == "xml" }.flatMap(::namesOfValues)
    } else {
        files.map { "$type/${it.name.substringBefore('.')}" }
    }
}.toSet()

private fun namesOfValues(file: File): List<String> {
    val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
    return (0 until root.childNodes.length)
        .mapNotNull { root.childNodes.item(it) as? Element }
        .filter { it.hasAttribute("name") }
        .map { "${it.resourceType()}/${it.getAttribute("name")}" }
}

private fun Element.resourceType() = when {
    tagName == "item" -> getAttribute("type")
    tagName.endsWith("-array") -> "array"
    else -> tagName
}

/** The names in [own] that somebody in [others] uses too, each as `string/cancel: androidx.compose.ui:ui:1.0`. */
fun findNameClashes(own: Set<String>, others: Map<String, Set<String>>): List<String> =
    others.flatMap { (owner, names) -> names.intersect(own).map { "$it: $owner" } }.sorted()

/**
 * `checkResourceNames`: fails if a resource of [ownPath] has the name of one in another module or library. The app
 * holds one of each name, so our text would take the place of theirs, in their screens, or the other way round.
 */
@DisableCachingByDefault(because = "Reads a few files; there is no output to cache")
abstract class CheckResourceNamesTask : DefaultTask() {
    /** The path of the project whose names are checked. */
    @get:Input
    abstract val ownPath: Property<String>

    /** Each `res` directory in the app, and the module or library it is from. */
    @get:Input
    abstract val owners: MapProperty<String, String>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val resources: ConfigurableFileCollection

    @TaskAction
    fun check() {
        val names =
            owners.get().entries
                .groupBy({ it.value }, { resourceNames(File(it.key)) })
                .mapValues { (_, sets) -> sets.flatten().toSet() }
        val own = names[ownPath.get()].orEmpty()
        // Without this a change in how the build hands them over would turn the check off.
        if (own.isEmpty()) throw GradleException("Found no resources of ${ownPath.get()} among ${names.keys}")
        val clashes = findNameClashes(own, names - ownPath.get())
        if (clashes.isNotEmpty()) {
            throw GradleException(
                "Names in ${ownPath.get()} that another part of the app uses. Rename them in tools/strings:\n" +
                    clashes.joinToString("\n") { "  $it" }
            )
        }
        logger.info("{} names of {} against {} others", own.size, ownPath.get(), names.size - 1)
    }
}
