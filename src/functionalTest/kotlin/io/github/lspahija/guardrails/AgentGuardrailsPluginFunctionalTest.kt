package io.github.lspahija.guardrails

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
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
                testRuntimeOnly("org.junit.platform:junit-platform-launcher")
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
        writeGreeterTest()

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
    fun `a Quarkus app passes agentCheck, with coverage from QuarkusTest and every source set linted`() {
        writeQuarkusApp()
        run("agentGuardrailsInit")

        val result = run("agentCheck")
        listOf(":detekt", ":test", ":archTest", ":koverVerify").forEach { task ->
            assertEquals(TaskOutcome.SUCCESS, result.task(task)?.outcome, "$task did not run successfully")
        }

        write(
            "src/integrationTest/kotlin/com/acme/PricingIT.kt",
            """
            package com.acme

            fun waitForStartup() = Thread.sleep(1)
            """,
        )
        val detekt = runAndFail("detekt").output
        assertTrue(
            detekt.contains("ThreadSleep") && detekt.contains("PricingIT.kt"),
            "detekt must check Quarkus's integrationTest sources:\n${detekt.relevantTail(OUTPUT_TAIL)}",
        )
    }

    @Test
    fun `architecture test rejects domain code that uses Quarkus`() {
        writeQuarkusApp()
        write(
            "src/main/kotlin/com/acme/domain/Discount.kt",
            """
            package com.acme.domain

            import jakarta.enterprise.context.ApplicationScoped

            @ApplicationScoped
            class Discount {
                fun apply(cents: Int): Int = cents
            }
            """,
        )
        run("agentGuardrailsInit")

        val output = runAndFail("archTest").output
        assertTrue(
            output.contains("imports jakarta.enterprise.context.ApplicationScoped"),
            "archTest must treat Quarkus (CDI) as a framework:\n${output.relevantTail(OUTPUT_TAIL)}",
        )
    }

    @Test
    fun `a project building for JDK 25 with a toolchain passes agentCheck while Gradle runs on an older JDK`() {
        val jdk25 = System.getenv(JDK_25_ENV)
        assumeTrue(jdk25 != null && Runtime.version().feature() < JDK_25, "needs $JDK_25_ENV and Gradle on JDK < 25")
        assumeTrue(kotlinTargetsJdk25, "Kotlin $kotlinVersion cannot compile for JVM 25 (needs 2.3+)")
        File(projectDir, "build.gradle.kts").appendText("\nkotlin {\n    jvmToolchain(25)\n}\n")
        writeGreeter()
        writeGreeterTest()
        run("agentGuardrailsInit")

        val result = run("agentCheck", "-Porg.gradle.java.installations.fromEnv=$JDK_25_ENV")
        listOf(":detekt", ":test", ":archTest", ":koverVerify").forEach { task ->
            assertEquals(TaskOutcome.SUCCESS, result.task(task)?.outcome, "$task did not run successfully")
        }
    }

    @Test
    fun `detekt names the fix when Gradle runs on JDK 25`() {
        assumeTrue(Runtime.version().feature() >= JDK_25, "only meaningful when Gradle runs on JDK 25+")
        writeGreeter()

        val output = runAndFail("detekt").output
        assertTrue(
            output.contains("updateDaemonJvm --jvm-version=21"),
            "detekt on JDK 25 must fail with the fix, not a bare version string:\n${output.relevantTail(OUTPUT_TAIL)}",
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

    private fun writeQuarkusApp() {
        write(
            "build.gradle.kts",
            """
            plugins {
                id("org.jetbrains.kotlin.jvm")
                id("io.quarkus") version "$quarkusVersion"
                id("io.github.lspahija.agent-guardrails")
            }

            group = "com.acme"

            agentGuardrails {
                minLineCoverage.set(80)
            }

            dependencies {
                implementation(enforcedPlatform("io.quarkus.platform:quarkus-bom:$quarkusVersion"))
                implementation("io.quarkus:quarkus-arc")
                testImplementation("io.quarkus:$quarkusJunit")
                testRuntimeOnly("org.junit.platform:junit-platform-launcher")
            }

            tasks.test {
                useJUnitPlatform()
                systemProperty("java.util.logging.manager", "org.jboss.logmanager.LogManager")
            }
            """,
        )
        write(
            "src/main/kotlin/com/acme/domain/Money.kt",
            """
            package com.acme.domain

            private const val TAX_DIVISOR = 10

            fun withTax(cents: Int): Int = cents + cents / TAX_DIVISOR
            """,
        )
        write(
            "src/main/kotlin/com/acme/application/Pricing.kt",
            """
            package com.acme.application

            import com.acme.domain.withTax
            import jakarta.inject.Singleton

            @Singleton
            class Pricing {
                fun quote(cents: Int): Int = withTax(cents)
            }
            """,
        )
        write(
            "src/test/kotlin/com/acme/application/PricingTest.kt",
            """
            package com.acme.application

            import io.quarkus.test.junit.QuarkusTest
            import jakarta.inject.Inject
            import org.junit.jupiter.api.Assertions.assertEquals
            import org.junit.jupiter.api.Test

            @QuarkusTest
            class PricingTest {
                @Inject
                lateinit var pricing: Pricing

                @Test
                fun `quotes include tax`() {
                    assertEquals(110, pricing.quote(100))
                }
            }
            """,
        )
    }

    private fun writeGreeterTest() = write(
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
        .apply { testGradleVersion?.let { version -> withGradleVersion(version) } }

    private fun run(vararg arguments: String): BuildResult = runner(*arguments).build()

    private fun runAndFail(vararg arguments: String): BuildResult = runner(*arguments).buildAndFail()

    private companion object {
        val testGradleVersion: String? = System.getProperty("guardrails.testGradleVersion")?.ifBlank { null }
        val quarkusVersion: String = System.getProperty("guardrails.testQuarkusVersion")

        /** Quarkus 3.31 renamed quarkus-junit5 to quarkus-junit when it moved to JUnit 6. */
        val quarkusJunit: String = quarkusVersion.split(".").let { (major, minor) ->
            if (major.toInt() == 3 && minor.toInt() < 31) "quarkus-junit5" else "quarkus-junit"
        }
        const val OUTPUT_TAIL = 6000
        const val JDK_25 = 25
        val kotlinVersion: String = System.getProperty("guardrails.testKotlinVersion")
        val kotlinTargetsJdk25: Boolean = kotlinVersion.split(".").let { (major, minor) ->
            KotlinVersion(major.toInt(), minor.toInt()) >= KotlinVersion(2, 3)
        }
        const val JDK_25_ENV = "JAVA_HOME_25_X64"
        const val ALIGNED_KOTLIN = "1.9.25"
    }
}
