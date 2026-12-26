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
import org.jetbrains.kotlin.psi.KtNamedFunction

/**
 * Reports text that is written in code and passed to one of our own composables, as in `PlaceholderScreen("Hello")`:
 * every string argument, named or not, unless its parameter is no text but a name for something (see [NO_TEXT]). The
 * default value of such a parameter counts too.
 *
 * It needs types, to tell our composables from `LaunchedEffect("once")` and to know what an unnamed argument is for.
 * So it runs on the variant that detekt analyses, and [NoStringLiteralInComposable] on every source file. Both can
 * report the same text.
 *
 * What it does not see: a text that gets there by way of a variable, a constant, a function (`"Hello".trim()`,
 * `buildAnnotatedString`), an object (`HubRow("Hello")`) or a state; what is passed to a composable lambda, as in
 * `content("Hello")`; and a text for a parameter whose name says that it is none.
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

    override fun visitNamedFunction(function: KtNamedFunction) {
        super.visitNamedFunction(function)
        if (function.annotationEntries.none { it.shortName == COMPOSABLE.shortClassName } ||
            function.isPreview()
        ) {
            return
        }
        function.valueParameters
            .filterNot { NO_TEXT.matches(it.name.orEmpty()) }
            .flatMap { it.defaultValue.possibleValues() }
            .filter { it.hasLetter() }
            .forEach {
                val message = "Hardcoded text ${it.text} in `${function.name}`; use stringResource()."
                report(Finding(Entity.from(it), message))
            }
    }

    /** The arguments for text, if this calls one of our composables. */
    private fun KtCallExpression.textArguments(): List<KtExpression> = analyze(this) {
        val call = resolveToCall()?.successfulFunctionCallOrNull() ?: return emptyList()
        val function = call.symbol as? KaNamedFunctionSymbol
        if (function == null || COMPOSABLE !in function.annotations || !function.isOurs()) return emptyList()
        call.valueArgumentMapping
            .filterValues { !NO_TEXT.matches(it.name.asString()) }
            .keys
            .toList()
    }

    /** A function inside another one has no ID, and only our own code can call it. */
    private fun KaNamedFunctionSymbol.isOurs(): Boolean {
        val packageName = callableId?.packageName?.asString() ?: return true
        return packageName == OUR_PACKAGE || packageName.startsWith("$OUR_PACKAGE.")
    }

    private companion object {
        const val OUR_PACKAGE = "org.norviq"
        val COMPOSABLE = ClassId(FqName("androidx.compose.runtime"), Name.identifier("Composable"))

        /** Parameters that are never shown: `testTag`, `key`, `startRoute`, `sessionId`, `currencyCode`. */
        val NO_TEXT = Regex("(tag|key|route|id|code|animationLabel)|.*(Tag|Key|Route|Id|Code|AnimationLabel)")
    }
}
