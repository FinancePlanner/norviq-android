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

    private fun Element.named(attribute: String): String = getAttributeNS(ANDROID, attribute)

    /** The server sends a browser back to this address and no other. A bank comes back to another path, later. */
    @Test
    fun onlyTheAddressOfThisBuildOpensTheWayBackFromAProvider() = forEachBuildType { buildType ->
        val filters = manifest(buildType).all("intent-filter").filter { it.all("data").isNotEmpty() }
        val filter = filters.single { "oauth" in it.all("data").map { data -> data.named("host") } }
        val activity = filter.parentNode as Element

        assertEquals("org.norviq.app.oauth.OAuthRedirectActivity", activity.named("name"))
        assertEquals("true", activity.named("exported"))
        assertEquals(listOf("android.intent.action.VIEW"), filter.all("action").map { it.named("name") })
        assertEquals(
            setOf("android.intent.category.DEFAULT", "android.intent.category.BROWSABLE"),
            filter.all("category").map { it.named("name") }.toSet()
        )
        val data = filter.all("data").single().attributes
        assertEquals(
            buildType,
            mapOf(
                "android:scheme" to schemes.getValue(buildType),
                "android:host" to "oauth",
                "android:path" to "/callback"
            ),
            (0 until data.length).associate { data.item(it).nodeName to data.item(it).nodeValue }
        )
        val everyScheme = manifest(buildType).all("data").map { it.named("scheme") }
        assertTrue("$buildType: $everyScheme", everyScheme.none { it.startsWith("norviqa") })
    }

    private val schemes = mapOf(
        "debug" to "org.norviq.app.debug",
        "beta" to "org.norviq.app.beta",
        "release" to "org.norviq.app"
    )

    /** The task of the app would keep the address with the code, and would not be in Recents. */
    @Test
    fun theWayBackHasATaskOfItsOwn() = forEachBuildType { buildType ->
        val activity = manifest(buildType).all("activity").single {
            "OAuthRedirectActivity" in it.named("name")
        }

        assertTrue(buildType, activity.hasAttributeNS(ANDROID, "taskAffinity"))
        assertEquals(buildType, "", activity.named("taskAffinity"))
        assertEquals(buildType, "true", activity.named("excludeFromRecents"))
    }

    /** Without it, Android 11 and later say that there is no browser. */
    @Test
    fun theAppSeesTheBrowsersThatHaveCustomTabs() = forEachBuildType { buildType ->
        val actions = manifest(buildType).all("queries").flatMap { it.all("action") }.map { it.named("name") }

        assertTrue("$buildType: $actions", "android.support.customtabs.action.CustomTabsService" in actions)
    }
}
