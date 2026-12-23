# Front door: `Tson`, `ProcessorConfig`, and schema sources

`Tson` (`tson`) over `ProcessorConfig` (`tson-base`): the bind context, the shipped `SchemaSource`s with
`SchemaAccess`/`FetchPolicy`, the registries a `Tson` holds, `fork`, `lock` and `validate`. The registries' own
mechanics are `design/compiled-registries.md`'s; the readers a `Tson` hands out are `design/facades-and-tree.md`'s.

**Invariants**

- **The schema-to-class agreement check has no opt-out.** A blanket opt-out lets a v1 class read a v2 schema and
  drop a field without naming it, which [TSON-SCHEMA] §7.2 refuses on the wire for the same reason: a field you cannot
  name may change what the others mean. `@Unbound` (a component the class owns) and a `@Profile` constructor (the
  shape for one version of a schema) are the two narrow answers, each naming what it does. Strictness is
  configuration and not a reader derivation, because the check compares a compiled schema against a class and a reader
  derived afterwards has no answer left to give; `ignoringUnknownFields` asks a different, per-read question.
- **A `DataBindContext`'s configuration closes when it is built.** A registration method on a built context would admit
  a registration racing another and one arriving after `getDescriptor` had handed out a descriptor, which no check can
  undo; neither needs a guard, because the API cannot express the call. Memoization is the one race, and it duplicates
  work, never state. `registerAtom(Class)` asks `ClassBinder.atomForm` first and falls back to a bare `DataClassAtom`
  only for a class declaring none: **the order is the point**, since the bare form written first would settle the class
  in the descriptor cache and make an explicit registration worse than none. The vocabulary for building a context is
  `ltr8-bind`'s (`DataNameBinder.ofMap`, `orElse`, `registerAtom`), so `ProcessorConfig` has
  no binding setters restating it; under `orElse` the caller's binder authors a failure, since a name neither knows is a
  missing line of the caller's configuration.
- **One bind context serves schemas and data.** `Tson.Builder.build()` composes the schema model's binder over its
  libraries with the configured binder (`SchemaModelNameBinder.over`): the split is by name, never by the consumer's
  failed lookup. An entry of meta.tn binds by its path, mangled into `io.ltr8.tson.schema`'s packages. A library
  binding classes fixes every name its document declares at a path and every name it binds (`TsonLibrary.bound()`):
  the one a class declares, or the one the library states for a class it cannot annotate, an entry of its own
  document. A name binds one class and a class one name, in one library and across them, and a class is never stated
  under a name other than its own, since a write and a schemaless read tag by its own. The library's `build()`
  refuses a breach within it; the processor's, one across libraries and a name the kernel or no entry of the document
  declares. A fixed name never binds a
  consumer class, one no class binds (`enum`, `numeric.ieee_format`) included; the set is read from the documents, so
  it cannot drift. A consumer's binder answering another class for a name a
  library binds, bare or within the library's namespace, is refused at `build()`, naming both classes and the fix,
  never outranked: a precedence would drop a line of the consumer's configuration unread. A library binding no class
  (docs.tn) fixes nothing: its values are data. Every other name is the consumer's, `meta.token` and an
  open map member a consumer schema adds included. The libraries' scalars are registered where the consumer's
  context lacks them (`TsonLibrary.registerScalars`), by `Tson` and by `Json.of(config, libraries)`, the one facade
  over a context with no registry behind it, so a consumer registers none and its own registration of
  one, bridge and all, stands; a context lacking none is bound through as it is, or each facade built over it would
  describe its classes again. A facade over a registry takes its config's context, already composed. A value entry
  whose type no class binds is held as a tree. `Tson.dataBindContext()` is the composed
  context, and `objectReader()` and `objectWriter()` are built over the bind registry and take its context, so a
  write tags by the bindings a read inverts. Every reader a `Tson` hands out reads under its registry's processor
  policy, set at construction and not derivable, so `Tson.processorPolicy()` is the policy every read applies.
- **A processor's vocabulary is the libraries it is built over, and nothing else.** No list is composed on a
  caller's behalf: `Tson.builder().build()` is the kernel alone, so a schemaless `!uuid` is `UNKNOWN_TYPE_REF` there and
  an import of numeric.tn is `SCHEMA_NOT_PERMITTED`; `.library(TsonUuid.LIBRARY)` serves uuid.tn's document and
  names both. A schemaless read is paired with whatever libraries the processor holds, as a JSON reader pairs with
  any schema its caller chooses. A default list would decide for every consumer which formats a document may name,
  and put every library module on the engine's classpath. Every build over one list of libraries forks one root,
  whatever its config (`design/compiled-registries.md`).
- **`Tson.fork()` takes its registry's config as it is**, never going back through the builder: composing the kernel's
  names over an already composed context builds a second context, with its own descriptor cache and open unions, so a
  class would be described twice. A fork and its base share the context, and a fork of a locked `Tson` is unlocked.
- **`Tson.lock()` locks the registry, then compiles every schema it holds in both read modes**, through the read
  registries' own caches, so a schema that does not compile or a class that cannot be described fails at startup and
  the first read hits the compile the lock made. Locking first means nothing loads between the compile and the lock.
  The registry stays locked when a compile fails; `lock(receiver)` reports each failure at its schema's root, and a
  fault still throws. Locking twice is harmless. The bind compile refuses a value entry no class binds
  (`UnboundValues`), so a schema holding one fails `lock()` even where the deployment reads only trees.
- **On a locked `Tson`, `resolve` and `validateSchema` throw `IllegalStateException`, before parsing or fetching.**
  The call is made in a state that forbids it, the exception `TsonSchemaRegistry.register` throws for the same
  reason; it is neither the author's schema being wrong nor a gap in this library, and `validateSchema`'s promise
  covers a bad document, of which this is no verdict.
- **Both shipped sources deny by default and match a host exactly**; a suffix test for `.example.com` also matches
  `evil-example.com`. The reference is attacker-controlled (a document names its own schema), so the HTTP source, an
  SSRF risk, never follows redirects and caps bytes delivered rather than `Content-Length`; the file source, an
  arbitrary-read risk, checks containment after `toRealPath`, which settles `..` and symlink escape together. Neither
  discloses its configuration in a failure ([TSON-SCHEMA] §11.2): a refusal names the host and the rule, and no file
  message names a local path. **Identity is not location** ([TSON-DATA] §2.2.1): `SchemaReference` holds the identity
  rules once for both, since two copies of a security check are two places for one to drift lenient.
- **A source says "cannot supply this" with `SchemaFetchException` and nothing else**, whose `Reason` is the single
  input to `Diagnostic.Code.of`; anything else out of a source is that source malfunctioning and propagates as itself.
  A `null` return is a fault, an `IllegalStateException` naming the source: it carries no reason, and unguarded it
  surfaces as a `NullPointerException` far from its cause. `SchemaSource.ofMap` exists because `schemas::get` is the
  natural first source and returns `null` for whatever the document chose: a miss is `NOT_PERMITTED`, lookup is by
  canonical identity so a pinned reference finds its entry, two keys canonicalizing alike are refused, and the map is
  copied.
- **The loader, not a source, verifies the `?sha256=` pin and the fetched `!!id`**; `FetchPolicy.requireContentHashPin`
  is what requires a pin. Caching is by canonical identity and never re-checked, resting on §10's immutability rather
  than the transport, so a cached entry survives its file's removal and the file source's policy check touches no
  filesystem; policy is re-checked on every reference, cached or not.
- **The read mode is which registry you hold**, and every reader a `Tson` makes is built over its own two registries, so
  a schema compiles once per `Tson`, not once per reader. A reader takes a `TsonCompiledSchemaRegistry` and checks its
  mode up front rather than failing on a cast at the first value. `resolve` takes no mode.
- **`validate` is `treeReader()` with a collecting receiver**, so there is no second implementation; it never throws
  for a bad document and still throws for a fault. `TsonDiagnostics.ofBaseSyntaxError` rethrows anything that is not
  a base-syntax failure, since laundering a fault into a diagnostic reports a false verdict and buries the stack trace;
  it is public because `LexException` lives in an unexported package.

Related: `design/compiled-registries.md`, `design/facades-and-tree.md`, `design/writers-and-document-header.md`,
`design/namespace-types-and-value-entries.md`, `design/cli-config-hashing.md`, `design/diagnostic-model.md`.

## Decisions that lost

- **`SchemaAccess` and `FetchPolicy` as loose settings.** A source and the policy governing it are meaningless apart,
  so they are one value, and the rules on which builder calls exclude which live on `SchemaAccess.Builder`, once for
  every front door: each call builds one source, so mixing two would drop one, and a deployment needing both writes
  the composition, stating the order. It is not named `SchemaLibrary`: §10's library is the store,
  `TsonSchemaRegistry`, and fetching is an opt-in way to populate it. `FetchPolicy` holds what any deployment admits
  and spends (size, cache count, a required pin); a timeout is not a component, a directory having none, nor is the
  host map, which is where this deployment reaches. It is `ProcessorPolicy`'s sibling, not its component: every
  reader carries a `ProcessorPolicy`, and none fetches.
- **A schema declaring its own profile.** It ties a coding decision to a format one and stops an application binding
  one schema two ways; selecting a constructor by matching the schema's field set is what no serialization library
  does, and the parameter names it needs are not retained. A `Tson` is one profile, and routing a document to the
  right one is the application's job.
- **A lock the API cannot get past** (a builder, with the registering methods removed from `Tson`). Whether a library
  is closed is the deployment's choice (§10.1), and an unlocked registry stays correct because loading is append-only.
- **A lock that compiles lazily.** It would keep the failure a deployment can meet at startup on the first request
  naming the schema.
