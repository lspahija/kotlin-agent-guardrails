package io.github.lspahija.guardrails.tasks

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.options.Option
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault
import java.io.File
import javax.inject.Inject

/**
 * Bootstraps the agent-facing files of a repository. Existing files are never overwritten,
 * so it is safe to re-run after a plugin upgrade to pick up only the files you do not have yet.
 */
@DisableCachingByDefault(because = "Writes into the source tree and never overwrites existing files.")
abstract class AgentGuardrailsInit @Inject constructor(
    private val execOperations: ExecOperations,
) : DefaultTask() {
    @get:Internal
    abstract val targetDir: DirectoryProperty

    /**
     * Each Kotlin module that applies the plugin, by absolute directory, to its basePackage. Each gets its own
     * architecture test. Empty means the root, with [basePackage].
     */
    @get:Input
    abstract val architectureTestPackages: MapProperty<String, String>

    /** JDKs the generated CI workflow installs; the last one is the JDK Gradle runs on. */
    @get:Input
    abstract val javaVersions: ListProperty<Int>

    @get:Input
    abstract val basePackage: Property<String>

    @get:Input
    abstract val minLineCoverage: Property<Int>

    @get:Input
    abstract val maxAgentsMdLines: Property<Int>

    /** Opt-in, because the cleanup agent needs an API key and opens pull requests. */
    @get:Input
    @get:Option(option = "cleanup", description = "Also writes a weekly workflow where an agent removes unneeded code.")
    abstract val cleanup: Property<Boolean>

    @TaskAction
    fun bootstrap() {
        val root = targetDir.get().asFile
        val templates = linkedMapOf(
            "AGENTS.md" to "AGENTS.md",
            "pre-commit" to ".githooks/pre-commit",
            "pre-push" to ".githooks/pre-push",
            "agent-guardrails.yml" to ".github/workflows/agent-guardrails.yml",
            "detekt-overrides.yml" to "config/detekt/detekt.yml",
        )
        if (cleanup.get()) templates += CLEANUP_TEMPLATES
        templates.forEach { (template, relativePath) ->
            writeIfAbsent(root.resolve(relativePath), render(template, basePackage.get()))
        }
        architectureTestPackages.get().ifEmpty { mapOf(root.absolutePath to basePackage.get()) }
            .forEach { (moduleDir, modulePackage) ->
                val path = "src/archTest/kotlin/${modulePackage.replace('.', '/')}/ArchitectureTest.kt"
                writeIfAbsent(File(moduleDir).resolve(path), render("ArchitectureTest.kt", modulePackage))
            }
        root.resolve(".githooks").listFiles()?.forEach { it.setExecutable(true) }
        enableGitHooks(root)
    }

    private fun render(template: String, packageName: String): String {
        val text = AgentGuardrailsInit::class.java.getResourceAsStream("/agent-guardrails/templates/$template")
            ?.bufferedReader()?.use { it.readText() }
            ?: throw GradleException("agent-guardrails: template '$template' is missing from the plugin jar.")
        val jdks = javaVersions.get()
        val javaInstallations = if (jdks.size > 1) {
            " -Porg.gradle.java.installations.fromEnv=" + jdks.joinToString(",") { "JAVA_HOME_${it}_X64" }
        } else {
            ""
        }
        return text
            .replace("{{basePackage}}", packageName)
            .replace("{{javaVersions}}", jdks.joinToString("\n") { "            $it" })
            .replace("{{javaInstallations}}", javaInstallations)
            .replace("{{minLineCoverage}}", minLineCoverage.get().toString())
            .replace("{{maxAgentsMdLines}}", maxAgentsMdLines.get().toString())
    }

    private fun writeIfAbsent(file: File, content: String) {
        if (file.exists()) {
            logger.lifecycle("agent-guardrails: kept existing ${file.relativeTo(targetDir.get().asFile)}")
            return
        }
        file.parentFile.mkdirs()
        file.writeText(content)
        logger.lifecycle("agent-guardrails: created ${file.relativeTo(targetDir.get().asFile)}")
    }

    private fun enableGitHooks(root: File) {
        if (!root.resolve(".git").exists()) {
            logger.lifecycle("agent-guardrails: not a git repository yet; run `git config core.hooksPath .githooks` later.")
            return
        }
        val result = runCatching {
            execOperations.exec {
                commandLine("git", "config", "core.hooksPath", ".githooks")
                workingDir = root
                isIgnoreExitValue = true
            }
        }
        if (result.getOrNull()?.exitValue == 0) {
            logger.lifecycle("agent-guardrails: enabled git hooks (core.hooksPath=.githooks)")
        } else {
            logger.warn("agent-guardrails: could not set core.hooksPath; run `git config core.hooksPath .githooks`.")
        }
    }

    private companion object {
        val CLEANUP_TEMPLATES = mapOf(
            "agent-cleanup.yml" to ".github/workflows/agent-cleanup.yml",
            "agent-cleanup-prompt.md" to ".github/agent-cleanup/prompt.md",
            "agent-cleanup-check-diff.sh" to ".github/agent-cleanup/check-diff.sh",
        )
    }
}
