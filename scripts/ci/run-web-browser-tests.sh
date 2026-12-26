#!/usr/bin/env bash
# Runs the Playwright browser tests of kuml-web against a freshly started server. Used by CI and locally.
#
# Prerequisites: `./gradlew :kuml-web:installDist`, `npm ci` in kuml-web and the Chromium headless shell.
# Usage: scripts/ci/run-web-browser-tests.sh [playwright-args...]
# KUML_WEB_TEST_OUTPUT sets the output directory (default: kuml-web/tests/.output).
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
out="${KUML_WEB_TEST_OUTPUT:-$root/kuml-web/tests/.output}"
case "$out" in
  /*) ;;
  *) out="$PWD/$out" ;;
esac
bin="$root/kuml-web/build/install/kuml-web/bin/kuml-web"
url="http://127.0.0.1:8080"
log="$out/kuml-web.log"
server_pid=""

http() {
  curl --noproxy '*' --silent "$@"
}

cleanup() {
  status=$?
  if [ -n "$server_pid" ]; then
    kill "$server_pid" 2>/dev/null || true
    for _ in $(seq 1 10); do
      kill -0 "$server_pid" 2>/dev/null || break
      sleep 1
    done
    kill -9 "$server_pid" 2>/dev/null || true
    wait "$server_pid" 2>/dev/null || true
  fi
  if [ "$status" -ne 0 ] && [ -f "$log" ]; then
    echo "--- last lines of $log ---" >&2
    tail -n 100 "$log" >&2
  fi
  exit "$status"
}

# Remove the results of an earlier run, so that a stale report can never look green.
mkdir -p "$out"
rm -rf "$out/results.json" "$out/playwright-report" "$out/playwright-test-results" "$log"

if [ ! -x "$bin" ]; then
  echo "error: $bin is not executable; run ./gradlew :kuml-web:installDist first" >&2
  exit 1
fi
if http --max-time 5 --output /dev/null "$url/api/health"; then
  echo "error: something already answers on $url; stop it first" >&2
  exit 1
fi

trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

env -u KUML_SERVE_TOKEN KUML_WEB_HOST=127.0.0.1 "$bin" >"$log" 2>&1 &
server_pid=$!

require_server() {
  if ! kill -0 "$server_pid" 2>/dev/null; then
    echo "error: the kUML Web server process has exited" >&2
    exit 1
  fi
}

deadline=$((SECONDS + 120))
until http --fail --max-time 5 --output /dev/null "$url/api/health"; do
  require_server
  if [ "$SECONDS" -ge "$deadline" ]; then
    echo "error: kUML Web did not become healthy within 120 s" >&2
    exit 1
  fi
  sleep 1
done
require_server

# Warm-up: health does not cover the sandbox workers, and the first render compiles a script in a cold one.
payload='{"script":"classDiagram(name = \"Warmup\") { classOf(name = \"A\") }","format":"svg"}'
deadline=$((SECONDS + 120))
while true; do
  answer="$(http --max-time 60 --header 'Content-Type: application/json' --data "$payload" "$url/api/render" || true)"
  if printf '%s' "$answer" | grep -qE '"ok"[[:space:]]*:[[:space:]]*true'; then
    break
  fi
  require_server
  if [ "$SECONDS" -ge "$deadline" ]; then
    echo "error: no successful warm-up render within 120 s; last answer: ${answer:0:2000}" >&2
    exit 1
  fi
  sleep 2
done
echo "kUML Web is ready; starting the browser tests."

cd "$root/kuml-web"
KUML_WEB_URL="$url" KUML_WEB_TEST_OUTPUT="$out" npm run test:browser -- "$@"
node tests/check-results.mjs "$out/results.json"
