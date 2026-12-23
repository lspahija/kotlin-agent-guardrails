#!/bin/sh
# Decides whether a cleanup is safe to put in front of a reviewer: it only touches source files, production code
# gets smaller, and it is short enough to read. Never changes the working tree or the git index.
#
# Usage: check-diff.sh           checks the uncommitted changes
#        check-diff.sh <patch>   checks a patch against HEAD
set -eu

MAX_CHANGED_LINES=400
SUMMARY=agent-cleanup-summary.md

patch=
if [ $# -gt 0 ]; then
  patch=$(cd "$(dirname "$1")" && pwd)/$(basename "$1")
fi
cd "$(git rev-parse --show-toplevel)"

# A throwaway index and object store, so this also works where an agent's sandbox makes .git read-only.
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
GIT_ALTERNATE_OBJECT_DIRECTORIES=$(cd "$(git rev-parse --git-path objects)" && pwd)
GIT_OBJECT_DIRECTORY=$work/objects
GIT_INDEX_FILE=$work/index
export GIT_ALTERNATE_OBJECT_DIRECTORIES GIT_OBJECT_DIRECTORY GIT_INDEX_FILE
mkdir "$GIT_OBJECT_DIRECTORY"

git read-tree HEAD
if [ -n "$patch" ]; then
  git apply --cached "$patch"
else
  git add --all -- . ":(exclude)$SUMMARY"
fi

# Modules that hold detekt rules, one directory per line.
git ls-tree -r --name-only HEAD | sed -n 's#src/[^/]*/resources/META-INF/services/.*RuleSetProvider$##p' > "$work/rules"

git -c core.quotePath=false diff --cached --no-renames --numstat HEAD | awk -F '\t' -v max="$MAX_CHANGED_LINES" -v rules="$work/rules" '
  function fail(message) { print "agent-cleanup: " message | "cat >&2"; failed = 1 }
  function guardrail(path,   module) {
    if (path ~ /(^|\/)src\/archTest\// || path ~ /(^|\/)(buildSrc|build-logic)\//) return 1
    for (module in ruleModules) if (index(path, module) == 1) return 1
    return 0
  }
  BEGIN { while ((getline module < rules) > 0) ruleModules[module] = 1 }
  $1 == "-" || $3 !~ /(^|\/)src\/[^\/]+\/.*\.(kt|java)$/ {
    fail($3 " is not a source file. A cleanup changes only .kt and .java files under src/; undo this change.")
    next
  }
  guardrail($3) {
    fail($3 " is a guardrail. A cleanup never changes the checks it has to pass; undo this change.")
    next
  }
  $3 ~ /(^|\/)src\/main\// { added += $1; removed += $2; next }
  { testAdded += $1; testRemoved += $2 }
  END {
    changed = added + removed + testAdded + testRemoved
    if (removed <= added)
      fail("production code gains " added + 0 " lines and loses " removed + 0 ". A cleanup must remove more than it adds; delete code or leave it alone.")
    if (changed > max)
      fail(changed " changed lines (max " max "). Keep the removals that help most and leave the rest for next week.")
    if (failed) exit 1
    printf "Production code: %d lines removed, %d added. Tests: %d removed, %d added.\n", removed, added, testRemoved, testAdded
  }'
