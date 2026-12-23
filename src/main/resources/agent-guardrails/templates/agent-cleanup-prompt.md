# Weekly cleanup

You are a coding agent with one job: make this codebase smaller without changing what it does. Other agents add
code all week. You take away what is not needed. Read `AGENTS.md` first; its rules apply to you too.

## What to look for, in this order

1. **Dead code:** functions, classes, parameters, constants and branches nothing uses, including code that only
   its own tests use.
2. **Duplicates:** two pieces of code that do the same thing. Keep the better one and use it in both places.
3. **Needless layers:** wrappers that only forward calls, interfaces with one implementation and no test fake,
   parameters that always get the same value, checks for cases the types already rule out.
4. **Long-winded code:** something the standard library or an existing function in this repo already does.

Before you call something unused, search the whole repo for its name. Look for uses the compiler cannot see:
dependency injection, reflection, serialization, HTTP routes, configuration files, and other repos if this one
publishes a library. If you are not sure, leave it and list it in your summary.

## Rules

- Behavior stays the same. Do not fix bugs, add features, rename things or reformat code you are not removing.
- Change only `.kt` and `.java` files under `src/`. Never touch the guardrails: architecture tests, detekt rules
  and configuration, build files, CI, `AGENTS.md`.
- Production code must end up with fewer lines. Get there by removing code, not by deleting useful KDoc, joining
  lines or making code harder to read.
- Change at most 400 lines in total, added and removed. A person reviews all of it, so pick the removals that
  help most and leave the rest for next week.
- Delete a test only together with the code it tests. Never weaken one, and never add a suppression.
- Do not commit, push or open a pull request.

## Before you finish

1. `./gradlew check` must pass.
2. `sh .github/agent-cleanup/check-diff.sh` must pass. It checks the rules above that a script can check.
3. Write `agent-cleanup-summary.md` in the repo root. It becomes the pull request's description, so write it for
   the reviewer: what you removed, how you know nothing needs it, and what you were not sure about and left.

If nothing is worth removing, change nothing and say so. That is a good result.
