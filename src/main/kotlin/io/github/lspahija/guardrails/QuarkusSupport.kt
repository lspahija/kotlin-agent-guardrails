package io.github.lspahija.guardrails

import kotlinx.kover.gradle.plugin.dsl.KoverProjectExtension
import org.gradle.api.Action
import org.gradle.api.Project
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.testing.Test
import org.gradle.jvm.toolchain.JavaToolchainService
import org.gradle.process.JavaForkOptions

/**
 * Adjustments for projects that apply the Quarkus Gradle plugin, so the guardrails work there without
 * per-repo workarounds.
 */
internal object QuarkusSupport {
    private const val ARCH_TEST = "archTest"
    private const val TEST_HEAP = "2g"
    private const val LOG_MANAGER_PROPERTY = "java.util.logging.manager"

    /** Quarkus test tasks that run the packaged app; each depends on quarkusBuild. */
    private val PACKAGED_APP_TESTS = listOf("testNative", "quarkusIntTest")

    /** Configures tasks lazily, so tasks Quarkus registers but the build never runs (testNative) stay unrealized. */
    fun configure(project: Project) {
        forkQuarkusOnToolchain(project)
        keepPackagedAppTestsOutOfCoverage(project)
        project.afterEvaluate {
            project.tasks.withType(Test::class.java).configureEach {
                if (maxHeapSize == null) maxHeapSize = TEST_HEAP
                if (name == ARCH_TEST) systemProperties.remove(LOG_MANAGER_PROPERTY)
            }
        }
    }

    /**
     * Kover's reports depend on every instrumented test task, so koverVerify, and with it agentCheck, would
     * package the app (quarkusBuild) for testNative and quarkusIntTest. Those test a separate process that Kover
     * cannot measure anyway.
     */
    private fun keepPackagedAppTestsOutOfCoverage(project: Project) {
        project.pluginManager.withPlugin("org.jetbrains.kotlinx.kover") {
            project.extensions.configure(KoverProjectExtension::class.java) {
                currentProject {
                    instrumentation {
                        disabledForTestTasks.addAll(PACKAGED_APP_TESTS)
                    }
                }
            }
        }
    }

    /**
     * Quarkus forks its build and code generation workers on the JVM Gradle runs on. detekt 1.23 keeps
     * Gradle on JDK 24 or older, so a project building for JDK 25 with a toolchain would fail in
     * quarkusBuild with UnsupportedClassVersionError. Run those workers on the project's toolchain instead.
     * The action is added when Quarkus is applied, so fork options the build script sets later still win.
     */
    private fun forkQuarkusOnToolchain(project: Project) {
        val java = project.extensions.getByType(JavaPluginExtension::class.java)
        val launcher = project.extensions.getByType(JavaToolchainService::class.java).launcherFor(java.toolchain)
        val toolchainJava = java.toolchain.languageVersion.flatMap {
            launcher.map { it.executablePath.asFile.absolutePath }
        }
        val onToolchain = ForkOnToolchain(toolchainJava)
        val quarkus = project.extensions.findByName("quarkus") ?: return
        listOf("buildForkOptions", "codeGenForkOptions").forEach { name ->
            runCatching { quarkus.javaClass.getMethod(name, Action::class.java) }
                .onSuccess { method -> method.invoke(quarkus, onToolchain) }
                .onFailure { project.logger.info("agent-guardrails: this Quarkus version has no $name") }
        }
    }

    /**
     * Holds only a provider, not the project or its extensions: Quarkus keeps these actions on its tasks, so the
     * configuration cache must be able to store them.
     */
    private class ForkOnToolchain(private val toolchainJava: Provider<String>) : Action<JavaForkOptions> {
        override fun execute(options: JavaForkOptions) {
            toolchainJava.orNull?.let { path -> options.executable(path) }
        }
    }
}
