package com.example.shop

import com.lemonappdev.konsist.api.Konsist
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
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
        val domainFiles = productionFiles
            .filter { file -> isUnder(file.packagee?.name, DOMAIN_PACKAGE) }
        assumeTrue(domainFiles.isNotEmpty(), NO_DOMAIN_YET)
        val violations = domainFiles
            .filterNot { file -> isGrandfathered(file.path) }
            .flatMap { file ->
                file.imports
                    .filter { import -> isForbiddenInDomain(import.name) }
                    .map { import -> "${file.path} imports ${import.name}" }
            }
        assertTrue(violations.isEmpty(), report(DOMAIN_FIX, violations))
    }

    private fun isForbiddenInDomain(importName: String): Boolean =
        FORBIDDEN_LAYERS.any { layer -> isUnder(importName, layer) } ||
            isForbiddenFramework(importName)

    private fun isForbiddenFramework(importName: String): Boolean {
        val ownCode = isUnder(importName, BASE_PACKAGE)
        return !ownCode && FORBIDDEN_FRAMEWORKS.any { framework -> isUnder(importName, framework) }
    }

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
        val GRANDFATHERED = emptySet<String>()

        const val DOMAIN_PACKAGE = "$BASE_PACKAGE.domain"

        val FORBIDDEN_LAYERS = listOf(
            "$BASE_PACKAGE.adapters",
            "$BASE_PACKAGE.infrastructure",
            "$BASE_PACKAGE.api",
        )

        /** Ignored for imports under BASE_PACKAGE, so a base package inside one of these works. */
        val FORBIDDEN_FRAMEWORKS = listOf(
            "org.springframework",
            "io.ktor",
            "io.quarkus",
            "io.smallrye",
            "io.vertx",
            "jakarta.enterprise",
            "jakarta.ws.rs",
            "org.eclipse.microprofile",
            "jakarta.persistence",
            "javax.persistence",
            "java.sql",
            "org.jetbrains.exposed",
        )

        const val STRAY_FIX = "Production code must live under $BASE_PACKAGE so ownership " +
            "and layering stay obvious. Fix: move these files into a package under $BASE_PACKAGE:"

        const val NO_DOMAIN_YET = "No code under $DOMAIN_PACKAGE yet, so this checks nothing. " +
            "Fix: put framework-free business logic in $DOMAIN_PACKAGE, or rewrite this " +
            "test for the repo's real layering (package by feature, say) so it guards something."

        const val DOMAIN_FIX = "Domain code must stay framework-free so it is easy to test " +
            "and reason about. Fix: move this logic into $BASE_PACKAGE.adapters, or declare " +
            "an interface in the domain that an adapter implements:"
    }
}
