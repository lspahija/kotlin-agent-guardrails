# AGENTS.md

Instructions for coding agents (Codex, Claude Code, Cursor, ...) working on the guardrails plugin itself.

## Commands

- `./gradlew build` builds the plugin and runs rule unit tests and TestKit functional tests against the newest
  supported Gradle, Kotlin, JDK and Quarkus (needs JDK 17 and 21). Must pass. CI also runs them against the
  oldest supported versions; the `test*Version` properties in `gradle.properties` show how.
- `(cd example && ./gradlew check)` runs the plugin against the example repo. Must pass.
- `scripts/verify-example-mutations.sh` proves each repo-level guardrail fails on a real mistake. Must pass.

## Layout

- `detekt-rules/` holds the custom detekt rule set (`guardrails`). Its jar is bundled inside the plugin jar.
- `src/main/kotlin` holds the Gradle convention plugin and its tasks.
- `src/main/resources/agent-guardrails/` holds the default detekt config and the files `agentGuardrailsInit` writes.
- `src/functionalTest` proves each guardrail end to end on a real Gradle build.
- `example/` is a consumer repo: `agentGuardrailsInit` output plus one repo-specific rule of each kind.
- `init-scripts/` holds the enterprise mirror init script, which CI exercises.
- `BOOTSTRAP.md` is the playbook agents follow to set up a consumer repo. Update it when setup steps change.
- `CHANGELOG.md` gets an entry for every release, ending with the upgrade steps a consumer repo needs (or "none").

## Adding a rule

1. Write the rule in `detekt-rules`. Its message must say what is wrong and name the fix.
2. Add unit tests: one that fires on the real mistake, one that stays quiet on the correct code.
3. Register it in `GuardrailsRuleSetProvider`, `detekt-rules/src/main/resources/config/config.yml` and
   `src/main/resources/agent-guardrails/detekt.yml`.
4. Add it to the functional test that checks fix-naming messages, the AGENTS.md template table, and README.md.
5. Re-render `example/AGENTS.md` from the template if the table changed.

## Rules for this repo

- Default rules must hold in almost any Kotlin repo. Repo-specific rules belong in the consuming repo.
- The plugin must never declare repositories; consumers control resolution (enterprise mirrors).
- Never ship a check you have not seen fail on a real mistake.
- Before a release, run the release candidate on a real consumer repo, built from source, and compare its
  baseline entry counts per rule with the previous release. A rule that drops to zero is a bug until proven
  otherwise; 0.3.0 shipped with about 50 rules silently skipped.
