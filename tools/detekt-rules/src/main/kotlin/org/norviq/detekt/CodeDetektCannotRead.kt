package org.norviq.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.analysis.api.components.KaDiagnosticCheckerFilter
import org.jetbrains.kotlin.analysis.api.diagnostics.KaSeverity
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.psiUtil.getParentOfType

/**
 * Reports what detekt takes for a compiler error, in code that has just compiled. detekt itself only prints how many
 * there were, and every rule that needs types is then quietly blind in those places.
 *
 * It means that something is missing from detekt's class path, most likely a class that the build generates; see
 * `showBuildConfigToDetekt` in build-logic. detekt runs no compiler plugins: write `serializer<Quote>()` and not
 * `Quote.serializer()`, which only the plugin of kotlinx.serialization makes.
 */
class CodeDetektCannotRead(config: Config) :
    Rule(config, "detekt cannot resolve this code, so its rules do not see it."),
    RequiresAnalysisApi {
    override fun visitKtFile(file: KtFile) {
        super.visitKtFile(file)
        analyze(file) {
            file.collectDiagnostics(KaDiagnosticCheckerFilter.ONLY_COMMON_CHECKERS)
                .filter { it.severity == KaSeverity.ERROR }
                .forEach { error ->
                    val place = error.psi as? KtElement ?: error.psi.getParentOfType<KtElement>(strict = true) ?: file
                    report(Finding(Entity.from(place), "detekt cannot read this: ${error.defaultMessage}"))
                }
        }
    }
}
