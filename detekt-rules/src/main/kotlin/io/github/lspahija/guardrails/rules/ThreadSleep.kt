package io.github.lspahija.guardrails.rules

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression

/**
 * Flags `Thread.sleep(...)`. Agents reach for it to paper over races and flaky timing.
 */
class ThreadSleep(config: Config = Config.empty) : Rule(
    config,
    "Thread.sleep blocks a thread and hides timing bugs instead of fixing them.",
) {
    override fun visitDotQualifiedExpression(expression: KtDotQualifiedExpression) {
        super.visitDotQualifiedExpression(expression)
        val call = expression.selectorExpression as? KtCallExpression ?: return
        if (call.calleeExpression?.text != "sleep") return
        val receiver = expression.receiverExpression.text
        if (receiver != "Thread" && receiver != "java.lang.Thread") return
        report(Finding(Entity.from(expression), MESSAGE))
    }

    private companion object {
        const val MESSAGE = "Thread.sleep hides a race or a missing signal. Fix: wait on the real condition " +
            "(a callback, future, channel or latch); in suspend code use kotlinx.coroutines.delay; " +
            "in tests poll with a timeout or use a virtual clock."
    }
}
