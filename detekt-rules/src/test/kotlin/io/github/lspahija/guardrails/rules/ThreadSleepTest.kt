package io.github.lspahija.guardrails.rules

import io.gitlab.arturbosch.detekt.test.lint
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ThreadSleepTest {
    private val rule = ThreadSleep()

    @Test
    fun `flags Thread sleep`() {
        val findings = rule.lint(
            """
            fun waitForIt() {
                Thread.sleep(100)
                java.lang.Thread.sleep(5)
            }
            """.trimIndent(),
        )
        assertEquals(2, findings.size)
    }

    @Test
    fun `ignores other sleep functions`() {
        val findings = rule.lint(
            """
            object Robot { fun sleep(ms: Long) = ms }
            fun nap() = Robot.sleep(10)
            """.trimIndent(),
        )
        assertEquals(0, findings.size)
    }
}
