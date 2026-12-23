# Bootstrapping a repo with kotlin-agent-guardrails

You are a coding agent asked to set up a Kotlin repository with
[kotlin-agent-guardrails](https://github.com/lspahija/kotlin-agent-guardrails). Follow this playbook from top to
bottom. It works for a brand-new repo and for an existing one, and whether or not the plugin is on the Gradle
Plugin Portal yet. You need shell access and network access (Gradle and git download things).

## The philosophy you are implementing

The goal is a repo where coding agents can work almost autonomously because deterministic checks, not prose,
keep them on track. In order of trust:

1. **Design.** Make the wrong thing impossible to write: module boundaries, banned APIs, narrow types.
2. **Static checks.** Lint rules, types and tests that fail the build, each with a message that names the fix.
3. **Verification.** Running the app and checking behavior; formal methods for the few protocols that need them.
4. **Prose.** AGENTS.md, for commands and judgment calls only. It is the least trusted layer and stays short.

Rules you must follow throughout:

- Every time a human corrects the same mistake twice, turn the correction into a check. Do not add prose.
- A check is only real once you have seen it fail on the actual mistake.
- Never weaken, skip, suppress or delete a check to get green. Fix the code, or report to the human.
- Existing anti-patterns get copied by the next agent. Freeze them (baseline) and list them for cleanup.

## 1. Inspect the repo

Find out, and note for your final report:

- Build: Gradle with Kotlin DSL (`build.gradle.kts`) or Groovy (`build.gradle`)? Is the wrapper (`gradlew`)
  committed? Single module or multi-module (`include(...)` in settings)? Are plugin versions in a version
  catalog (`gradle/libs.versions.toml`)? In a multi-module build, which projects hold code, and which are only
  containers (`include(":libs:core")` also creates an empty `:libs`)?
- Kotlin: JVM (`kotlin("jvm")` / `org.jetbrains.kotlin.jvm`)? Which Kotlin version? Which JDK does it build for
  (`jvmToolchain`, 17+ needed), and which JDK does Gradle itself run on (`gradle/gradle-daemon-jvm.properties`)?
- Existing tooling: detekt, ktlint, Kover, Spotless, ArchUnit or Konsist already applied? Their versions?
- Existing agent files: `AGENTS.md`, `CLAUDE.md`, `.cursor/rules`, `GEMINI.md`?
- Git hooks: `.githooks/`, Husky, Lefthook, the pre-commit framework, or a custom `core.hooksPath`?
- CI: which system and workflow files run the build?
- Repositories: does the build resolve through an internal mirror (Artifactory, Nexus)?
- Package root: the common prefix of the packages under `src/main/kotlin` (e.g. `com.acme.billing`).

**Stop and report to the human** if the project is Maven, Android, or Kotlin Multiplatform without a JVM-only
module: the plugin supports Gradle Kotlin JVM projects only. If there is no Gradle wrapper, add one
(`gradle wrapper`) before continuing; Konsist and CI depend on it.

## 2. Add the plugin

First check whether the plugin is published:

```sh
curl -fsS https://plugins.gradle.org/m2/io/github/lspahija/agent-guardrails/io.github.lspahija.agent-guardrails.gradle.plugin/maven-metadata.xml
```

If it printed XML, use 2a. If it failed with 404, use 2b. Any other failure (403, a timeout) usually means a
proxy is in the way, not that the plugin is missing: try 2a and run `./gradlew help`, and fall back to 2b only
if Gradle cannot resolve the plugin either.

### 2a. Published

Use the newest `<release>` version from that XML. In each Kotlin module's `build.gradle.kts`:

```kotlin
plugins {
    kotlin("jvm") version "<kotlin version>"
    id("io.github.lspahija.agent-guardrails") version "<release>"
}
```

If the repo declares plugins in a version catalog, add it there instead
(`agent-guardrails = { id = "io.github.lspahija.agent-guardrails", version = "<release>" }` under `[plugins]`)
and apply it with `alias(libs.plugins.agent.guardrails)`.

### 2b. Not published yet

Consume it from source as a git submodule pinned to the newest release tag:

```sh
TAG=$(git ls-remote --tags --refs https://github.com/lspahija/kotlin-agent-guardrails 'v*' \
  | sed 's#.*refs/tags/##' | sort -V | tail -n1)
git submodule add https://github.com/lspahija/kotlin-agent-guardrails build-logic/agent-guardrails
git -C build-logic/agent-guardrails checkout "$TAG"
```

In `settings.gradle.kts`, inside `pluginManagement { ... }` (create the block at the top if missing):

```kotlin
pluginManagement {
    includeBuild("build-logic/agent-guardrails")
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}
```

Keep any repositories the repo already declares there. Then apply the plugin without a version:

```kotlin
plugins {
    kotlin("jvm") version "<kotlin version>"
    id("io.github.lspahija.agent-guardrails")
}
```

Every CI checkout must now fetch submodules. For GitHub Actions add `with: submodules: recursive` to each
`actions/checkout` step; other CI systems have an equivalent setting (`git submodule update --init`).

### Either way

- **Groovy DSL:** `id 'io.github.lspahija.agent-guardrails' version '<release>'`, and
  `includeBuild 'build-logic/agent-guardrails'` in `settings.gradle`.
- **Base package:** if `group` is not the package root you found in step 1, set it:
  `agentGuardrails { basePackage.set("com.acme.billing") }`. In a multi-module build, setting it on the root
  is enough (0.1.4+); a module whose code lives under a different package sets its own.
- **Multi-module:** apply the plugin to the root project (it owns `agentsMdCheck` and `agentGuardrailsInit`)
  and to every Kotlin module. If the repo has a convention plugin in `build-logic`/`buildSrc`, apply it there.
  If the root configures modules in a `subprojects {}` or `allprojects {}` block, declare the plugin with its
  version in the root `plugins {}` block (no `apply false`) and add `apply(plugin = "io.github.lspahija.agent-guardrails")`
  next to where that block applies Kotlin. Make that block reach only the modules that hold Kotlin code, from
  the start: `configure(subprojects.filter { it.file("src").isDirectory })` or an explicit list. `subprojects`
  and a `startsWith(":backend")` filter also match container projects like `:libs` and `:backend` themselves,
  which then get Kotlin, detekt and Kover with nothing to check; and helper modules such as a rule module
  (step 5) must not get the plugin at all.
- **Root project that applies Kotlin only for accessors:** if the root applies `kotlin("jvm")` but has no code
  (often just so `kotlin {}` or `implementation(...)` work inside `subprojects {}`), the plugin treats the root
  as a Kotlin module. Change it to `kotlin("jvm") apply false` and write the module configuration as
  `extensions.configure<KotlinJvmProjectExtension> { ... }` and `"implementation"(...)`.
- **Existing detekt or Kover:** the plugin applies detekt 2.0 (an alpha its maintainers recommend; 1.23.x before
  plugin 0.3.0) and Kover 0.9.x itself. Remove the repo's own `id("dev.detekt")` or
  `id("io.gitlab.arturbosch.detekt")` and `id("org.jetbrains.kotlinx.kover")` lines and their versions.
  Remove any `ignoreFailures = true`: it switches the checks off. Carry over only settings that are as strict
  or stricter than the plugin's, or that have a reason a reviewer would accept, into `config/detekt/detekt.yml`
  (it is layered over the plugin defaults). Do not carry over legacy settings that loosen a rule (a higher
  complexity threshold, a disabled rule): baseline those findings in step 4 instead, and list what you dropped.
  Formatting settings are the exception; see "Existing ktlint/Spotless" below.
  Move any custom detekt rule modules to `detektPlugins(...)`. Delete any block that pins the `detekt`
  configuration's Kotlin version (`getSupportedKotlinVersion()`): the plugin does that. If the repo was on
  detekt 1.x, port what you carry over with detekt's
  [migration guide](https://detekt.dev/docs/next/introduction/migration): `formatting:` is now `ktlint:`,
  `threshold` keys are now `allowed...` keys holding the old value minus one, several rules were renamed, and
  rule modules move to `dev.detekt:detekt-api`. Do not carry over a 1.x `baseline.xml`: its entries no longer
  match. Generate a new one in step 4.
- **Spring dependency management** (`io.spring.dependency-management`) aligns every Kotlin artifact to the
  project's Kotlin version. The plugin undoes that for detekt and for the `archTest` classpath (0.1.3+), whose
  tools need their own Kotlin compiler; do not add workarounds for it.
- **JDK 25:** the guardrails run while Gradle itself runs on JDK 25 (plugin 0.3.0+; detekt 1.23 could not), so
  keep the JDK the repo's Gradle runs on. Running Gradle on JDK 25 needs Gradle 9.1+. If a module's toolchain asks
  for a newer JDK than Gradle runs on:
  1. In CI, install both JDKs and tell Gradle where they are; Gradle does not look in setup-java's install
     directories by itself. For GitHub Actions: `java-version: |` with the toolchain's JDK, then Gradle's JDK
     last (it becomes `JAVA_HOME`), and run Gradle with
     `-Porg.gradle.java.installations.fromEnv=JAVA_HOME_21_X64,JAVA_HOME_25_X64`.
  2. Give a local rule module (step 5) a toolchain no newer than Gradle's JDK: detekt loads its classes in the
     Gradle JVM.
  3. The plugin points Quarkus's build workers at the project's toolchain (0.1.4+), so `quarkusBuild` works.

- **Quarkus:** apply the plugin next to `id("io.quarkus")`; it works with the enforced Quarkus BOM, and coverage
  includes `@QuarkusTest` tests. Remove `quarkus-jacoco` and any JaCoCo setup: Kover measures coverage, and two
  coverage agents on one test JVM are redundant and can skew each other. The starter architecture test already
  keeps Quarkus, CDI, JAX-RS, MicroProfile, SmallRye and Vert.x out of `domain`; for a Quarkus app the common
  layering is `domain` (plain Kotlin), with resources, repositories and CDI beans outside it. The plugin gives
  Quarkus test tasks a 2 GB heap unless the build sets one (0.1.4+): with Kover's agent, `@QuarkusTest` suites
  run out of Gradle's default 512 MB ("Java heap space", JPLISAgent assertion). On 0.1.3, set
  `tasks.withType<Test>().configureEach { maxHeapSize = "2g" }`.
- **Existing ArchUnit tests:** keep them; they are checks. They keep their own task and freeze store; make sure
  that task is wired into `check`. Write new architecture rules as Konsist tests in `src/archTest`, and port an
  ArchUnit rule only if it is simpler that way. Leave frozen ArchUnit violations frozen and list them.
- **Newer tool versions:** to use a newer Kover, or a newer detekt 2.0 alpha, than the plugin brings, declare
  it next to the plugin, e.g. `id("org.jetbrains.kotlinx.kover") version "<newer>"`, with a comment saying why.
  List it in the report so it can be removed once the plugin catches up.
- **Existing ktlint/Spotless:** the plugin formats with ktlint through detekt. Keep only one formatter; if you
  keep the repo's, tell the human the two may disagree. When you drop the repo's ktlint plugin, carry its
  style over so the formatting commit stays small. Line length and code style are formatting choices, not
  loosened rules, so keep the repo's own:
  - `max_line_length` in `.editorconfig`: set `style: MaxLineLength: maxLineLength:` to the same value in
    `config/detekt/detekt.yml`. Tightening it rewraps most files; leave that to the human.
  - `ktlint_code_style` in `.editorconfig` (ktlint's default since 1.0 is `ktlint_official`): set
    `ktlint: code_style:` to the same value. detekt's ktlint rules do not read it from `.editorconfig`, and
    without it they reformat to `intellij_idea`. For `ktlint_official`, also set the rules whose detekt defaults
    override the style: `ClassSignature: forceMultilineWhenParameterCountGreaterOrEqualThan: '1'` (a string) and
    `FunctionSignature: forceMultilineWhenParameterCountGreaterOrEqualThan: 2` plus
    `functionBodyExpressionWrapping: 'multiline'`.
  - Trailing commas: detekt's ktlint adds them to multi-line lists by default. If the repo's code has none, turn
    off `ktlint: TrailingCommaOnCallSite` and `TrailingCommaOnDeclarationSite`.
  - `ktlint_standard_<rule> = disabled` lines: detekt's ktlint ignores them. Switch the same rule off under
    `ktlint:` (`ktlint_standard_no-wildcard-imports` is `NoWildcardImports`), then delete the line.

  detekt bundles its own ktlint, which can still differ from the repo's version in a few places (indentation
  of supertype call arguments, say). List anything you could not carry over. Update docs that name the removed
  tasks (`ktlintCheck`, `ktlintFormat` in README or CONTRIBUTING) to `detekt` and `guardrailsFormat`.
- **Gradle daemon memory:** detekt runs inside the Gradle daemon with the Kotlin Analysis API, which needs more
  Metaspace than Gradle's default 384 MB. Make sure `gradle.properties` has `org.gradle.jvmargs` with
  `-XX:MaxMetaspaceSize=1g` or more (add `org.gradle.jvmargs=-Xmx2g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8`
  if the line is missing; keep the repo's other flags).
- **"N compiler errors found during analysis":** detekt prints this in modules that use Kotlin compiler
  plugins (all-open, no-arg, JPA, Spring, kotlinx.serialization), because its analysis does not apply them. It
  does not fail the build. Leave production code alone and mention it in your report; README.md's "Known
  detekt 2 limitations" explains it.
- **Internal mirrors:** the plugin declares no repositories. In 2b the plugin build itself also needs the mirror:
  use [`init-scripts/enterprise-mirror.init.gradle.kts`](init-scripts/enterprise-mirror.init.gradle.kts).

## 3. Generate the agent files

```sh
./gradlew agentGuardrailsInit
```

It never overwrites existing files. It writes `AGENTS.md`, `.githooks/pre-commit` and `pre-push`,
`.github/workflows/agent-guardrails.yml` and `config/detekt/detekt.yml` at the repo root, and a starter Konsist
`src/archTest/kotlin/<base package>/ArchitectureTest.kt` in each Kotlin module that applies the plugin, using
that module's base package. It also runs `git config core.hooksPath .githooks`. Before 0.1.4 it used the root's
package everywhere and also wrote into Kotlin modules without the plugin (the root, a rule module): move or
delete those.
The root `config/detekt/detekt.yml` applies to every module; a module can layer its own
`config/detekt/detekt.yml` on top.

`./gradlew agentGuardrailsInit --cleanup` (0.6.0+) also writes a weekly workflow where an agent removes dead and
duplicate code and opens a small pull request. It needs an API key and a repository setting, and it costs money to
run, so do not add it on your own: describe it in your report and point the human to README.md's "Weekly cleanup".

For an existing repo, merge instead of duplicating:

- **AGENTS.md existed:** it was kept. Add the plugin's Commands, "When you are corrected" and "Rules and what
  enforces them" sections from the template (`build-logic/agent-guardrails/src/main/resources/agent-guardrails/
  templates/AGENTS.md`, or the same path in the plugin repo) with `{{...}}` placeholders filled in. Delete
  existing prose rules that a check now enforces. Keep the file under 150 lines: move reference material
  (architecture overview, tech stack, endpoints) into `docs/` and link to it, and keep commands, judgment calls
  and the rules table in AGENTS.md.
- **`config/detekt/detekt.yml` existed:** it was kept, so merge the template's header comment and settings by
  hand. Overriding a rule's `excludes` replaces detekt's default excludes (test sources), so repeat
  `'**/test/**'` and friends when you scope a rule to one more file. `ignoreAnnotated` for a framework pattern
  (Spring MVC handlers returning a view name) is fine with a comment giving the reason.
- **CLAUDE.md, `.cursor/rules`, `GEMINI.md` or similar existed:** other agents never read them, so move
  their content into AGENTS.md. Drop lines a check now enforces; a convention that could be a check is a
  candidate for step 5. Then delete `CLAUDE.md`: Claude Code reads `AGENTS.md` directly (v2.1.277+) when there
  is no `CLAUDE.md`. Keep a `CLAUDE.md` only for Claude-specific content or older Claude Code, and then start
  it with a line `@AGENTS.md`. Do not create a `CLAUDE.md` otherwise.
- **A hook manager existed:** undo the hooks path (`git config --unset core.hooksPath`), delete `.githooks/`,
  and add `./gradlew detekt` to its pre-commit stage and `./gradlew check` to its pre-push stage.
- **CI existed:** if the repo already has a build workflow, make sure it runs `check` (`./gradlew build` already
  does) and delete the generated workflow, or keep the generated one. Either way make sure checkout fetches submodules (2b). The generated workflow
  installs the JDKs the modules' toolchains ask for, with Gradle on the last one (0.1.4+; 0.1.3 always sets
  up 17): copy its `java-version` and `fromEnv` flag into the existing workflow. A job that compiles without
  testing must use `./gradlew assemble`, not `build -x test`: `check` now includes `koverVerify`, which fails
  without test results.

## 4. Get to green without weakening anything

Run `./gradlew check` and work through the failures in this order.

1. **Formatting.** Run `./gradlew guardrailsFormat`, then review the diff. It runs two passes, because some fixes only
   become possible after others (0.1.4+; on 0.1.3 run it twice). On an existing repo this can touch many
   files; commit it on its own as "Apply ktlint formatting" so reviewers can skim it. If it touched most files,
   check that you carried the repo's line length and code style over (step 2). If it changed nothing, there is
   nothing to commit.
2. **Existing detekt findings.** Do not fix hundreds of findings or loosen thresholds. Freeze them:
   `./gradlew detektBaseline` writes `config/detekt/baseline.xml` in each module, and only new violations fail
   from then on. Commit the baselines separately. For your report, count baseline entries per rule (identical
   findings in one function share an entry):
   `grep -ho '<ID>[A-Za-z]*' $(git ls-files --cached --others --exclude-standard '*baseline.xml') | sort | uniq -c | sort -rn`.
   Re-run `detektBaseline` after step 5 adds rules, so existing violations of new rules are frozen too.
   Baseline only debt. If a rule is wrong for one specific place by design (a CLI's `Main.kt` printing to
   stdout), scope it out in that module's `config/detekt/detekt.yml` with a YAML comment giving the reason.
3. **Architecture tests.** Read `ArchitectureTest`. Make it describe the architecture the repo actually
   intends: adjust `FORBIDDEN_LAYERS`, `FORBIDDEN_FRAMEWORKS` and the package names to the real layering. If
   the repo has no `domain` package (package by feature, say), the domain test is reported as skipped, not
   passed: rewrite it for the real layering (for example, JPA entities import no web or data-access code) so
   it guards something. If existing code violates
   an intended rule, add those path suffixes to the test's `GRANDFATHERED` set so new violations still fail,
   and list them for the human. Never delete a test to get green.
4. **Coverage.** Run `./gradlew koverLog --console=plain` to see each module's current line coverage; the plain
   console prints each `> Task :<module>:koverLog` header above that module's number. Use one invocation:
   Quarkus reruns its tests on every build. Architecture tests do not count toward coverage (0.1.4+; before
   that a module without tests showed coverage from its `archTest` run). Set each module's floor to its current value
   rounded down, so coverage can only go up: `agentGuardrails { minLineCoverage.set(25) }` in that module, or
   in a `subprojects` block `extensions.configure<io.github.lspahija.guardrails.AgentGuardrailsExtension> { ... }`
   with a per-module map. A floor of 0 turns the coverage check off for that module; say so in the report.
5. **Anything else.** Fix the code. If a default rule is genuinely wrong for this repo, change it in
   `config/detekt/detekt.yml` with a YAML comment giving the reason, and list it in your report.

## 5. Add repo-specific rules

The plugin only carries rules that hold in any Kotlin repo. Now find this repo's own recurring mistakes:

- Read `git log` for reverts and fix-up commits, PR review comments if you can reach them, existing
  `@Suppress` annotations, TODO/FIXME workarounds, and conventions in README/CONTRIBUTING/AGENTS.md. If there
  is no useful history (a fresh import), start from the documented conventions and the patterns the code
  follows consistently.
- For each mistake that recurs, make it impossible at the highest level that works:

| Kind of rule | Where it goes |
| --- | --- |
| Tune or switch off a default | `config/detekt/detekt.yml` |
| Ban an API, with a reason | detekt `ForbiddenImport` in `config/detekt/detekt.yml` |
| Custom code rule | a local detekt rule module, added with `detektPlugins(project(":repo-rules"))` |
| Architecture rule | a Konsist test in `src/archTest` |
| Anything else | any task wired into `check` |

For a local rule module: copy `example/repo-rules` from the plugin repo, rename the rule set, and add it with
`detektPlugins(project(":repo-rules")) { isTransitive = false }` in each Kotlin module. Do not apply the plugin
to the rule module itself, and keep it out of any shared `subprojects` block. `./gradlew check` from the root
runs its tests too. Its toolchain must not be newer than the JDK Gradle runs on (see JDK 25 in step 2).

Each failure message must say what is wrong and name the fix. Prove each new check: introduce the real mistake,
run the check, see it fail with that message, then revert the mistake. Add a row per rule to the AGENTS.md
table. The plugin's [`example/`](example) has one working rule of each kind to copy from.

## 6. Install pstack

[pstack](https://github.com/cursor/plugins/tree/main/pstack) is Lauren Tan's skill pack for this way of working.
Its `correct` skill turns repeated mistakes into checks; `create-verification-skill` teaches agents to run and
verify the app. It changes the user's agent configuration, so mention it in your report.

- **Codex:** `codex plugin marketplace add michael-denyer/pstack-claude` then
  `codex plugin add pstack@pstack-claude`.
- **Claude Code:** in a Claude Code session, `/plugin marketplace add michael-denyer/pstack-claude` then
  `/plugin install pstack@pstack-claude`. You cannot run slash commands from a shell; ask the human to.
- **Cursor:** install pstack from Cursor's plugin marketplace.

If pstack is available to you now, run `correct` on this repo to find recurring mistakes for step 5, and
`create-verification-skill` if the repo is an app or service someone can run. Use
`create-formal-verification-skill` only for a concurrency or state-machine protocol where a bug is expensive.

## 7. Verify, commit and report

- `./gradlew check` passes.
- Prove the guardrails are live: add `Thread.sleep(1)` to a production function, run `./gradlew detekt`, confirm
  it fails naming `ThreadSleep`, then revert.
- CI runs `check` and checks out submodules if you used 2b.
- Commit in reviewable steps, for example: plugin wiring and agent files; formatting; baseline; repo-specific
  rules. The order can change, but each commit should build.
- If the git hooks cannot run where you work (Gradle has no network there, say), run `check` where it does
  run, such as CI, commit with `--no-verify`, and say so in the report.

Report to the human, briefly: how the plugin is consumed (Portal or submodule at which tag); files added or
merged; every default you changed and why; legacy settings you dropped; baseline finding count per rule;
coverage floor per module; scoped exceptions and their reasons; grandfathered architecture
violations; repo-specific rules added; whether pstack was installed; and suggested follow-ups, starting with
burning down the baseline.

## Later: when the plugin is published

If you used 2b, switch to the Portal: replace `includeBuild("build-logic/agent-guardrails")` with nothing, add
`version "<release>"` to each `id("io.github.lspahija.agent-guardrails")`, then
`git submodule deinit -f build-logic/agent-guardrails && git rm -f build-logic/agent-guardrails`.
