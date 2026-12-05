package io.github.lspahija.guardrails.rules

import io.gitlab.arturbosch.detekt.api.CodeSmell
import io.gitlab.arturbosch.detekt.api.Config
import io.gitlab.arturbosch.detekt.api.Debt
import io.gitlab.arturbosch.detekt.api.Entity
import io.gitlab.arturbosch.detekt.api.Issue
import io.gitlab.arturbosch.detekt.api.Rule
import io.gitlab.arturbosch.detekt.api.Severity
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression

/**
 * Flags `println`/`print` and `System.out`/`System.err` writes. Test sources are excluded in the default config.
 */
class ConsoleOutput(config: Config = Config.empty) : Rule(config) {
    override val issue = Issue(
        javaClass.simpleName,
        Severity.Maintainability,
        "Console output in production code bypasses logging levels and structure.",
        Debt.FIVE_MINS,
    )

    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)
        val function = expression.calleeExpression?.text ?: return
        if (function !in PRINT_FUNCTIONS) return
        val parent = expression.parent
        if (parent is KtDotQualifiedExpression && parent.selectorExpression == expression) {
            if (parent.receiverExpression.text !in CONSOLE_STREAMS) return
        }
        report(CodeSmell(issue, Entity.from(expression), MESSAGE))
    }

    private companion object {
        const val MESSAGE = "Console output in production code. Fix: use a logger (e.g. SLF4J or " +
            "kotlin-logging) at the right level, or return the value to the caller."

        val PRINT_FUNCTIONS = setOf("println", "print", "printf")
        val CONSOLE_STREAMS = setOf("System.out", "System.err", "java.lang.System.out", "java.lang.System.err")
    }
}
