plugins {
    kotlin("jvm") version "2.5.0"
    id("io.github.lspahija.agent-guardrails")
}

group = "com.example.shop"

agentGuardrails {
    minLineCoverage.set(80)
}

dependencies {
    testImplementation(kotlin("test"))
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    "detektPlugins"(project(":repo-rules")) { isTransitive = false }
}

tasks.test {
    useJUnitPlatform()
}

tasks.named("check") {
    dependsOn(":repo-rules:check")
}
