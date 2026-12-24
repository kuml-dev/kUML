#!/usr/bin/env bash
# Release guard: the pushed tag must equal the hard-coded project version.
#
# The kUML version is NOT derived from the git tag; it is the string literal
# `version = "X.Y.Z"` inside the `allprojects { ... }` block of build.gradle.kts and has to be
# bumped by hand before tagging (see docs/release.md). Tagging without the bump publishes
# artefacts under the wrong version (v0.53.0 incident), and Maven Central is immutable.
#
# Usage: check-release-version.sh <tag> [build-file=build.gradle.kts]
# Fails closed: any unexpected input or an unreadable version is an error.
set -euo pipefail

tag="${1:-}"
build_file="${2:-build.gradle.kts}"

if ! [[ "$tag" =~ ^v[0-9]+\.[0-9]+\.[0-9]+([.-][0-9A-Za-z.-]+)?$ ]]; then
  echo "::error::'$tag' is not a release tag (expected vMAJOR.MINOR.PATCH)"
  exit 1
fi
if [ ! -f "$build_file" ]; then
  echo "::error::build file '$build_file' not found"
  exit 1
fi

want="${tag#v}"

# First `version = "..."` line inside the top-level `allprojects {` block only.
have="$(awk '
  !inblock && /^allprojects[[:space:]]*\{/ { inblock = 1; depth = 0 }
  inblock {
    line = $0
    if (match(line, /^[[:space:]]*version[[:space:]]*=[[:space:]]*"[^"]*"/)) {
      v = substr(line, RSTART, RLENGTH)
      sub(/^[^"]*"/, "", v); sub(/"$/, "", v)
      print v
      exit
    }
    n = gsub(/\{/, "{", line); m = gsub(/\}/, "}", line)
    depth += n - m
    if (depth <= 0 && NR > 0 && started) exit
    started = 1
  }
' "$build_file")"

if [ -z "$have" ]; then
  echo "::error::could not read version from the allprojects block of $build_file"
  exit 1
fi

if [ "$have" != "$want" ]; then
  echo "::error::Tag $tag does not match version \"$have\" in build.gradle.kts (allprojects). Bump the version before tagging (see docs/release.md)."
  exit 1
fi

echo "Release version guard: $tag == $have"
