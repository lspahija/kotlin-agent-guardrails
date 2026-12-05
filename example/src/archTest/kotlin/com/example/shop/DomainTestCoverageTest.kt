package com.example.shop

import com.lemonappdev.konsist.api.Konsist
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * A repo-specific architecture rule: every file of domain logic has a unit test next to it.
 */
class DomainTestCoverageTest {
    private val domainSources =
        File("src/main/kotlin/com/example/shop/domain").absoluteFile.invariantSeparatorsPath + "/"

    @Test
    fun `every domain file has a unit test`() {
        val testNames = Konsist.scopeFromTest().files.map { file -> file.name }.toSet()
        val untested = Konsist.scopeFromProduction().files
            .filter { file -> File(file.path).invariantSeparatorsPath.startsWith(domainSources) }
            .filter { file -> "${file.name}Test" !in testNames }
            .map { file -> "  - ${file.path} has no unit test ${file.name}Test.kt" }
        assertTrue(untested.isEmpty(), (listOf(FIX) + untested).joinToString("\n"))
    }

    private companion object {
        const val FIX = "Every domain file needs a unit test in src/test with the same package. " +
            "Fix: add <File>Test.kt covering its behavior:"
    }
}
