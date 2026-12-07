import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
    `kotlin-dsl`
    id("com.gradle.plugin-publish") version "2.2.1"
}

val detektVersion: String by project
val konsistVersion: String by project
val koverVersion: String by project
val testGradleVersion: String by project
val testKotlinVersion: String by project
val testJavaVersion: String by project
val testQuarkusVersion: String by project

kotlin {
    jvmToolchain(17)
}

val bundledRules: Configuration by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
    isTransitive = false
}

val kotlinPluginForFunctionalTests: Configuration by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
}

dependencies {
    implementation("io.gitlab.arturbosch.detekt:detekt-gradle-plugin:$detektVersion")
    implementation("org.jetbrains.kotlinx:kover-gradle-plugin:$koverVersion")
    bundledRules(project(":detekt-rules"))
    kotlinPluginForFunctionalTests("org.jetbrains.kotlin:kotlin-gradle-plugin:$testKotlinVersion")
}

val generateVersions by tasks.registering {
    val outputDir = layout.buildDirectory.dir("generated/versions")
    val values = mapOf("DETEKT" to detektVersion, "KONSIST" to konsistVersion)
    inputs.properties(values)
    outputs.dir(outputDir)
    doLast {
        val file = outputDir.get().file("io/github/lspahija/guardrails/Versions.kt").asFile
        file.parentFile.mkdirs()
        val constants = values.entries.joinToString("\n") { (name, value) -> "    const val $name = \"$value\"" }
        file.writeText("package io.github.lspahija.guardrails\n\ninternal object Versions {\n$constants\n}\n")
    }
}

sourceSets.main {
    kotlin.srcDir(generateVersions)
}

tasks.processResources {
    from(bundledRules) {
        into("agent-guardrails")
        rename { "detekt-rules.jar" }
    }
}

testing {
    suites {
        val functionalTest by registering(JvmTestSuite::class) {
            useJUnitJupiter()
            dependencies {
                implementation(gradleTestKit())
            }
            targets.all {
                testTask.configure {
                    maxParallelForks = 2
                    javaLauncher.set(
                        javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(testJavaVersion)) },
                    )
                    systemProperty("guardrails.testGradleVersion", testGradleVersion)
                    systemProperty("guardrails.testQuarkusVersion", testQuarkusVersion)
                    testLogging {
                        exceptionFormat = TestExceptionFormat.FULL
                        events("failed", "skipped")
                    }
                }
            }
        }
    }
}

tasks.pluginUnderTestMetadata {
    pluginClasspath.from(kotlinPluginForFunctionalTests)
}

tasks.named("check") {
    dependsOn(testing.suites.named("functionalTest"))
    dependsOn(":detekt-rules:check")
}

gradlePlugin {
    website.set("https://github.com/lspahija/kotlin-agent-guardrails")
    vcsUrl.set("https://github.com/lspahija/kotlin-agent-guardrails")
    testSourceSets(sourceSets["functionalTest"])
    plugins {
        create("agentGuardrails") {
            id = "io.github.lspahija.agent-guardrails"
            implementationClass = "io.github.lspahija.guardrails.AgentGuardrailsPlugin"
            displayName = "Kotlin Agent Guardrails"
            description = "Deterministic guardrails for Kotlin repos worked on by coding agents: detekt rules whose " +
                "messages name the fix, Konsist architecture tests, coverage, and an AGENTS.md bootstrap."
            tags.set(listOf("kotlin", "detekt", "konsist", "lint", "architecture", "ai", "agents", "codex"))
        }
    }
}
