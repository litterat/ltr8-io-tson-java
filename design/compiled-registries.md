# The compiled registries

Design notes for `TsonCompiledVocabularyRegistry` and `TsonCompiledSchemaRegistry`: the shared resolution core, the
per-mode read registries, the import-cycle guard, content-hash verification, and the read path's concurrency. Current
form only; history lives in git.

**Invariants**

- The core compiles a schema as vocabulary only when a resolution reads through it, lazily and once per identity;
  data reads compile per mode in a read registry.
- The six bundled schemas are linked once per process, in a locked registry holding only them, and every core's
  registry is a fork of it, holding a copy of each that shares its linked form. No configuration reaches them, the
  bind context included: one that did would make them a function of the first core built. Each core still compiles
  the kernel's vocabulary against its own context.
- A fork copies its base's schemas under the base's registration lock, so it is closed whenever it is taken; each
  copy shares its original's fields and names the fork as its registry. A fork has its base's config, and only a
  root forks under another. It shares no compiled form with its base.
- The read mode is which registry you hold, not a compile parameter; resolution is always bind-anchored and delegated to
  the core.
- An import cycle is caught by a per-thread in-flight set, not a cache lookup and not a registry-wide set; it throws even
  with a receiver in play.
- A schema carries its own content hash, and a reference's pin is checked against the schema it resolves to, on
  every reference, cached or not, in both encodings; a fetched document is verified before it is used or registered.
- A schema with no content hash loads; what gets refused is a pin naming it.
- On a race, what is duplicated is work, never state; explicit `register` on an identity already present is still an
  error.
- A cache hit takes no lock; a read canonicalizes its schema URI once.
- A value entry no class binds is held as a tree by the core, read at a tree-mode checkpoint; a bind registry of either
  encoding refuses one anywhere in the closure it compiles (`UnboundValues`, one implementation), a tree registry
  nothing.
- A compiled registry of either encoding is over one schema registry and binds under its config's context; none takes
  a second, which would describe a class twice and bind a type two ways.

Related: `design/linking-and-compilation.md`, `design/class2-compilation.md`, `design/namespace-types-and-value-entries.md`,
`design/cli-config-hashing.md`, `design/facades-and-tree.md`.

## The registries (`tson-compiler/{TsonCompiledVocabularyRegistry,TsonCompiledSchemaRegistry}.java`)

Two registries over one shared resolution core, the compiled-side counterparts to `tson-schema`'s
`TsonSchemaRegistry`.

- **`TsonCompiledVocabularyRegistry`** is the shared **resolution core**, and *is* the on-demand
  `TsonCompiledSchemaLoader`. It is built over one `TsonSchemaRegistry` and resolves, links, binds and fetches under
  the registry's `config()`, holding none of its own; it owns a bind-mode resolver over that config's context,
  the check of a fetched document's content hash, and the kernel's bootstrap. Its loader interface:
  `resolveLinked(uri) → TsonSchema` (an `!!import` target, or a user schema —
  fetched/resolved/linked/registered), `compileReady(ready, pending, tree)`, a checkpoint of a resolution in progress in
  either mode, neither registered nor cached, which every value a schema document reads is read at
  (`design/resolver-vocabulary-and-bootstrap.md`), and `loadVocabulary(uri) → TsonCompiledVocabulary`, a schema's
  **compiled vocabulary**. Only the kernel's is cached: its pre-loaded stand-in, which the kernel's own resolution reads
  every head through, and its registered compile once something asks for it. No resolution compiles anything into the
  core.
  `withStandardLibrary(config)` builds a core over the standard library's registry forked under `config`; that
  config's identifier policy and `LimitsPolicy` are what user schemas link and resolve under (`limits()`, whose
  wait depth `SchemaResolver` counts).
  The bundled schemas resolve under the defaults and bind through the schema model's own context whatever is configured,
  so a deployment cannot break them, and that is what lets one linked library serve every core. The kernel,
  meta.tn, is always read from `TsonBundledSchemas`, whatever the `SchemaSource`: it is the revision the library was built
  for.
- **`TsonCompiledSchemaRegistry`** is a **per-mode registry of compiled user schemas** over a core, built
  via `TsonCompiledSchemaRegistry.tree(core)` / `bind(core)`. **The read mode is which registry
  you hold**, not a compile parameter. `get(uri)` resolves through the core (`resolveLinked`) and compiles
  the linked form standalone in its own mode, cached by identity; `compile(linked)` is the uncached
  primitive. `get(List<String> imports, receiver)` is a data document's read under several imports: one import is
  that schema's own compilation, several are linked as a schema with no entries of its own importing each (a name
  two declare differently being §2.2.3's collision), under a derived identity never registered, and compiled once
  per set.
- **Resolution is always bind-anchored, so it is delegated to the core regardless of read mode.** A schema's own
  `!enum`/`!numeric.integer_type` instances bind to `schema.meta.Top` objects — a tree reader's `TsonValue` can't stand in —
  so every read registry shares the one bind-mode core for resolution; only the final compile runs in the registry's mode
  (one factory set, no scoping: linking already established that every head the schema applies is in its namespace). The core
  and the bind read registry share one `DataBindContext`, the configured one composed with `SchemaModelNameBinder.INSTANCE`,
  which owns every entry of meta.tn and each library's members under its map (`numeric`, `temporal`, `net`)
  (`SchemaModelNameBinder.over`, `design/front-door-and-config.md`), so a schema's value entry and a data document's value of
  the same type bind to the same class. A user schema importing core.tn gets core.tn's entries merged into its own linked
  form (by `link`) and compiled inline in the read registry's mode.
- **A schema obtained to bind holds no tree.** The bind registry's `get(uri)`, `get(uri, receiver)`, `get(imports,
  receiver)` and `compile(linked)` refuse a value entry of the compiled closure that the core held as a tree, an
  instance of a constructor of no types included (`refuseUnbound`): `MissingBindingException`, a `BIND_MISMATCH` naming
  the entry, or one `BIND_MISMATCH` per entry through the receiver, `schemaPointer` `/entry`. That is the narrowest
  point a consumer first obtains a schema for binding, and a consumer binding under it expects every value of its
  closure as the class its context names; the tree registry, `Tson.resolve` and `validateSchema` refuse nothing, so a
  schema loads and validates without host classes.
- **An import cycle is caught by what is *in flight*, not by a cache lookup** (§2.2.3). A schema is
  registered only once it has linked, so while `a.tn` is resolving it is in no registry at all and `b.tn`
  importing it back re-enters `resolveLinked` for the same identity and fetches it again — unguarded, that
  is unbounded recursion ending in a `StackOverflowError`: an `Error` raised by ordinary author input, which
  no `Diagnostic` ever sees and which the exception policy cannot classify. `resolving` holds the identities
  this thread is part-way through, and the chain closing the cycle is what the message names, so any one of
  its links is the edge to break.
    - **Per thread, not per registry**, and that is not incidental: concurrent resolution of one identity by
      two threads is safe here by design (below), and a registry-wide set would make the second thread's
      ordinary in-flight entry look like a cycle to the first. Recursion through `!!import` is
      strictly within one thread, which is exactly the scope of the question.
    - It **throws even with a receiver in play**, on the same footing as an unloadable `!!import`: what fails is the
      namespace itself, so carrying on would report every reference into the unresolvable half as a second problem. What
      is *not* here is the ordering half — collecting a schema's transitive closure and resolving it dependencies-first,
      so callers stop hand-sequencing registration (`BACKLOG.md`).
- **A schema carries its content hash, and a pin is checked against the schema it resolves to** (§10.2). The
  hash is taken where the text is parsed (`TsonSchemaParser.contentHash`) and rides the document, the resolved
  form and the link onto `TsonSchema.contentHash`, so no route registers a schema read from a document without
  it. What lost is a map beside the schemas, keyed by identity: an entry lost or never written made the check
  find nothing and verify nothing, indistinguishable from a verified pin, and the map sat in the core, out of
  `tson-json`'s reach. The core checks a fetched document's bytes before parsing them (a bundled schema's
  digest, the reference's pin), so mismatched content is never used and a rejected fetch registers nothing;
  every reference after that, cached or not, is `TsonSchema.verifyPin`, which `JsonCompiledSchemaRegistry.get`
  calls too. Conflicting pins for one identity error, at most one matching the schema's hash. `register(linked)`,
  what `Tson.resolve`/`validateSchema` reach, verifies the document's own `!!id` pin, §2.2.1's id line being
  excluded from the hash input precisely so a document can carry its own hash.
- **On a race the pin is checked against the schema handed back.** Two threads fetching one cold identity each
  verify their own bytes, and `registerIfAbsent` keeps the first: a source may answer two fetches differently,
  so the loser checks its pin again against the schema it is given.
- **A schema with no content hash loads; a pin naming it is refused.** §2.2.1 asks for the terminator of a
  *content-addressed* document, so a single-line schema is one no reference may pin, not one that fails to
  load: `TsonContentHash.sha256IfAddressable` answers empty where `sha256` would throw, which would make an
  unpinned single-line schema an `IllegalArgumentException` escaping the read as a fault. A schema read from no
  document (assembled by hand, the kernel's bootstrap form, a combination of imports) has none either. Two
  states, not three: a pin against either is a `ContentHashMismatchException`, which §2.2.1 requires ("the
  target of a hashed reference MUST carry an id line"), its message naming both causes.
- **Concurrent first use of one identity is safe, and deliberately not serialized.** `loadVocabulary`/
  `resolveLinked` recurse into themselves and hold no lock across a fetch, so two threads reaching the same
  cold identity both do the work; the caches settle it, keeping the first entry and handing it to both
  (`TsonSchemaRegistry.registerIfAbsent`, `compileAndCache`). **What is duplicated on a race is work, never
  state** — one linked form and one compiled vocabulary per identity, always. The stake is real rather than
  hypothetical: a check-then-`register` shape fails the *loser*, and on a read that surfaces
  not as a crash but as a `SCHEMA_ERROR` against a document with nothing wrong with it, on the first
  concurrent requests a process ever serves (`ReadPathConcurrencyTest` pins both halves). Explicit
  registration stays strict — `register` on an identity already present is an error, since doing that
  on purpose is a caller mistake however many threads are involved. `DataBindContext.getDescriptor`, the
  other read-path cache, has the same shape and settles a race the same way.
- **A hit takes no lock either.** Every data read reaches two caches — `TsonSchemaRegistry`'s identity map
  (through `resolveLinked`) and `TsonCompiledSchemaRegistry`'s compiled map — and in a process that
  registered its schemas at startup, which is what this design asks for, both hit essentially every time.
  So neither hit is allowed to serialize: `TsonSchemaRegistry` holds a `ConcurrentHashMap` and its lookups
  are plain reads rather than `synchronized` methods, and the compiled cache does a `get` before
  `computeIfAbsent`, which takes a bin lock only for a key sitting behind the first node. Registration
  takes the registry's monitor, which `fork` takes to copy the map and no lookup takes: a schema is
  registered after what it imports, and an unexcluded copy of a concurrent map walks its bins in index
  order, so it can see the later entry and miss the earlier (`TsonSchemaRegistryTest` reproduces it).
  **Measured against a monitor, the gain is small on a 16-CPU machine** (~6% at 32 threads, nothing
  below that): the critical section is a map lookup, and a JVM absorbs an uncontended monitor well. It is
  lock-free because a monitor on the read path is a ceiling that arrives with the core count rather than a
  cost that shows up in a profile, and because the section can only grow.
- **A read canonicalizes its schema URI once.** `CanonicalIdentity.canonicalize` is an `Iri`
  parse, and three places want its result for one document — the compiled-schema cache's key, the resolution
  cache's key, and the schema registry's own lookup. The identity is computed at the top and passed
  down (`resolveLinked(uri, identity, receiver)`, `TsonSchemaRegistry.getByCanonicalIdentity`), with the
  single-argument forms kept as the door for anyone holding a URI as written. **Not a shortcut past the pin
  check**: `TsonSchema.verifyPin` runs on every reference, and `BundledSchemaPinTest` pins that a wrong pin
  is rejected once the schema is compiled and cached.
- **The rest of the read path needs no locking at all.** A `Lexer`/`TsonDataStream` is built per read and
  shared with nothing, and every compiled reader is immutable — the whole `reader` package holds exactly one
  non-final instance field (`CompiledReaders.delegate`, `volatile`, rebound once at the end of a compile).
  So a `TsonCompiledSchema` is safe to share across threads, which is what makes a `Tson` worth sharing.
- **Both halves of the guarantee are stated on `Tson` and `ProcessorConfig` themselves** rather than only in
  the design notes — a consumer reads the front door, not `design/`, and that guarantee is what decides
  between one instance and one per request (`SharedInstanceConcurrencyTest` pins it at that surface). What is
  still open is everything *outside* a read: registering schemas concurrently. **Mutating a `DataBindContext`
  after use is not one of them** — registration is `DataBindContext.Builder`'s and closes when the context is
  built, so the API cannot express a registration arriving after `getDescriptor` has handed out a descriptor
  for that class.
