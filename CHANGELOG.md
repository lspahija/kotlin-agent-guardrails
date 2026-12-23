# Changelog

Every release of `io.github.lspahija.agent-guardrails`, newest first. Each entry ends with **Upgrade steps**:
the changes a repo that already uses the plugin must make. GitHub releases carry the same notes.

## Upgrading a repo (for agents)

1. Find the version the repo uses: the `id("io.github.lspahija.agent-guardrails") version "..."` line, or the
   `agentGuardrails` entry in `gradle/libs.versions.toml`.
2. Find the newest release: the top entry below. The Plugin Portal lists it too, as `<release>` in
   `https://plugins.gradle.org/m2/io/github/lspahija/agent-guardrails/io.github.lspahija.agent-guardrails.gradle.plugin/maven-metadata.xml`,
   and so does https://github.com/lspahija/kotlin-agent-guardrails/releases.
3. Set the newer version. Then, oldest first, apply the upgrade steps of every entry newer than the old version.
4. Run `./gradlew check` (before 0.2.0, `agentCheck`). It must pass without weakening any check. If a step says
   a check may now fail, follow that step.
5. Commit the upgrade on its own and report: the old and new versions, what each step changed, and anything you
   could not do.

## 0.6.0 (unreleased)

- `./gradlew agentGuardrailsInit --cleanup` adds a weekly GitHub Actions workflow where an agent (Codex or Claude
  Code) removes dead and duplicate code and opens one small pull request. A script checks that the patch only
  touches source files, leaves the guardrails alone, shrinks production code and stays under 400 changed lines, and
  `./gradlew check` must pass on it. It is opt-in; without `--cleanup`, `agentGuardrailsInit` writes what it did
  before.

**Upgrade steps:** none. The cleanup needs an API key and a repository setting, so add it only if the human asks:
see README.md's "Weekly cleanup".

## 0.5.0 (2026-12-14)

detekt 2.0.0-alpha.7 replaces 2.0.0-alpha.8. alpha.8 depends on JetBrains' Kotlin Analysis API 2.5.0 artifacts
(`kotlin-analysis-api-implementation`, `kotlin-analysis-api-intellij-implementation-components`), which some
enterprise repository proxies quarantine, so the plugin could not resolve there. alpha.7 analyses code with its
own copy of the Kotlin 2.4 Analysis API. Every guardrail and test passes unchanged, Kotlin 2.5 projects included.

- detekt's bundled ktlint is older. With `ktlint_official`, a class whose constructor carries an annotation
  (`class Service @Inject constructor(...)`) gets its whole body indented one more level, and a few long string
  templates wrap differently.
- `RedundantExplicitOperatorCall`, new in alpha.8, does not exist in alpha.7.

**Upgrade steps.** Coming from 0.2.x or older, the 0.3.0 and 0.4.0 steps already cover this release (they say
"the plugin's detekt", which is now alpha.7); skip these. Coming from 0.3.0, 0.4.0 or 0.4.1:

1. A local rule module (`repo-rules`): set `dev.detekt:detekt-api` and `dev.detekt:detekt-test` to
   `2.0.0-alpha.7`. Rules that only use the PSI compile unchanged. Rules that call `analyze` use alpha.7's
   Analysis API packages, which alpha.8 had moved.
2. Delete `RedundantExplicitOperatorCall` from `config/detekt/detekt.yml` if it is there. `./gradlew detekt`
   names any other key alpha.7 does not know.
3. Run `./gradlew guardrailsFormat`, review the diff and commit it on its own. Expect the changes above and
   little else.
4. Regenerate the baselines with `./gradlew detektBaseline` and compare the counts per rule (the command is in
   0.3.0 step 7). Expect them to stay almost the same; report any rule that changes by more than a few.
5. Run `./gradlew check`.

## 0.4.1 (2026-12-14)

- `guardrailsFormat` turns off detekt's built-in rule sets: it runs ktlint and the plugin rule sets (`guardrails`
  and a repo's own). It no longer prints every finding of detekt's built-in rules, twice, as `e:` lines, and it
  runs faster.
- Docs: README's "Known detekt 2 limitations", and upgrade steps that work in order for a repo jumping from
  0.2.x or older straight to 0.4.x.

**Upgrade steps:** none.

## 0.4.0 (2026-12-14)

Fixes 0.3.0, which silently stopped running about 50 default rules, and removes workarounds. 0.3.1 was never
published; its changes ship here.

- detekt 2 runs a task without a classpath in "light" mode, which skips every rule that needs type information
  (the Analysis API) without a warning: `LongParameterList`, `UnusedImport`, `UnusedParameter`,
  `UnusedPrivateFunction`, `UnusedVariable`, `UseCheckOrError`, `SpreadOperator` and others. `detekt` and
  `detektBaseline` now get every source set's compiled classes and compile classpath, so they run every rule.
  They compile the code first. They resolve types against `main`'s classpath first, then `test`'s, then the
  other source sets'. This also turns on rules that needed type resolution in detekt 1.x, which 0.2.0 and older
  never ran (`UseOrEmpty`, `UnnecessarySafeCall`, ...), so expect new findings even coming from 0.2.x.
- With type information, detekt needs more Metaspace than the Gradle daemon's default 384 MB once it has run a
  few times in one daemon ("OutOfMemoryError: Metaspace"); see the 0.3.0 upgrade steps. The bundled rules jar
  now lives at one path under the Gradle user home, so detekt keeps one class loader per daemon, not one per
  module.
- In modules that use Kotlin compiler plugins (all-open, no-arg, JPA, Spring, kotlinx.serialization), detekt
  prints "There were N compiler errors found during analysis. This affects accuracy of reporting." detekt 2 does
  not apply compiler plugins ([detekt#7531](https://github.com/detekt/detekt/issues/7531)); for all-open it
  reports classes that extend an entity or bean as extending a final class. It does not fail the build. Leave
  production code alone (no `open` modifiers to silence it).
- Removed the deprecated `agentCheck` and `agentFix` aliases from 0.2.0. Use `check` and `guardrailsFormat`.
- `koverVerify` is always part of `check`. A `minLineCoverage` of 0 turns its rule off instead of leaving the task
  out of the build.
- Quarkus test tasks get their 2 GB heap without `afterEvaluate`; a heap the build script sets still wins. If a
  Quarkus version lacks `buildForkOptions` or `codeGenForkOptions`, the plugin warns with the fix.
- `extractAgentGuardrails` is up to date until the plugin changes, instead of running on every build.
- The starter architecture test declares `GRANDFATHERED = emptySet<String>()`; `UseEmptyCounterpart`, one of
  the rules that runs again, flags the old `setOf<String>()`.

**Upgrade steps**

1. Coming from 0.3.0 only (from 0.2.x or older, the 0.3.0 steps already did this): do 0.3.0 step 1 (Metaspace),
   then regenerate the baselines and report the counts per rule as in 0.3.0 step 7. Rules that 0.3.0 skipped run
   again, so expect entries to come back.
2. Replace any remaining `agentCheck` with `check` and `agentFix` with `guardrailsFormat` (see 0.2.0).
3. Fix rather than baseline what is trivial to fix, such as `setOf<String>()` in an architecture test
   (`emptySet<String>()`) or `x ?: ""` (`x.orEmpty()`), then regenerate the baselines once more if you fixed any.
4. Run `./gradlew check`.

## 0.3.0 (2026-12-12)

detekt 2.0.0-alpha.8 replaces 1.23.8. detekt's maintainers recommend 2.0 although it is still an alpha: it
supports current Kotlin (1.23.8 was built against Kotlin 2.0) and runs while Gradle runs on JDK 25.

Do not stop at 0.3.0: it skips about 50 rules (fixed in 0.4.0). Its upgrade steps assume you set 0.4.0 or newer.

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
  `ktlint_code_style`, so a repo on another style gets a large formatting change unless it sets the style
  (step 5).

**Upgrade steps.** Do them in this order: formatting must come before the new baseline, or the baseline freezes
hundreds of findings that `guardrailsFormat` would fix.

1. Give the Gradle daemon room for detekt's Analysis API. In `gradle.properties` (committed, so CI uses it too),
   make sure `org.gradle.jvmargs` sets `-XX:MaxMetaspaceSize=1g` or more; if the line is missing, add
   `org.gradle.jvmargs=-Xmx2g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8`. Keep any other flags it has.
2. Search build scripts (`*.gradle.kts`, `buildSrc`, `build-logic`) for `io.gitlab.arturbosch.detekt`. Those
   classes are gone, so the scripts no longer compile. Delete `jvmTarget`, `jdkHome` and `classpath` overrides on
   `Detekt` or `DetektCreateBaselineTask`: detekt 2 takes them from the Kotlin compile options and the
   toolchain, and the plugin sets the classpath. Rename anything else to `dev.detekt.gradle.*`; its properties are
   now Gradle `Property`s, so assign with `.set(...)`.
3. Port a local rule module (`repo-rules`) to `dev.detekt:detekt-api` and `dev.detekt:detekt-test` at the same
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
4. Port `config/detekt/detekt.yml` (root and per module) with detekt's
   [migration guide](https://detekt.dev/docs/next/introduction/migration):
   - `formatting:` becomes `ktlint:`;
   - `threshold` keys become `allowed...` keys holding the old value minus one, e.g. `LongMethod: threshold: 60`
     becomes `allowedLines: 59`;
   - renamed rules: `UnusedImports` is `UnusedImport`, `UnusedPrivateMember` is split into
     `UnusedPrivateFunction` and `UnusedVariable`, and others listed in the guide;
   - renamed keys, e.g. `ForbiddenImport`'s `imports` is `forbiddenImports`;
   - a top-level `build:` block (`maxIssues`) is gone: every finding already fails the build.
   `./gradlew detekt` names any key it does not recognise.
5. Keep the repo's code style, so the formatting commit stays small. Under `ktlint:` in
   `config/detekt/detekt.yml`, set `code_style:` to the repo's style: `.editorconfig`'s `ktlint_code_style`, or
   `ktlint_official` (ktlint's default since 1.0) if the repo used ktlint without setting one. `intellij_idea`
   and `android_studio` need nothing more. `ktlint_official` also needs the rules whose detekt defaults override
   the style:
   ```yaml
   ktlint:
     code_style: 'ktlint_official'
     ClassSignature:
       forceMultilineWhenParameterCountGreaterOrEqualThan: '1'
     FunctionSignature:
       forceMultilineWhenParameterCountGreaterOrEqualThan: 2
       functionBodyExpressionWrapping: 'multiline'
   ```
   (ClassSignature takes a string, FunctionSignature a number.)
6. Run `./gradlew guardrailsFormat` and look at the diff. If most of it adds trailing commas, the repo does not
   use them: revert, turn off `TrailingCommaOnCallSite` and `TrailingCommaOnDeclarationSite` under `ktlint:`,
   and run it again. Commit the formatting on its own. An empty diff needs no commit.
7. Regenerate every baseline: `./gradlew detektBaseline` (it overwrites the old files), then commit them. 1.x
   entries no longer match, so without this every finding they hid fails `check`. The ID format changed too
   (`File.kt$Class$` is now `File.kt:Class$`), so compare counts, not lines: before and after, run
   `git show HEAD:<file> | grep -o '<ID>[A-Za-z]*' | sort | uniq -c` and `grep -o '<ID>[A-Za-z]*' <file> | sort | uniq -c`
   for each `baseline.xml`. Report the rules that gained entries and the rules that dropped, especially to zero.
   detekt 2's looser defaults explain some drops; a rule that drops to zero is suspect until explained.
8. In `AGENTS.md`, the rule table's formatting row becomes
   ``| Formatting | detekt's ktlint rules; `guardrailsFormat` repairs them |``. Elsewhere in the docs, rename
   `formatting` to `ktlint` and `detekt-formatting (ktlint)` to `detekt's ktlint rules`, and update `@Suppress`
   annotations that name renamed rules.
9. If Gradle was moved to JDK 21 only because detekt 1.23 could not run on 25, move it back or at least fix
   what says so. Moving back means: `./gradlew updateDaemonJvm --jvm-version=25`; CI installs only JDK 25 again
   and drops the `org.gradle.java.installations.fromEnv` setting; a rule module's `jvmToolchain(21)` and its
   comment go. Either way, delete AGENTS.md lines and CI comments saying detekt cannot run on JDK 25.
10. Run `./gradlew check`.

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
