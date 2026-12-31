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
ltr8-number-java d93bcb9de60c57e2b0be8d4df21585b4c79d3d95
ltr8-uuid-java 2d7f29561d247b778300dc5529207ae6198d871f
ltr8-bytes-java 5b3e320dd646947627661986f9099fd77244f136
ltr8-jsonpointer-java e122c82fd8f291fe618102ef489bffa8e7c33edf
ltr8-datetime-java 8d713810cd07f85fc24b3b8c3586b7f8d67ce165
ltr8-http-java 8e90e611c05118152b1b4694d16e5140cdcaa9c1
ltr8-internet-java 0b281c2b1ea2b4233ab32068dde50724eb3a7015
ltr8-unicode-identifier-java 65dc53cfe59a0e05c683c66d7b9da9e59da37367
LIBRARIES

echo
echo "References ready in .references/"
