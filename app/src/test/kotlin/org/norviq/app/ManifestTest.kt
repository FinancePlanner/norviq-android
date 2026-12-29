package org.norviq.app

import java.io.File
import java.net.URI
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppLanguage
import org.w3c.dom.Element

private const val ANDROID = "http://schemas.android.com/apk/res/android"

/** The merged manifest of every build type, and the XML files it names. The build hands over the paths. */
class ManifestTest {
    private val buildTypes = listOf("debug", "beta", "release")

    private fun parse(file: File): Element =
        DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(file)
            .documentElement

    private fun Element.all(tag: String): List<Element> =
        getElementsByTagName(tag).let { found -> (0 until found.length).map { found.item(it) as Element } }

    private fun manifest(buildType: String) =
        parse(File(checkNotNull(System.getProperty("norviq.manifest.$buildType")) { "No manifest of $buildType" }))

    private fun application(buildType: String) = manifest(buildType).all("application").single()

    /** The file [attribute] of the application names, as the build picks it: that of the build type comes first. */
    private fun xml(buildType: String, attribute: String): Element {
        val value = application(buildType).getAttributeNS(ANDROID, attribute)
        assertTrue("$buildType: $attribute is \"$value\"", value.startsWith("@xml/"))
        val name = "res/xml/${value.removePrefix("@xml/")}.xml"
        return parse(listOf("src/$buildType/$name", "src/main/$name").map(::File).first { it.exists() })
    }

    private fun forEachBuildType(test: (String) -> Unit) = buildTypes.forEach(test)

    @Test
    fun onlyDebugTalksWithoutTlsAndOnlyToTheDevelopmentMachine() = forEachBuildType { buildType ->
        assertEquals(buildType, "", application(buildType).getAttributeNS(ANDROID, "usesCleartextTraffic"))
        val config = xml(buildType, "networkSecurityConfig")

        assertEquals(buildType, "false", config.all("base-config").single().getAttribute("cleartextTrafficPermitted"))
        val exceptions =
            config.all("domain-config").filter { it.getAttribute("cleartextTrafficPermitted") != "false" }
                .flatMap { it.all("domain") }
        val expected =
            if (buildType == "debug") listOf(URI(AppEnvironment.LOCAL.apiBaseUrl).host to "false") else emptyList()
        assertEquals(
            buildType,
            expected,
            exceptions.map {
                it.textContent.trim() to it.getAttribute("includeSubdomains")
            }
        )
        assertEquals("$buildType trusts what the phone does", emptyList<Element>(), config.all("certificates"))
    }

    @Test
    fun theAppMayUseTheNetwork() = forEachBuildType { buildType ->
        val permissions = manifest(buildType).all("uses-permission").map { it.getAttributeNS(ANDROID, "name") }

        assertTrue("$buildType: $permissions", "android.permission.INTERNET" in permissions)
    }

    @Test
    fun everythingIsLeftToRight() = forEachBuildType {
        assertEquals(it, "false", application(it).getAttributeNS(ANDROID, "supportsRtl"))
    }

    @Test
    fun androidOffersTheLanguagesOfTheApp() = forEachBuildType { buildType ->
        val locales = xml(buildType, "localeConfig").all("locale").map { it.getAttributeNS(ANDROID, "name") }

        assertEquals(buildType, AppLanguage.entries.map { it.tag }, locales)
    }

    /** One rule leaves out a whole [Element] `domain` if it names no path, and a directory with all that is in it. */
    private fun Element.leavesOut(domain: String, path: String) = all("exclude").any {
        val excluded = it.getAttribute("path").trimEnd('/')
        it.getAttribute("domain") == domain && (excluded.isEmpty() || path == excluded || path.startsWith("$excluded/"))
    }

    @Test
    fun theSessionStaysOnThePhone() = forEachBuildType { buildType ->
        assertEquals(buildType, "false", application(buildType).getAttributeNS(ANDROID, "allowBackup"))
        val fromAndroid12 = xml(buildType, "dataExtractionRules")
        val rules =
            listOf(
                xml(buildType, "fullBackupContent"),
                fromAndroid12.all("cloud-backup").single(),
                fromAndroid12.all("device-transfer").single()
            )
        rules.forEach { rule ->
            assertEquals("$buildType, ${rule.tagName}", emptyList<Element>(), rule.all("include"))
            listOf(
                "file" to "session/session.bin",
                // DataStore writes it next to the file.
                "file" to "session/session.bin.tmp",
                "file" to "session/visit",
                "file" to "datastore/settings.preferences_pb",
                "file" to "telemetrydeck/anonymousId",
                "sharedpref" to "posthog.xml",
                "database" to "any.db",
                "root" to "app_any/file"
            ).forEach { (domain, path) ->
                assertTrue("$buildType, ${rule.tagName}: $domain $path", rule.leavesOut(domain, path))
            }
        }
    }

    /** A larger font has to start the activity again: only then does Compose scale everything. */
    @Test
    fun theActivityHandlesNoChangeOfConfigurationItself() = forEachBuildType { buildType ->
        val activity = manifest(buildType).all("activity").single {
            "MainActivity" in it.getAttributeNS(ANDROID, "name")
        }

        assertEquals(buildType, "", activity.getAttributeNS(ANDROID, "configChanges"))
    }
}
