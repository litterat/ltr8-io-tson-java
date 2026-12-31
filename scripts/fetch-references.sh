#!/usr/bin/env bash
#
# Fetch the shared conformance test suite, and the ltr8 libraries the build includes, into the
# gitignored .references/ directory.
#
#   ltr8-io-tson-test-suite  pinned to SUITE_PIN so the corpus cannot move underneath a build
#   ltr8-*-java              each pinned to the commit whose formats this tree reads, built from
#                            source by settings.gradle.kts until each is released
#
# Each is pinned to a commit, never a branch: a vector added or reshaped upstream would
# otherwise turn this repo's CI red with no change here, and a corpus migration would break
# every consumer at once. Bumping a pin is a deliberate commit.
#
# Idempotent: re-running fetches only what changed. Pass --force to re-clone from scratch.

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
REF_DIR="$REPO_ROOT/.references"

SUITE_REPO="https://github.com/litterat/ltr8-io-tson-test-suite"
SUITE_PIN=3b60b17d92cbaf14d665b2cf8afb81eb8688914a

if [ "${1:-}" = "--force" ]; then
  echo "==> --force: removing $REF_DIR"
  rm -rf "$REF_DIR"
fi

mkdir -p "$REF_DIR"

# fetch_pinned <dir> <url> <committish>
# Shallow-fetches exactly one commit into a checkout at <dir>.
fetch_pinned() {
  local dir="$1" url="$2" ref="$3"
  local path="$REF_DIR/$dir"

  if [ ! -d "$path/.git" ]; then
    echo "==> cloning $dir"
    rm -rf "$path"
    git init --quiet "$path"
    git -C "$path" remote add origin "$url"
  fi

  local head
  head="$(git -C "$path" rev-parse --verify --quiet HEAD || true)"
  if [ -n "$head" ] && [ "$head" = "$(git -C "$path" rev-parse --verify --quiet "$ref^{commit}" || true)" ]; then
    echo "==> $dir already at $ref"
    return
  fi

  echo "==> fetching $dir @ $ref"
  git -C "$path" fetch --depth 1 --quiet origin "$ref"
  git -C "$path" checkout --quiet --detach FETCH_HEAD
  echo "    $dir -> $(git -C "$path" rev-parse --short HEAD)"
}

fetch_pinned ltr8-io-tson-test-suite "$SUITE_REPO" "$SUITE_PIN"

# <checkout> <commit>, each from https://github.com/ltr8-io/<checkout>; settings.gradle.kts lists the same.
while read -r library pin; do
  fetch_pinned "$library" "https://github.com/ltr8-io/$library" "$pin" </dev/null
done <<'LIBRARIES'
ltr8-number-java 7f0b2599b94e875d0de7c733b80954ebaee3a8bd
ltr8-uuid-java 40f1c1785ea18a7a66a2d698d94ac8072a68068b
ltr8-bytes-java e0a3f3c5679dafe1a4c09800cf6fca3ccf0ff389
ltr8-jsonpointer-java 4d205e9b6700c07fad06d3edb953b307a27f8536
ltr8-datetime-java 89e7e8a60569863427d907c4dc72810ce8210587
ltr8-http-java 95c45dae08af50b7ad0af2bd818a74d122871bf2
ltr8-internet-java 42d9c4108dd9ff54a6d744884460ef4b4a62fc5f
ltr8-unicode-identifier-java 03536f131684f9ba80e38531819406d539e61071
LIBRARIES

echo
echo "References ready in .references/"
