package org.norviq.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtAnnotated
import org.jetbrains.kotlin.psi.KtBinaryExpression
import org.jetbrains.kotlin.psi.KtBlockExpression
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtEscapeStringTemplateEntry
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtIfExpression
import org.jetbrains.kotlin.psi.KtLambdaExpression
import org.jetbrains.kotlin.psi.KtLiteralStringTemplateEntry
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtParenthesizedExpression
import org.jetbrains.kotlin.psi.KtStringTemplateExpression
import org.jetbrains.kotlin.psi.KtValueArgument
import org.jetbrains.kotlin.psi.KtWhenExpression
import org.jetbrains.kotlin.psi.psiUtil.parents

/**
 * Reports text shown to the user that is written in code instead of a string resource: a string
 * literal with a letter in it passed to `Text`, or to a `text`, `label`, `title` or
 * `contentDescription` argument inside a composable. Android Lint's `HardcodedText` covers XML only.
 *
 * `@Preview` functions and test source sets are exempt. The rule has no type resolution, so it
 * recognises composables by name: `Text` counts wherever it is called, and the named arguments
 * count under a `@Composable` declaration or in the lambda of a call in [COMPOSABLE_LAMBDA_CALLS].
 * The `label` of a Compose animation call names it in Android Studio's inspector and is never shown.
 */
class NoStringLiteralInComposable(config: Config) :
    Rule(config, "Text shown to the user must come from a string resource.") {
    override fun visitKtFile(file: KtFile) {
        // The last match is the module's own: directories above the checkout may look the same.
        val sourceSet = SOURCE_SET.findAll(file.virtualFilePath).lastOrNull()?.groupValues?.get(1)
        if (sourceSet == null || !TEST_SOURCE_SET.matches(sourceSet)) super.visitKtFile(file)
    }

    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)
        val callee = expression.calleeExpression?.text ?: return
        val shownText =
            expression.valueArguments
                .filterIndexed { index, argument -> argument.isShownText(callee, index) }
                .flatMap { it.getArgumentExpression().possibleValues() }
                .filter { it.hasLetter() }
        val isComposableCall = callee == TEXT || expression.isInComposable()
        if (shownText.isEmpty() || !isComposableCall || expression.isInPreview()) return
        shownText.forEach {
            report(Finding(Entity.from(it), "Hardcoded text ${it.text} in `$callee`; use stringResource()."))
        }
    }

    private fun KtValueArgument.isShownText(callee: String, index: Int): Boolean =
        when (val name = getArgumentName()?.asName?.asString()) {
            null -> callee == TEXT && index == 0
            "label" -> !ANIMATION_CALL.matches(callee)
            else -> name in TEXT_ARGUMENTS
        }

    /** The string literals this expression can evaluate to, looking through branches and `+`. */
    private fun KtExpression?.possibleValues(): List<KtStringTemplateExpression> = when (this) {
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

    private fun KtStringTemplateExpression.hasLetter(): Boolean = entries.any { entry ->
        when (entry) {
            is KtLiteralStringTemplateEntry -> entry.text.any(Char::isLetter)
            is KtEscapeStringTemplateEntry -> entry.unescapedValue.any(Char::isLetter)
            else -> false
        }
    }

    private fun KtCallExpression.isInPreview(): Boolean = parents.filterIsInstance<KtNamedFunction>().any { function ->
        function.annotationEntries.any { "Preview" in it.shortName?.asString().orEmpty() }
    }

    private fun KtCallExpression.isInComposable(): Boolean = parents.any { parent ->
        when (parent) {
            is KtAnnotated -> parent.annotationEntries.any { it.shortName?.asString() == "Composable" }
            is KtLambdaExpression -> parent.receivingCall() in COMPOSABLE_LAMBDA_CALLS
            else -> false
        }
    }

    /** The name of the call this lambda is an argument of. */
    private fun KtLambdaExpression.receivingCall(): String? = parents
        .takeWhile { it !is KtLambdaExpression }
        .filterIsInstance<KtCallExpression>()
        .firstOrNull()
        ?.calleeExpression
        ?.text

    private companion object {
        const val TEXT = "Text"
        val TEXT_ARGUMENTS = setOf("text", "label", "title", "contentDescription")

        /** Calls that take a composable lambda and are made from code that is not composable itself. */
        val COMPOSABLE_LAMBDA_CALLS =
            setOf("setContent", "entry", "item", "items", "itemsIndexed", "stickyHeader")

        /** `animateFloatAsState`, `animateColor`, `updateTransition`, `rememberInfiniteTransition` and so on. */
        val ANIMATION_CALL = Regex("animate.*|.*Transition|AnimatedContent|AnimatedVisibility|Crossfade")

        /** The source set in a path such as `app/src/main/kotlin/`. */
        val SOURCE_SET = Regex("""[/\\]src[/\\]([^/\\]+)[/\\](?:kotlin|java)(?=[/\\])""")

        /** `test`, `testDebug`, `androidTest`, `testFixtures`, `screenshotTest`. */
        val TEST_SOURCE_SET = Regex("(test|[a-z]+Test).*")
    }
}
