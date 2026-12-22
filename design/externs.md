# Externs

`!meta.extern` ([TSON-SCHEMA] §5.13, §7.9): one entry of another schema under a local name, loaded with the imports,
and a value read, bound and written through it in both encodings.

**Invariants**

- **An extern is found by its written head** (`Externs.written`, nested maps included), so every extern's schema
  loads right after the imports merge, before any declaration is made ready. A head reaching `meta.extern` through
  an alias is refused: only the written head is collected, and an alias that resolved would build an extern whose
  schema nothing loaded. An import-free schema's own `meta.extern` is its own entry, and loads nothing.
- **The foreign schema loads as an import does** (`resolveLinkedForExtern`): same source, policy, per-identity digest
  and cycle guard. A failure refuses the importer whole, prefixed with the extern, and keeps its classification.
- **The cycle guard knows its edges.** `TsonCompiledVocabularyRegistry.resolving` maps each identity in flight to the
  extern that reached it (null for an import), so a cycle over imports and externs together is one check, its path
  marking each extern edge. A document held as text is in flight under its own `!!id` (`resolveAndLink`): a
  reference reaching it is the cycle, never a fetch.
- **One kernel is judged by identity, before a fetch.** A closure reached through an extern edge that names a kernel
  of another revision (`TsonBundledSchemas.isKernelOfAnyRevision`) is refused there, naming both kernels: this
  library pre-loads its own kernel alone, and the other would fail as an ordinary document, about its grammar.
- **What an extern lands on is found, never held.** `Extern` holds its schema's reference, a `SchemaReference`
  (identity and pin), and the foreign name; its target is looked up by that identity in the registry holding its
  schema (`TsonSchema.externTarget`), so no schema holds another and a fork's copy finds the fork's. The lookup runs
  once per extern as a schema links (`ExternHops`), and where a reader, plan or writer is built, never per value.
- **The extern's schema is found by its written text before it is read.** Externs load with the imports, from the
  parsed document's written heads (`Externs.written`), before any field is read to its type, so a reference that is
  no schema reference is refused there, through the extern, with `SchemaReference`'s words, and the field read never
  sees it. The read to `meta.schema_reference` is the same grammar, so the two never disagree.
- **Nothing a schema's entries hold reaches a schema or a registry.** A name a data document writes under a
  reference is judged by the closure the link left on it (`RefBody.Values`), which compares through
  `ExternIdentities`: each extern's landing and the constructors admitting it, as identities taken at link. A
  closure holding a registry would answer a fork's copy from the registry it was linked in.
- **A hop the link refuses lands nowhere, in any schema**: `ExternTarget.landing` judges its end by the linker's own
  `noType`, so a use reports nothing further and an unregistered checkpoint form reads as its link judged.
- **Every judgement through the hop compares the landing by identity** (`ExternHops`): the declaring schema and path
  at the end of alias hops and further externs, a disjointness class classified in the namespace holding the entry.
  `KindMembers` alone treats an extern as no member, since its own construction is `meta.extern`, IS-A `meta.top`:
  only a caller holding the link can judge it.
- **A foreign schema importing nothing writes the processor's kernel's forms** (§3.3.1), so a constructor its closure
  lacks is looked up, by identity, in the importer's namespace, which holds that kernel.

**Reading through an extern** (`ExternReader`, built in `TsonSchemaCompiler.Compilation.boundary`)

- **The body is read by a foreign schema's own compiled reader**, so nothing re-resolves a name per scope. Each
  foreign schema compiles once per identity and mode, cached (`ForeignSchemas`). A miss compiles outside any lock and
  `putIfAbsent`s: the compile reaches the cache again, which `computeIfAbsent` cannot.
- **The boundary consumes the tag and the annotations in front of the value, in the enclosing scope, and hands a
  foreign reader the value untagged**, read as the entry the tag reached. Handing it a foreign name instead refuses
  what the boundary admitted wherever the target takes no tag of its own name: a choice, a member-dispatched base.
- **What a tag may name is fixed at compile, by identity** (`tson-schema`'s `ExternAdmission`, a link fact both
  encodings' boundaries and the writer's tags read): any name of the enclosing scope, extern or not, reaching past its
  aliases and externs the target, an entry IS-A it, or, where it is a choice, a variant or an entry IS-A exactly one.
  A choice with an extern variant tallies that variant's names from the same admission, in one place for both
  encodings (`ChoiceSelection`). A name reaching an entry no extern
  reaches is read where the position's foreign schema reads it, if that namespace holds the entry, else in the schema
  declaring it, found in the registry holding the enclosing schema (`TsonSchema.registry`). Where that is the
  schema being compiled, it is read by that compile's own reader for the entry: obtaining the schema would compile
  it again from inside its compile, without end. An abstract target naming no selectors is refused at the boundary,
  so the message names the subtypes this scope can write rather than the foreign schema's.
- **The scope is the cursor's, for the one call that reads the value** (`ScopeCrossing`, in both encodings), not a
  field of every context copy, which would be bytes on every read. The schema location restarts inside, and a schema
  document's sink hears nothing there, the names being judged by the foreign readers rather than recorded for this
  link.
- **A tree value at the boundary carries the outer name** (the tag written, else the extern), so the writer writes
  back a tag the enclosing scope admits.
- **Bind mode needs nothing of its own inside**: every class is asked of the binder by its entry's identity
  (`TsonSchema.bindingCandidates`). An annotation
  through an extern in a schema document binds where the foreign classes are bound and is a tree where not.
- **The annotations in front of the boundary reach a bound record through its carrier** (`ExternReader.carrying`),
  rebuilt once where some were written; a class with no carrier drops them, the boundary having checked them.

**Reading through an extern in JSON** (`tson-json`'s `reader.ExternReader`, [TSON-JSON] §8.6)

- **One object carries both scopes, so the boundary takes its `$type` off it.** The inline form crosses with its
  leading `$type` consumed and its opening put back (`JsonReadContext.CROSSING`), the foreign reader reading the rest
  untagged; the wrapper's `$value` crosses as it stands. A `$type` leading `$value` is refused before anything
  crosses ([TSON-JSON] §3.3).
- **A dispatcher that matched an extern's name hands it the whole annotation object** (`ExactReader.takesWrapper`):
  handed the `$value`, the boundary would never see the tag, which is what names a subtype or a variant there.
- **A question about a type's shape follows the extern** (`AliasChain.landed`): a choice's class table, a map key's
  form, an identifier element. Asked of the `Extern` body, each answers as for no type.

**Writing through an extern** (`writer.ExternTags`, from `TsonObjectWriter.describing(linked, root)`)

- **Only a tag is the enclosing scope's**; the body is written as the class writes it, the foreign schema's names. A
  union member at a boundary is tagged with the enclosing scope's name for the entry its class is bound to: the
  extern for the target, an admitted name for a subtype or a variant. A class bound to no admitted entry is a
  `WriteException`, never the foreign name, which the boundary would refuse.
- **A class maps to its entry by asking forward**, for each admitted entry, what the scope's `BindingTable` answers:
  the one its compile in the writer's bind registry holds, which the read binds by, so the write inverts it. The
  writer loads none and has no context of its own, so it describes only the schema its registry holds.

**Decisions that lost**

- **Admission stated in each encoding**: two copies of a judgement made of the link alone.
- **Teaching the foreign record reader to skip an outer `$type`**: it would have to know which scope it is in.
- **A namespace on `@Typename` naming a class's entry when writing**: a second authority beside the binder, which the read
  cannot consult (no index runs from an annotation to its class).
- **Handing the boundary's annotations to the foreign reader through the context**: bytes on every context copy.
- **Tags derived from `describing(uri, root)`**: a fetch, or a failure, at derivation for a schema never loaded.
- **Compiling the foreign schema inside the importer's compile**: once per importer and per checkpoint.
- **Loading each scope's table when the writer is derived**, under its own context: every bound class described
  again per writer, and, under another context than the registry's, a tag the read does not invert.
- **A `scope` component on `Diagnostic`**: `schemaId` already names the schema whose names were read.
- **A target on the model record** (`@Unbound Optional<Target>` on `Extern`): a link fact on a body, which
  `schema.meta`'s equality and the binder's component analysis then meet.
- **A map of targets on `TsonSchema`**: foreign schemas held by reference, which a fork's copy cannot re-point.
- **Loading the foreign schema when the importer links**: too late for a value read at a checkpoint that reaches an
  extern, and it leaves the cycle guard blind to the extern edge.
- **Comparing across the boundary by spelling**: exact only while both closures hold one kernel and share no other
  schema; identity costs one walk.
