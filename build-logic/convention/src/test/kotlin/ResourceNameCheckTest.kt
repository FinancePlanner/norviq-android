import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ResourceNameCheckTest {
    @get:Rule
    val res = TemporaryFolder()

    private fun file(path: String, text: String = "") = res.root.resolve(path).run {
        parentFile.mkdirs()
        writeText(text)
    }

    @Test
    fun `every kind of value has a name`() {
        file(
            "values/values.xml",
            """
            <resources xmlns:tools="http://schemas.android.com/tools">
                <!-- <string name="commented">no</string> -->
                <string name="cancel">Cancel</string>
                <plurals name="pages"><item quantity="other">%d pages</item></plurals>
                <string-array name="days"><item>Monday</item></string-array>
                <item name="open" type="id" />
            </resources>
            """.trimIndent()
        )
        file("values-pt-rPT/strings.xml", "<resources><string name=\"only_here\">x</string></resources>")

        assertEquals(
            setOf("string/cancel", "plurals/pages", "array/days", "id/open", "string/only_here"),
            resourceNames(res.root)
        )
    }

    @Test
    fun `a file is named after itself`() {
        file("drawable-night-xxhdpi/lockup.9.png")
        file("font/brygada.ttf")

        assertEquals(setOf("drawable/lockup", "font/brygada"), resourceNames(res.root))
    }

    @Test
    fun `a name somebody else uses is a clash`() {
        val others = mapOf("androidx.a:a" to setOf("string/selected", "string/b"), ":app" to setOf("string/selected"))

        assertEquals(
            listOf("string/selected: :app", "string/selected: androidx.a:a"),
            findNameClashes(setOf("string/selected", "string/cancel"), others)
        )
    }

    @Test
    fun `the same name for another kind is none`() {
        assertEquals(
            emptyList<String>(),
            findNameClashes(setOf("plurals/pages"), mapOf("androidx.a:a" to setOf("string/pages")))
        )
    }
}
