package org.norviq.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtAnnotated
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtLambdaExpression
import org.jetbrains.kotlin.psi.KtValueArgument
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
 *
 * What our own composables show, whatever the argument is called, is for [NoStringLiteralForOwnComposable].
 */
class NoStringLiteralInComposable(config: Config) :
    Rule(config, "Text shown to the user must come from a string resource.") {
    override fun visitKtFile(file: KtFile) {
        if (!file.isTestSource()) super.visitKtFile(file)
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

        /** Arguments that are text shown to the user, whoever takes them. */
        val TEXT_ARGUMENTS = setOf("text", "label", "title", "contentDescription")

        /** Calls that take a composable lambda and are made from code that is not composable itself. */
        val COMPOSABLE_LAMBDA_CALLS =
            setOf("setContent", "entry", "item", "items", "itemsIndexed", "stickyHeader")

        /** `animateFloatAsState`, `animateColor`, `updateTransition`, `rememberInfiniteTransition` and so on. */
        val ANIMATION_CALL = Regex("animate.*|.*Transition|AnimatedContent|AnimatedVisibility|Crossfade")
    }
}
