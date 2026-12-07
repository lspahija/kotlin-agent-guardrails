# kotlin-agent-guardrails

A Gradle convention plugin that gives Kotlin repos the deterministic guardrails coding agents need to work
autonomously. It works with any agent: Codex, Claude Code, Cursor, Gemini or a human.

The idea comes from Lauren Tan's talk
[All Code Is Slop (Except Mine)](https://ai.engineer/talks/O_zcc6Xl12g-all-code-is-slop-except-mine).
When you correct an agent, don't add another line to AGENTS.md. Make the mistake impossible with a check whose
error message names the fix. This plugin seeds the checks that hold in almost every Kotlin repo, so a new repo
starts constrained on day one.

## Set up a repo with your agent

Open the Kotlin repo you want to set up (new or existing) in Codex, Claude Code or Cursor, allow network access,
and give the agent this prompt:

```text
Set up this repo with kotlin-agent-guardrails. Fetch and follow the playbook at
https://raw.githubusercontent.com/lspahija/kotlin-agent-guardrails/main/BOOTSTRAP.md
from top to bottom, then report what you did.
```

[BOOTSTRAP.md](BOOTSTRAP.md) tells the agent everything: the philosophy, how to add the plugin (from the Gradle
Plugin Portal, or as a git submodule until it is published), how to merge with an existing AGENTS.md, hooks and
CI, how to get an existing codebase to green without weakening any check (baseline, coverage floor,
grandfathered architecture violations), how to add repo-specific rules, and how to install pstack.

## What you get

| Guardrail | What it does |
| --- | --- |
| `./gradlew agentCheck` | One command that runs everything. Agents run it before saying a task is done. |
| detekt + ktlint formatting | Stricter complexity limits, zero tolerated issues, `agentFix` auto-repairs formatting |
| `guardrails` detekt rule set | Six rules for typical agent mistakes, each message naming the fix (below) |
| `archTest` suite with Konsist | Architecture rules as tests: domain stays framework-free, code stays under your base package |
| Kover | Line-coverage floor (default 60%) |
| `agentsMdCheck` | AGENTS.md must exist and stay under 150 lines: a map, not a manual |
| `agentGuardrailsInit` | Writes AGENTS.md, git hooks, a CI workflow and a starter architecture test |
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

To use it in CI and for teammates before it is on the Portal, add it as a git submodule pinned to a release
and point `includeBuild` at it. The CI workflow `agentGuardrailsInit` writes checks out submodules:

```sh
git submodule add https://github.com/lspahija/kotlin-agent-guardrails build-logic/agent-guardrails
git -C build-logic/agent-guardrails checkout v0.1.0
```

```kotlin
pluginManagement { includeBuild("build-logic/agent-guardrails") }
```

[agent-guardrails-smoke-test](https://github.com/lspahija/agent-guardrails-smoke-test) is a fresh repo set up
exactly this way. Or run `./gradlew publishToMavenLocal` here and add `mavenLocal()` to your
`pluginManagement` repositories.

## Agent setup

Everything an agent needs is in the repo, so no agent-specific hooks are required:

- **Codex, Cursor and most agents** read `AGENTS.md` automatically.
- **Claude Code** reads `AGENTS.md` directly since v2.1.277, as long as the repo has no `CLAUDE.md`. On older
  versions, add a one-line `CLAUDE.md` containing `@AGENTS.md`.
- **Gemini CLI**: set `contextFileName` to `AGENTS.md` in its settings.
- **Git hooks** run detekt on commit and `agentCheck` on push for every agent and human. `agentGuardrailsInit`
  enables them with `git config core.hooksPath .githooks`.
- **CI** runs `agentCheck` on every push and pull request.

## Repo-specific rules

The plugin carries only rules that hold in almost any Kotlin repo. Each repo adds its own on top, and
`./gradlew agentCheck` runs them all. [`example/`](example) shows one of each, and CI proves every one
of them fails on a real mistake (`scripts/verify-example-mutations.sh`).

| Kind of rule | Where it goes | Example |
| --- | --- | --- |
| Tune or switch off a default | `config/detekt/detekt.yml`, layered over the plugin defaults | `MaxLineLength: 100` |
| Ban an API with a reason | `config/detekt/detekt.yml`, detekt's `ForbiddenImport` | `java.util.Date`: use `Instant` from the injected `Clock` |
| Custom code rule | A local detekt rule module, added with `detektPlugins(project(":repo-rules"))` | `MoneyAsDouble`: money is `BigDecimal` |
| Architecture rule | A Konsist test in `src/archTest` | Every domain file has a unit test |
| Anything else | Any task wired into `check`, which `agentCheck` depends on | ArchUnit, an API diff, a custom task |

Whatever the kind, the failure message must name the fix. Add each rule to the table in your `AGENTS.md`.

Where repo rules come from: when you correct an agent for the same mistake twice, make it impossible
(design, then types, then a rule or test) and prove the check fails on the real mistake.
[pstack](https://github.com/cursor/plugins/tree/main/pstack)'s `correct` skill automates this, and works
in Codex and Claude Code through [pstack-claude](https://github.com/michael-denyer/pstack-claude). When a
repo rule would hold in any of your repos, move it into this plugin so the next project starts with it.

## Enterprise mirrors

The plugin declares no repositories. Everything it adds (detekt, ktlint, Konsist, Kover, JUnit) resolves
through the repositories your build already uses, and its tests run with
`RepositoriesMode.FAIL_ON_PROJECT_REPOS` to prove it.

To send every build on a machine or CI agent through an internal mirror without editing each repo, use
[`init-scripts/enterprise-mirror.init.gradle.kts`](init-scripts/enterprise-mirror.init.gradle.kts):

```sh
cp init-scripts/enterprise-mirror.init.gradle.kts ~/.gradle/init.d/
export MAVEN_MIRROR_URL=https://artifactory.example.com/artifactory/maven-remote
export GRADLE_PLUGIN_MIRROR_URL=https://artifactory.example.com/artifactory/gradle-plugins  # optional
export MIRROR_USERNAME=... MIRROR_PASSWORD=...                                              # optional
```

It replaces the repositories in each build's settings with the mirror and makes settings repositories win
over project ones. CI builds the example and the plugin itself through it. To also fetch Gradle from the
mirror, point `distributionUrl` in `gradle/wrapper/gradle-wrapper.properties` at it.

## Requirements

JDK 17+, Gradle 8.x with the Gradle wrapper committed (Konsist finds the project root by `gradlew`),
Kotlin JVM projects. Built on detekt 1.23.8, Konsist 0.17.3 and Kover 0.9.1.

## Publishing

Releases publish to the Gradle Plugin Portal when a `v*` tag is pushed. It needs two repository secrets,
`GRADLE_PUBLISH_KEY` and `GRADLE_PUBLISH_SECRET`, from your account at https://plugins.gradle.org.

## Development

```sh
./gradlew build                          # rules, plugin, unit and functional tests
(cd example && ./gradlew agentCheck)     # every guardrail on the example repo
scripts/verify-example-mutations.sh      # each guardrail fails on a real mistake in the example
```

See [AGENTS.md](AGENTS.md) for how to add a rule.

## License

MIT
