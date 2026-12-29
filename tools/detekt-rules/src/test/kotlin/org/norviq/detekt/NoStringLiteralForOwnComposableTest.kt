package org.norviq.detekt

import dev.detekt.api.Config
import dev.detekt.test.lint
import dev.detekt.test.lintWithContext
import dev.detekt.test.utils.createEnvironment
import org.junit.Assert.assertEquals
import org.junit.Test

class NoStringLiteralForOwnComposableTest {
    private val rule = NoStringLiteralForOwnComposable(Config.empty)

    private fun findings(call: String, extra: String = ""): List<String> {
        val code =
            """
            package org.norviq.feature

            import androidx.compose.runtime.Composable
            import androidx.compose.runtime.LaunchedEffect
            import androidx.compose.ui.tooling.preview.Preview
            import com.example.TheirScreen
            import org.norviq.core.designsystem.OurScreen
            import org.norviq.core.designsystem.OurTags

            $extra

            @Composable
            fun Screen(on: Boolean, name: String?) {
                $call
            }
            """.trimIndent()
        return rule.lintWithContext(createEnvironment(), code, COMPOSE, PREVIEW, OURS, THEIRS)
            .map { it.message.substringAfter("text ").substringBefore(" in `") }
    }

    @Test
    fun `flags an unnamed text`() {
        assertEquals(listOf("\"Hello\""), findings("""OurScreen("Hello")"""))
        assertEquals(listOf("\"Hello\"", "\"World\""), findings("""OurScreen("Hello", "World")"""))
    }

    @Test
    fun `flags a named text whatever it is called`() {
        assertEquals(listOf("\"World\""), findings("""OurScreen(title = name.orEmpty(), basis = "World")"""))
    }

    @Test
    fun `flags a text by any name`() {
        assertEquals(listOf("\"Hello\""), findings("""OurScreen(title = "Hello")"""))
    }

    /** Where the other rule, which goes by the code around a call, does not look. */
    @Test
    fun `flags a call in any lambda`() {
        val property = """val page: @Composable () -> Unit = { OurScreen(title = "Hello") }"""
        val argument =
            """
            fun register(page: @Composable () -> Unit) {}
            fun start() = register { OurScreen(title = "Hello") }
            """
        listOf(property, argument).forEach { extra ->
            assertEquals(extra, emptyList<Any>(), NoStringLiteralInComposable(Config.empty).lint(extra))
            assertEquals(extra, listOf("\"Hello\""), findings("", extra))
        }
    }

    @Test
    fun `flags a text that a composable shows unless told otherwise`() {
        val extra =
            """
            @Composable fun Page(on: Boolean, title: String = if (on) "Hello" else "—", testTag: String = "page") {}
            @Preview @Composable fun PagePreview(title: String = "Hello") {}
            fun log(what: String = "shown") {}
            """
        assertEquals(listOf("\"Hello\""), findings("", extra))
    }

    @Test
    fun `flags each branch`() {
        val call = """OurScreen(if (on) "On" else name ?: "Off")"""
        assertEquals(listOf("\"On\"", "\"Off\""), findings(call))
    }

    @Test
    fun `flags our composables of the same file, private or inside another function`() {
        val extra = "@Composable private fun Row(first: String) {}"
        assertEquals(listOf("\"Hello\""), findings("""Row("Hello")""", extra))
        assertEquals(
            listOf("\"Hello\""),
            findings(
                """
                @Composable fun Inner(first: String) {}
                Inner("Hello")
                """
            )
        )
    }

    @Test
    fun `accepts names that are never shown`() {
        val call = """OurTags("row", "home", "session", "EUR", "alpha", rowKey = "one")"""
        assertEquals(emptyList<String>(), findings(call))
    }

    @Test
    fun `accepts the composables of others, whose keys have any name`() {
        assertEquals(emptyList<String>(), findings("""LaunchedEffect("once") {}"""))
        assertEquals(emptyList<String>(), findings("""TheirScreen("Hello")"""))
    }

    @Test
    fun `accepts what is no composable, and what has no letter`() {
        val extra = "fun log(what: String) {}"
        assertEquals(emptyList<String>(), findings("""log("shown")""", extra))
        assertEquals(emptyList<String>(), findings("""OurScreen("—", name.orEmpty())"""))
    }

    @Test
    fun `ignores previews`() {
        val extra = """@Preview @Composable fun ScreenPreview() { OurScreen("Hello") }"""
        assertEquals(emptyList<String>(), findings("", extra))
    }

    private companion object {
        const val COMPOSE =
            "package androidx.compose.runtime\n" +
                "annotation class Composable\n" +
                "@Composable fun LaunchedEffect(key1: Any?, block: () -> Unit) {}"
        const val PREVIEW = "package androidx.compose.ui.tooling.preview\nannotation class Preview"
        const val THEIRS =
            "package com.example\n" +
                "@androidx.compose.runtime.Composable fun TheirScreen(title: String) {}"
        const val OURS =
            "package org.norviq.core.designsystem\n" +
                "import androidx.compose.runtime.Composable\n" +
                "@Composable fun OurScreen(title: String, basis: String = \"\") {}\n" +
                "@Composable fun OurTags(testTag: String, route: String, sessionId: String, currencyCode: String,\n" +
                "    animationLabel: String, rowKey: String) {}"
    }
}
