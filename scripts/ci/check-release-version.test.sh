#!/usr/bin/env bash
# Self-test for check-release-version.sh (run in CI on every push).
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
guard="$here/check-release-version.sh"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
fail=0

expect() { # <expected-exit> <description> <tag> <build-file>
  local want="$1" desc="$2" tag="$3" file="$4" got
  bash "$guard" "$tag" "$file" >/dev/null 2>&1
  got=$?
  if [ "$got" -ne "$want" ]; then
    echo "FAIL: $desc (expected exit $want, got $got)"
    fail=1
  else
    echo "ok:   $desc"
  fi
}

cat > "$tmp/good.kts" <<'K'
plugins { }
allprojects {
    group = "dev.kuml"
    version = "1.2.3"
}
K
cat > "$tmp/no-block.kts" <<'K'
group = "dev.kuml"
version = "1.2.3"
K
cat > "$tmp/outside.kts" <<'K'
version = "9.9.9"
allprojects {
    group = "dev.kuml"
}
subprojects {
    version = "1.2.3"
}
K
cat > "$tmp/outside-first.kts" <<'K'
version = "1.2.3"
allprojects {
    group = "dev.kuml"
    version = "4.5.6"
}
K

expect 0 "matching tag"                       v1.2.3 "$tmp/good.kts"
expect 1 "mismatching tag"                    v1.2.4 "$tmp/good.kts"
expect 1 "branch name instead of a tag"       master "$tmp/good.kts"
expect 1 "empty tag"                          "" "$tmp/good.kts"
expect 1 "injection-style tag"                'v1.2.3;rm -rf /' "$tmp/good.kts"
# shellcheck disable=SC2016  # literal text on purpose
expect 1 "command substitution in tag"        'v1.2.3$(id)' "$tmp/good.kts"
expect 1 "missing allprojects block"          v1.2.3 "$tmp/no-block.kts"
expect 1 "version only outside allprojects"   v1.2.3 "$tmp/outside.kts"
expect 0 "top-level version is ignored"       v4.5.6 "$tmp/outside-first.kts"
expect 1 "top-level version is not used"      v1.2.3 "$tmp/outside-first.kts"
expect 1 "missing build file"                 v1.2.3 "$tmp/does-not-exist.kts"
expect 0 "real build.gradle.kts parses"       "v$(sed -n '/^allprojects/,/^}/s/^ *version = "\(.*\)"/\1/p' "$here/../../build.gradle.kts" | head -1)" "$here/../../build.gradle.kts"

exit "$fail"
