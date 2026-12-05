# AGENTS.md

Instructions for coding agents (Codex, Claude Code, Cursor, ...) working on the guardrails plugin itself.

## Commands

- `./gradlew build` builds the plugin and runs rule unit tests and TestKit functional tests. Must pass.
- `./gradlew -p example agentCheck` runs the plugin against the example project. Must pass.

## Layout

- `detekt-rules/` holds the custom detekt rule set (`guardrails`). Its jar is bundled inside the plugin jar.
- `src/main/kotlin` holds the Gradle convention plugin and its tasks.
- `src/main/resources/agent-guardrails/` holds the default detekt config and the files `agentGuardrailsInit` writes.
- `src/functionalTest` proves each guardrail end to end on a real Gradle build.
- `example/` is a consumer project kept in the state `agentGuardrailsInit` produces.

## Adding a rule

1. Write the rule in `detekt-rules`. Its message must say what is wrong and name the fix.
2. Add unit tests: one that fires on the real mistake, one that stays quiet on the correct code.
3. Register it in `GuardrailsRuleSetProvider`, `detekt-rules/src/main/resources/config/config.yml` and
   `src/main/resources/agent-guardrails/detekt.yml`.
4. Add it to the functional test that checks fix-naming messages, the AGENTS.md template table, and README.md.
5. Re-render `example/AGENTS.md` from the template if the table changed.

## Rules for this repo

- Default rules must hold in almost any Kotlin repo. Repo-specific rules belong in the consuming repo.
- Never ship a check you have not seen fail on a real mistake.
