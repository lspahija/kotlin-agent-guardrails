package io.github.lspahija.guardrails

import org.gradle.api.provider.Property

/**
 * Settings for `io.github.lspahija.agent-guardrails`.
 *
 * ```
 * agentGuardrails {
 *     minLineCoverage.set(70)
 *     basePackage.set("com.acme.shop")
 * }
 * ```
 */
abstract class AgentGuardrailsExtension {
    /** Minimum line coverage, in percent, enforced by `koverVerify`. Default 60. Set 0 to disable. */
    abstract val minLineCoverage: Property<Int>

    /** Maximum length of AGENTS.md, enforced by `agentsMdCheck`. Default 150. */
    abstract val maxAgentsMdLines: Property<Int>

    /** Root package all production code must live under. Defaults to the project's `group`. */
    abstract val basePackage: Property<String>
}
