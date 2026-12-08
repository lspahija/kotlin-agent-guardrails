plugins {
    kotlin("jvm")
}

val detektVersion = "1.23.8"

// detekt loads these rule classes inside the Gradle JVM. If the repo builds for a newer JDK than Gradle runs on
// (JDK 25 with Gradle on 21, say), compile this module for Gradle's JDK: kotlin { jvmToolchain(21) }.

dependencies {
    compileOnly("io.gitlab.arturbosch.detekt:detekt-api:$detektVersion")

    testImplementation("io.gitlab.arturbosch.detekt:detekt-api:$detektVersion")
    testImplementation("io.gitlab.arturbosch.detekt:detekt-test:$detektVersion")
    testImplementation(kotlin("test"))
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}
