# CLI, bundled schemas, and content hashing

The outer ring: the bundled schema resources (`TsonBundledSchemas`, and `TsonNumeric`, `TsonBinary`, `TsonTemporal`,
`TsonInternet`, `TsonUuid`, `TsonHttp`, `TsonDocs`, `TsonJsonPointer` and `TsonPolicy` for the documents whose library
is a module of its own), content hashing (`TsonContentHash`) and the commands on it, the `tson` command (`tson-cli`),
and the two bind contexts. The restamp procedure is `design/process.md`'s; pin verification per identity is
`design/compiled-registries.md`'s; the exit-code ranking's reasons are `TsonCli.exitCodeFor`'s Javadoc. Each command's
class Javadoc carries its own decisions.

**Invariants**

- A `?sha256=` pin is verification metadata, not identity: everything keys by canonical identity, and every fetched
  reference carrying a pin is checked before use. "Content hash" is the spec's term ([TSON-DATA] §2.2.1,
  [TSON-SCHEMA] §10.2), never shortened to "hash" in a type name.
- The content hash covers every byte past the `!!id` line's terminator; a leading BOM is stripped, never hashed.
- The held digests (`TsonBundledSchemas`', and the `SHA256` of `TsonNumeric`, `TsonBinary`, `TsonTemporal`,
  `TsonInternet`, `TsonUuid`, `TsonHttp`, `TsonDocs`, `TsonJsonPointer` and `TsonPolicy`) are over the documents'
  bytes, the one copy on disk (each a resource of its library's module), and are checked against the packaged resource
  on every load. Editing a bundled schema moves the whole pinned chain bottom-up; `scripts/restamp-bundled-schemas.sh`
  does it and `--check` reports staleness and writes nothing.
- Every command builds its `Tson` through `CliProcessor`: a schemaless document has the built-in names of the
  libraries its processor is composed with, so a command composing its own would read `!date` as an unknown type
  where another reads a date. `tson-cli` is the one main source set depending on the `ltr8-tson-*` modules.
- The command's libraries are `cli.tn`'s imports, in its order, after the kernel: the document decides, not code.
  Each import's `?sha256=` is checked against the `sha256()` of the library holding that identity, and cli.tn's own
  bytes against `CliProcessor.SHA256`; a disagreement is packaging, an `IllegalStateException` (exit 70), and the
  restamp script stamps both. cli.tn is private: a schema declaring nothing (`!schema {}`, SPEC-FEEDBACK.md #25)
  that resolves under the processor it describes, and no library, never registered, so a schema importing its
  identity obtains nothing.
  Named `cli.tn`, not `standard.tn`, so it is not mistaken for part of the standard.
- Files are classified as schema or data by the root's tag (`!schema`) and matched by embedded `!!id`, never
  filename; `-` is stdin, at most once, always data. `.json` is the one extension read, on [TSON-JSON] §3.1's
  authority: the axis is the encoding, where the `!!id` rule is about schema versus data.
- `validate`'s source is the files on the command line and nothing beyond them: an `!!import` none of them declares
  is `SCHEMA_NOT_PERMITTED` (a refusal, exit 69), never `SCHEMA_NOT_FOUND`, which says a source looked beyond its
  configuration and found nothing.
- `validate` emits one `ValidationRun` envelope per invocation; run-level `errors` are exit 2, a document's own are
  in its `FileReport`.
- Only what is a file's own is a verdict on it. The read loop catches `IOException` alone, and only this CLI's
  argument parsing throws `UsageException`: a library fault reaches `TsonCli`'s handler and exit 70, never folded
  into "invalid" or "usage". A bound schema that does not load reports its own diagnostics, so a gap in it is 70.
- `TsonCli.exitCodeFor` reads diagnostic codes and nothing else, ranking `70 > 78 > 69 > 1 > 75`; 1 is a rejection,
  2 a usage error or a schema file that does not load, and the rest the run declining to give a verdict.
- Both machine formats spell one report one way, `snake_case` keys and an absent field omitted. `--output tson`
  binds through `CliDiagnostic`'s `@Field` names to what `diagnostics.tn` declares; `--output json` writes the same
  keys by hand, so a field added to one is added to the other. Nothing in §8.1 fixes a CLI's wire shape, so the
  schema settles it.
- A policy flag never means nothing: `--token-scripts` alone raises the token level to `SINGLE_SCRIPT`, a relaxation
  against a stated level that scans nothing is a usage error, and `--max-depth` or `--max-wait-depth` below 1 is
  refused rather than clamped.
- `--policy FILE` is the base and a flag beside it replaces the one setting it names. A policy file's level is
  stated (`policy.tn` requires one), so no flag lifts it, and a relaxation under a level that scans nothing is
  refused whichever of the two states it. A file that cannot be applied is a flag value that is wrong: a usage
  error, exit 2. It is read by a processor at the defaults, since nothing it states can govern its own read.
- `ProcessorConfig.dataBindContext()` defaults to a bare context, the consumer and schemaless default: the front door
  binding through it adds its libraries' scalars. The schema model's context over a list of libraries
  (`SchemaModelNameBinder.of`, `ResolverBindContext.registerDefaults`), distinct because a `DataNameBinder` is fixed
  when a `DataBindContext` is built, adds those scalars, the schema model's registrations and its binder, and nothing
  else: the context of the kernel's bootstrap, over the kernel alone, never a consumer default. How
  `Tson.Builder` composes the two is `design/front-door-and-config.md`'s.

Related: `design/diagnostic-model.md` (the codes the exit codes ride on), `design/compiled-registries.md`,
`design/front-door-and-config.md`, `design/process.md`, `design/json-encoding.md`.

## Decisions that lost

- **A `valid` boolean in the report.** `if (!valid)` reads "undetermined" as "rejected"; `Outcome` is a three-member
  enum so there is no falsy shortcut.
- **A field beside the code to say why a schema was not obtained, or which §8.2 rule refused.** A second
  discriminator could contradict the first; the consumer routes on `code`.
- **The policy on each diagnostic.** It is constant for the run and needed by a sender before it writes, which a
  channel that opens only on failure cannot give: it rides on the envelope, and `tson policy` prints it with no
  document in hand.
- **No policy flags, since §8.2 asks that a relaxation not be silent.** The rule targets ambient authority; a flag
  written in a CI file is the opposite, and without one the runner is told which policy refused them and cannot
  change it.
- **Classifying stdin.** Classification opens a document a second time and a stream cannot be reopened, so piped
  input is always data and schemas stay files.
- **`tson strip` re-pinning or claiming the identity.** Its bytes are not the published document's, so the output
  has no `!!id` and the file is never rewritten. Whitespace collapses to one space and is never removed, so
  adjacency (§7.2) reads the same.
