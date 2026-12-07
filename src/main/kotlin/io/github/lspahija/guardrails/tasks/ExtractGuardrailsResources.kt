package io.github.lspahija.guardrails.tasks

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File

/**
 * Copies the bundled detekt rules jar and default config out of the plugin jar so detekt can use them.
 * Always runs (it is a cheap copy) so a plugin upgrade is picked up without a clean build.
 */
@DisableCachingByDefault(because = "Copies two files out of the plugin jar; a cache lookup costs more.")
abstract class ExtractGuardrailsResources : DefaultTask() {
    @get:OutputFile
    abstract val rulesJar: RegularFileProperty

    @get:OutputFile
    abstract val detektConfig: RegularFileProperty

    init {
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun extract() {
        copyResource("detekt-rules.jar", rulesJar.get().asFile)
        copyResource("detekt.yml", detektConfig.get().asFile)
    }

    private fun copyResource(name: String, target: File) {
        val stream = ExtractGuardrailsResources::class.java.getResourceAsStream("/agent-guardrails/$name")
            ?: throw GradleException("agent-guardrails: bundled resource '$name' is missing from the plugin jar.")
        target.parentFile.mkdirs()
        stream.use { input -> target.outputStream().use { output -> input.copyTo(output) } }
    }
}
