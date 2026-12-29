import org.junit.Assert.assertEquals
import org.junit.Test

class ModuleBoundaryCheckTest {
    @Test
    fun `feature may not depend on another feature`() {
        assertEquals(
            listOf(":feature:home -> :feature:portfolio"),
            findBoundaryViolations(":feature:home", listOf(":core:ui", ":feature:portfolio"))
        )
    }

    @Test
    fun `core may not depend on feature`() {
        assertEquals(
            listOf(":core:data -> :feature:home"),
            findBoundaryViolations(":core:data", listOf(":feature:home"))
        )
    }

    @Test
    fun `app may depend on features`() {
        assertEquals(emptyList<String>(), findBoundaryViolations(":app", listOf(":feature:home", ":core:ui")))
    }

    @Test
    fun `a feature may refer to itself`() {
        // AGP adds such an edge for test fixtures.
        assertEquals(emptyList<String>(), findBoundaryViolations(":feature:home", listOf(":feature:home")))
    }

    @Test
    fun `any other module may not depend on a feature either`() {
        assertEquals(
            listOf(":tools:gallery -> :feature:home"),
            findBoundaryViolations(":tools:gallery", listOf(":feature:home", ":feature:home"))
        )
    }
}
