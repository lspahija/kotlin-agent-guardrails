package io.github.lspahija.guardrails.rules

import io.gitlab.arturbosch.detekt.test.lint
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WallClockAccessTest {
    private val rule = WallClockAccess()

    @Test
    fun `flags direct clock reads`() {
        val findings = rule.lint(
            """
            import java.time.Instant
            import java.time.LocalDate

            fun stamps() = listOf(
                Instant.now(),
                LocalDate.now(),
                java.time.ZonedDateTime.now(),
                System.currentTimeMillis(),
            )
            """.trimIndent(),
        )
        assertEquals(4, findings.size)
        assertTrue(findings.first().message.contains("inject a java.time.Clock"))
    }

    @Test
    fun `allows reads through an injected clock`() {
        val findings = rule.lint(
            """
            import java.time.Clock
            import java.time.Instant

            class Stamper(private val clock: Clock) {
                fun stamp(): Instant = Instant.now(clock)
                fun millis(): Long = clock.millis()
            }
            """.trimIndent(),
        )
        assertEquals(0, findings.size)
    }
}
