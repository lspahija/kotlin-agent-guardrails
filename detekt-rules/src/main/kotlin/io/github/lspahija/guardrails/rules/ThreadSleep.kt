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
 * Flags `Thread.sleep(...)`. Agents reach for it to paper over races and flaky timing.
 */
class ThreadSleep(config: Config = Config.empty) : Rule(config) {
    override val issue = Issue(
        javaClass.simpleName,
        Severity.Defect,
        "Thread.sleep blocks a thread and hides timing bugs instead of fixing them.",
        Debt.TEN_MINS,
    )

    override fun visitDotQualifiedExpression(expression: KtDotQualifiedExpression) {
        super.visitDotQualifiedExpression(expression)
        val call = expression.selectorExpression as? KtCallExpression ?: return
        if (call.calleeExpression?.text != "sleep") return
        val receiver = expression.receiverExpression.text
        if (receiver != "Thread" && receiver != "java.lang.Thread") return
        report(CodeSmell(issue, Entity.from(expression), MESSAGE))
    }

    private companion object {
        const val MESSAGE = "Thread.sleep hides a race or a missing signal. Fix: wait on the real condition " +
            "(a callback, future, channel or latch); in suspend code use kotlinx.coroutines.delay; " +
            "in tests poll with a timeout or use a virtual clock."
    }
}
