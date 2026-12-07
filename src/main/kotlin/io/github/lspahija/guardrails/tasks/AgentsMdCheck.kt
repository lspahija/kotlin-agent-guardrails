package io.github.lspahija.guardrails.tasks

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

/**
 * Keeps AGENTS.md present and short. Agents read it on every task, so it should be a map of commands
 * and rules, not a manual. Rules that matter belong in checks, which this file only points to.
 */
@DisableCachingByDefault(because = "Counts the lines of one file and produces no output.")
abstract class AgentsMdCheck : DefaultTask() {
    @get:Internal
    abstract val agentsMd: RegularFileProperty

    @get:Input
    abstract val maxLines: Property<Int>

    @TaskAction
    fun check() {
        val file = agentsMd.get().asFile
        if (!file.isFile) {
            throw GradleException(
                "AGENTS.md is missing at ${file.path}. Fix: run `./gradlew agentGuardrailsInit` to create it.",
            )
        }
        val lines = file.readLines().size
        val limit = maxLines.get()
        if (lines > limit) {
            throw GradleException(
                "AGENTS.md has $lines lines (max $limit). Agents read it on every task. Fix: keep commands and " +
                    "the rule table, move detail into docs/ and link to it, and replace prose rules with checks.",
            )
        }
    }
}
