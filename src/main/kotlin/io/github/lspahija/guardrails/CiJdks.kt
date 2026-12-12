package io.github.lspahija.guardrails

import org.gradle.api.Project
import org.gradle.api.plugins.JavaPluginExtension
import java.util.Properties

/**
 * The JDKs a CI job must install to run this build: every toolchain the modules ask for, plus the JDK
 * Gradle runs on, which comes last so setup-java makes it JAVA_HOME. For toolchains past 24, Gradle runs on 21:
 * Gradle releases before 9.1 cannot run on JDK 25.
 */
internal object CiJdks {
    private const val DEFAULT_JDK = 17
    private const val MAX_GRADLE_JDK = 24
    private const val GRADLE_JDK_FOR_NEWER_TOOLCHAINS = 21

    fun forBuild(root: Project, modules: List<Project>): List<Int> {
        val toolchains = modules.mapNotNull { module ->
            module.extensions.findByType(JavaPluginExtension::class.java)?.toolchain?.languageVersion?.orNull?.asInt()
        }.toSet()
        val gradleJdk = daemonJvm(root) ?: when {
            toolchains.isEmpty() -> DEFAULT_JDK
            toolchains.max() > MAX_GRADLE_JDK -> GRADLE_JDK_FOR_NEWER_TOOLCHAINS
            else -> toolchains.max()
        }
        return (toolchains - gradleJdk).sorted() + gradleJdk
    }

    private fun daemonJvm(root: Project): Int? {
        val file = root.file("gradle/gradle-daemon-jvm.properties")
        if (!file.isFile) return null
        val properties = Properties().apply { file.inputStream().use(::load) }
        return properties.getProperty("toolchainVersion")?.trim()?.toIntOrNull()
    }
}
