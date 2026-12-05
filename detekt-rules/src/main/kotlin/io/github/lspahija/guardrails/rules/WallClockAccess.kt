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
 * Flags direct wall-clock reads such as `Instant.now()` and `System.currentTimeMillis()`.
 *
 * Code that reads the clock directly cannot be tested deterministically. `Instant.now(clock)` is allowed.
 */
class WallClockAccess(config: Config = Config.empty) : Rule(config) {
    override val issue = Issue(
        javaClass.simpleName,
        Severity.Defect,
        "Direct wall-clock reads make behavior nondeterministic and untestable.",
        Debt.TEN_MINS,
    )

    override fun visitDotQualifiedExpression(expression: KtDotQualifiedExpression) {
        super.visitDotQualifiedExpression(expression)
        val call = expression.selectorExpression as? KtCallExpression ?: return
        val function = call.calleeExpression?.text ?: return
        val receiver = expression.receiverExpression.text
        val readsClock = when {
            function == "now" && call.valueArguments.isEmpty() ->
                receiver.substringAfterLast('.') in JAVA_TIME_TYPES || receiver.endsWith("Clock.System")
            function == "currentTimeMillis" -> receiver == "System" || receiver == "java.lang.System"
            else -> false
        }
        if (readsClock) {
            report(CodeSmell(issue, Entity.from(expression), "`${expression.text}` reads the wall clock. $FIX"))
        }
    }

    private companion object {
        const val FIX = "Fix: inject a java.time.Clock (or kotlinx.datetime.Clock) and call `Instant.now(clock)` / " +
            "`clock.instant()`; tests then pass `Clock.fixed(...)`."

        val JAVA_TIME_TYPES = setOf(
            "Instant",
            "LocalDate",
            "LocalDateTime",
            "LocalTime",
            "ZonedDateTime",
            "OffsetDateTime",
            "OffsetTime",
            "Year",
            "YearMonth",
        )
    }
}
