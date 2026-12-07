package com.example.shop

import com.lemonappdev.konsist.api.Konsist
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Architecture rules as tests. Each failure message names the fix, so an agent can act on it
 * directly. Add a test here whenever a reviewer corrects the same structural mistake twice.
 */
class ArchitectureTest {
    private val moduleSources = File("src/main").absoluteFile.invariantSeparatorsPath + "/"

    private val productionFiles = Konsist.scopeFromProduction().files
        .filter { file -> File(file.path).invariantSeparatorsPath.startsWith(moduleSources) }
        .filter { file -> file.path.endsWith(".kt") }

    @Test
    fun `production code lives under the base package`() {
        val strays = productionFiles
            .filter { file -> !isUnder(file.packagee?.name, BASE_PACKAGE) }
            .map { file -> file.path }
        assertTrue(strays.isEmpty(), report(STRAY_FIX, strays))
    }

    @Test
    fun `domain code imports no frameworks or adapters`() {
        val violations = productionFiles
            .filter { file -> isUnder(file.packagee?.name, "$BASE_PACKAGE.domain") }
            .filterNot { file -> isGrandfathered(file.path) }
            .flatMap { file ->
                file.imports
                    .filter { import -> isForbiddenInDomain(import.name) }
                    .map { import -> "${file.path} imports ${import.name}" }
            }
        assertTrue(violations.isEmpty(), report(DOMAIN_FIX, violations))
    }

    private fun isForbiddenInDomain(importName: String): Boolean =
        FORBIDDEN_IN_DOMAIN.any { prefix -> importName.startsWith(prefix) }

    private fun isGrandfathered(path: String): Boolean =
        GRANDFATHERED.any { suffix -> File(path).invariantSeparatorsPath.endsWith(suffix) }

    private fun isUnder(packageName: String?, root: String): Boolean =
        packageName == root || packageName.orEmpty().startsWith("$root.")

    private fun report(fix: String, offenders: List<String>): String =
        (listOf(fix) + offenders.map { "  - $it" }).joinToString("\n")

    private companion object {
        const val BASE_PACKAGE = "com.example.shop"

        /**
         * Files that already broke these rules when the guardrails were adopted, as path
         * suffixes such as "src/main/kotlin/com/acme/domain/LegacyDao.kt". New violations
         * still fail. Only ever shrink this.
         */
        val GRANDFATHERED = setOf<String>()

        val FORBIDDEN_IN_DOMAIN = listOf(
            "$BASE_PACKAGE.adapters",
            "$BASE_PACKAGE.infrastructure",
            "$BASE_PACKAGE.api",
            "org.springframework",
            "io.ktor",
            "jakarta.persistence",
            "javax.persistence",
            "java.sql",
            "org.jetbrains.exposed",
        )

        const val STRAY_FIX = "Production code must live under $BASE_PACKAGE so ownership " +
            "and layering stay obvious. Fix: move these files into a package under $BASE_PACKAGE:"

        const val DOMAIN_FIX = "Domain code must stay framework-free so it is easy to test " +
            "and reason about. Fix: move this logic into $BASE_PACKAGE.adapters, or declare " +
            "an interface in the domain that an adapter implements:"
    }
}
