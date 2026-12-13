package io.github.lspahija.guardrails.tasks

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * Copies the bundled detekt rules jar and default config out of the plugin jar so detekt can use them.
 * It reruns when the bundled resources change (a plugin upgrade) or the shared jar has gone missing.
 *
 * The rules jar goes to one path per jar content under the Gradle user home, shared by every module and build.
 * detekt keeps one class loader per distinct plugin classpath for the life of the Gradle daemon, and with type
 * resolution each loader holds the whole Kotlin Analysis API; a jar per module ran the daemon out of Metaspace.
 */
@DisableCachingByDefault(because = "Copies two files out of the plugin jar; a cache lookup costs more.")
abstract class ExtractGuardrailsResources : DefaultTask() {
    /** Shared by every module, so it is not a tracked output; [extract] writes it atomically. */
    @get:Internal
    abstract val rulesJar: RegularFileProperty

    @get:OutputFile
    abstract val detektConfig: RegularFileProperty

    /** Identifies the bundled resources, so the task reruns after a plugin upgrade. */
    @get:Input
    val resourcesHash: String = contentHash(resourceBytes(RULES_JAR) + resourceBytes(DETEKT_CONFIG))

    init {
        outputs.upToDateWhen { rulesJar.get().asFile.isFile }
    }

    @TaskAction
    fun extract() {
        writeShared(resourceBytes(RULES_JAR), rulesJar.get().asFile)
        val config = detektConfig.get().asFile
        config.parentFile.mkdirs()
        config.writeBytes(resourceBytes(DETEKT_CONFIG))
    }

    companion object {
        private const val RULES_JAR = "detekt-rules.jar"
        private const val DETEKT_CONFIG = "detekt.yml"
        private const val HASH_LENGTH = 16

        /** Where the bundled rules jar lives: the same path for the same jar content, in every build. */
        fun sharedRulesJar(gradleUserHome: File): File =
            gradleUserHome.resolve("caches/agent-guardrails/${contentHash(resourceBytes(RULES_JAR))}/$RULES_JAR")

        private fun contentHash(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
            .take(HASH_LENGTH)

        private fun writeShared(bytes: ByteArray, target: File) {
            if (target.isFile && target.length() == bytes.size.toLong()) return
            target.parentFile.mkdirs()
            val temp = File.createTempFile(RULES_JAR, ".tmp", target.parentFile)
            temp.writeBytes(bytes)
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        }

        private fun resourceBytes(name: String): ByteArray =
            ExtractGuardrailsResources::class.java.getResourceAsStream("/agent-guardrails/$name")
                ?.use { it.readBytes() }
                ?: throw GradleException("agent-guardrails: bundled resource '$name' is missing from the plugin jar.")
    }
}
