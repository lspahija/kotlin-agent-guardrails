package io.github.lspahija.guardrails.rules

import io.gitlab.arturbosch.detekt.test.lint
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ConsoleOutputTest {
    private val rule = ConsoleOutput()

    @Test
    fun `flags println and System out writes`() {
        val findings = rule.lint(
            """
            fun report(total: Int) {
                println(total)
                print("done")
                System.out.println(total)
                System.err.printf("%d", total)
            }
            """.trimIndent(),
        )
        assertEquals(4, findings.size)
    }

    @Test
    fun `ignores print methods on other receivers`() {
        val findings = rule.lint(
            """
            class Printer { fun println(text: String) = text }
            fun render(printer: Printer) = printer.println("ok")
            """.trimIndent(),
        )
        assertEquals(0, findings.size)
    }
}
