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
    fun `init bootstraps a project that passes check`() {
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
        val workflow = File(projectDir, ".github/workflows/agent-guardrails.yml").readText()
        assertTrue(
            workflow.contains("submodules: recursive"),
            "the CI workflow must check out submodules, or repos consuming the plugin via a submodule fail",
        )
        assertTrue(
            workflow.contains("java-version: |\n            17\n") && !workflow.contains("-Porg.gradle.java.installations"),
            "without toolchains, CI needs only the default JDK:\n$workflow",
        )

        val result = run("check")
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
            include("app", "billing", "rules")
            """,
        )
        write(
            "build.gradle.kts",
            """
            plugins {
                id("org.jetbrains.kotlin.jvm") apply false
                id("io.github.lspahija.agent-guardrails")
            }
            group = "com.acme"
            agentGuardrails {
                basePackage.set("com.acme.shop")
            }
            """,
        )
        write(
            "billing/build.gradle.kts",
            """
            plugins {
                id("org.jetbrains.kotlin.jvm")
                id("io.github.lspahija.agent-guardrails")
            }
            agentGuardrails {
                basePackage.set("com.acme.billing")
            }
            """,
        )
        write(
            "rules/build.gradle.kts",
            """
            plugins {
                id("org.jetbrains.kotlin.jvm")
            }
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
            File(projectDir, "app/src/archTest/kotlin/com/acme/shop/ArchitectureTest.kt").isFile,
            "each Kotlin module must get its own architecture test, in the basePackage set once at the root",
        )
        assertTrue(
            File(projectDir, "billing/src/archTest/kotlin/com/acme/billing/ArchitectureTest.kt")
                .readText().contains("BASE_PACKAGE = \"com.acme.billing\""),
            "a module that sets its own basePackage must get an architecture test for that package",
        )
        assertTrue(
            !File(projectDir, "rules/src/archTest").exists(),
            "a Kotlin module without the plugin (build logic such as repo-rules) must not get an architecture test",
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
    fun `init writes the weekly cleanup only when asked`() {
        run("agentGuardrailsInit")
        assertTrue(!File(projectDir, CLEANUP_WORKFLOW).exists(), "the cleanup needs an API key, so it is opt-in")

        run("agentGuardrailsInit", "--cleanup")

        listOf(CLEANUP_WORKFLOW, ".github/agent-cleanup/prompt.md", CLEANUP_CHECK)
            .forEach { path -> assertTrue(File(projectDir, path).isFile, "--cleanup did not create $path") }
        val workflow = File(projectDir, CLEANUP_WORKFLOW).readText()
        assertTrue(
            workflow.contains("java-version: |\n            17\n") && !workflow.contains("{{java"),
            "the cleanup workflow must install the JDKs the build needs:\n$workflow",
        )
    }

    @Test
    fun `the cleanup check accepts removed code and rejects everything else`() {
        writeGreeter()
        writeGreetingStore()
        run("agentGuardrailsInit", "--cleanup")
        write(
            "repo-rules/src/main/resources/META-INF/services/dev.detekt.api.RuleSetProvider",
            "com.acme.rules.Provider",
        )
        write("repo-rules/src/main/kotlin/com/acme/rules/Provider.kt", "package com.acme.rules\n\nclass Provider")
        write(".gitignore", ".gradle/\nbuild/")
        git("init", "--quiet")
        git("add", "--all")
        git("commit", "--quiet", "--message", "Start")

        val store = "src/main/kotlin/com/acme/adapters/GreetingStore.kt"
        val greeter = "src/main/kotlin/com/acme/domain/Greeter.kt"

        val accepted = cleanupCheckAfter {
            File(projectDir, store).delete()
            write("agent-cleanup-summary.md", "Removed GreetingStore: nothing uses it.")
        }
        assertTrue(accepted.contains("Production code: 5 lines removed, 0 added."), accepted)

        val rejected = mapOf(
            "must remove more than it adds" to { File(projectDir, greeter).appendText("\nclass Extra\n") },
            "config/detekt/detekt.yml is not a source file" to {
                File(projectDir, store).delete()
                write("config/detekt/detekt.yml", "style:\n  MagicNumber:\n    active: false")
            },
            "ArchitectureTest.kt is a guardrail" to {
                File(projectDir, store).delete()
                File(projectDir, "src/archTest/kotlin/com/acme/ArchitectureTest.kt").delete()
            },
            "Provider.kt is a guardrail" to {
                File(projectDir, "repo-rules/src/main/kotlin/com/acme/rules/Provider.kt").delete()
            },
            "changed lines (max 400)" to {
                File(projectDir, store).delete()
                write("src/test/kotlin/com/acme/ManyTest.kt", (1..400).joinToString("\n") { "// $it" })
            },
        )
        rejected.forEach { (message, change) ->
            val output = cleanupCheckAfter { change() }
            assertTrue(output.contains(message) && !output.contains("Production code:"), "expected '$message':\n$output")
        }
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
    fun `a Quarkus app passes check, with coverage from QuarkusTest and every source set linted`() {
        writeQuarkusApp()
        run("agentGuardrailsInit")

        val result = run("check")
        listOf(":detekt", ":test", ":archTest", ":koverVerify").forEach { task ->
            assertEquals(TaskOutcome.SUCCESS, result.task(task)?.outcome, "$task did not run successfully")
        }
        assertTrue(
            result.task(":quarkusBuild") == null,
            "check must not package the app: coverage needs only the JVM tests, not testNative or quarkusIntTest",
        )
        assertTrue(
            !result.output.contains("ClassNotFoundException: org.jboss.logmanager.LogManager"),
            "archTest must not inherit Quarkus's JBoss log manager, which is not on its classpath:\n" +
                result.output.relevantTail(OUTPUT_TAIL),
        )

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
    fun `a project building for JDK 25 with a toolchain passes check while Gradle runs on an older JDK`() {
        val jdk25 = System.getenv(JDK_25_ENV)
        assumeTrue(jdk25 != null && Runtime.version().feature() < JDK_25, "needs $JDK_25_ENV and Gradle on JDK < 25")
        assumeTrue(kotlinTargetsJdk25, "Kotlin $kotlinVersion cannot compile for JVM 25 (needs 2.3+)")
        File(projectDir, "build.gradle.kts").appendText("\nkotlin {\n    jvmToolchain(25)\n}\n")
        writeGreeter()
        writeGreeterTest()
        run("agentGuardrailsInit")

        val result = run("check", "detektBaseline", "-Porg.gradle.java.installations.fromEnv=$JDK_25_ENV")
        listOf(":detekt", ":test", ":archTest", ":koverVerify", ":detektBaseline").forEach { task ->
            assertEquals(TaskOutcome.SUCCESS, result.task(task)?.outcome, "$task did not run successfully")
        }
    }

    @Test
    fun `detekt runs while Gradle runs on JDK 25`() {
        assumeTrue(Runtime.version().feature() >= JDK_25, "only meaningful when Gradle runs on JDK 25+")
        writeGreeter()
        writeGreeterTest()
        run("agentGuardrailsInit")

        val result = run("check", "detektBaseline", "guardrailsFormat")
        listOf(":detekt", ":detektBaseline", ":guardrailsFormat").forEach { task ->
            assertEquals(TaskOutcome.SUCCESS, result.task(task)?.outcome, "$task did not run successfully")
        }
    }

    @Test
    fun `init's CI workflow installs every JDK the build needs`() {
        File(projectDir, "build.gradle.kts").appendText("\nkotlin {\n    jvmToolchain(25)\n}\n")

        run("agentGuardrailsInit")

        val workflow = File(projectDir, ".github/workflows/agent-guardrails.yml").readText()
        assertTrue(
            workflow.contains("java-version: |\n            25\n            21\n") &&
                workflow.contains("check -Porg.gradle.java.installations.fromEnv=JAVA_HOME_25_X64,JAVA_HOME_21_X64"),
            "CI must install the JDK 25 toolchain and run Gradle on JDK 21, and tell Gradle where 25 is:\n$workflow",
        )
    }

    @Test
    fun `coverage counts unit tests, not architecture tests`() {
        write(
            "src/main/kotlin/com/acme/domain/Greeter.kt",
            """
            package com.acme.domain

            class Greeter(private val name: String) {
                fun greet(): String = "Hello, " + name

                fun farewell(): String = "Goodbye, " + name
            }
            """,
        )
        writeGreeterTest()
        write(
            "src/archTest/kotlin/com/acme/FarewellTest.kt",
            """
            package com.acme

            import com.acme.domain.Greeter
            import org.junit.jupiter.api.Test

            class FarewellTest {
                @Test
                fun `says goodbye`() {
                    check(Greeter("Ada").farewell().isNotEmpty())
                }
            }
            """,
        )
        File(projectDir, "build.gradle.kts").appendText(
            """

            agentGuardrails {
                minLineCoverage.set(90)
            }

            dependencies {
                "archTestImplementation"(sourceSets.main.get().output)
            }
            """.trimIndent(),
        )

        val output = runAndFail("archTest", "koverVerify").output
        assertTrue(
            output.contains("expected minimum is"),
            "only an archTest runs farewell(), so it must count as uncovered:\n" + output.relevantTail(OUTPUT_TAIL),
        )
    }

    @Test
    fun `detektBaseline and detekt can run in one invocation`() {
        write(
            "src/main/kotlin/com/acme/Noisy.kt",
            """
            package com.acme

            fun noisy() = println("hi")
            """,
        )
        run("detektBaseline")
        write(
            "src/main/kotlin/com/acme/Noisier.kt",
            """
            package com.acme

            fun noisier() = println("hello")
            """,
        )

        val result = run("detekt", "detektBaseline")
        listOf(":detektBaseline", ":detekt").forEach { task ->
            assertEquals(TaskOutcome.SUCCESS, result.task(task)?.outcome, "$task did not run successfully")
        }
    }

    @Test
    fun `detekt runs the rules that need type resolution`() {
        write(
            "src/main/kotlin/com/acme/Quote.kt",
            """
            package com.acme

            import java.util.UUID

            fun quote(base: Int, tax: Int, discount: Int, shipping: Int, handling: Int, insurance: Int): Int =
                base + tax + discount + shipping + handling + insurance
            """,
        )

        val output = runAndFail("detekt").output
        listOf("LongParameterList", "UnusedImport").forEach { rule ->
            assertTrue(
                output.contains("[$rule]"),
                "detekt must run $rule, which needs the Analysis API:\n${output.relevantTail(OUTPUT_TAIL)}",
            )
        }
    }

    @Test
    fun `detekt still resolves types in a class that extends an all-open class`() {
        write(
            "build.gradle.kts",
            """
            plugins {
                id("org.jetbrains.kotlin.jvm")
                id("org.jetbrains.kotlin.plugin.allopen")
                id("io.github.lspahija.agent-guardrails")
            }

            group = "com.acme"

            allOpen {
                annotation("com.acme.Opened")
            }
            """,
        )
        write(
            "src/main/kotlin/com/acme/Animal.kt",
            """
            package com.acme

            annotation class Opened

            @Opened
            class Animal {
                val name: String = "animal"
            }

            class Dog : Animal() {
                fun nameLength(): Int? = name?.length
            }
            """,
        )

        val output = runAndFail("detekt").output
        assertTrue(
            output.contains("compiler errors found during analysis"),
            "detekt no longer misreads all-open classes; update README's known limitations:\n${output.relevantTail(OUTPUT_TAIL)}",
        )
        assertTrue(
            output.contains("[UnnecessarySafeCall]"),
            "detekt must resolve members a class inherits from an all-open class:\n${output.relevantTail(OUTPUT_TAIL)}",
        )
    }

    @Test
    fun `detekt reports a long line once`() {
        write(
            "src/main/kotlin/com/acme/Notice.kt",
            """
            package com.acme

            const val NOTICE = "${"x".repeat(LONG_LINE)}"
            """,
        )

        val output = runAndFail("detekt").output
        assertTrue(output.contains("MaxLineLength"), "no long-line finding:\n${output.relevantTail(OUTPUT_TAIL)}")
        assertTrue(
            !output.contains("MaximumLineLength"),
            "ktlint:MaximumLineLength duplicates style:MaxLineLength:\n${output.relevantTail(OUTPUT_TAIL)}",
        )
    }

    @Test
    fun `a Quarkus app building for JDK 25 builds and passes check while Gradle runs on an older JDK`() {
        val jdk25 = System.getenv(JDK_25_ENV)
        assumeTrue(jdk25 != null && Runtime.version().feature() < JDK_25, "needs $JDK_25_ENV and Gradle on JDK < 25")
        assumeTrue(kotlinTargetsJdk25, "Kotlin $kotlinVersion cannot compile for JVM 25 (needs 2.3+)")
        writeQuarkusApp()
        File(projectDir, "build.gradle.kts").appendText("\nkotlin {\n    jvmToolchain(25)\n}\n")
        write(
            "src/main/kotlin/com/acme/application/PricingConfig.kt",
            """
            package com.acme.application

            import io.smallrye.config.ConfigMapping

            /** Quarkus loads config mappings while it builds, so the build workers must run on JDK 25. */
            @ConfigMapping(prefix = "pricing")
            interface PricingConfig {
                fun currency(): String
            }
            """,
        )
        write("src/main/resources/application.properties", "pricing.currency=EUR")
        run("agentGuardrailsInit")

        val result = run("check", "quarkusBuild", "-Porg.gradle.java.installations.fromEnv=$JDK_25_ENV")
        listOf(":detekt", ":test", ":archTest", ":koverVerify", ":quarkusBuild").forEach { task ->
            assertEquals(TaskOutcome.SUCCESS, result.task(task)?.outcome, "$task did not run successfully")
        }
    }

    @Test
    fun `every guardrail task works with the configuration cache`() {
        writeGreeter()
        writeGreeterTest()

        run("agentGuardrailsInit", CONFIGURATION_CACHE)
        run("check", CONFIGURATION_CACHE)
        val reused = run("check", CONFIGURATION_CACHE)
        assertTrue(
            reused.output.contains("Configuration cache entry reused"),
            "a second check must reuse the configuration cache:\n${reused.output.relevantTail(OUTPUT_TAIL)}",
        )
        assertEquals(
            TaskOutcome.UP_TO_DATE,
            reused.task(":extractAgentGuardrails")?.outcome,
            "the bundled resources only need extracting again after a plugin upgrade",
        )
        run("guardrailsFormat", "detektBaseline", CONFIGURATION_CACHE)
    }

    @Test
    fun `the plugin adds no configuration cache problems to a Quarkus app`() {
        writeQuarkusApp()
        val buildFile = File(projectDir, "build.gradle.kts")
        val withPlugin = buildFile.readText()
        buildFile.writeText(
            withPlugin.replace("    id(\"io.github.lspahija.agent-guardrails\")\n", "")
                .replace(Regex("agentGuardrails \\{[^}]*}"), ""),
        )
        val alone = runner("check", CONFIGURATION_CACHE, PROBLEMS_WARN).run()
        assumeTrue(
            alone.task(":test")?.outcome == TaskOutcome.SUCCESS,
            "Quarkus $quarkusVersion itself fails under the configuration cache",
        )
        val quarkusAlone = alone.output

        buildFile.writeText(withPlugin)
        run("agentGuardrailsInit")
        val withGuardrails = run("check", CONFIGURATION_CACHE, PROBLEMS_WARN).output

        val newKinds = cacheProblemKinds(withGuardrails) - cacheProblemKinds(quarkusAlone)
        assertTrue(
            newKinds.isEmpty(),
            "agent-guardrails added kinds of configuration cache problem Quarkus does not already have:\n" +
                CACHE_PROBLEM.findAll(withGuardrails).map { it.value }.distinct().joinToString("\n") +
                "\n--- Quarkus alone:\n" + quarkusAlone.relevantTail(OUTPUT_TAIL),
        )
    }

    @Test
    fun `guardrailsFormat leaves code detekt accepts, trailing commas included`() {
        val messy =
            """
            package com.acme

            object ProbeTimeout {
                const val DEFAULT_SECONDS = 5
                const val MIN_SECONDS = 1
                const val MAX_SECONDS = 120

                fun seconds(configured: Int): Int = if (configured <= 0) DEFAULT_SECONDS else configured.coerceIn(MIN_SECONDS, MAX_SECONDS)
            }
            """
        write(
            "config/detekt/detekt.yml",
            """
            ktlint:
              TrailingCommaOnCallSite:
                active: true
              TrailingCommaOnDeclarationSite:
                active: true
            """,
        )
        write("src/main/kotlin/com/acme/ProbeTimeout.kt", messy)
        run("guardrailsFormat")
        val output = runner("detekt").run().output
        assertTrue(
            !output.contains("BUILD FAILED"),
            "guardrailsFormat must leave nothing for detekt to report:\n${output.relevantTail(OUTPUT_TAIL)}",
        )
    }

    @Test
    fun `guardrailsFormat fixes formatting without printing detekt's other findings`() {
        write(
            "src/main/kotlin/com/acme/Pricing.kt",
            """
            package com.acme

            class Pricing {
                fun discounted(price: Int): Int = price*90/100
            }
            """,
        )
        val output = run("guardrailsFormat").output
        assertTrue(
            File(projectDir, "src/main/kotlin/com/acme/Pricing.kt").readText().contains("price * 90 / 100"),
            "guardrailsFormat did not fix the operator spacing:\n${output.relevantTail(OUTPUT_TAIL)}",
        )
        assertTrue(
            !output.contains("MagicNumber"),
            "guardrailsFormat must print formatting findings only, not detekt's other rules:\n${output.relevantTail(OUTPUT_TAIL)}",
        )
    }

    @Test
    fun `a coverage floor of 0 turns coverage verification off`() {
        writeGreeter()
        File(projectDir, "build.gradle.kts").appendText("\nagentGuardrails {\n    minLineCoverage.set(0)\n}\n")
        run("agentGuardrailsInit")

        val result = run("check")
        assertEquals(TaskOutcome.SUCCESS, result.task(":koverVerify")?.outcome, "koverVerify must pass with no tests")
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

    /** What each configuration cache problem says, without the task it is attached to. */
    private fun cacheProblemKinds(output: String): Set<String> =
        CACHE_PROBLEM.findAll(output).map { it.groupValues[1].trim() }.toSet()

    private fun write(path: String, content: String) {
        val file = File(projectDir, path)
        file.parentFile.mkdirs()
        file.writeText(content.trimIndent() + "\n")
    }

    /** Runs the cleanup check on the working tree after [change], then restores the last commit. */
    private fun cleanupCheckAfter(change: () -> Unit): String {
        change()
        return execute("sh", CLEANUP_CHECK).also {
            git("reset", "--quiet", "--hard")
            git("clean", "--quiet", "--force", "-d")
        }
    }

    private fun git(vararg arguments: String) {
        execute("git", "-c", "user.name=Test", "-c", "user.email=test@example.com", *arguments)
    }

    private fun execute(vararg command: String): String {
        val process = ProcessBuilder(*command).directory(projectDir).redirectErrorStream(true).start()
        return process.inputStream.bufferedReader().readText().also { process.waitFor() }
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
        const val CLEANUP_WORKFLOW = ".github/workflows/agent-cleanup.yml"
        const val CLEANUP_CHECK = ".github/agent-cleanup/check-diff.sh"
        const val JDK_25_ENV = "JAVA_HOME_25_X64"
        const val ALIGNED_KOTLIN = "1.9.25"
        const val LONG_LINE = 130
        const val CONFIGURATION_CACHE = "--configuration-cache"
        const val PROBLEMS_WARN = "--configuration-cache-problems=warn"
        val CACHE_PROBLEM = Regex("""- Task `[^`]+` of type `[^`]+`: (.+)""")
    }
}
