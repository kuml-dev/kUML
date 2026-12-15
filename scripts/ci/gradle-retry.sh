#!/usr/bin/env bash
# Runs ./gradlew with the given arguments and retries only on network failures.
#
# Usage: scripts/ci/gradle-retry.sh <logfile> <gradlew-args...>
#
# Dependency downloads from Maven Central / the Gradle plugin portal fail now and then with HTTP 429
# or "Could not resolve/download" (never a code failure). Up to 3 attempts in total, 60 s apart.
# A real test failure ("tests completed" / "There were failing tests") is never retried.
# The log stays local to the runner; nothing but Gradle's own output is written to it.
set -o pipefail

if [ "$#" -lt 2 ]; then
  echo "usage: $0 <logfile> <gradlew-args...>" >&2
  exit 2
fi

log="$1"
shift
gradlew="${GRADLEW:-./gradlew}"
pause="${RETRY_PAUSE_SECONDS:-60}"
max_attempts=3
attempt=1

while true; do
  if "$gradlew" "$@" 2>&1 | tee "$log"; then
    exit 0
  fi
  if [ "$attempt" -lt "$max_attempts" ] \
     && grep -qE "Too Many Requests|Could not (resolve|download|get|find)|Connection (reset|timed out)|Read timed out" "$log" \
     && ! grep -qE "tests completed|There were failing tests" "$log"; then
    attempt=$((attempt + 1))
    echo "::warning::Network failure while resolving dependencies; retrying (attempt $attempt of $max_attempts) in ${pause} s"
    sleep "$pause"
    continue
  fi
  exit 1
done
