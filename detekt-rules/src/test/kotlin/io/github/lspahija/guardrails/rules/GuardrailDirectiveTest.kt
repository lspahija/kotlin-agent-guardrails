package io.github.lspahija.guardrails.rules

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class GuardrailDirectiveTest {
    private val today = LocalDate.parse("2026-06-01")

    @Test
    fun `parses reason and expiry`() {
        val result = GuardrailDirective.find("// guardrail: vendor quirk (expires 2026-12-31)", today)
        assertEquals(GuardrailDirective.Result.Valid("vendor quirk", LocalDate.parse("2026-12-31")), result)
    }

    @Test
    fun `expiry today is still valid and yesterday is expired`() {
        assertTrue(GuardrailDirective.find("guardrail: x (expires 2026-06-01)", today) is GuardrailDirective.Result.Valid)
        assertTrue(GuardrailDirective.find("guardrail: x (expires 2026-05-31)", today) is GuardrailDirective.Result.Expired)
    }

    @Test
    fun `missing reason or expiry is missing`() {
        assertEquals(GuardrailDirective.Result.Missing, GuardrailDirective.find("// guardrail: no date", today))
        assertEquals(GuardrailDirective.Result.Missing, GuardrailDirective.find("// just a comment", today))
    }
}
