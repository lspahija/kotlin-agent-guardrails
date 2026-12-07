package io.github.lspahija.guardrails.tasks

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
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

    /** Directories of the Kotlin modules; each gets its own architecture test. Empty means the root. */
    @get:Internal
    abstract val kotlinModuleDirs: ConfigurableFileCollection

    @get:Input
    abstract val basePackage: Property<String>

    @get:Input
    abstract val minLineCoverage: Property<Int>

    @get:Input
    abstract val maxAgentsMdLines: Property<Int>

    @TaskAction
    fun bootstrap() {
        val root = targetDir.get().asFile
        val packagePath = basePackage.get().replace('.', '/')
        val templates = linkedMapOf(
            "AGENTS.md" to "AGENTS.md",
            "pre-commit" to ".githooks/pre-commit",
            "pre-push" to ".githooks/pre-push",
            "agent-guardrails.yml" to ".github/workflows/agent-guardrails.yml",
            "detekt-overrides.yml" to "config/detekt/detekt.yml",
        )
        templates.forEach { (template, relativePath) -> writeIfAbsent(root.resolve(relativePath), render(template)) }
        val architectureTest = render("ArchitectureTest.kt")
        kotlinModuleDirs.files.ifEmpty { setOf(root) }.forEach { moduleDir ->
            writeIfAbsent(moduleDir.resolve("src/archTest/kotlin/$packagePath/ArchitectureTest.kt"), architectureTest)
        }
        root.resolve(".githooks").listFiles()?.forEach { it.setExecutable(true) }
        enableGitHooks(root)
    }

    private fun render(template: String): String {
        val text = AgentGuardrailsInit::class.java.getResourceAsStream("/agent-guardrails/templates/$template")
            ?.bufferedReader()?.use { it.readText() }
            ?: throw GradleException("agent-guardrails: template '$template' is missing from the plugin jar.")
        return text
            .replace("{{basePackage}}", basePackage.get())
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
}
