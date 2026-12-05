package io.github.lspahija.guardrails.rules

import io.gitlab.arturbosch.detekt.test.lint
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SuppressionWithoutReasonTest {
    private val rule = SuppressionWithoutReason()

    @Test
    fun `flags a bare suppression`() {
        val findings = rule.lint(
            """
            @Suppress("MagicNumber")
            fun answer() = 42
            """.trimIndent(),
        )
        assertEquals(1, findings.size)
        assertTrue(findings.single().message.contains("Fix the finding instead"))
    }

    @Test
    fun `accepts a reason with a future expiry on the line above or the same line`() {
        val findings = rule.lint(
            """
            // guardrail: protocol constant from the vendor spec (expires 2099-01-01)
            @Suppress("MagicNumber")
            fun answer() = 42

            @Suppress("MagicNumber") // guardrail: same vendor constant (expires 2099-01-01)
            fun other() = 7
            """.trimIndent(),
        )
        assertEquals(0, findings.size)
    }

    @Test
    fun `flags an expired suppression`() {
        val findings = rule.lint(
            """
            // guardrail: temporary during migration (expires 2020-01-01)
            @SuppressWarnings("unused")
            fun legacy() = Unit
            """.trimIndent(),
        )
        assertEquals(1, findings.size)
        assertTrue(findings.single().message.contains("expired on 2020-01-01"))
    }

    @Test
    fun `flags an unparseable expiry`() {
        val findings = rule.lint(
            """
            // guardrail: someday (expires soon)
            @Suppress("unused")
            fun legacy() = Unit
            """.trimIndent(),
        )
        assertEquals(1, findings.size)
        assertTrue(findings.single().message.contains("is not a date"))
    }

    @Test
    fun `ignores other annotations`() {
        val findings = rule.lint(
            """
            @Deprecated("use other")
            fun old() = Unit
            """.trimIndent(),
        )
        assertEquals(0, findings.size)
    }
}
