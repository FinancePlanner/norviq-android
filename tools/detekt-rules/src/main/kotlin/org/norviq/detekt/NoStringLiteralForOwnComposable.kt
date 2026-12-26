package org.norviq.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.analysis.api.resolution.successfulFunctionCallOrNull
import org.jetbrains.kotlin.analysis.api.resolution.symbol
import org.jetbrains.kotlin.analysis.api.symbols.KaNamedFunctionSymbol
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtValueArgument

/**
 * Reports text that is written in code and passed to one of our own composables, as in `PlaceholderScreen("Hello")`:
 * every string argument, named or not, unless its parameter is no text but a name for something (see [NO_TEXT]).
 *
 * It needs types, to tell our composables from `LaunchedEffect("once")` and to know what an unnamed argument is for.
 * So it runs on the variant that detekt analyses, and [NoStringLiteralInComposable] on every source file. What that
 * one reports by the name of the argument is not reported here again.
 */
class NoStringLiteralForOwnComposable(config: Config) :
    Rule(config, "Text shown to the user must come from a string resource."),
    RequiresAnalysisApi {
    override fun visitKtFile(file: KtFile) {
        if (!file.isTestSource()) super.visitKtFile(file)
    }

    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)
        if (expression.isInPreview()) return
        expression.textArguments().flatMap { it.possibleValues() }.filter { it.hasLetter() }.forEach {
            val callee = expression.calleeExpression?.text
            report(Finding(Entity.from(it), "Hardcoded text ${it.text} in `$callee`; use stringResource()."))
        }
    }

    /** The arguments for text, if this calls one of our composables. */
    private fun KtCallExpression.textArguments(): List<KtExpression> = analyze(this) {
        val call = resolveToCall()?.successfulFunctionCallOrNull() ?: return emptyList()
        val function = call.symbol as? KaNamedFunctionSymbol
        if (function == null || COMPOSABLE !in function.annotations || !function.isOurs()) return emptyList()
        call.argumentMapping
            .filterValues { !NO_TEXT.matches(it.name.asString()) }
            .keys
            .filter { it.nameWritten() !in TEXT_ARGUMENTS }
    }

    /** A function inside another one has no ID, and only our own code can call it. */
    private fun KaNamedFunctionSymbol.isOurs(): Boolean {
        val packageName = callableId?.packageName?.asString() ?: return true
        return packageName == OUR_PACKAGE || packageName.startsWith("$OUR_PACKAGE.")
    }

    private fun KtExpression.nameWritten(): String? =
        (parent as? KtValueArgument)?.getArgumentName()?.asName?.asString()

    private companion object {
        const val OUR_PACKAGE = "org.norviq"
        val COMPOSABLE = ClassId(FqName("androidx.compose.runtime"), Name.identifier("Composable"))

        /** Parameters that are never shown: `testTag`, `key`, `startRoute`, `sessionId`, `currencyCode`. */
        val NO_TEXT = Regex("(tag|key|route|id|code|animationLabel)|.*(Tag|Key|Route|Id|Code|AnimationLabel)")
    }
}
