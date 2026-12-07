package io.github.lspahija.guardrails

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * Proves the guardrails work end to end on a real Gradle build: the bootstrap produces a passing project,
 * and each kind of check fails on the mistake it exists to catch, with a message that names the fix.
 */
class AgentGuardrailsPluginFunctionalTest {
    @TempDir
    lateinit var projectDir: File

    @BeforeEach
    fun setUp() {
        write("gradlew", "#!/bin/sh\necho 'placeholder: Konsist locates the project root by its Gradle wrapper'")
        write(
            "settings.gradle.kts",
            """
            dependencyResolutionManagement {
                repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
                repositories { mavenCentral() }
            }
            rootProject.name = "sample"
            """,
        )
        write(
            "build.gradle.kts",
            """
            plugins {
                id("org.jetbrains.kotlin.jvm")
                id("io.github.lspahija.agent-guardrails")
            }

            group = "com.acme"

            agentGuardrails {
                minLineCoverage.set(50)
            }

            dependencies {
                testImplementation(kotlin("test"))
            }

            tasks.test {
                useJUnitPlatform()
            }
            """,
        )
    }

    @Test
    fun `init bootstraps a project that passes agentCheck`() {
        writeGreeter()
        write(
            "src/test/kotlin/com/acme/domain/GreeterTest.kt",
            """
            package com.acme.domain

            import kotlin.test.Test
            import kotlin.test.assertEquals

            class GreeterTest {
                @Test
                fun `greets by name`() {
                    assertEquals("Hello, Ada", Greeter("Ada").greet())
                }
            }
            """,
        )

        run("agentGuardrailsInit")
        listOf(
            "AGENTS.md",
            ".githooks/pre-commit",
            ".githooks/pre-push",
            ".github/workflows/agent-guardrails.yml",
            "config/detekt/detekt.yml",
            "src/archTest/kotlin/com/acme/ArchitectureTest.kt",
        ).forEach { path -> assertTrue(File(projectDir, path).isFile, "agentGuardrailsInit did not create $path") }
        assertTrue(File(projectDir, ".githooks/pre-commit").canExecute(), "pre-commit hook is not executable")
        assertTrue(
            !File(projectDir, "CLAUDE.md").exists(),
            "Claude Code reads AGENTS.md itself; a CLAUDE.md would stop it reading nested AGENTS.md files",
        )
        assertTrue(File(projectDir, "AGENTS.md").readText().contains("com.acme"), "AGENTS.md was not rendered")
        assertTrue(
            File(projectDir, ".github/workflows/agent-guardrails.yml").readText().contains("submodules: recursive"),
            "the CI workflow must check out submodules, or repos consuming the plugin via a submodule fail",
        )

        val result = run("agentCheck")
        listOf(":detekt", ":test", ":archTest", ":koverVerify", ":agentsMdCheck").forEach { task ->
            assertEquals(TaskOutcome.SUCCESS, result.task(task)?.outcome, "$task did not run successfully")
        }
    }

    @Test
    fun `in a multi-module build init writes the repo files once, at the root`() {
        write(
            "settings.gradle.kts",
            """
            dependencyResolutionManagement {
                repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
                repositories { mavenCentral() }
            }
            rootProject.name = "sample"
            include("app")
            """,
        )
        write(
            "build.gradle.kts",
            """
            plugins {
                id("io.github.lspahija.agent-guardrails")
            }
            group = "com.acme"
            """,
        )
        write(
            "app/build.gradle.kts",
            """
            plugins {
                id("org.jetbrains.kotlin.jvm")
                id("io.github.lspahija.agent-guardrails")
            }
            group = "com.acme"
            """,
        )

        run("agentGuardrailsInit")

        assertTrue(File(projectDir, "AGENTS.md").isFile, "root AGENTS.md was not created")
        assertTrue(!File(projectDir, "app/AGENTS.md").exists(), "init must not write repo files into modules")
        assertTrue(
            File(projectDir, "app/src/archTest/kotlin/com/acme/ArchitectureTest.kt").isFile,
            "each Kotlin module must get its own architecture test",
        )
        assertTrue(
            !File(projectDir, "src/archTest").exists(),
            "the non-Kotlin root must not get an architecture test it would never run",
        )

        write("config/detekt/detekt.yml", "style:\n  MaxLineLength:\n    maxLineLength: 60")
        write(
            "app/src/main/kotlin/com/acme/Notice.kt",
            """
            package com.acme

            const val NOTICE = "This line is longer than sixty characters on purpose."
            """,
        )
        val output = runAndFail(":app:detekt").output
        assertTrue(
            output.contains("MaxLineLength"),
            "a module must apply the root config/detekt/detekt.yml:\n${output.relevantTail(OUTPUT_TAIL)}",
        )
    }

    @Test
    fun `init never overwrites existing files`() {
        write("AGENTS.md", "# Our own rules")
        run("agentGuardrailsInit")
        assertEquals("# Our own rules", File(projectDir, "AGENTS.md").readText().trim())
    }

    @Test
    fun `detekt rejects common agent mistakes and names each fix`() {
        write(
            "src/main/kotlin/com/acme/domain/ReportHelper.kt",
            """
            package com.acme.domain

            import java.time.Instant

            class ReportHelper {
                @Suppress("MagicNumber")
                fun build(): String {
                    // quick fix until the scheduler is fixed
                    Thread.sleep(100)
                    println("building")
                    return Instant.now().toString()
                }
            }
            """,
        )

        val output = runAndFail("detekt").output
        mapOf(
            "CommentInFunctionBody" to "extract a well-named function",
            "ThreadSleep" to "wait on the real condition",
            "ConsoleOutput" to "use a logger",
            "WallClockAccess" to "inject a java.time.Clock",
            "SuppressionWithoutReason" to "Fix the finding instead",
            "VagueClassName" to "name it after what it does",
        ).forEach { (rule, fix) ->
            assertTrue(output.contains(rule), "detekt output does not mention $rule:\n${output.relevantTail(OUTPUT_TAIL)}")
            assertTrue(output.contains(fix), "detekt output does not name the fix for $rule:\n${output.relevantTail(OUTPUT_TAIL)}")
        }
    }

    @Test
    fun `a suppression with a reason and future expiry is accepted`() {
        write(
            "src/main/kotlin/com/acme/domain/Protocol.kt",
            """
            package com.acme.domain

            // guardrail: frame size is fixed by the vendor protocol spec (expires 2099-01-01)
            @Suppress("MagicNumber")
            fun frameBytes(frames: Int): Int = frames * 512
            """,
        )
        run("detekt")
    }

    @Test
    fun `architecture test rejects domain code that imports an adapter`() {
        writeGreeter()
        writeGreetingStore()
        write(
            "src/main/kotlin/com/acme/domain/Welcome.kt",
            """
            package com.acme.domain

            import com.acme.adapters.GreetingStore

            class Welcome(private val store: GreetingStore) {
                fun welcome(name: String): String = store.save(Greeter(name).greet())
            }
            """,
        )
        run("agentGuardrailsInit")

        val output = runAndFail("archTest").output
        assertTrue(
            output.contains("Domain code must stay framework-free") && output.contains("imports com.acme.adapters"),
            "archTest output does not explain the violation:\n${output.relevantTail(OUTPUT_TAIL)}",
        )
    }

    @Test
    fun `archTest reruns when only a source import changes`() {
        writeGreeter()
        writeGreetingStore()
        run("agentGuardrailsInit")
        assertEquals(TaskOutcome.SUCCESS, run("archTest").task(":archTest")?.outcome)

        write(
            "src/main/kotlin/com/acme/domain/Greeter.kt",
            """
            package com.acme.domain
            import com.acme.adapters.GreetingStore
            class Greeter(private val name: String) {
                fun greet(): String = "Hello, " + name
            }
            """,
        )

        val output = runAndFail("archTest").output
        assertTrue(
            output.contains("imports com.acme.adapters.GreetingStore"),
            "the import replaced a blank line, so the class files are byte-identical; archTest must track sources:\n" +
                output.relevantTail(OUTPUT_TAIL),
        )
    }

    @Test
    fun `archTest keeps Konsist's Kotlin compiler when the build aligns Kotlin versions`() {
        File(projectDir, "build.gradle.kts").appendText(
            """

            configurations.all {
                resolutionStrategy.eachDependency {
                    if (requested.group == "org.jetbrains.kotlin") useVersion("$ALIGNED_KOTLIN")
                }
            }

            tasks.register("konsistCompiler") {
                val versions = configurations.named("archTestRuntimeClasspath").map { classpath ->
                    classpath.incoming.resolutionResult.allComponents
                        .mapNotNull { it.moduleVersion }
                        .filter { it.name == "kotlin-compiler-embeddable" }
                        .map { it.version }
                }
                doLast { println("konsist-compiler=" + versions.get()) }
            }
            """.trimIndent(),
        )

        val line = run("konsistCompiler").output.lineSequence().first { it.startsWith("konsist-compiler=") }
        assertTrue(
            line != "konsist-compiler=[]",
            "Konsist no longer brings kotlin-compiler-embeddable; update this test",
        )
        assertTrue(
            !line.contains(ALIGNED_KOTLIN),
            "archTest must resolve the compiler Konsist asks for, not the aligned version: $line",
        )
    }

    @Test
    fun `agentsMdCheck rejects a missing or bloated AGENTS file`() {
        assertTrue(runAndFail("agentsMdCheck").output.contains("AGENTS.md is missing"))

        write("AGENTS.md", (1..200).joinToString("\n") { "line $it" })
        assertTrue(runAndFail("agentsMdCheck").output.contains("AGENTS.md has 200 lines (max 150)"))
    }

    private fun String.relevantTail(maxChars: Int): String = lineSequence()
        .filterNot { line -> line.trimStart().startsWith("at ") || line.trimStart().startsWith("...") }
        .joinToString("\n")
        .let { filtered -> if (filtered.length > maxChars) filtered.substring(filtered.length - maxChars) else filtered }

    private fun writeGreeter() = write(
        "src/main/kotlin/com/acme/domain/Greeter.kt",
        """
        package com.acme.domain

        class Greeter(private val name: String) {
            fun greet(): String = "Hello, " + name
        }
        """,
    )

    private fun writeGreetingStore() = write(
        "src/main/kotlin/com/acme/adapters/GreetingStore.kt",
        """
        package com.acme.adapters

        class GreetingStore {
            fun save(greeting: String): String = greeting
        }
        """,
    )

    private fun write(path: String, content: String) {
        val file = File(projectDir, path)
        file.parentFile.mkdirs()
        file.writeText(content.trimIndent() + "\n")
    }

    private fun runner(vararg arguments: String): GradleRunner = GradleRunner.create()
        .withProjectDir(projectDir)
        .withPluginClasspath()
        .withArguments(*arguments, "--stacktrace")

    private fun run(vararg arguments: String): BuildResult = runner(*arguments).build()

    private fun runAndFail(vararg arguments: String): BuildResult = runner(*arguments).buildAndFail()

    private companion object {
        const val OUTPUT_TAIL = 6000
        const val ALIGNED_KOTLIN = "1.9.25"
    }
}
