#!/usr/bin/env bash
#
# Re-stamp the ten bundled schemas' content-hash pins, bottom-up, plus every copy of them this repo carries. Each
# document is a resource of the module holding its library, at the path DOCUMENTS below gives it. Run it after any
# edit to one: a digest is over the document's own bytes, so an edit to meta.tn invalidates meta.tn's own !!id pin,
# the !!import pins of numeric.tn, binary.tn, temporal.tn, net.tn, uuid.tn, http.tn, docs.tn, jsonpointer.tn and
# policy.tn and their own !!id pins (their bytes now differ), the held digest constants (TsonBundledSchemas'
# META_SHA256, and the SHA256 of each library that is a module of its own: TsonNumeric, TsonBinary, TsonTemporal,
# TsonInternet, TsonUuid, TsonHttp, TsonDocs, TsonJsonPointer and TsonPolicy), the getting-started example's pins in
# README.md and InitCommand.java, and cli.tn's pins and CliProcessor's digest of it.
#
#   scripts/restamp-bundled-schemas.sh            re-stamp in place
#   scripts/restamp-bundled-schemas.sh --check    report what is stale, write nothing (exit 1 if any)
#
# The library verifies the packaged bytes against the held digest on every load, so a stale pin is
# not a test-only failure -- it fails every processor built over the library. Restamping is what keeps the checks on
# while a schema is edited across several commits.
#
# [TSON-DATA] §2.2.1's content hash is sha256 over every byte past the !!id line, so the id line can
# carry the digest of the document it identifies. That is `tail -n +2 | shasum -a 256`, and using it
# rather than `tson hash` keeps this script runnable when the tree does not compile.

set -euo pipefail

cd "$(dirname "$0")/.."

CHECK=0
if [[ ${1-} == --check ]]; then
    CHECK=1
elif [[ $# -gt 0 ]]; then
    echo "usage: $0 [--check]" >&2
    exit 2
fi

STALE=0

CARRIERS=(README.md tson-cli/src/main/java/io/ltr8/tson/cli/InitCommand.java)

# The base URL a document identifies itself by: its own !!id with any query stripped. Read rather than
# hardcoded, so a spec-revision bump moves the identities and this script follows them.
identity() {
    perl -ne 'if (/^!!id:"([^?"]*)/) { print "$1\n"; exit }' "$1"
}

# The content hash of $1: sha256 over every byte past the !!id line.
digest() {
    local file=$1
    if [[ $(head -c 4 "$file") != '!!id' ]]; then
        echo "$file: the first line must be an !!id directive to content-hash it" >&2
        exit 2
    fi
    tail -n +2 "$file" | shasum -a 256 | cut -d' ' -f1
}

# Re-stamp every *already pinned* reference to base URL $2 in file $1 to digest $3. Only a reference
# that already carries ?sha256= is touched: pinning is optional, and an unpinned mention in prose is
# not a pin that has gone stale.
restamp() {
    local file=$1 base=$2 want=$3
    local found
    found=$(BASE="$base" WANT="$want" perl -ne '
        print "$1\n" while /\Q$ENV{BASE}\E\?sha256=([0-9a-f]{64})/g' "$file" | sort -u)
    [[ -z $found ]] && return 0
    if [[ $found == "$want" ]]; then
        return 0
    fi
    STALE=1
    if (( CHECK )); then
        echo "stale: $file -> $base"
        echo "       has $(echo "$found" | tr '\n' ' ')"
        echo "       want $want"
        return 0
    fi
    BASE="$base" WANT="$want" perl -i -pe '
        s/\Q$ENV{BASE}\E\?sha256=[0-9a-f]{64}/$ENV{BASE}?sha256=$ENV{WANT}/g' "$file"
    echo "restamped: $file -> $base?sha256=$want"
}

# Re-stamp the java constant $2 in the file $1 to $3.
restamp_constant() {
    local file=$1 name=$2 want=$3
    local found
    found=$(perl -ne "print \"\$1\\n\" if /\\b$name = \"([0-9a-f]{64})\"/" "$file")
    if [[ -z $found ]]; then
        echo "$file: no $name constant found" >&2
        exit 2
    fi
    [[ $found == "$want" ]] && return 0
    STALE=1
    if (( CHECK )); then
        echo "stale: $file -> $name"
        echo "       has $found"
        echo "       want $want"
        return 0
    fi
    NAME="$name" WANT="$want" perl -i -pe '
        s/\b\Q$ENV{NAME}\E = "[0-9a-f]{64}"/$ENV{NAME} = "$ENV{WANT}"/' "$file"
    echo "restamped: $file -> $name = $want"
}

# The getting-started example schema, extracted from the README's fenced block. README.md and
# InitCommand.java carry copies identical bar the text block's indent and their pins, which this script writes, so
# one is hashed and both are stamped; a divergence between them is caught here rather than shipping two examples.
example_digest() {
    local readme init unpinned='s/\?sha256=[0-9a-f]{64}//g'
    readme=$(awk '/^!!id:"https:\/\/example\.com\/.*person\.tn/,/^```$/' README.md | sed '$d')
    init=$(sed -n '/private static final String SCHEMA = """/,/^            """;$/p' \
        tson-cli/src/main/java/io/ltr8/tson/cli/InitCommand.java | sed '1d;$d' | sed 's/^            //')
    if [[ $(sed -E "$unpinned" <<< "$readme") != "$(sed -E "$unpinned" <<< "$init")" ]]; then
        echo "README.md and InitCommand.java carry different example schemas -- reconcile them first" >&2
        exit 2
    fi
    printf '%s\n' "$readme" | tail -n +2 | shasum -a 256 | cut -d' ' -f1
}

# --- bottom-up: each layer's digest is stamped into the layers above before they are hashed ---

# Each document and where it is, in dependency order: the kernel, then the nine libraries importing it alone. Every
# document's pins to an earlier one are re-stamped, whichever it imports, so the order is the only thing this table
# states about the imports.
DOCUMENTS=(
    meta=tson-schema/src/main/resources/meta.tn
    numeric=ltr8-tson-numeric/src/main/resources/numeric.tn
    binary=ltr8-tson-binary/src/main/resources/binary.tn
    temporal=ltr8-tson-temporal/src/main/resources/temporal.tn
    net=ltr8-tson-internet/src/main/resources/net.tn
    uuid=ltr8-tson-uuid/src/main/resources/uuid.tn
    http=ltr8-tson-http/src/main/resources/http.tn
    docs=ltr8-tson-docs/src/main/resources/docs.tn
    jsonpointer=ltr8-tson-jsonpointer/src/main/resources/jsonpointer.tn
    policy=ltr8-tson-policy/src/main/resources/policy.tn
)
NAMES=()
FILES=()
for entry in "${DOCUMENTS[@]}"; do
    NAMES+=("${entry%%=*}")
    FILES+=("${entry#*=}")
done
IDS=()
DIGESTS=()
for i in "${!NAMES[@]}"; do
    file=${FILES[$i]}
    IDS[$i]=$(identity "$file")
    for (( lower = 0; lower < i; lower++ )); do
        restamp "$file" "${IDS[$lower]}" "${DIGESTS[$lower]}"
    done
    DIGESTS[$i]=$(digest "$file")
    restamp "$file" "${IDS[$i]}" "${DIGESTS[$i]}"
done

# A document whose library is a module of its own holds its digest there, as SHA256; the kernel's is
# TsonBundledSchemas' META_SHA256.
BUNDLED=tson-schema/src/main/java/io/ltr8/tson/schema/TsonBundledSchemas.java
for i in "${!NAMES[@]}"; do
    case ${NAMES[$i]} in
        numeric) restamp_constant ltr8-tson-numeric/src/main/java/io/ltr8/tson/numeric/TsonNumeric.java \
            SHA256 "${DIGESTS[$i]}" ;;
        binary) restamp_constant ltr8-tson-binary/src/main/java/io/ltr8/tson/binary/TsonBinary.java \
            SHA256 "${DIGESTS[$i]}" ;;
        temporal) restamp_constant ltr8-tson-temporal/src/main/java/io/ltr8/tson/temporal/TsonTemporal.java \
            SHA256 "${DIGESTS[$i]}" ;;
        net) restamp_constant ltr8-tson-internet/src/main/java/io/ltr8/tson/internet/TsonInternet.java \
            SHA256 "${DIGESTS[$i]}" ;;
        uuid) restamp_constant ltr8-tson-uuid/src/main/java/io/ltr8/tson/uuid/TsonUuid.java \
            SHA256 "${DIGESTS[$i]}" ;;
        http) restamp_constant ltr8-tson-http/src/main/java/io/ltr8/tson/http/TsonHttp.java \
            SHA256 "${DIGESTS[$i]}" ;;
        docs) restamp_constant ltr8-tson-docs/src/main/java/io/ltr8/tson/docs/TsonDocs.java \
            SHA256 "${DIGESTS[$i]}" ;;
        jsonpointer) restamp_constant ltr8-tson-jsonpointer/src/main/java/io/ltr8/tson/jsonpointer/TsonJsonPointer.java \
            SHA256 "${DIGESTS[$i]}" ;;
        policy) restamp_constant ltr8-tson-policy/src/main/java/io/ltr8/tson/policy/TsonPolicy.java \
            SHA256 "${DIGESTS[$i]}" ;;
        *) restamp_constant "$BUNDLED" "$(echo "${NAMES[$i]}" | tr '[:lower:]' '[:upper:]')_SHA256" \
            "${DIGESTS[$i]}" ;;
    esac
done
# The example pins the libraries it imports, so its own digest is over bytes this pass has just changed:
# stamp those first, then hash it, then stamp its own !!id.
for carrier in "${CARRIERS[@]}"; do
    for i in "${!NAMES[@]}"; do
        restamp "$carrier" "${IDS[$i]}" "${DIGESTS[$i]}"
    done
done
EXAMPLE_ID=$(awk '/^ *!!id:"https:\/\/[^"]*person\.tn/ { sub(/^ *!!id:"/, ""); sub(/[?"].*$/, ""); print; exit }' \
    tson-cli/src/main/java/io/ltr8/tson/cli/InitCommand.java)
EXAMPLE=$(example_digest)
for carrier in "${CARRIERS[@]}"; do
    restamp "$carrier" "$EXAMPLE_ID" "$EXAMPLE"
done

# cli.tn, the libraries the tson command is built over, pins each of them and not itself: its digest is
# CliProcessor's SHA256, over bytes the pass above has just stamped.
CLI_TN=tson-cli/src/main/resources/cli.tn
for i in "${!NAMES[@]}"; do
    restamp "$CLI_TN" "${IDS[$i]}" "${DIGESTS[$i]}"
done
restamp_constant tson-cli/src/main/java/io/ltr8/tson/cli/CliProcessor.java SHA256 "$(digest "$CLI_TN")"

if (( CHECK )); then
    (( STALE )) && exit 1
    echo "every bundled-schema pin is current"
    exit 0
fi
(( STALE )) || echo "every bundled-schema pin was already current"
