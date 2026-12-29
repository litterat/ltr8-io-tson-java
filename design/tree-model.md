# Tree model: `TsonValue`, `TsonDocument` and `TsonObjectDocument`

Design notes for the `tson-tree` module — the sealed `TsonValue` node model every tree read hands back — and
for the two document wrappers, `TsonDocument` and the object side's `TsonObjectDocument<T>`. Current form
only; history lives in git.

**Invariants**

- `tson-tree` requires `ltr8-jsonpointer` alone; `TsonValue` stays a pure value and the header lives on a wrapper.
- `TsonAtom.toString()` renders its value alone — it reaches a `Diagnostic`'s `expected`/`actual`.
- `get`/`at` never throw for what a tree lacks; a `TsonMissing` carries the pointer of the step that failed, and
  the first failure sticks. `at` throws only on a pointer RFC 6901 refuses, judged whole before the first step.
  "Missing" and "absent" stay distinct kinds.
- A schemaless read keeps a name as a `TsonAtom` holding text, the data grammar having no other form of one
  ([TSON-DATA] §7.2.5). It carries no referent, there being no closure to resolve in. Under a schema a reference-typed
  position delivers a `schema.meta.TypeRef` in a `TsonAtom` instead. A dependent field's node is whatever the type its
  sibling names reads to.
- There is one no-value node, `TsonVoid`; `null` is a `TsonAtom` holding the string `null`, and a `void`
  position admits `_` and nothing else.
- `as(Class)`/`asString`/… cast, `asInt`/`asLong`/`asDouble`/`asBigInteger` convert — a test asserting which host
  type a reader produced must use `as(Class)`.
- `TsonDocument` is `(id, imports, root)`; `TsonObjectDocument<T>` is a distinct type carrying `rootType`.
- No node carries a `Node` suffix, and the model is read-side only: no builders, no transforms.

Related: `design/facades-and-tree.md` (the readers producing a tree), `design/writers-and-document-header.md`
(`TsonTreeWriter`, `TsonDocumentHeader`), `design/front-door-and-config.md`,
`design/class2-compilation.md` (the compiled tree readers), `design/readers-and-diagnostics.md`.

## Tree model: `TsonValue` (`tson-tree` module)

What every tree read hands back — the compiled tree readers (`design/class2-compilation.md`) and the
schemaless `TsonTreeReader` alike. A sealed `TsonValue` over seven pure immutable node kinds (`TsonRecord`/
`TsonMap`/`TsonArray`/`TsonTuple`/`TsonAtom`/`TsonVoid`/`TsonMissing`), **structure-preserving** — TSON's
record-vs-map and array-vs-tuple distinctions survive into the model, where JSON's would collapse — and
annotation-aware, every node carrying its own `typeRef()` and `annotations()`.

- **`TsonDocument` is the model's document, and `TsonValue` stays a pure value.** [TSON-DATA] §2.2 —
  "Header directives are properties of the document, not of the body's root value" — is why the header is a
  wrapper rather than two more components on every node, and it makes the tree model the counterpart of the
  parser's own `ast.Document(id, imports, root)` rather than a value model with a hole where the document
  should be. It needs no dependency.
  - **Nothing says it is a data document**, because a data read is what produced it: a root tagged `!schema` is
    a *schema* document, whose value model is the schema model (`schema.meta` and its sibling packages), and a
    Class 1 read refuses one. Classifying a document before deciding how to read it is
    `TsonDocumentPeek.isSchemaDocument()`'s question, answered from
    the root's tag, never from the header.
  - **`readDocument` sits beside `read`, which still hands back the root value.** Changing what a read
    hands back, and every caller with it, would be a cost of *replacing* `read`, not of the wrapper.
    `TsonTreeWriter.toTson(TsonDocument)` closes the loop from the other end, the document's own directives
    winning over the writer's component by component and only where it has one — so reproducing a document
    reproduces it, while a writer configured for something the document does not state still contributes it.
  - **`TsonObjectDocument<T>`** (in `tson-compiler`, beside the facades) **is the object side's own**, and
    deliberately not the same type: it needs a
    fourth component, `rootType`, because a `TsonValue` carries its own `typeRef()` and a bound object
    carries nothing. Two arities are not siblings, so they are not named as such.
    - **What it carries is what the *read* established.** The class plus its bind context already fix which
      schema governs an object — one context per schema version is the design — so `imports` is the weakest
      of the three. The other two are not recoverable from anything the caller holds: `!!id` is
      per-document data (§2.2 makes it a property of the document, so a class modelling it as a field would
      misstate its own shape), and `rootType` is a name a `DataNameBinder` cannot hand back, mapping name to
      class where a profile lets one class serve several shapes.
    - **Which is why `describing(schemaUri, rootTypeName)` takes two arguments** where the tree writer's
      takes one. That is not residue of the reader dropping something — the name genuinely cannot be
      derived — but a document carries both, so `writer.toTson(document)` replaces restating at the call
      site what the read had just worked out.
    - A schemaless read leaves `rootType` empty rather than guessing from a wire type-ref it never checked,
      and a hand-assembled document naming a schema with no type is refused at write: the pair is what makes
      a document self-describing, and the directive alone leaves a reader with a schema and no way to pick a
      type from it.
- **`TsonAtom.toString()` renders its value alone, and that is load-bearing.** A reader reporting on a
  decoded value stringifies whatever it decoded, and in tree mode that is a `TsonAtom` — so the record's own
  default rendering would reach a `Diagnostic`'s `expected`/`actual`, the two fields that exist precisely so
  a consumer needn't parse the message, and the message itself wherever a reader interpolates a value
  (`RecordAbstractReader.verifyFixed`, `ArrayAbstractReader`'s `unique_items`). The type-ref and annotations
  stay reachable through the accessors. Composites keep the record default: rendering one as TSON text is
  `TsonTreeWriter`'s job, encoding and lossy spots and all.
- **A node's `equals` is no value identity.** It holds the tag and annotations, which are no part of one; a rule that
  compares nodes asks the reader's `ValueIdentity` (`design/readers-and-diagnostics.md`).
- **The names are chosen against Jackson, not in a vacuum.** No node carries a `Node` suffix, because
  Jackson ships `ArrayNode`, `NullNode` and `MissingNode` — a consumer using both libraries in one file
  would otherwise fully qualify every one. The sealed shape independently matches JEP 540's
  `JsonValue`/`JsonObject`/`JsonArray`/`JsonNull` (Simple JSON API, incubating in JDK 28), with
  `TsonRecord` + `TsonMap` staying *more* precise than `JsonObject`, which cannot distinguish the two.
- **Navigation is lenient but not silent.** `get`/`at` never throw for what the tree lacks, and the `TsonMissing` they
  return carries `path()` — the RFC 6901 pointer of the step that *failed*, as written, relative to the node
  navigation started from — so `at("/a/b/c")` distinguishes "no `b`" (`/a/b`) from "`b` had no `c`" (`/a/b/c`). Every
  missing comes from a navigation step, so there is no singleton and equality is by path; read it without a
  cast via `TsonValue.missingPath()`. The first failure sticks — stepping on past a missing returns the
  same node rather than extending its pointer. "Missing" (not in the tree) and "absent" (written, but
  holding no value) stay distinct kinds.
- **A name read with no schema is a `TsonAtom`**: a schemaless read cannot tell a name from any other token, and
  what a name names is a closure's question, which a schemaless read has none of. Under a schema a reference-typed
  position delivers the schema model's `TypeRef`, whose `referent()` answers it (`design/references.md`); the tree
  has no node of its own for it because `tson-tree` depends on no schema model.
- **There is one no-value node, `TsonVoid`, because there is one no-value spelling**: the `_` sentinel. A read that
  failed leaves no node at all — every read is all-or-nothing — so a `TsonVoid` in a tree always means the document
  wrote `_`. `null` is not one — §4 resolves boolean, number and string, so the unquoted token is a `TsonAtom` holding
  the string `null`, schemaless and under a schema alike, and it round-trips through `TsonTreeWriter` as the string it
  is. A JSON document's `null` reaches absence through a JSON reader, which maps it in the model, where the position's
  own state decides whether absence is admitted at all.
- **A `void` position admits `_` and nothing else** (`VoidReader`), which is where a second spelling would
  be cheapest to admit — the type has one inhabitant, so conceding loses no distinction — and it is refused
  there too. Conceding would make absence's spelling depend on the position's type, a rule an author
  computes rather than remembers.
- **Two families of value accessor, and the split is the point.** `as(Class)`/`asString`/`asNumber`/
  `asBigDecimal` only ever **cast** (`isInstance`), so they answer "what host type did the read produce?".
  `asInt`/`asLong`/`asDouble` (`OptionalInt`/`OptionalLong`/`OptionalDouble`, so a hot path doesn't box) and
  `asBigInteger` **convert**, and answer "what number is this?" regardless of host type — the stable way to read
  a number, since a tree holds each atom's natural value (`Byte` for a range a byte holds) and that class is no
  part of the contract. Conversion is exact for the
  integral ones — an integral fractional part converts (`123.0`, `234.56E2`), a real one doesn't, and
  out-of-range yields empty rather than wrapping — while `asDouble` accepts nearest-double rounding
  (demanding exactness would reject `0.1`) but rejects a magnitude that can't be finite, so nothing ever
  reads back as `Infinity`. Text is never parsed: `"42"` is a string per §4.4. A test asserting *which*
  host type a reader produced must therefore use `as(Class)`, not `asInt()`.
- **Read-side only, deliberately, and deferred until required.** There are no copy-on-write transforms and
  no builders — `TsonRecord.with`/`without`, `TsonArray.with`/`plus`/`without`, `TsonRecord.builder()`, a
  pointer-based `set("/a/b", value)` — and construction is the static `of(...)` factories. All of it would be
  pure `tson-tree` work with no compiler dependency, so the module is ready for it; what is missing is a
  concrete produce/edit use case, and `TsonTreeWriter` already closes the read→edit→write loop without one.
  **JEP 540 reached the same conclusion independently**, which is what makes this a decision rather than a
  shrug: it ships no transformation API and no builders at all, construction being static `of(...)` factories
  as here, and its Risks section defers the area outright — "During the incubation period, we will gather
  more information about use cases involving generating and transforming JSON documents, in order to evolve
  these areas of the API."

