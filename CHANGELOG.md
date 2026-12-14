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

## 0.4.0 (2026-12-14)

A cleanup release: fewer workarounds, the same guardrails.

- Removed the deprecated `agentCheck` and `agentFix` aliases from 0.2.0. Use `check` and `guardrailsFormat`.
- `koverVerify` is always part of `check`. A `minLineCoverage` of 0 turns its rule off instead of leaving the task
  out of the build. The floor is now read lazily, without `afterEvaluate`.
- detekt resolves types against `main`'s classpath first, then `test`'s, then the other source sets'. Before, the
  source sets came in alphabetical order, so `archTest`'s dependencies (Konsist brings a Kotlin compiler) came
  ahead of production code's.
- Quarkus test tasks get their 2 GB heap without `afterEvaluate`; a heap the build script sets still wins. If a
  Quarkus version lacks `buildForkOptions` or `codeGenForkOptions`, the plugin warns with the fix instead of
  logging at info level.
- `extractAgentGuardrails` is up to date until the plugin changes, instead of running on every build.

**Upgrade steps**

1. Replace any remaining `agentCheck` with `check` and `agentFix` with `guardrailsFormat` (see 0.2.0).
2. Run `./gradlew check`.

## 0.3.1 (not published; its changes ship in 0.4.0)

0.3.0 silently stopped running about 50 default rules. detekt 2 runs a task without a classpath in "light" mode,
which skips every rule that needs type information (the Analysis API) without a warning: `LongParameterList`,
`UnusedImport`, `UnusedParameter`, `UnusedPrivateFunction`, `UnusedVariable`, `UseCheckOrError`,
`SpreadOperator` and others.

- `detekt` and `detektBaseline` now get every source set's compiled classes and compile classpath, so they run
  in "full" mode with every rule. They compile the code first.
- `guardrailsFormat` still runs in light mode, which is all formatting needs.
- The bundled rules jar now lives at one path under the Gradle user home, shared by every module, so detekt
  keeps one class loader per daemon instead of one per module. With type resolution, a loader per module ran
  the Gradle daemon out of Metaspace.
- detekt runs inside the Gradle daemon, and the Analysis API needs more Metaspace than Gradle's default 384 MB
  once detekt has run a few times in one daemon ("OutOfMemoryError: Metaspace").
- The starter architecture test declares `GRANDFATHERED = emptySet<String>()`; `UseEmptyCounterpart`, one of
  the rules that runs again, flags the old `setOf<String>()`.

**Upgrade steps**

1. Give the Gradle daemon room for the Analysis API. In `gradle.properties`, make sure `org.gradle.jvmargs` sets
   `-XX:MaxMetaspaceSize=1g` or more; if the line is missing, add
   `org.gradle.jvmargs=-Xmx2g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8`. Keep any other flags it has.
2. Run `./gradlew check`. Rules that 0.3.0 skipped run again, so findings appear that the 0.3.0 baseline does
   not hold. Regenerate the baselines with `./gradlew detektBaseline` and report the entries per rule that came
   back. If you are coming from 0.2.x, the 0.3.0 steps below already regenerate them with this version.
   Fix rather than baseline what is trivial to fix, such as `setOf<String>()` in an architecture test
   (`emptySet<String>()`).

## 0.3.0 (2026-12-12)

detekt 2.0.0-alpha.8 replaces 1.23.8. detekt's maintainers recommend 2.0 although it is still an alpha: it
supports current Kotlin (1.23.8 was built against Kotlin 2.0) and runs while Gradle runs on JDK 25.

- The guardrails run while Gradle itself runs on JDK 25. The JDK 25 error that named
  `updateDaemonJvm --jvm-version=21` is gone, and detekt's JVM target is no longer capped.
- The default config uses detekt 2's names (`ktlint` rule set, `allowed...` limits, `UnusedImport`,
  `UnusedPrivateFunction`) with the plugin's limits unchanged.
- detekt 2's own defaults changed too. Some rules are looser: `MagicNumber` ignores numbers in property and
  local-variable declarations, `DestructuringDeclarationWithTooManyEntries` allows 5 instead of 3, and
  `TooManyFunctions` accepts 11 functions where it used to stop at 10. Some are new, such as
  `StringShouldBeRawString`.
- detekt's ktlint rules default to the `intellij_idea` code style and turn on more rules than 1.23 did
  (`ClassSignature`, `FunctionSignature`, `FunctionExpressionBody`, `BinaryExpressionWrapping`,
  `BlankLineBetweenWhenConditions`, trailing commas, ...). They do not read `.editorconfig`'s
  `ktlint_code_style`, so expect a large formatting change unless you set the style (step 3).
- 0.3.0 runs detekt without type information, which skips about 50 rules; 0.3.1 fixes that. Upgrade to 0.3.1.

**Upgrade steps.** Do them in this order: formatting must come before the new baseline, or the baseline freezes
hundreds of findings that `guardrailsFormat` would fix.

1. Port a local rule module (`repo-rules`) to `dev.detekt:detekt-api` and `dev.detekt:detekt-test` at the same
   version as the plugin's detekt:
   - pass the description to `Rule(config, "...")` and delete the `issue` override (`Issue`, `Debt`,
     `Severity` go away);
   - report `Finding(entity, message)` instead of `CodeSmell(issue, entity, message)`;
   - in the provider, `override val ruleSetId = RuleSetId("...")` (a `RuleSetId`, not a `String`), and
     `override fun instance(): RuleSet = RuleSet(ruleSetId, listOf(::MyRule))` (no `config` parameter);
   - rename `META-INF/services/io.gitlab.arturbosch.detekt.api.RuleSetProvider` to
     `dev.detekt.api.RuleSetProvider`;
   - change imports from `io.gitlab.arturbosch.detekt` to `dev.detekt` (the test helper is `dev.detekt.test.lint`),
     and `org.jetbrains.kotlin.com.intellij` to `com.intellij`.
   The plugin repo's `example/repo-rules` shows the result. Kotlin 2.4 or newer can compile against it.
2. Port `config/detekt/detekt.yml` (root and per module) with detekt's
   [migration guide](https://detekt.dev/docs/next/introduction/migration):
   - `formatting:` becomes `ktlint:`;
   - `threshold` keys become `allowed...` keys holding the old value minus one, e.g. `LongMethod: threshold: 60`
     becomes `allowedLines: 59`;
   - renamed rules: `UnusedImports` is `UnusedImport`, `UnusedPrivateMember` is split into
     `UnusedPrivateFunction` and `UnusedVariable`, and others listed in the guide;
   - renamed keys, e.g. `ForbiddenImport`'s `imports` is `forbiddenImports`;
   - a top-level `build:` block (`maxIssues`) is gone: every finding already fails the build.
   `./gradlew detekt` names any key it does not recognise.
3. Keep the repo's code style, so the formatting commit stays small. Under `ktlint:` in
   `config/detekt/detekt.yml`, set `code_style:` to the repo's style (`.editorconfig`'s `ktlint_code_style`;
   ktlint's default since 1.0 is `ktlint_official`). For `ktlint_official`, also set the rules whose detekt
   defaults override the style:
   ```yaml
   ktlint:
     code_style: 'ktlint_official'
     ClassSignature:
       forceMultilineWhenParameterCountGreaterOrEqualThan: '1'
     FunctionSignature:
       forceMultilineWhenParameterCountGreaterOrEqualThan: 2
       functionBodyExpressionWrapping: 'multiline'
   ```
   (ClassSignature takes a string, FunctionSignature a number.) If the repo's code has no trailing commas on
   multi-line lists, also turn off `TrailingCommaOnCallSite` and `TrailingCommaOnDeclarationSite`.
4. Run `./gradlew guardrailsFormat`, then review the diff and commit it on its own. It prints every remaining
   finding as an `e:` line; look at the diff, not that output.
5. Regenerate every baseline: `./gradlew detektBaseline` (it overwrites the old files), then commit them. 1.x
   entries no longer match, so without this every finding they hid fails `check`. Report the entries per rule
   before and after, in both directions: rules that gained entries and rules that dropped, especially to zero.
   detekt 2's looser defaults explain some drops; a rule that drops to zero on 0.3.0 was skipped (see 0.3.1).
6. Rename `formatting` to `ktlint` and `detekt-formatting (ktlint)` to `detekt's ktlint rules` in `AGENTS.md`
   and other docs, and `@Suppress` annotations that name renamed rules.
7. If Gradle was moved to JDK 21 only because detekt 1.23 could not run on 25, move it back or at least fix
   what says so. Moving back means: `./gradlew updateDaemonJvm --jvm-version=25`; CI installs only JDK 25 again
   and drops the `org.gradle.java.installations.fromEnv` setting; a rule module's `jvmToolchain(21)` and its
   comment go. Either way, delete AGENTS.md lines and CI comments saying detekt cannot run on JDK 25.
8. Run `./gradlew check`.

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
