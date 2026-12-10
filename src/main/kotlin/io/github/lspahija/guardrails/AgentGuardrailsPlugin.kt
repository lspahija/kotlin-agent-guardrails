package io.github.lspahija.guardrails

import io.github.lspahija.guardrails.tasks.AgentGuardrailsInit
import io.github.lspahija.guardrails.tasks.AgentsMdCheck
import io.github.lspahija.guardrails.tasks.ExtractGuardrailsResources
import io.gitlab.arturbosch.detekt.Detekt
import io.gitlab.arturbosch.detekt.DetektCreateBaselineTask
import io.gitlab.arturbosch.detekt.DetektPlugin
import io.gitlab.arturbosch.detekt.extensions.DetektExtension
import io.gitlab.arturbosch.detekt.getSupportedKotlinVersion
import kotlinx.kover.gradle.plugin.dsl.KoverProjectExtension
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.FileCollection
import org.gradle.api.file.SourceDirectorySet
import org.gradle.api.plugins.jvm.JvmTestSuite
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.TaskProvider
import org.gradle.api.tasks.testing.Test
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.language.base.plugins.LifecycleBasePlugin
import org.gradle.testing.base.TestingExtension

/**
 * Applies deterministic guardrails to a Kotlin JVM project so coding agents get fast, fix-naming feedback:
 *
 * - detekt with ktlint formatting, stricter complexity limits and the `guardrails` rule set
 * - an `archTest` suite with Konsist on the classpath for architecture tests
 * - Kover line-coverage verification
 * - every guardrail wired into Gradle's standard `check`, plus `guardrailsFormat` (auto-fix formatting),
 *   `agentsMdCheck` and `agentGuardrailsInit`. `agentCheck` and `agentFix` remain as deprecated aliases.
 */
class AgentGuardrailsPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val isRoot = project == project.rootProject
        val extension = project.extensions.create("agentGuardrails", AgentGuardrailsExtension::class.java).apply {
            minLineCoverage.convention(DEFAULT_MIN_LINE_COVERAGE)
            maxAgentsMdLines.convention(DEFAULT_MAX_AGENTS_MD_LINES)
            basePackage.convention(
                project.provider {
                    inheritedBasePackage(project, isRoot) ?: project.group.toString().ifBlank { DEFAULT_BASE_PACKAGE }
                },
            )
        }

        if (isRoot) {
            project.tasks.register("agentsMdCheck", AgentsMdCheck::class.java) {
                group = GROUP
                description = "Fails when AGENTS.md is missing or longer than agentGuardrails.maxAgentsMdLines."
                agentsMd.set(project.layout.projectDirectory.file("AGENTS.md"))
                maxLines.set(extension.maxAgentsMdLines)
            }
            project.tasks.register("agentGuardrailsInit", AgentGuardrailsInit::class.java) {
                group = GROUP
                description = "Writes AGENTS.md, git hooks, a CI workflow and a starter architecture test."
                targetDir.set(project.layout.projectDirectory)
                architectureTestPackages.set(
                    project.provider { guardedKotlinModules(project).associate(::moduleBasePackage) },
                )
                javaVersions.set(project.provider { CiJdks.forBuild(project, guardedKotlinModules(project)) })
                basePackage.set(extension.basePackage)
                minLineCoverage.set(extension.minLineCoverage)
                maxAgentsMdLines.set(extension.maxAgentsMdLines)
            }
        }

        project.pluginManager.apply(LifecycleBasePlugin::class.java)
        if (isRoot) project.tasks.named(LifecycleBasePlugin.CHECK_TASK_NAME) { dependsOn("agentsMdCheck") }
        registerDeprecatedAlias(project, "agentCheck", LifecycleBasePlugin.CHECK_TASK_NAME)

        project.pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
            configureKotlinProject(project, extension)
        }
        project.pluginManager.withPlugin("io.quarkus") { QuarkusSupport.configure(project) }
    }

    /** A module inherits the root's basePackage, so it is set once, unless the root only has the fallback. */
    private fun inheritedBasePackage(project: Project, isRoot: Boolean): String? {
        if (isRoot) return null
        val root = project.rootProject.extensions.findByType(AgentGuardrailsExtension::class.java) ?: return null
        return root.basePackage.orNull?.takeUnless { it == DEFAULT_BASE_PACKAGE }
    }

    /** Kotlin modules that apply this plugin; build-logic modules such as repo-rules must not get its files. */
    private fun guardedKotlinModules(root: Project): List<Project> = root.allprojects.filter {
        it.pluginManager.hasPlugin("org.jetbrains.kotlin.jvm") && it.pluginManager.hasPlugin(PLUGIN_ID)
    }

    private fun moduleBasePackage(module: Project): Pair<String, String> {
        val extension = module.extensions.getByType(AgentGuardrailsExtension::class.java)
        return module.projectDir.absolutePath to extension.basePackage.get()
    }

    private fun configureKotlinProject(project: Project, extension: AgentGuardrailsExtension) {
        val resources = project.tasks.register("extractAgentGuardrails", ExtractGuardrailsResources::class.java) {
            val dir = project.layout.buildDirectory.dir("agent-guardrails")
            rulesJar.set(dir.map { it.file("detekt-rules.jar") })
            detektConfig.set(dir.map { it.file("detekt.yml") })
        }
        configureDetekt(project, resources)
        configureArchitectureTests(project)
        configureCoverage(project, extension)
        configureTestOutput(project)
    }

    private fun configureDetekt(project: Project, resources: TaskProvider<ExtractGuardrailsResources>) {
        project.pluginManager.apply(DetektPlugin::class.java)
        project.dependencies.add(DETEKT_PLUGINS, "io.gitlab.arturbosch.detekt:detekt-formatting:${Versions.DETEKT}")
        project.dependencies.add(DETEKT_PLUGINS, project.files(resources.flatMap { it.rulesJar }))

        project.configurations.matching { it.name == "detekt" }.configureEach {
            resolutionStrategy.eachDependency {
                if (requested.group == KOTLIN_GROUP) useVersion(getSupportedKotlinVersion())
            }
        }

        val configFiles = detektConfigFiles(project, resources)
        val sources = sourceDirs(project)

        project.extensions.configure(DetektExtension::class.java) {
            buildUponDefaultConfig = true
            parallel = true
            config.setFrom(configFiles)
            source.setFrom(sources)
            baseline = project.file("config/detekt/baseline.xml")
        }

        project.tasks.register("${FORMAT}FirstPass", Detekt::class.java) {
            description = "First $FORMAT pass: some ktlint fixes (wrapping) only become possible after others."
            configureAutoCorrect(project, configFiles, sources)
        }
        project.tasks.register(FORMAT, Detekt::class.java) {
            group = GROUP
            description = "Auto-corrects formatting findings with detekt/ktlint. Run check afterwards."
            dependsOn("${FORMAT}FirstPass")
            configureAutoCorrect(project, configFiles, sources)
        }
        registerDeprecatedAlias(project, "agentFix", FORMAT)

        project.tasks.named("test") { mustRunAfter("detekt") }
        project.tasks.withType(Detekt::class.java).configureEach {
            doFirst(FailOnUnsupportedGradleJdk)
            mustRunAfter(project.tasks.withType(DetektCreateBaselineTask::class.java))
        }
        project.tasks.withType(DetektCreateBaselineTask::class.java).configureEach {
            doFirst(FailOnUnsupportedGradleJdk)
        }
        project.afterEvaluate {
            project.tasks.withType(Detekt::class.java).configureEach {
                cappedJvmTarget { jvmTarget }?.let { jvmTarget = it }
            }
            project.tasks.withType(DetektCreateBaselineTask::class.java).configureEach {
                cappedJvmTarget { jvmTarget }?.let { jvmTarget = it }
            }
        }
    }

    /** Old task names keep working for a while, with a warning that names the replacement. */
    private fun registerDeprecatedAlias(project: Project, oldName: String, newName: String) {
        project.tasks.register(oldName) {
            group = GROUP
            description = "Deprecated: run $newName instead."
            dependsOn(newName)
            doLast(WarnDeprecatedTask(oldName, newName))
        }
    }

    private fun Detekt.configureAutoCorrect(project: Project, configFiles: FileCollection, sources: FileCollection) {
        autoCorrect = true
        ignoreFailures = true
        buildUponDefaultConfig = true
        config.setFrom(configFiles)
        setSource(sources)
        detektClasspath.setFrom(project.configurations.getByName("detekt"))
        pluginClasspath.setFrom(project.configurations.getByName(DETEKT_PLUGINS))
    }

    /**
     * detekt derives --jvm-target from the Java toolchain, but its embedded Kotlin compiler rejects targets
     * newer than 22, so a project building for JDK 23+ would fail every detekt task, detektBaseline included.
     * detekt only uses the target for type resolution, so capping it changes no findings. Returns the capped
     * target, or null to leave the task alone (no target set, or one detekt accepts).
     */
    private fun cappedJvmTarget(read: () -> String): String? {
        val target = runCatching(read).getOrNull()?.toIntOrNull() ?: return null
        return if (target > MAX_DETEKT_JVM_TARGET) MAX_DETEKT_JVM_TARGET.toString() else null
    }

    /**
     * Every source set's Kotlin and Java directories, so source sets other plugins add (Quarkus's
     * integrationTest and native-test, say) are checked too. Generated sources under build/ are not.
     */
    private fun sourceDirs(project: Project): FileCollection = project.files(
        project.provider {
            val buildDir = project.layout.buildDirectory.get().asFile
            project.extensions.getByType(SourceSetContainer::class.java)
                .flatMap { sourceSet ->
                    val kotlin = sourceSet.extensions.findByName("kotlin") as? SourceDirectorySet
                    kotlin?.srcDirs.orEmpty() + project.file("src/${sourceSet.name}/kotlin") + sourceSet.java.srcDirs
                }
                .filterNot { dir -> dir.startsWith(buildDir) }
                .distinct()
        },
    )

    private fun detektConfigFiles(
        project: Project,
        resources: TaskProvider<ExtractGuardrailsResources>,
    ): FileCollection {
        val overrides = listOf(project.rootProject.projectDir, project.projectDir)
            .distinct()
            .map { dir -> dir.resolve(DETEKT_OVERRIDES) }
            .filter { it.isFile }
        return project.files(resources.flatMap { it.detektConfig }).plus(project.files(overrides))
    }

    private fun configureArchitectureTests(project: Project) {
        project.extensions.configure(TestingExtension::class.java) {
            suites.register(ARCH_TEST, JvmTestSuite::class.java) {
                useJUnitJupiter()
                dependencies {
                    implementation.add("com.lemonappdev:konsist:${Versions.KONSIST}")
                }
                targets.all {
                    testTask.configure {
                        mustRunAfter("detekt")
                        inputs.files(project.fileTree("src") { include("**/*.kt") })
                            .withPropertyName("konsistSources")
                            .withPathSensitivity(PathSensitivity.RELATIVE)
                    }
                }
            }
        }
        project.tasks.named("check") { dependsOn(ARCH_TEST) }
        project.afterEvaluate { keepKonsistKotlinVersions(project) }
    }

    /**
     * Konsist parses sources with its own kotlin-compiler-embeddable. Builds that align every
     * org.jetbrains.kotlin artifact to the project's Kotlin version (Spring dependency management does)
     * break it with "Extensions storage is not registered". Registered after evaluation so it runs after
     * those alignment rules; normal conflict resolution still lifts the stdlib to the project's version.
     */
    private fun keepKonsistKotlinVersions(project: Project) {
        project.configurations.matching { it.name.startsWith(ARCH_TEST) }.configureEach {
            resolutionStrategy.eachDependency {
                val requestedVersion = requested.version
                if (requested.group == KOTLIN_GROUP && !requestedVersion.isNullOrEmpty()) useVersion(requestedVersion)
            }
        }
    }

    private fun configureCoverage(project: Project, extension: AgentGuardrailsExtension) {
        project.pluginManager.apply("org.jetbrains.kotlinx.kover")
        project.extensions.configure(KoverProjectExtension::class.java) {
            currentProject {
                instrumentation {
                    disabledForTestTasks.add(ARCH_TEST)
                }
                sources {
                    excludedSourceSets.add(ARCH_TEST)
                }
            }
        }
        project.afterEvaluate {
            val minimum = extension.minLineCoverage.get()
            if (minimum > 0) {
                project.extensions.configure(KoverProjectExtension::class.java) {
                    reports {
                        verify {
                            rule {
                                minBound(minimum)
                            }
                        }
                    }
                }
                project.tasks.named("check") { dependsOn("koverVerify") }
            }
        }
    }

    private fun configureTestOutput(project: Project) {
        project.tasks.withType(Test::class.java).configureEach {
            testLogging {
                exceptionFormat = TestExceptionFormat.FULL
                events("failed", "skipped")
            }
        }
    }

    private companion object {
        const val GROUP = "agent guardrails"
        const val DETEKT_PLUGINS = "detektPlugins"
        const val DETEKT_OVERRIDES = "config/detekt/detekt.yml"
        const val ARCH_TEST = "archTest"
        const val FORMAT = "guardrailsFormat"
        const val PLUGIN_ID = "io.github.lspahija.agent-guardrails"
        const val KOTLIN_GROUP = "org.jetbrains.kotlin"
        const val MAX_DETEKT_JVM_TARGET = 22
        const val DEFAULT_MIN_LINE_COVERAGE = 60
        const val DEFAULT_MAX_AGENTS_MD_LINES = 150
        const val DEFAULT_BASE_PACKAGE = "com.example"
    }
}

/**
 * detekt 1.23 runs inside the Gradle JVM, and its embedded Kotlin compiler cannot parse Java 25+ version
 * strings (detekt/detekt#8714; fixed only in detekt 2). Fail with the fix instead of a bare version string.
 */
internal object FailOnUnsupportedGradleJdk : Action<Task> {
    private const val MAX_GRADLE_JDK = 24

    override fun execute(task: Task) {
        val jdk = Runtime.version().feature()
        if (jdk > MAX_GRADLE_JDK) {
            throw GradleException(
                "agent-guardrails: detekt 1.23 cannot run while Gradle runs on JDK $jdk (it fails to parse Java " +
                    "25+ versions). Fix: run Gradle on JDK 21 with `./gradlew updateDaemonJvm --jvm-version=21`, " +
                    "which writes gradle/gradle-daemon-jvm.properties. The project can still build for JDK $jdk " +
                    "with `kotlin { jvmToolchain($jdk) }`.",
            )
        }
    }
}

/** Holds only strings, so the deprecated aliases work with the configuration cache. */
internal class WarnDeprecatedTask(private val oldName: String, private val newName: String) : Action<Task> {
    override fun execute(task: Task) {
        task.logger.warn(
            "agent-guardrails: `$oldName` is deprecated and will be removed in a later release. " +
                "Run `./gradlew $newName` instead, and update AGENTS.md, git hooks and CI that name `$oldName`.",
        )
    }
}
