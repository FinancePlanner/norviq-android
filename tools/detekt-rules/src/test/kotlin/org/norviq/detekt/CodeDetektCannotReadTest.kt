package org.norviq.detekt

import dev.detekt.api.Config
import dev.detekt.test.lintWithContext
import dev.detekt.test.utils.createEnvironment
import org.junit.Assert.assertEquals
import org.junit.Test

class CodeDetektCannotReadTest {
    private fun findings(code: String): List<String> = CodeDetektCannotRead(Config.empty)
        .lintWithContext(createEnvironment(), code, allowCompilationErrors = true)
        .map { "${it.entity.location.source.line}: ${it.message}" }

    @Test
    fun `reports what is missing, and where`() {
        val code = "fun version(): String =\n    BuildConfig.VERSION_NAME\n"
        assertEquals(listOf("2: detekt cannot read this: Unresolved reference 'BuildConfig'."), findings(code))
    }

    @Test
    fun `accepts code that it can read, warnings and all`() {
        assertEquals(emptyList<String>(), findings("fun version(): String { val unused = 1; return \"1\" }"))
    }
}
