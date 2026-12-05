package io.github.lspahija.guardrails.rules

import io.gitlab.arturbosch.detekt.api.CodeSmell
import io.gitlab.arturbosch.detekt.api.Config
import io.gitlab.arturbosch.detekt.api.Debt
import io.gitlab.arturbosch.detekt.api.Entity
import io.gitlab.arturbosch.detekt.api.Issue
import io.gitlab.arturbosch.detekt.api.Rule
import io.gitlab.arturbosch.detekt.api.Severity
import org.jetbrains.kotlin.psi.KtAnnotationEntry

/**
 * Requires every `@Suppress` / `@SuppressWarnings` to carry `// guardrail: <reason> (expires YYYY-MM-DD)`
 * on the same line or the line above, and fails once the expiry date has passed.
 *
 * Without this, an agent that cannot satisfy a check simply suppresses it.
 */
class SuppressionWithoutReason(config: Config = Config.empty) : Rule(config) {
    override val issue = Issue(
        javaClass.simpleName,
        Severity.Maintainability,
        "Suppressions must state a reason and an expiry date so they cannot become permanent workarounds.",
        Debt.FIVE_MINS,
    )

    override fun visitAnnotationEntry(annotationEntry: KtAnnotationEntry) {
        super.visitAnnotationEntry(annotationEntry)
        if (annotationEntry.shortName?.asString() !in SUPPRESS_ANNOTATIONS) return
        val message = when (val directive = GuardrailDirective.find(surroundingLines(annotationEntry))) {
            is GuardrailDirective.Result.Valid -> return
            GuardrailDirective.Result.Missing ->
                "Suppression without a reason. Fix the finding instead. If you truly must suppress, put " +
                    "`${GuardrailDirective.FORMAT}` on the line above and get a human to approve it in review."
            is GuardrailDirective.Result.InvalidDate ->
                "Suppression expiry `${directive.raw}` is not a date. Use `${GuardrailDirective.FORMAT}`."
            is GuardrailDirective.Result.Expired ->
                "Suppression expired on ${directive.expiry}. Fix the underlying finding and delete the " +
                    "suppression, or get a human to approve a new expiry date."
        }
        report(CodeSmell(issue, Entity.from(annotationEntry), message))
    }

    private fun surroundingLines(annotationEntry: KtAnnotationEntry): String {
        val text = annotationEntry.containingFile.text
        val start = annotationEntry.textRange.startOffset
        val lineStart = text.lastIndexOf('\n', start - 1) + 1
        val lineEnd = text.indexOf('\n', start).let { if (it == -1) text.length else it }
        val previousLineStart = if (lineStart < 2) 0 else text.lastIndexOf('\n', lineStart - 2) + 1
        return text.substring(previousLineStart, lineEnd)
    }

    private companion object {
        val SUPPRESS_ANNOTATIONS = setOf("Suppress", "SuppressWarnings")
    }
}
