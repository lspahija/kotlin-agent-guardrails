# kotlin-agent-guardrails

A Gradle convention plugin that gives Kotlin repos the deterministic guardrails coding agents need to work
autonomously. It works with any agent: Codex, Claude Code, Cursor, Gemini or a human.

The idea comes from Lauren Tan's talk
[All Code Is Slop (Except Mine)](https://ai.engineer/talks/O_zcc6Xl12g-all-code-is-slop-except-mine).
When you correct an agent, don't add another line to AGENTS.md. Make the mistake impossible with a check whose
error message names the fix. This plugin seeds the checks that hold in almost every Kotlin repo, so a new repo
starts constrained on day one.

## What you get

| Guardrail | What it does |
| --- | --- |
| `./gradlew agentCheck` | One command that runs everything. Agents run it before saying a task is done. |
| detekt + ktlint formatting | Stricter complexity limits, zero tolerated issues, `agentFix` auto-repairs formatting |
| `guardrails` detekt rule set | Six rules for typical agent mistakes, each message naming the fix (below) |
| `archTest` suite with Konsist | Architecture rules as tests: domain stays framework-free, code stays under your base package |
| Kover | Line-coverage floor (default 60%) |
| `agentsMdCheck` | AGENTS.md must exist and stay under 150 lines: a map, not a manual |
| `agentGuardrailsInit` | Writes AGENTS.md, CLAUDE.md, git hooks, a CI workflow and a starter architecture test |
| Baseline ratchet | `./gradlew detektBaseline` records existing findings, so only new violations fail |

### The `guardrails` rules

| Rule | Catches | Message points to |
| --- | --- | --- |
| `CommentInFunctionBody` | Comments inside function bodies, which agents use to justify workarounds | Extract a named function, or encode the rule as a check |
| `WallClockAccess` | `Instant.now()`, `LocalDate.now()`, `System.currentTimeMillis()` | Inject a `Clock`; tests pass `Clock.fixed(...)` |
| `ThreadSleep` | `Thread.sleep(...)` papering over races | Wait on the real condition, `delay`, or a virtual clock |
| `ConsoleOutput` | `println` and `System.out` in production code | Use a logger |
| `SuppressionWithoutReason` | `@Suppress` without a reason, or past its expiry | Fix the finding, or add `// guardrail: <reason> (expires YYYY-MM-DD)` |
| `VagueClassName` | `*Util`, `*Helper`, `*Manager` classes | Name the responsibility, or move functions next to their type |

The only escape hatch is greppable, carries a reason, and expires:

```kotlin
// guardrail: frame size is fixed by the vendor protocol spec (expires 2027-06-30)
@Suppress("MagicNumber")
fun frameBytes(frames: Int): Int = frames * 512
```

## Quick start

The plugin is not on the Gradle Plugin Portal yet (see [Publishing](#publishing)). Until then, use it from a
checkout as a composite build. Clone this repo next to your project, then in your project:

```kotlin
// settings.gradle.kts
pluginManagement {
    includeBuild("../kotlin-agent-guardrails")
    repositories { gradlePluginPortal(); mavenCentral() }
}
dependencyResolutionManagement { repositories { mavenCentral() } }
```

```kotlin
// build.gradle.kts
plugins {
    kotlin("jvm") version "2.1.21"
    id("io.github.lspahija.agent-guardrails")
}

group = "com.acme.shop"

agentGuardrails {
    minLineCoverage.set(70)
}
```

Then bootstrap the agent-facing files and run the checks:

```sh
./gradlew agentGuardrailsInit   # never overwrites existing files
./gradlew agentCheck
```

Or run `./gradlew publishToMavenLocal` here and add `mavenLocal()` to your `pluginManagement` repositories.

## Agent setup

Everything an agent needs is in the repo, so no agent-specific hooks are required:

- **Codex, Cursor and most agents** read `AGENTS.md` automatically.
- **Claude Code** reads `CLAUDE.md`, which imports `AGENTS.md` with `@AGENTS.md`.
- **Gemini CLI**: set `contextFileName` to `AGENTS.md` in its settings.
- **Git hooks** run detekt on commit and `agentCheck` on push for every agent and human. `agentGuardrailsInit`
  enables them with `git config core.hooksPath .githooks`.
- **CI** runs `agentCheck` on every push and pull request.

## Make it yours

The defaults are deliberately small: rules that hold in almost any Kotlin repo. Your own rules come from your
own agents' mistakes:

1. When you correct an agent for the same mistake twice, make it impossible: design, then types, then a detekt
   rule or Konsist test whose message names the fix. Prove it fails on the real mistake.
2. Add it to the rule table in your `AGENTS.md`.
3. If the rule would hold in any of your repos, move it into this plugin so the next project starts with it.

[pstack](https://github.com/cursor/plugins/tree/main/pstack)'s `correct` skill automates step 1, and works in
Codex and Claude Code through [pstack-claude](https://github.com/michael-denyer/pstack-claude).

Project-level overrides go in `config/detekt/detekt.yml`, which is layered on top of these defaults.

## Requirements

JDK 17+, Gradle 8.x with the Gradle wrapper committed (Konsist finds the project root by `gradlew`), Kotlin JVM projects. Built on detekt 1.23.8, Konsist 0.17.3 and Kover 0.9.1.

## Publishing

Releases publish to the Gradle Plugin Portal when a `v*` tag is pushed. It needs two repository secrets,
`GRADLE_PUBLISH_KEY` and `GRADLE_PUBLISH_SECRET`, from your account at https://plugins.gradle.org.

## Development

```sh
./gradlew build                     # rules, plugin, unit and functional tests
./gradlew -p example agentCheck     # dogfood on the example project
```

See [AGENTS.md](AGENTS.md) for how to add a rule.

## License

MIT
