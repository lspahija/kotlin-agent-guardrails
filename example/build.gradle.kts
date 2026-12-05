plugins {
    kotlin("jvm") version "2.1.21"
    id("io.github.lspahija.agent-guardrails")
}

group = "com.example.shop"

agentGuardrails {
    minLineCoverage.set(80)
}

dependencies {
    testImplementation(kotlin("test"))
    "detektPlugins"(project(":repo-rules")) { isTransitive = false }
}

tasks.test {
    useJUnitPlatform()
}

tasks.named("check") {
    dependsOn(":repo-rules:check")
}
