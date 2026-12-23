# The `tson` command line

A zero-dependency CLI (ajv-cli-style) for checking TSON from a shell, a Makefile or a CI job — whatever
language the surrounding project is written in. Nothing here needs Java to be written.

```bash
./gradlew :tson-cli:installDist
export PATH="$PWD/tson-cli/build/install/tson/bin:$PATH"
```

Or without installing: `./gradlew :tson-cli:run --args="compile schema.tn"`.

## Commands

```
tson init-example [<dir>]                            write an example schema + data file to try
tson validate [<options>] <file|->...                validate data documents
tson compile [<options>] <schema>                    check that a schema resolves and compiles
tson policy [<options>]                              print the Unicode policy and limits this run would apply
tson hash <file>                                     stamp a content hash onto a document's !!id
tson strip [--keep-docs] <schema>                    print a schema's reading form, for a model to read
```

**Help is two levels.** `tson --help` lists the commands; `tson <command> --help` gives that command's own
options, exit codes and description — including the policy options for the three commands that judge a name.

|                       |                                                                                                     |
| --------------------- | --------------------------------------------------------------------------------------------------- |
| Arguments             | **a flat file list** — each `.tn` auto-classified as schema (its root is tagged `!schema`) or data, by content, never by filename; a `.json` file is JSON data |
| Schema selection      | a `.tn` data document's own: its `!!import`s name the schemas, its root type-ref (`!person`) the type. JSON names neither, so `--schema <file|uri> --type <name>`, given together, bind every JSON input in the run |
| `-`                   | reads one data document from stdin, at most once, always data (a file really named `-` is `./-`); JSON when `--schema`/`--type` are given |
| `--output`            | `text` (default), `json`, `tson`                                                                    |
| Exit codes            | `0` accepted · `1` rejected, as invalid or refused (§8.2, §9.1) · `2` usage · `69` a schema nothing would supply · `75` a schema that could not be reached · `78` a type with no Java class here · `70` library gap or fault |

**The CLI fetches nothing** — schemas come from the files you list, and one it cannot match is
`SCHEMA_NOT_PERMITTED` and exit 69: this run will not supply it, so its `outcome` is `REJECTED`, though nothing
says your data is invalid. Everything above `2` is kept apart from `1`: `1` is a rejection the runner fixes in
the document, the rest name who must act otherwise — this library (`70`), an application that would have to bind
the type (`78`), the reference or the schema files given (`69`), or nobody, by rerunning (`75`).
`TsonCli.exitCodeFor` lifts a mixed run to one code, ranked by who must act first — `70` > `78` > `69` > `1` >
`75`, a rerun last because every other fix ends in one.
A refusal — a §8.2 name-hygiene rule or a §9.1 or §11.5 limit (`LIMIT_EXCEEDED`) — is a rejection and a `1` like an
invalidity, though not a finding about validity: another deployment may accept the same document, and the runner
can act — a relaxed policy, `--max-depth` or `--max-wait-depth`, a renamed field or a smaller document.
`validate` collects every problem in a file in one pass.

```bash
tson init-example .                                   # writes person.tn + person-data.tn
tson validate person.tn person-data.tn                # OK
tson validate --output json person.tn bad-data.tn
tson validate person.tn - < person-data.tn            # stdin; the data still names its own !!import and type
tson compile person.tn                                # does the schema itself resolve and compile?
tson hash person.tn                                   # stamp ?sha256=… onto its own !!id, in place
tson validate --schema order.tn --type order a.json b.json          # JSON inputs, bound out of band
```

`--schema` takes a schema file, which joins the run and binds by the `!!id` it declares — so a local draft or a
cached copy binds wherever it sits — or the `!!id` of a schema file on the command line. A `.json` file without
`--schema`/`--type`, or the two flags with no JSON input, is a usage error (exit `2`).

## Stripping a schema for a prompt

`tson strip <schema>` prints a schema's **reading form** to standard output — the same declarations in as few
tokens as the syntax allows, for a reader that reads the schema rather than loading it, such as a language model
given it in a prompt. The `!!id`, every `!!import` pin, and every `@doc` are removed; a reference to the spec's own library
is shortened to its revision and name (`!!import:"41/numeric"`); each directive and declaration gets one line. Other
annotations stay, and other references keep their URLs. `--keep-docs` keeps `@doc`.

The output is valid syntax but **not a loadable schema** — nothing resolves `"41/numeric"` — so the file is never
rewritten. Exit codes: `0` printed, `1` not a well-formed schema document, `2` usage or an unreadable file.

## The Unicode policy, and configuring it

[TSON-DATA] §8.2's name-hygiene rules read Unicode data the Consortium declines to freeze, at a level *this
deployment* chooses — so the same document can be refused here and accepted elsewhere. That reason is in
neither your document nor your schema, which is why every report states it and why `tson policy` prints it
with no document in hand:

```
$ tson policy
identifier policy:          HIGHLY_RESTRICTIVE
token policy:               UNRESTRICTED
unicode data:               16.0
max depth:                  64
max token length:           1048576
max text length:            1048576
max numeric literal length: 128
max binary size:            16777216
max document size:          16777216
max elements:               1048576
max entries:                1048576
max fields:                 65536
max annotations:            64
max values:                 16777216
max import closure:         64
max schema entries:         65536
max alias chain:            64
max supertype chain:        64
max wait depth:             64
```

**Read it before you generate and the refusal never happens** — that is the useful direction, and the reason
the command exists. A generator that learns the policy from a rejection has already spent a round trip.

Three commands take the policy options — `validate`, `compile`, `policy` — which cover §8.2's name hygiene and
the resource limits of §9.1 and §11.5:

```
--policy <file>                a deployment's policy document (a !policy.processor importing policy.tn) as the
                               base; a flag beside it replaces the one setting it names
--identifier-policy <level>    level for identifiers (default: highly-restrictive)
--identifier-per-segment       apply it per _/- segment rather than the whole identifier
--identifier-scripts <A+B>     admit one script combination over the level (repeatable)
--identifier-allow-look-alikes drop skeleton distinctness: names in one scope may read alike
--token-policy <level>         level for values (default: unrestricted, which scans nothing)
--token-scripts <A+B>          the same for values (repeatable)
--max-depth <n>                how deeply a document may nest before this refuses to read it (default: 64)
--max-wait-depth <n>           the longest chain of waits resolving a schema may run, each entry waiting on the
                               next being ready (default: 64)
```

`<level>` is one of UTS #39 §5.2's six — `ascii-only`, `single-script`, `highly-restrictive`,
`moderately-restrictive`, `minimally-restrictive`, `unrestricted` — and the spelling `tson policy` prints
(`HIGHLY_RESTRICTIVE`) is accepted too, so its output is usable as its input. `tson policy` with the same
flags is a dry run of what a `validate` under them would apply.

`--policy <file>` applies a policy document a deployment keeps: the file is the base, and `--identifier-policy`,
`--token-policy`, `--identifier-per-segment`, `--identifier-allow-look-alikes`, `--max-depth` and
`--max-wait-depth` beside it each replace that one setting. The file's level counts as stated, so a relaxation
flag never lifts it, and a relaxation under a level that scans nothing is refused whichever side states it.
`--identifier-scripts` and `--token-scripts` are not taken with it. A limit past what this processor holds is
held at the most it does (a count at 2^31-1, the numeric literal length at 1,024, the binary size at
134,217,728), so `tson policy --policy <file>` shows what is applied. A file that cannot be read, is not a valid
`policy.processor` document, or states an unknown script or a Unicode version with no tables here is a usage
error (exit 2), never 70.

```bash
# names.tn declares `id_адрес => text`
tson compile names.tn                                     # refused: the name mixes Latin and Cyrillic
tson compile --identifier-per-segment names.tn            # OK: each _-delimited segment is one script
tson compile --identifier-scripts Latin+Cyrillic names.tn # OK: the combination is named
```

Reach for the **per-segment unit** (`--identifier-per-segment`, the level judged per segment rather than over
the whole name) or a **named combination** before dropping a level — both keep the rule everywhere else. Four
things are worth knowing before you configure one:

- **§8.2 requires a relaxation not be silent**, which is a rule about *ambient authority*: a flag in a CI
  file satisfies it where an environment variable would not. Accordingly `--output text` prints the policy on
  any run that **configured** one, not only on a run that refused something.
- **`--token-scripts` alone raises the token level** from `unrestricted` to `single-script`. A list of
  admitted combinations is no configuration at all under a level that scans nothing.
- **A relaxation named against a level that scans nothing is a usage error**, not a silent no-op —
  `--token-policy unrestricted --token-scripts Latin+Cyrillic` configures nothing whatever.
- **There is no `--token-per-segment`.** `_` and `-` are ordinary characters in a value rather than word
  separators, and UTS #39's own `Toys-Я-Us` is the spoof segmenting one would wrongly admit, so a token
  policy has no unit at all.

The flags build one `Tson` per run, so a schema's own declared names and your data's names are judged under
one setting.

## Machine-readable output

`--output json` is one document per invocation, one file or twenty — a `files` array with each data file's
own `file`/`outcome`/`errors`, wrapped in the run's own outcome. **Both machine formats spell one report one
way: `snake_case` keys, and a field with nothing to say left out rather than written `null`.**

```json
{"outcome":"REJECTED",
 "policy":{"identifier_policy":{"level":"HIGHLY_RESTRICTIVE","per_segment":false,
                               "skeleton_distinctness":true,"permitting":[]},
           "token_policy":{"level":"UNRESTRICTED","permitting":[]},
           "unicode_data_version":"16.0","limits":{"max_depth":64,"max_token_length":1048576,…}},
 "files":[{"file":"person-data.tn","outcome":"REJECTED","errors":[
   {"path":"/age","schema_pointer":"/person/age","schema_id":"example.com/…/person.tn",
    "code":"ATOM_FORM_INVALID","message":"'int32': \"thirty\" is not a valid integer …",
    "expected":"an integer or based-integer form","actual":"thirty",
    "data_position":"5:8:154","schema_position":"17:5:677"}]}],
 "errors":[]}
```

**`outcome` answers "will this be accepted": `ACCEPTED`, `REJECTED` or `UNDETERMINED`**, not a `valid`
boolean. `REJECTED` is any invalidity, or any refusal under this processor's configuration — §8.2 policy, §9.1
limits, or a schema it will not supply (`SCHEMA_NOT_PERMITTED`, `SCHEMA_TOO_LARGE`) — one rejection settles it,
whatever else in the file went unjudged. `UNDETERMINED` is a file nothing rejected but something could not
judge: `SCHEMA_NOT_FOUND`, `SCHEMA_UNREACHABLE`, `SCHEMA_TIMEOUT`, `BIND_MISMATCH` or `NOT_IMPLEMENTED`. Calling that
`valid: false` would assert a rejection the run cannot make — the assertion an agent acts on the moment it
writes `if (!valid)`. A run is `REJECTED` if any file is, else `UNDETERMINED` if any file is; a run that never
reached a document (a usage or classification failure, exit `2`) is `UNDETERMINED` with an empty `files`.
Which kind of rejection each problem is — the portable finding or the local refusal — is its `code`
(`Diagnostic.Code.verdict()`, `isRefusal()`). The exit code and the outcome part only in a mixed file: a
rejection beside an unreachable schema is `REJECTED` and exits `1`; beside a schema not supplied, `69`.

`policy` sits between `outcome` and `files` on every envelope — the §8.2 configuration and §9.1 limits the run
was judged under, stated once because it is constant for the run and cannot differ between two of its problems. A
§8.2 refusal is an ordinary diagnostic told apart by its `code` (`CONFUSABLE_NAMES`, `RESTRICTED_CHARACTER`,
`RESTRICTED_SCRIPT`), carries nothing extra, and like `LIMIT_EXCEEDED` makes the file `REJECTED` — by this
deployment, which the `policy` beside it explains.

`--output tson` is the same record through the library's own writer — the shape `tson-cli`'s own
`diagnostics.tn` (`https://tson.io/2027/41/io/ltr8/cli/diagnostics.tn`) declares, which that output is validated
against, and which `--output json` matches key for key. Its `policy` field is the spec's own `policy.processor` type,
imported from the bundled `policy.tn`. A position is `line:column:byteOffset`, the first two 1-based, the offset
counting UTF-8 bytes from 0. The top-level `errors` carries only what
stopped the run before any document was read.

## Pitfalls

| You wrote                                                    | Problem                                                                | Do this instead                                       |
| ------------------------------------------------------------ | ---------------------------------------------------------------------- | ------------------------------------------------------ |
| a `null` expected where a field is absent                    | both formats omit an absent field rather than writing `null`           | test the key's presence, not its value                |
| `--type`/`--schema` for a `.tn` data file                    | they bind JSON inputs only; a `.tn` document names its own             | put `!!import` and a root type-ref in the data        |
| a `LIMIT_EXCEEDED` file read as "invalid"                    | the depth bound refused it; rejected here, not invalid                 | raise `--max-depth` if the nesting is legitimate      |
| a schema passed by filename convention                       | classification is by the root's `!schema` tag, matching by `!!id`      | check the `!!id` the schema declares                  |
| exit `70` read as "invalid document"                         | it is a gap or a fault in this library, not a verdict                  | treat it as a bug report                              |
| exit `69` read as "invalid document"                         | no schema was obtained, so nothing was judged                          | pass the schema file, or check the `!!id`             |
| exit `75` retried forever, or `69` retried at all            | `75` says a rerun may help; `69` says it will not                      | retry `75`; fix the reference or allow-list for `69`  |
| `if (!valid)` against the envelope                           | there is no `valid`; `UNDETERMINED` is not `REJECTED`                  | switch on `outcome` — three states, no falsy shortcut |
| a refusal treated as a permanent verdict                     | another deployment's policy may accept the same name                   | read `policy` in the report, or run `tson policy`     |
| `--token-scripts` with `--token-policy unrestricted`         | a list of combinations under a level that scans nothing                | name a level that scans, or drop the list             |
| relaxing a policy in a shell profile                         | ambient authority is what §8.2's non-silence rule is about             | put the flag in the CI file or Makefile that runs it  |
