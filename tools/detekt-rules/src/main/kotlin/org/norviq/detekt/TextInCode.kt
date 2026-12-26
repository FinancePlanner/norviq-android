package org.norviq.detekt

import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtBinaryExpression
import org.jetbrains.kotlin.psi.KtBlockExpression
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtEscapeStringTemplateEntry
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtIfExpression
import org.jetbrains.kotlin.psi.KtLiteralStringTemplateEntry
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtParenthesizedExpression
import org.jetbrains.kotlin.psi.KtStringTemplateExpression
import org.jetbrains.kotlin.psi.KtWhenExpression
import org.jetbrains.kotlin.psi.psiUtil.parents

/** Arguments that are text shown to the user, whoever takes them. */
internal val TEXT_ARGUMENTS = setOf("text", "label", "title", "contentDescription")

/** The source set in a path such as `app/src/main/kotlin/`. */
private val SOURCE_SET = Regex("""[/\\]src[/\\]([^/\\]+)[/\\](?:kotlin|java)(?=[/\\])""")

/** `test`, `testDebug`, `androidTest`, `testFixtures`, `screenshotTest`. */
private val TEST_SOURCE_SET = Regex("(test|[a-z]+Test).*")

internal fun KtFile.isTestSource(): Boolean {
    // The last match is the module's own: directories above the checkout may look the same.
    val sourceSet = SOURCE_SET.findAll(virtualFilePath).lastOrNull()?.groupValues?.get(1)
    return sourceSet != null && TEST_SOURCE_SET.matches(sourceSet)
}

/** The string literals this expression can evaluate to, looking through branches and `+`. */
internal fun KtExpression?.possibleValues(): List<KtStringTemplateExpression> = when (this) {
    is KtStringTemplateExpression -> listOf(this)

    is KtParenthesizedExpression -> expression.possibleValues()

    is KtBlockExpression -> statements.lastOrNull().possibleValues()

    is KtIfExpression -> then.possibleValues() + `else`.possibleValues()

    is KtWhenExpression -> entries.flatMap { it.expression.possibleValues() }

    is KtBinaryExpression ->
        if (operationToken == KtTokens.PLUS || operationToken == KtTokens.ELVIS) {
            left.possibleValues() + right.possibleValues()
        } else {
            emptyList()
        }

    else -> emptyList()
}

internal fun KtStringTemplateExpression.hasLetter(): Boolean = entries.any { entry ->
    when (entry) {
        is KtLiteralStringTemplateEntry -> entry.text.any(Char::isLetter)
        is KtEscapeStringTemplateEntry -> entry.unescapedValue.any(Char::isLetter)
        else -> false
    }
}

internal fun KtCallExpression.isInPreview(): Boolean = parents.filterIsInstance<KtNamedFunction>().any { function ->
    function.annotationEntries.any { "Preview" in it.shortName?.asString().orEmpty() }
}
