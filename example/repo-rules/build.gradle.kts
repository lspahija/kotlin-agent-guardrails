plugins {
    kotlin("jvm")
}

val detektVersion = "2.0.0-alpha.7"

// detekt loads these rule classes inside the Gradle JVM, so compile them for a JDK no newer than the one Gradle
// runs on. If the repo builds for a newer JDK than that, give this module kotlin { jvmToolchain(<Gradle's JDK>) }.

dependencies {
    compileOnly("dev.detekt:detekt-api:$detektVersion")

    testImplementation("dev.detekt:detekt-api:$detektVersion")
    testImplementation("dev.detekt:detekt-test:$detektVersion")
    testImplementation(kotlin("test"))
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}
