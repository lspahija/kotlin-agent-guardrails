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
}

tasks.test {
    useJUnitPlatform()
}
