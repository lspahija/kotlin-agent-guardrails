package io.github.lspahija.guardrails.rules

import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * The one sanctioned escape hatch: `// guardrail: <reason> (expires YYYY-MM-DD)`.
 *
 * It is greppable, it carries a reason a reviewer can judge, and it stops working on its expiry date,
 * so exceptions cannot quietly become the established pattern that the next agent copies.
 */
internal object GuardrailDirective {
    const val MARKER = "guardrail:"
    const val FORMAT = "// guardrail: <reason> (expires YYYY-MM-DD)"

    private val pattern = Regex("""guardrail:\s*(\S.*?)\s*\(expires\s+(\S+)\)""")

    sealed interface Result {
        data object Missing : Result
        data class InvalidDate(val raw: String) : Result
        data class Expired(val expiry: LocalDate) : Result
        data class Valid(val reason: String, val expiry: LocalDate) : Result
    }

    fun find(text: String, today: LocalDate = LocalDate.now()): Result {
        val match = pattern.find(text) ?: return Result.Missing
        val (reason, rawDate) = match.destructured
        val expiry = try {
            LocalDate.parse(rawDate)
        } catch (@Suppress("SwallowedException") e: DateTimeParseException) {
            return Result.InvalidDate(rawDate)
        }
        return if (expiry.isBefore(today)) Result.Expired(expiry) else Result.Valid(reason, expiry)
    }
}
