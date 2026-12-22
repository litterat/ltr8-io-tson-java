# The compiled registries

`TsonCompiledVocabularyRegistry`, the resolution core over one `TsonSchemaRegistry`; `TsonCompiledSchemaRegistry`,
a per-mode read registry over a core; the standard library, forks and the lock; and why the read path is safe to
share. The registry's own storage rules are `design/linking-and-compilation.md`'s; `Tson.lock()` and the front
door are `design/front-door-and-config.md`'s.

**Invariants**

- **A registry states the config its schemas are linked under, and the core holds none of its own.** The core
  resolves, links, binds and fetches under `registry.config()`, and a compiled registry of either encoding binds
  under that config's context and takes no second: two contexts would describe one class twice and bind one type two
  ways.
- **A root is linked from the libraries it is given (`TsonLibrary`), in their order, the kernel's first**, under the
  defaults and the schema model's own context over those libraries, and locked; every core's registry is a fork of
  one. No configuration reaches a root, or it would be a function of the first core built and could not be shared.
- **One root per list, shared by every core over it, the standard list no different** (`LibraryMemo`, the binder's
  vocabulary held the same way). Keyed by the libraries in order, each by identity: two stating one id may differ
  in parsers and classes. Concurrent first builds wait for one link; a failed link is not held, so the next build
  meets the same refusal. The memo keeps the lists asked for most recently, since a caller may build libraries and
  drop them; a fork holds its root, so a dropped root costs a relink, never a live core its schemas.
  Each document is read from its library's text, checked against its digest, under `registeredOnly`, so an import no
  earlier library holds is refused rather than fetched. The list is composed in code, never discovered
  (`ServiceLoader`, a classpath scan): what a deployment serves is then what its code says. Each core still compiles
  the kernel's vocabulary against its own context. The kernel is read from `TsonBundledSchemas` whatever the source:
  it is the revision the library was built for, and its bootstrap is built from those bytes.
- **A fork is closed whenever it is taken.** It copies its base's schemas under the base's registration lock: a schema
  is registered after what it imports, and an unexcluded copy of a concurrent map walks its bins in index order, so it
  can see the later entry and miss the earlier (`TsonSchemaRegistryTest` reproduces it). Each copy shares its
  original's fields and names the fork as its registry. A fork has its base's config (only a root forks under
  another), starts unlocked, and shares no compiled form with its base.
- **A locked registry loads nothing** ([TSON-SCHEMA] §10.1). A reference to a schema it does not hold, from a data
  document, an `!!import` or an extern, is refused as `SCHEMA_NOT_PERMITTED` before any source is asked: a closed
  library's miss is never "not found". A resolution the lock overtakes registers nothing and is the same refusal,
  never the registry's `IllegalStateException` escaping a read; one that lost the race to a resolution registering
  before the lock is handed the held schema, since handing back what is held registers nothing.
- **The read path does not depend on the lock.** The lock is checked on a miss alone; a hit reads as it does unlocked.
  What the lock changes is what a miss does and, through `Tson.lock()`, when a compile failure is met.
- **The refusal's message is for whoever sent the document; the deployer's hint is not in it.** The hint rides as
  the exception's cause (`LockedRegistryException`) and a read reports it as the diagnostic's `expected`, the one
  component a fetch code fills with fixed prose, so a server answering a remote client can leave it out.
- **The read mode is which registry you hold**, not a compile parameter. Resolution is always the core's,
  bind-anchored whatever the mode (`TsonCompiledSchemaRegistry`'s Javadoc has why); only the final compile is not.
- **A compile is memoised per schema in each read registry**, a function of an immutable schema and its registry's
  config, so a race duplicates work and never state.
- **A combination of imports is linked from the registry and never registered**: a schema of no entries importing
  each, under a derived identity, linked rather than assembled from the members' compiles since it has verdicts none
  of them has, and from what a locked registry holds. **One set is one entry, whatever its order**: §2.2.3's verdicts
  carry none, but a link's insertion order reaches a read (the names a diagnostic lists, a schema map's members), so
  the members go in canonical order, by identity alone. The sender chooses the set, so the memo holds `COMBINATIONS` and
  evicts the eldest on insert: an entry is a function of the set, so eviction costs a relink, never an answer.
- **An import cycle is caught by a per-thread in-flight set**, never a cache lookup: a schema is registered only once
  it has linked, so a cycle re-enters resolution for an identity in no registry, and unguarded that is a
  `StackOverflowError`, an `Error` from author input that no diagnostic sees and the exception policy cannot classify.
  Per thread, because concurrent resolution of one identity is safe and a registry-wide set would make the second
  thread's ordinary entry look like a cycle. It throws even with a receiver: the namespace itself fails.
- **A schema carries its content hash, and every reference's pin is checked against the schema it resolves to**, cached
  or not, in both encodings (§10.2). A fetched document's bytes are verified before they are parsed, so mismatched
  content is never used and a rejected fetch registers nothing. A schema with no hash (no terminator after its `!!id`
  line, or read from no document) loads; a pin naming it is refused. Conflicting pins for one identity error.
- **On a race the pin is checked against the schema handed back**: a source may answer two fetches differently.
- **What a race duplicates is work, never state.** Concurrent first use of one identity both resolve, and
  `registerIfAbsent` and the compiled caches keep the first entry; a check-then-`register` shape would fail the loser
  as a `SCHEMA_ERROR` against a good document on a process's first concurrent requests (`ReadPathConcurrencyTest`).
  Explicit `register` of a present identity stays an error: doing it on purpose is a caller mistake.
- **A hit takes no lock.** The schema registry is a `ConcurrentHashMap` read without its monitor, which registration,
  `lock` and `fork` take; the compiled caches do a `get` before any `putIfAbsent`. The rest of a read holds no shared
  mutable state: a lexer and stream per read, and every compiled reader immutable bar the one `volatile`
  `CompiledReaders.delegate`, rebound once. So a `TsonCompiledSchema` is safe to share, and that guarantee is stated
  on `Tson` and `ProcessorConfig`, where a consumer reads (`SharedInstanceConcurrencyTest`).
- **A value entry no class binds is held as a tree** by the core; a bind registry of either encoding refuses one
  anywhere in the closure it compiles (`UnboundValues`, one implementation), and a tree registry, `Tson.resolve` and
  `validateSchema` refuse nothing, so a schema loads and validates without host classes. The bind registry's `get`
  and `compile` are where a consumer first obtains a schema to bind, and one binding under it expects every value of
  its closure as the class its context names.

Related: `design/linking-and-compilation.md`, `design/class2-compilation.md`,
`design/namespace-types-and-value-entries.md`, `design/front-door-and-config.md`, `design/cli-config-hashing.md`.

## Decisions that lost

- **A content-hash map beside the schemas, keyed by identity.** An entry lost or never written made the check find
  nothing and verify nothing, indistinguishable from a verified pin, and the map sat in the core, out of `tson-json`'s
  reach. A field of the schema cannot be lost.
- **Loading the six afresh per registry.** The simplest model, measured at 48 ms and 91 MB allocated per registry
  warm, against 0.1 ms for a `Tson` over the shared six: a registry per request cannot afford it.
- **Extending the standard root with a list's extra libraries.** The CLI's list puts temporal.tn between numeric.tn
  and net.tn, so a prefix rule serves some lists where a key on the whole list serves all.
- **Weak or soft references to roots.** A root holds its libraries, so a weak key is kept alive by its own value, and
  a soft one leaves whether a build relinks to the collector.
- **A parent registry with fall-through lookup.** A fork holding copies needs no chain and no rule that a parent be
  locked.
- **A lock checked on every read.** The read path is one path either way, and a hit has nothing to ask.
- **The deployer's hint in the refusal's message.** The message is the sender's, and a server forwarding it would
  hand a remote client the deployment's own remedy. A `Diagnostic` component of its own is the clean carrier, and
  costs `tson-base`, the CLI's `diagnostics.tn` and the JSON stack; `expected` carries it meanwhile.
- **Serializing first use of an identity.** A lock held across a fetch serializes unrelated loads, and the resolution
  recurses into itself; settling at the caches costs only duplicated work.
- **A monitor on the read path**, an access-ordered LRU of combinations among them. Measured, the gain of going
  lock-free is small (~6% at 32 threads on 16 CPUs, nothing below), but a monitor there is a ceiling that arrives with
  the core count rather than a cost a profile shows, and the critical section can only grow.
