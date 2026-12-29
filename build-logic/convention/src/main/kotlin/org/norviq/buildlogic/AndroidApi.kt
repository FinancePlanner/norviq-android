package org.norviq.buildlogic

import org.gradle.api.Project
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import ru.vyarus.gradle.plugin.animalsniffer.AnimalSnifferExtension

/**
 * Fails on a Java API that the oldest Android we support does not have. A plain JVM module compiles and tests against
 * the whole JDK, so such a call passes everything here and crashes on the phone, and Android Lint's `NewApi` says
 * nothing about a module without a `minSdk`. The signatures list what Android has at that level, and what D8 rewrites
 * for older ones.
 *
 * It looks up the class that a call names. A method that one of our own classes inherits from Java is called by the
 * name of ours, and missed: with `class OurStream : ByteArrayInputStream(...)`, `OurStream().readNBytes(1)` passes,
 * and `ByteArrayInputStream(...).readNBytes(1)` does not.
 *
 * Test fixtures are checked too, for device tests run them. Tests are not, nor are the tools, which no phone runs.
 */
internal fun Project.configureAndroidApiCheck() {
    if (path.startsWith(":tools:")) return
    val signatures = libs.findLibrary("gummy-bears").get().get()
    val minSdk = libs.intVersion("minSdk")
    require(signatures.name.endsWith("-api-$minSdk")) { "gummy-bears in the catalog is not for minSdk $minSdk" }

    apply(plugin = "ru.vyarus.animalsniffer")
    extensions.configure<AnimalSnifferExtension> { toolVersion = libs.version("animalSniffer") }
    dependencies { add("signature", "$signatures@signature") }
    // The plugin takes fixtures for tests, which it leaves out of `check`.
    pluginManager.withPlugin("java-test-fixtures") {
        tasks.named("check") { dependsOn("animalsnifferTestFixtures") }
    }
}
