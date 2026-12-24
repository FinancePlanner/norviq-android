package org.norviq.detekt

import dev.detekt.api.Config
import dev.detekt.test.lint
import dev.detekt.test.utils.compileForTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NoStringLiteralInComposableTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val rule = NoStringLiteralInComposable(Config.empty)

    private fun findings(code: String): Int = rule.lint(code).size

    @Test
    fun `flags a literal passed to Text`() {
        assertEquals(1, findings("""@Composable fun Screen() { Text("Hello") }"""))
        assertEquals(1, findings("""@Composable fun Screen() { Text(text = "Hello") }"""))
        assertEquals(1, findings("""@Composable fun Screen() { Column { Row { Text("Hello") } } }"""))
    }

    @Test
    fun `flags a literal passed as text, label, title or contentDescription`() {
        val code =
            """
            @Composable
            fun Screen() {
                BasicText(text = "Hello")
                NavigationBarItem(label = "Home")
                SectionHeader(title = "Holdings")
                Icon(icon, contentDescription = "Close")
            }
            """
        assertEquals(4, findings(code))
    }

    @Test
    fun `flags Text in a composable lambda of a function that is not composable`() {
        // The rule has no type resolution, so nothing but the call itself says this is Compose.
        assertEquals(1, findings("""class A : Activity() { fun onCreate() { setContent { Text("Hello") } } }"""))
        assertEquals(1, findings("""fun LazyListScope.rows() { item { Text("Hello") } }"""))
    }

    @Test
    fun `flags a named argument inside setContent`() {
        assertEquals(1, findings("""fun onCreate() { setContent { Icon(icon, contentDescription = "Close") } }"""))
    }

    @Test
    fun `flags a composable property getter`() {
        assertEquals(1, findings("""val header: Header @Composable get() = Header(title = "Home")"""))
    }

    @Test
    fun `flags a template that contains a letter outside its placeholders`() {
        assertEquals(1, findings("""@Composable fun Screen(n: Int) { Text("${'$'}n items") }"""))
        assertEquals(1, findings("@Composable fun Screen() { Text(\"\"\"Hello\"\"\") }"))
    }

    @Test
    fun `flags each literal branch of an argument`() {
        val code =
            """
            @Composable
            fun Screen(on: Boolean, name: String?) {
                Text(if (on) "On" else "Off")
                Text(when { on -> "On"; else -> "Off" })
                Text(name ?: "Unknown")
                Text(("Hello " + name))
            }
            """
        assertEquals(6, findings(code))
    }

    @Test
    fun `accepts a literal without a letter`() {
        val code =
            """
            @Composable
            fun Screen(count: Int, amount: String) {
                Text("")
                Text("—")
                Text("100%")
                Text("\n")
                Text("${'$'}count / ${'$'}{amount.trim()}")
            }
            """
        assertEquals(0, findings(code))
    }

    @Test
    fun `accepts a resource and literals that are not shown`() {
        val code =
            """
            @Composable
            fun Screen(route: String) {
                Text(stringResource(R.string.hello), modifier = Modifier.testTag("hello"))
                Text(if (route == "home") stringResource(R.string.home) else route)
                Icon(icon, contentDescription = null)
                LaunchedEffect("once") { log("shown") }
            }
            """
        assertEquals(0, findings(code))
    }

    @Test
    fun `accepts a named argument outside a composable`() {
        assertEquals(0, findings("""fun state() = UiState(title = "Hello", label = "World")"""))
    }

    @Test
    fun `ignores Preview functions`() {
        assertEquals(0, findings("""@Preview @Composable fun ScreenPreview() { Text("Hello") }"""))
        assertEquals(0, findings("""@Preview(showBackground = true) @Composable fun P() { Column { Text("Hi") } }"""))
        assertEquals(0, findings("""@PreviewLightDark @Composable fun P() { Screen(title = "Hello") }"""))
    }

    @Test
    fun `ignores test source sets`() {
        val code = """@Composable fun Screen() { Text("Hello") }"""
        val expected =
            mapOf(
                "src/main/kotlin" to 1,
                "src/debug/kotlin" to 1,
                "src/test/kotlin" to 0,
                "src/testDebug/kotlin" to 0,
                "src/androidTest/kotlin" to 0,
                "src/testFixtures/kotlin" to 0,
                "src/screenshotTest/kotlin" to 0
            )
        val actual =
            expected.mapValues { (sourceRoot, _) ->
                val file = folder.root.resolve("$sourceRoot/Screen.kt")
                file.parentFile.mkdirs()
                file.writeText(code)
                rule.lint(compileForTest(file.toPath())).size
            }
        assertEquals(expected, actual)
    }
}
