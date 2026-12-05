#!/usr/bin/env bash
# Proves the guardrails catch real mistakes in a real consumer repo.
#
# Each mutant copies example/ to a temp dir, adds exactly one mistake, runs one Gradle task, and
# asserts that the task fails with a message naming the fix. This covers the repo-level extension
# points (detekt overrides, ForbiddenImport, a local detekt rule module, repo Konsist tests) as well
# as plugin defaults still being active alongside them.
#
# Usage: scripts/verify-example-mutations.sh            (from anywhere; needs JDK 17+)
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
FAILURES=0

mutant() {
  local name=$1 task=$2 expected=$3 file=$4 content=$5
  local dir="$WORK/$name"
  mkdir -p "$dir"
  (cd "$ROOT/example" && tar --exclude=build --exclude=.gradle --exclude=.kotlin -cf - .) | (cd "$dir" && tar -xf -)
  sed -i.bak "s#includeBuild(\"..\")#includeBuild(\"$ROOT\")#" "$dir/settings.gradle.kts"
  mkdir -p "$dir/$(dirname "$file")"
  printf '%s\n' "$content" > "$dir/$file"

  echo "--- mutant '$name': expecting '$task' to fail with: $expected"
  if (cd "$dir" && ./gradlew "$task" --console=plain > "$dir/output.log" 2>&1); then
    echo "FAIL [$name]: '$task' passed, but the mistake in $file should have failed it."
    FAILURES=$((FAILURES + 1))
  elif grep -qF -- "$expected" "$dir/output.log"; then
    echo "ok   [$name]"
  else
    echo "FAIL [$name]: '$task' failed, but not with the expected message. Last lines:"
    grep -v -E '^\s+at |^\s+\.\.\. [0-9]+ more' "$dir/output.log" | tail -n 60
    FAILURES=$((FAILURES + 1))
  fi
}

mutant "repo-override-beats-plugin-default" detekt "MaxLineLength" \
  "src/main/kotlin/com/example/shop/domain/Policy.kt" \
'package com.example.shop.domain

const val RETURN_POLICY = "Returns are accepted within thirty days of purchase with the original receipt."'

mutant "repo-forbidden-import" detekt "Use java.time.Instant from the injected Clock." \
  "src/main/kotlin/com/example/shop/domain/Stamp.kt" \
'package com.example.shop.domain

import java.util.Date

class Stamp(val issuedAt: Date)'

mutant "repo-local-detekt-rule" detekt "In this repo money is java.math.BigDecimal" \
  "src/main/kotlin/com/example/shop/domain/Coupon.kt" \
'package com.example.shop.domain

data class Coupon(val code: String, val amount: Double)'

mutant "repo-konsist-test" archTest "has no unit test DiscountTest.kt" \
  "src/main/kotlin/com/example/shop/domain/Discount.kt" \
'package com.example.shop.domain

import java.math.BigDecimal

class Discount(private val percent: Int) {
    fun applyTo(amount: BigDecimal): BigDecimal = amount.multiply(BigDecimal(100 - percent)).movePointLeft(2)
}'

mutant "plugin-default-still-active" detekt "wait on the real condition" \
  "src/main/kotlin/com/example/shop/domain/Retry.kt" \
'package com.example.shop.domain

fun pause(milliseconds: Long) = Thread.sleep(milliseconds)'

mutant "plugin-arch-test-still-active" archTest "Domain code must stay framework-free" \
  "src/main/kotlin/com/example/shop/domain/Persistence.kt" \
'package com.example.shop.domain

import java.sql.Connection

class Persistence(private val connection: Connection) {
    fun isOpen(): Boolean = !connection.isClosed
}'

if [ "$FAILURES" -gt 0 ]; then
  echo "$FAILURES mutant(s) were not caught as expected."
  exit 1
fi
echo "All mutants were caught with fix-naming messages."
