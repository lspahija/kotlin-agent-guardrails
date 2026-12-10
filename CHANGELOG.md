# Changelog

Every release of `io.github.lspahija.agent-guardrails`, newest first. Each entry ends with **Upgrade steps**:
the changes a repo that already uses the plugin must make. GitHub releases carry the same notes.

## Upgrading a repo (for agents)

1. Find the version the repo uses: the `id("io.github.lspahija.agent-guardrails") version "..."` line, or the
   `agentGuardrails` entry in `gradle/libs.versions.toml`.
2. Find the newest release: the `<release>` in
   `https://plugins.gradle.org/m2/io/github/lspahija/agent-guardrails/io.github.lspahija.agent-guardrails.gradle.plugin/maven-metadata.xml`.
   It is also the top entry below.
3. Set the newer version. Then, oldest first, apply the upgrade steps of every entry newer than the old version.
4. Run `./gradlew check` (before 0.2.0, `agentCheck`). It must pass without weakening any check. If a step says
   a check may now fail, follow that step.
5. Commit the upgrade on its own and report: the old and new versions, what each step changed, and anything you
   could not do.

## 0.2.0 (2026-12-10)

`agentCheck` read as a check an agent performs, when it only runs the deterministic guardrails.

- Every guardrail runs under Gradle's standard `./gradlew check`. The root project's `check` now runs
  `agentsMdCheck` too.
- `agentFix` is renamed to `guardrailsFormat`.
- The old names still work for now. They run the new tasks and print a warning that names the replacement.
  A later release removes them.

**Upgrade steps**

1. Replace `agentCheck` with `check` and `agentFix` with `guardrailsFormat` wherever they appear:
   - `AGENTS.md`, both in its commands and in its rule table;
   - `.githooks/pre-commit` and `.githooks/pre-push`, or the hook manager's config;
   - CI workflows;
   - human docs such as `README.md` and `CONTRIBUTING.md`.
2. In build scripts, delete a `tasks.named("agentCheck") { dependsOn(":repo-rules:check") }` block:
   `./gradlew check` from the root already runs every module's tests. Rename any other `agentCheck` reference
   there to `check`.
3. Search the repo for `agentCheck` and `agentFix`; nothing should remain.

## 0.1.6 (2026-12-08)

- Every task works with Gradle's configuration cache, and CI checks that a second run reuses it.
- In Quarkus apps, the plugin no longer causes configuration cache problems in Quarkus's own tasks.
- `agentCheck` no longer builds Quarkus apps (`quarkusBuild`) for `testNative` and `quarkusIntTest`; it runs
  the JVM tests only.

**Upgrade steps:** none.

## 0.1.5 (2026-12-08)

- `detektBaseline` and `detekt` can run in one invocation; `detekt` runs second, against the new baseline.

**Upgrade steps:** none.

## 0.1.4 (2026-12-08)

- Quarkus with a JDK 25 toolchain: Quarkus's build workers run on the toolchain while Gradle stays on JDK 21.
- `detektBaseline` works on code built for JDK 23+.
- Quarkus test tasks get a 2 GB heap unless the build sets one.
- `archTest` runs no longer count toward coverage.
- `agentGuardrailsInit` writes architecture tests only into Kotlin modules that apply the plugin, each in its
  own `basePackage`. Modules inherit `basePackage` from the root.
- The generated CI workflow installs the JDKs the toolchains need.
- `formatting:MaximumLineLength` is off; `style:MaxLineLength` reports long lines.
- `agentFix` runs two passes.

**Upgrade steps**

1. Delete workarounds the plugin now handles:
   - Quarkus `buildForkOptions { executable(...) }` and `codeGenForkOptions { executable(...) }` that point at
     the toolchain's `java`.
   - A `jvmTarget` override on `DetektCreateBaselineTask` (`detektBaseline`).
   - `maxHeapSize = "2g"` on test tasks, if it was added only for Quarkus tests under Kover.
   - A module-level `basePackage` that repeats the root's.
2. Delete baseline entries for the rule that is now off:
   `sed -i '/<ID>MaximumLineLength:/d' $(git ls-files '*baseline.xml')`.
3. Run `./gradlew check`. If a module's `koverVerify` now fails by about a point, its old number included
   `archTest` runs. Lower that floor to the newly measured value and say so in the report. This corrects the
   measurement; it is not a weakened check. If it fails by much more, stop and report instead.
4. In a multi-module build, delete architecture tests that `agentGuardrailsInit` wrote into the root project or a
   rule module that does not apply the plugin.
5. If CI still installs only JDK 17 but a module's toolchain asks for another JDK, follow "JDK 25" and "CI
   existed" in [BOOTSTRAP.md](BOOTSTRAP.md).

## 0.1.3 (2026-12-08)

- Quarkus support: the enforced Quarkus BOM, `@QuarkusTest` coverage, and linting of every source set.
- `archTest` reruns when sources change, even if the bytecode does not.
- Spring Boot: Konsist keeps its own Kotlin compiler under Spring dependency management.
- detekt's JVM target is capped at 22, so projects building for JDK 23+ work. If Gradle itself runs on JDK 25+,
  detekt fails with the fix.
- Kover 0.9.11 and Konsist 0.18.1.

**Upgrade steps**

1. Delete workarounds the plugin now handles:
   - A pinned Kover version.
   - An `archTest` block that declares the Kotlin sources as inputs.
   - A resolution strategy that keeps Konsist's Kotlin versions in `archTest` configurations.
   - A block that aligns detekt's Kotlin version.
   - A `jvmTarget` override on detekt tasks.
2. If detekt now fails because Gradle runs on JDK 25+, follow its message: `./gradlew updateDaemonJvm
   --jvm-version=21`, and see "JDK 25" in [BOOTSTRAP.md](BOOTSTRAP.md).

## 0.1.2 (2026-12-07)

- `agentGuardrailsInit` writes the starter architecture test into each Kotlin module.
- The architecture test template has a `GRANDFATHERED` set for violations that predate the guardrails.

**Upgrade steps:** if the repo has a single `src/archTest` at a root without Kotlin code, move the architecture
test into each Kotlin module.

## 0.1.1 (2026-12-07)

- `agentGuardrailsInit` runs on the root project only.
- Modules layer the root `config/detekt/detekt.yml` before their own.
- The generated CI workflow checks out submodules.
- No generated `CLAUDE.md`: Claude Code reads `AGENTS.md` directly (v2.1.277+).
- New [BOOTSTRAP.md](BOOTSTRAP.md) playbook.

**Upgrade steps**

1. Delete per-module copies of `AGENTS.md`, `.githooks/` and the generated CI workflow; keep the root's.
2. Delete a `CLAUDE.md` that only contains `@AGENTS.md`, unless the team uses Claude Code older than v2.1.277.

## 0.1.0 (2026-12-05)

First release: `agentCheck`, detekt with ktlint formatting and the `guardrails` rule set, Konsist architecture
tests, Kover coverage, `agentsMdCheck` and `agentGuardrailsInit`.
