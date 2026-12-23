# kotlin-agent-guardrails

[![Gradle Plugin Portal](https://img.shields.io/gradle-plugin-portal/v/io.github.lspahija.agent-guardrails)](https://plugins.gradle.org/plugin/io.github.lspahija.agent-guardrails)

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
| `./gradlew check` | Gradle's standard check runs every guardrail. Agents run it before saying a task is done. |
| detekt 2 + ktlint formatting | Stricter complexity limits, zero tolerated issues, `guardrailsFormat` auto-repairs formatting |
| `guardrails` detekt rule set | Six rules for typical agent mistakes, each message naming the fix (below) |
| `archTest` suite with Konsist | Architecture rules as tests: domain stays framework-free, code stays under your base package |
| Kover | Line-coverage floor (default 60%) |
| `agentsMdCheck` | AGENTS.md must exist and stay under 150 lines: a map, not a manual |
| `agentGuardrailsInit` | Writes AGENTS.md, git hooks, a CI workflow and a starter architecture test |
| `agentGuardrailsInit --cleanup` | Opt-in: a weekly workflow where an agent removes unneeded code ([below](#weekly-cleanup)) |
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

The plugin is on the [Gradle Plugin Portal](https://plugins.gradle.org/plugin/io.github.lspahija.agent-guardrails).
In each Kotlin module's `build.gradle.kts`:

```kotlin
plugins {
    kotlin("jvm") version "2.1.21"
    id("io.github.lspahija.agent-guardrails") version "0.5.0"
}

group = "com.acme.shop"

agentGuardrails {
    minLineCoverage.set(70)
}
```

Then bootstrap the agent-facing files and run the checks:

```sh
./gradlew agentGuardrailsInit   # never overwrites existing files
./gradlew check
```

To build from source instead (to try unreleased changes), add this repo as a git submodule and point
`pluginManagement { includeBuild("build-logic/agent-guardrails") }` at it, then apply the plugin without a
version. [agent-guardrails-smoke-test](https://github.com/lspahija/agent-guardrails-smoke-test) is set up this
way; CI must check out submodules.

## Agent setup

Everything an agent needs is in the repo, so no agent-specific hooks are required:

- **Codex, Cursor and most agents** read `AGENTS.md` automatically.
- **Claude Code** reads `AGENTS.md` directly since v2.1.277, as long as the repo has no `CLAUDE.md`. On older
  versions, add a one-line `CLAUDE.md` containing `@AGENTS.md`.
- **Gemini CLI**: set `contextFileName` to `AGENTS.md` in its settings.
- **Git hooks** run detekt on commit and `check` on push for every agent and human. `agentGuardrailsInit`
  enables them with `git config core.hooksPath .githooks`.
- **CI** runs `check` on every push and pull request.

## Weekly cleanup

Checks stop bad patterns, but code can pass every check and still be twice as long as it needs to be. Agents add
code readily and rarely take any away, so give one agent the opposite job:

```sh
./gradlew agentGuardrailsInit --cleanup
```

It adds a GitHub Actions workflow that runs every Monday, or when you start it by hand. An agent looks for dead
code, duplicates and needless layers, and the workflow opens one small pull request for you to review. While that
pull request is open, no new cleanup starts.

| File | What it does |
| --- | --- |
| `.github/agent-cleanup/prompt.md` | Tells the agent what to look for. Edit it to fit your repo. |
| `.github/agent-cleanup/check-diff.sh` | Rejects a cleanup that changes anything but source files, touches architecture tests or detekt rules, does not shrink production code, or changes more than 400 lines |
| `.github/workflows/agent-cleanup.yml` | Runs the agent without write access to the repo, then runs `check-diff.sh` and `./gradlew check` on its patch in a fresh checkout, and only then opens the pull request |

It needs two settings in the GitHub repo:

- A repository secret: `OPENAI_API_KEY` to use Codex, or `ANTHROPIC_API_KEY` to use Claude Code. With both, it uses
  Codex. Each run is billed to that key.
- "Allow GitHub Actions to create and approve pull requests", under Settings > Actions > General.

GitHub does not start other workflows for a pull request opened this way. If your branch protection requires one,
close and reopen the pull request to start it.

No API key in CI? Point any scheduled agent at `.github/agent-cleanup/prompt.md`; the prompt has it run the same
checks.

## Repo-specific rules

The plugin carries only rules that hold in almost any Kotlin repo. Each repo adds its own on top, and
`./gradlew check` runs them all. [`example/`](example) shows one of each, and CI proves every one
of them fails on a real mistake (`scripts/verify-example-mutations.sh`).

| Kind of rule | Where it goes | Example |
| --- | --- | --- |
| Tune or switch off a default | `config/detekt/detekt.yml`, layered over the plugin defaults | `MaxLineLength: 100` |
| Ban an API with a reason | `config/detekt/detekt.yml`, detekt's `ForbiddenImport` | `java.util.Date`: use `Instant` from the injected `Clock` |
| Custom code rule | A local detekt rule module, added with `detektPlugins(project(":repo-rules"))` | `MoneyAsDouble`: money is `BigDecimal` |
| Architecture rule | A Konsist test in `src/archTest` | Every domain file has a unit test |
| Anything else | Any task wired into `check` | ArchUnit, an API diff, a custom task |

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

JDK 17+ and a Kotlin JVM project built with Gradle, with the Gradle wrapper committed (Konsist finds the
project root by `gradlew`). Maven is not supported. CI tests the oldest and newest supported versions together:
Gradle 8.14.3 with Kotlin 2.1.21, JDK 17 and Quarkus 3.20 LTS, and Gradle 9.9.3 with Kotlin 2.5.0, JDK 21 and
Quarkus 4.0. CI also runs the guardrails while Gradle itself runs on JDK 25, and a project building for JDK 25
with a toolchain while Gradle runs on 21.

Built on detekt 2.0.0-alpha.7, Konsist 0.18.1 and Kover 0.9.11. detekt's maintainers
[recommend 2.0](https://github.com/detekt/detekt) although it is still an alpha; it supports current Kotlin and
JDK 25, which 1.23 does not. The plugin stays on alpha.7, which analyses code with its own copy of the Kotlin
2.4 Analysis API: alpha.8 needs JetBrains' Analysis API 2.5.0 artifacts
(`kotlin-analysis-api-implementation`, `kotlin-analysis-api-intellij-implementation-components`), which some
enterprise repository proxies quarantine. CI checks Kotlin 2.5 projects too. Plugin releases 0.3.0 to 0.4.1 use
alpha.8, and releases before 0.3.0 use detekt 1.23.8.

detekt runs inside the Gradle daemon with the Kotlin Analysis API, so give the daemon at least 1 GB of
Metaspace: `org.gradle.jvmargs=-Xmx2g -XX:MaxMetaspaceSize=1g` in `gradle.properties`. Gradle's default of
384 MB runs out after a few runs ("OutOfMemoryError: Metaspace").

Every task works with Gradle's configuration cache (`--configuration-cache`, or
`org.gradle.configuration-cache=true`), and CI checks that a second run reuses the cache.

Framework notes:

- **Spring Boot:** works alongside Spring dependency management, which otherwise aligns detekt's and Konsist's
  Kotlin compilers to the project's version.
- **Quarkus:** works with the enforced Quarkus BOM. Coverage includes `@QuarkusTest` tests, detekt checks the
  `integrationTest` and `native-test` source sets, and the architecture test keeps Quarkus, CDI, JAX-RS,
  MicroProfile, SmallRye and Vert.x out of domain code. With a JDK 25 toolchain, Quarkus's build workers run on
  the toolchain while Gradle stays on 21. Test tasks get a 2 GB heap unless the build sets one, because
  `@QuarkusTest` suites with Kover's agent outgrow Gradle's 512 MB default. `check` runs the JVM tests
  only; it does not package the app for `testNative` or `quarkusIntTest`. The plugin adds no configuration cache
  problems to a Quarkus app; Quarkus 3.20 itself cannot run its tests under the cache, newer versions can.

### Known detekt 2 limitations

- **Kotlin compiler plugins:** detekt's analysis does not apply them
  ([detekt#7531](https://github.com/detekt/detekt/issues/7531)). In modules that use all-open, no-arg, JPA,
  Spring or kotlinx.serialization (Quarkus apps often use all-open), detekt prints "There were N compiler errors
  found during analysis. This affects accuracy of reporting." With all-open, the errors only say that a class
  extends or overrides something final: subclasses of entities, and test fakes that subclass a bean. detekt
  still resolves those classes, and CI proves its type-aware rules still report findings in them. Plugins that
  generate code (kotlinx.serialization's `serializer()`) leave calls to that code unresolved, so rules can miss
  findings there. The build is not affected. Do not change code (adding `open`, say) to silence it.
- **Reused Gradle daemons:** where one module depends on another, a second run in the same daemon can report a
  class just added to the dependency as unresolved ([detekt#9793](https://github.com/detekt/detekt/issues/9793)).
  If `detekt` reports something `compileKotlin` accepts, run `./gradlew --stop` and try again; the issue reports
  that the configuration cache avoids it.

## Upgrade a repo

[CHANGELOG.md](CHANGELOG.md) lists every release with the upgrade steps for a repo that already uses the
plugin. Give your agent this prompt:

```text
Upgrade this repo's kotlin-agent-guardrails plugin to the newest release. Fetch and follow
https://raw.githubusercontent.com/lspahija/kotlin-agent-guardrails/main/CHANGELOG.md
then report what you changed.
```

## Publishing

Releases publish to the Gradle Plugin Portal when a `v*` tag is pushed. It needs two repository secrets,
`GRADLE_PUBLISH_KEY` and `GRADLE_PUBLISH_SECRET`, from your account at https://plugins.gradle.org.

## Development

```sh
./gradlew build                          # rules, plugin, unit and functional tests
(cd example && ./gradlew check)          # every guardrail on the example repo
scripts/verify-example-mutations.sh      # each guardrail fails on a real mistake in the example
```

See [AGENTS.md](AGENTS.md) for how to add a rule.

## License

MIT
