package io.github.lspahija.guardrails.rules

import io.gitlab.arturbosch.detekt.test.lint
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class VagueClassNameTest {
    private val rule = VagueClassName()

    @Test
    fun `flags bucket names`() {
        val findings = rule.lint(
            """
            class StringUtils
            object DateHelper
            class SessionManager
            """.trimIndent(),
        )
        assertEquals(3, findings.size)
        assertTrue(findings.first().message.contains("name it after what it does"))
    }

    @Test
    fun `allows names that describe a responsibility`() {
        val findings = rule.lint(
            """
            class InvoiceTotals
            object RetryPolicy
            class Util
            class Cart { companion object }
            """.trimIndent(),
        )
        assertEquals(0, findings.size)
    }
}
