# AGENTS.md

Instructions for any coding agent working in this repo (Codex, Claude Code, Cursor, Gemini, ...) and for humans.
Keep this file under 150 lines; `agentsMdCheck` enforces it.

## Commands

- `./gradlew agentCheck` runs every guardrail. Run it before you report a task as done. It must pass.
- `./gradlew agentFix` auto-fixes formatting findings. Run `agentCheck` again afterwards.
- `./gradlew test` runs unit tests only. `./gradlew archTest` runs architecture tests only.
- One-time setup per clone: `git config core.hooksPath .githooks` (detekt on commit, `agentCheck` on push).

## How to work here

- Every failing check names its fix. Fix the root cause. Never weaken, skip, or delete a check to get green.
- Copy patterns only from code that passes `agentCheck`. If you find an old workaround, do not imitate it.
- Do not write comments inside function bodies. Extract a well-named function or variable instead.
- Inject `java.time.Clock` instead of reading the wall clock. Never use `Thread.sleep`.
- A suppression needs `// guardrail: <reason> (expires YYYY-MM-DD)` on the line above and human approval in review.
- New production code lives under `com.example.shop`. Domain code (`com.example.shop.domain`) imports no frameworks.

## When you are corrected

If a human corrects the same kind of mistake twice, do not add another line of prose here. Make the mistake
impossible, in this order: change the design so the wrong thing cannot be written, add a type, add a detekt rule
or Konsist test whose message names the fix, add a test. Prove the new check fails on the real mistake, then add
a row to the table below. Delete prose that a check now enforces. If pstack is installed, its `correct` skill
does this for you.

## Rules and what enforces them

| Rule | Enforced by |
| --- | --- |
| Domain code imports no frameworks or adapters | `archTest`: `ArchitectureTest` |
| Production code lives under `com.example.shop` | `archTest`: `ArchitectureTest` |
| No comments in function bodies | detekt `guardrails:CommentInFunctionBody` |
| Inject a Clock; no wall-clock reads | detekt `guardrails:WallClockAccess` |
| No `Thread.sleep` | detekt `guardrails:ThreadSleep` |
| No console output in production code | detekt `guardrails:ConsoleOutput` |
| Suppressions carry a reason and an expiry | detekt `guardrails:SuppressionWithoutReason` |
| No `*Util`, `*Helper`, `*Manager` classes | detekt `guardrails:VagueClassName` |
| Formatting | detekt-formatting (ktlint); `agentFix` repairs it |
| Function and class size, complexity, nesting | detekt `complexity` rules |
| Line coverage at least 80% | Kover `koverVerify` |
| This file stays short | `agentsMdCheck` |
| Repo: money is `BigDecimal`, never `Double` | detekt `shop:MoneyAsDouble` (`repo-rules/`) |
| Repo: no `java.util.Date` or `Calendar` | detekt `ForbiddenImport` (`config/detekt/detekt.yml`) |
| Repo: lines at most 100 characters | detekt `MaxLineLength` (`config/detekt/detekt.yml`) |
| Repo: every domain file has a unit test | `archTest`: `DomainTestCoverageTest` |
