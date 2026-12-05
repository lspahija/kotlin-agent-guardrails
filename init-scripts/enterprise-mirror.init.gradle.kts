// Routes every Gradle build on a machine (or CI agent) through internal mirrors.
//
// Install: copy to ~/.gradle/init.d/ (or pass --init-script <path>), then set
//   MAVEN_MIRROR_URL         e.g. https://artifactory.example.com/artifactory/maven-remote
//   GRADLE_PLUGIN_MIRROR_URL e.g. https://artifactory.example.com/artifactory/gradle-plugins
//                            (optional; defaults to MAVEN_MIRROR_URL for a virtual repo that proxies both)
//   MIRROR_USERNAME / MIRROR_PASSWORD (optional, for authenticated mirrors)
//
// It replaces the repositories each build declares in settings.gradle.kts and makes settings
// repositories win over any a project declares. agent-guardrails declares no repositories of
// its own, so detekt, Konsist, Kover and JUnit all resolve through these mirrors too.

import org.gradle.api.artifacts.dsl.RepositoryHandler
import org.gradle.api.initialization.resolve.RepositoriesMode

val mavenMirror: String? = System.getenv("MAVEN_MIRROR_URL")
val pluginMirror: String? = System.getenv("GRADLE_PLUGIN_MIRROR_URL") ?: mavenMirror
val mirrorUsername: String? = System.getenv("MIRROR_USERNAME")
val mirrorPassword: String? = System.getenv("MIRROR_PASSWORD")

fun RepositoryHandler.useOnly(url: String) {
    clear()
    maven {
        setUrl(url)
        if (mirrorUsername != null && mirrorPassword != null) {
            credentials {
                username = mirrorUsername
                password = mirrorPassword
            }
        }
    }
}

val dependencyMirror = mavenMirror
if (dependencyMirror == null) {
    logger.warn("enterprise-mirror: MAVEN_MIRROR_URL is not set; using the repositories each build declares.")
} else {
    val gradlePluginMirror = pluginMirror ?: dependencyMirror
    settingsEvaluated {
        pluginManagement.repositories.useOnly(gradlePluginMirror)
        dependencyResolutionManagement.repositories.useOnly(dependencyMirror)
        dependencyResolutionManagement.repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
        logger.lifecycle("enterprise-mirror: ${rootProject.name} resolves through $dependencyMirror")
    }
}
