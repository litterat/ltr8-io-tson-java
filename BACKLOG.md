# Backlog

The actively-tracked engineering backlog for this implementation. Same convention as
`SPEC-FEEDBACK.md` (a versioned, checked-in list) but for project work rather than spec
ambiguities. Grouped by theme, not priority — reorder/prioritize as needed. See `STRUCTURED-OUTPUT.md`
for the target-use-case plan (LLM structured output validation) — that's tracked separately since it's a
vision/plan document, not a plain punch list; the JSON encoding's own outstanding work is a section
below — and the `design/` notes for the technical detail behind several of these items.

**This file is a clean list of outstanding work and nothing else.** Every entry must name something someone
could pick up and do. Three things are therefore not entries, however true they are:

- **What was done.** An item that ships comes out entirely — not annotated as complete, not kept as a record
  of how it was solved. Git history is the log.
- **What was decided against.** A won't-do is not work. It comes out too.
- **What might become work later.** A standing note to revisit something if conditions change is not an
  outstanding item; nobody can act on it today, and it sits in the list forever looking like a task.

Where any of those has to survive its entry — a won't-do someone would otherwise re-propose, the why behind
a shipped design, a condition that should trigger future work — it belongs in the `design/` note, the Javadoc,
or the test that owns the area, where the person who trips over it will actually be looking. Not here.

Prose inside a live entry follows the same rule: say what is left to do and what constrains it. Recounting
which halves already work turns an item into a status report, and it goes stale silently.

**And an entry filed as a gap must be one.** A throw that means *your schema is wrong* is not a gap however
it is spelled, and neither is one that means *an invariant broke*. The test is the same one the exception
policy uses: a schema error's verdict does not change when this library improves; a gap's does. It is worth
stating here rather than over one section, because the CLI's exit 1 against its exit 70 rides on the
distinction, and a misfiled entry is how a wrong classification gets adopted rather than noticed.

---

## Resolution & linking generality

Every real schema resolved so far (the bundled schemas, meta.tn to policy.tn, and hand-built test fixtures)
happens to fit a narrow shape this pipeline already handles — declared in dependency order, with
callers hand-sequencing registration themselves. What follows is what's missing for the *general*,
spec-required case:

- [ ] **A refinement is its family's to apply, read alone** ([TSON-SCHEMA] §5.7; `SPEC-FEEDBACK.md` #37, #41).
  `DefinitionResolver.mergeWithSource` lays a refinement's fields over its source's serialized ones and reads the
  result, and each case where two fields state one thing is patched into the merge: a field group's options
  (`replacedOptions`), an enum's `name_type`, a collection's facets, a field the constructor fixes. Read the
  refinement body alone, as the facets it states, and hand it to the family, `source.refine(stated)` giving the
  refined atom or the reasons it is not one, so the merge, the choice between a group's options, narrowing and the
  result's coherence are one family-owned step and `replacedOptions`, `checkNarrows` and the serialize-and-re-read go.
  Two things stand in the way of reading it as the family's record: a facet required with no default
  (`float_type.format`), and a defaulted facet (`refuse_nan ~ false`), whose absence a record read cannot tell from its
  default. Decide the carrier first: the family's record with every facet optional and defaults applied by accessors,
  or the stated fields as read values.
- [ ] **A family's coherence and refinement sit beside its type constructor, not on its record.** The meaning of a
  family's facets is in two places: the schema record (`coherenceCheck`, `constraintsCheck`) and the type constructor
  that builds the format from it, whose builder refuses an incoherent configuration again. Move both questions to the
  constructor (coherence is whether it constructs), so a record is data alone. The resolver then needs the processor's
  constructors, the kernel's during bootstrap included, one stage earlier than the linker builds each entry's atom; an
  atom no constructor builds (`void`) keeps the admit-everything default. Follows the entry above.
- [ ] **A tree read does not read a dependent value against a sibling written in place** ([TSON-SCHEMA] §5.2).
  `setting => { kind: meta.type_expr  v?: kind! }` with `kind: { of: !meta.array { element_type: int32 } }` reads `v`
  against the array in bind mode, where the sibling binds to its `TypeInline`; a tree read holds the sibling as the
  record it is written as and reports `v` `NOT_IMPLEMENTED` (`RecordAbstractReader.Dependents.heldInPlace`, and
  `tson-json`'s `RecordReader`). Build the `TypeInline` a tree's wrapper record denotes (its `of`'s tag and fields,
  read against the kernel's model) and read the value through its reader, in both encodings. Where the sibling holds a
  dependent type no reader is needed: §5.2 refuses it as naming no type a value can be read against, and a tree read
  reports `NOT_IMPLEMENTED` there too (`!meta.record_field { type: { of: !meta.dependent { on: kind } }  role: DEFAULT
  value: 5 }` read as data).
- [ ] **A value entry is not read against a field typed by an application written in place** ([TSON-SCHEMA] §4.1,
  §5.10). With `box => <T> { v: T }` and `holder => { b: box<text> }`, `h1 => !holder { b: { v: "x" } }` is refused as
  `NOT_IMPLEMENTED` (`UnclosedApplicationReader`): the application closes in place once every declaration is ready, and
  the value entry is read before then. Inside a container written in place, `holder => { b: [box<text>] }`, the entry
  is refused even for `b: []` ("no ValueReaderFactory registered for constructor 'meta.apply'"), and the same holds
  inside a namespace value. A data document and a JSON document read both types. Read a value entry after the
  applications its type holds have closed, or hold it as a dependent value is held until link. Add `schema/valid`
  vectors for the field and the container form.
- [ ] **A record-typed annotation on a declaration needs a host class** ([TSON-SCHEMA] §6). With `note =>
  @meta.annotation { b: text }`, `page => @note:{ b: "x" } { title: text }` fails `tson compile` with `BIND_MISMATCH`
  ("no bound Java class for 'note'", exit 78), on a declaration or a field; an atom, enum or array annotation type
  loads. `SchemaResolver`'s annotation read falls back to a tree for a foreign annotation alone, where a value entry's
  payload always falls back. Read a local annotation's value as a tree where no class binds its type.
- [ ] **A record written in place carries its fields' annotations beside its payload** ([TSON-SCHEMA] §3.3.3).
  The desugarer keeps the annotations on a field of `r => { at: { @note:"hi" a: int32 } }` off the `meta.record_field`
  payload it writes, in `SchemaPositions.WrittenField`, for `DefinitionResolver` to resolve in the schema's namespace;
  a payload's annotations resolve there now, so write them on the payload and keep only the position beside it.
- [ ] **A value at an abstract record in place is refused with a reason that cannot apply** ([TSON-SCHEMA] §5.10.1,
  §7.2). Under `r => { at?: { kind: text =?  x: int32 } }`, `!r { at: { kind: a  x: 1 } }` reports "no schema in this
  closure declares a subtype of '{ kind: text  x: int32 }', and it is abstract, so nothing can stand here -- the schema
  that declares its subtypes is not among those this document's own schema imports"
  (`RecordExtensionDiagnostics`). No schema can declare a subtype of a record nothing can name; the same message
  follows an abstract application closed in place (`s?: shape<circle>`). Say that a record written in place that is
  abstract is empty, at both encodings' readers.
- [ ] **A syntax error in a data document read under a schema is filed as a validation error** ([TSON-DATA] §8.1).
  `!cell { kind: text  v: kind! }` read against its schema reports the separation error under the code
  `VALIDATION_ERROR` ("expected well-formed TSON"), which the conformance runner maps to `validation`; §8.1 files
  adjacency and separator errors under `parser`. The validate vectors that state `parser` (an argument list in data)
  are checked by the subject failing a Class 1 parse instead (`Class2ConformanceSuiteTest.checkValidateVector`). Give
  the read a code the runner maps to `parser`, and check those vectors by it. The token before the error is judged
  first, so the report leads with a diagnostic of another category: `t: box<text>` at a `meta.type_ref` field reports
  `ATOM_CONSTRAINT_VIOLATION` for `box`, and `v: kind!` at an `int32` reports `ATOM_FORM_INVALID` for `kind`, each
  ahead of the separation error. Report the syntax error as the document's verdict, in a collecting read too.
- [ ] **An application through an alias of a parametric record is pinned at a composition operand alone** ([TSON-SCHEMA]
  §8.3). It applies the parametric record (`ParametricMaterialiser.parametricHead`: `bx<text>` over `bx => box` closes to the
  record `box<text>` closes to), and the corpus holds that at an operand, `box_of<text> & { … }`. Add a
  `schema/valid` vector for one at a declaration and one at a field's type, with the expected resolved form.
- [ ] **No vector pins a parameter at a facet** ([TSON-SCHEMA] §5.10). §5.10 refuses a parameter at a facet as at a
  size bound, a default or a field's own slots, and the corpus has a `schema/invalid` vector for each of those
  (`a-parameter-at-a-size-bound` among them) but none for a facet. `t => <T> !meta.record { fields: { a => { type: {
  of: !meta.array { element_type: text  unique_items: T } } } } }` is refused ("parameter 'T' stands at
  meta.array.unique_items"); add it as a vector.
- [ ] **An aliased application across imports is untested at the IS-A edge fold.** An imported schema's
  `@meta.application` is the application as written (`{ head: box  arguments: [user_id] }`), and reaches the importer's
  edge fold in that form, where the fold compares canonical applications ([TSON-SCHEMA] §8.2), arguments past their
  aliases. Add a link vector with an aliased application declared in an import and composed as a parent in the
  importer, and reduce on ingest if it misses.
- [ ] **Automatic reference-closure resolution** ([TSON-SCHEMA] §2.2.3, §3.4.1) — no code
  collects a schema's transitive `!!import` closure, topologically orders it, and resolves it
  dependencies-first; every caller (`TinySchemaImportsCoreTn1Test` included) has to
  already know and hand-sequence the correct registration order itself. Distinct from how a root is linked from a
  list of libraries (`TsonCompiledVocabularyRegistry.withLibraries`), which takes the order its caller states, not a
  general algorithm. Cycle detection is available to build on:
  `resolveLinked` holds a per-thread in-flight set reporting §2.2.3's cycle by the path that closes it.
- [ ] **Read a resolved form by the wait order over its own entries** ([TSON-SCHEMA] §3.4.1, §8.1's
  "Reading a resolved form"; the proposal's "Resolved forms"). A resolved form is read as a value of the kernel's
  `meta.schema` under its source's imports (`ResolvedForm.readResolved`, the Class 2 runner's `schema/` layer), so an
  entry whose tag names a constructor or a type the same form declares (`counts => !counted { … }` beside `counted
  => !meta.record { … }`) has no reader, and a `class2/schema/valid` vector cannot state such a schema's output. Read it
  as a schema is resolved instead: the form's own entries made ready by `WaitOrder` over what its imports hold, each
  value read through readers compiled from the entries ready so far, so the fixture's readers come from the fixture.
  `parseResolvedForm`'s grammar-only kind reading stays. Then add `schema/valid` vectors for a same-document
  constructor and value entry, and check that every `-resolved.tn` re-resolves to itself.
- [ ] **An instance of a constructor composing `record` is refused** ([TSON-SCHEMA] §4.1, §5.8). `c => record & {
  extra: text }` is a constructor whose instances are record types carrying one facet more, and `x => !c { fields: {
  id => { type: text } }  extra: "hello" }` should follow record composition: `x` is a record type read by the record
  reader (`!x { id: abc }` validates, in tree and bind mode) and its body holds `extra`. Today `x` is refused as
  `NOT_IMPLEMENTED` at `/x`, in either declaration order and with `extra?: text` left unwritten: no class binds `c`, so
  `vocabulary.instance` throws `MissingBindingException` and `SchemaResolver.constructed` sends it to `unmodelledType`.
  Decide where an added facet lives in the schema model and in the resolved form,
  then read the instance as its source's body with the facet held. A constructor adding a field to a collection
  constructor is the same gap: `my_map => meta.map & { label?: text }` and `my_ns => meta.namespace & { label?: text }`
  load, and `!my_ns { key_type: meta.identifier  value_type: op }` reports it as `!my_map { … }` does, the instance
  then refinable by `^` as its source constructor's are (§5.7). An instance of a constructor composing `atom`,
  `product` or `sum` directly stays refused: it is a type of a new form, which a processor backs with readers and
  writers of its own. A composition of `record` adding no field (`strict => meta.record & { extension?: = FINAL }`)
  is refused the same way: `TsonSchema.composedOver` leaves `meta.record` out, since `refuseWrittenParameters`
  and `parametricInstance` ask their questions of a `!meta.record` head by name, and `!strict { parameters: … }`
  would skip them.
- [ ] **A field of an incomplete entry typed by a type written in place is read only where the entry is completed**
  ([TSON-SCHEMA] §5.5). §5.5 reads each written field by its own type where it is written and judges the names it
  holds at link. A constructor's field whose type is written in place (`meta.choice.variants`, a `[meta.type_expr]`;
  `meta.tuple.elements`) has no name to find a compiled reader by: the resolver's reads look one up by a type's name
  at a checkpoint keyed by that name, and a reader for a type written in place exists only inside the reader of the
  record declaring it. So a wrong value there is reported at the completion, and a name it holds is not judged when
  an entry never completed links. It needs a compiled reader for a `TypeExpr` the resolver can ask for, with a
  checkpoint not keyed by a name. Add `schema/invalid` and `link/invalid` vectors for a field so typed.
- [ ] **Ingest of resolved output** ([TSON-SCHEMA] §8.1, §10.1) — a schema is always re-resolved from source,
  so no path reads a resolved `{type_name => top}` map and verifies it. §8.1's ingest re-runs the
  family checks (no record written in place a member of anything) over the ingested map and its closure, the §5.11 group
  declaration rules over every `meta.field_group`, §5.2's `discriminators` beside `extension: ABSTRACT` at a declared
  record (one in place is held to it as it is read, `TypeInline.refusal`), and every kind-typed slot's name against its
  kind, which a resolved form's read checks for grammar alone ([TSON-SCHEMA] §4.2, `TsonReadContext.readsSchemaNames`).
  A resolved form is read today only where a caller says it is one (`TsonDataParser.parseResolvedForm`, a reader's
  `readAs(text, "schema")`), with nothing verified.


- [ ] **A value named through a FIXED field** ([TSON-SCHEMA] §5.12). A qualified name whose segment selects a
  FIXED field of a record value is reported as `NOT_IMPLEMENTED`: bind agreement exempts a FIXED field from having a
  component, so the host holds no value for it and `ValuesByName.fieldOf` finds no component to read. The value is the
  schema's own, the field's pinned value in the record type, so the walk should take it from the declared
  `RecordField` and continue; no test covers the case yet.
- [ ] **A JSON read naming a value entry reports a gap, not the document's mistake.** A TSON read whose tag names a
  value entry (`!orders { … }`) is a `TYPE_MISMATCH` (`ValueEntryReader`): a value is no type. `tson-json`'s
  `JsonSchemaCompiler` dispatches a `ValueEntry` to the factory of its type's name, finds none, and compiles an
  `ErrorReader`, so the same document in JSON reports `NOT_IMPLEMENTED`. Give the JSON stack the same refusal and a
  `CrossEncodingParityTest` case.
- [ ] **A JSON `$type` naming an incomplete entry reports a gap, not the document's mistake** ([TSON-SCHEMA] §5.5).
  Under `nonempty => !meta.array ^ { min_items: 1 }` and `envelope => { local: meta.declared }`, TSON's `!envelope {
  local: !nonempty [a] }` is a `TYPE_MISMATCH` ("'nonempty' is an incomplete 'meta.array' with [element_type] absent,
  not a type", `IncompleteEntryReader`); `{"local": {"$type": "nonempty", "$value": ["a"]}}` reports `NOT_IMPLEMENTED`
  ("has no usable compiled reader"), and so does a JSON root read at `nonempty`: `JsonSchemaCompiler.constructorOf`
  throws `IllegalStateException` for an `IncompleteEntry`, which the compile loop turns into an `ErrorReader`. Give the
  JSON stack `IncompleteEntryReader`'s refusal and a `CrossEncodingParityTest` case.
- [ ] **JSON bind reads no `Token` component.** A component declared `Token` holds a value's TSON spelling and token
  form (`meta.record_field.value`), which TSON fills with the raw token; `tson-json`'s `BindTargets` makes it a gap,
  so binding `meta.record_field` or `meta.record` from JSON reports `NOT_IMPLEMENTED`. Settle in [TSON-JSON] what a
  JSON value is as a `Token` (a string's content and form, a number's or a boolean's literal), then read it.
- [ ] **The compile loops turn any failure to build a reader into a deferred gap.** `TsonSchemaCompiler` and
  `JsonSchemaCompiler` each catch `RuntimeException` around a factory and stand an `ErrorReader` in, which a read
  reports as `NOT_IMPLEMENTED`. A checkpoint compile relies on it (an application not yet closed, an entry not yet
  present), and `JsonSchemaCompiler` uses it for a value entry and an incomplete entry; in a finished compile a
  fault in a factory reads as a gap. Stand the `ErrorReader` in for the cases that are gaps and let the rest
  propagate.
- [ ] **A dependent field whose sibling names an unbound type fails each read, not the bind-mode compile.** With
  `payload: kind!` and `kind` admitting a type no class binds, a document naming that type throws
  `MissingBindingException` from `RecordBindReader.descriptorFor` during the read. A consumer turns that into a server
  error that any sender can trigger. The method's own contract is that a missing binding is a misconfiguration
  reported when the schema compiles in bind mode, but a dependent field's target is chosen per document, so it is
  reached lazily. When a record holding a dependent field compiles in bind mode, check every type the sibling's
  reference admits (narrowed by a pin or by a discriminator's members) and refuse the schema there, naming the field
  and the first unbound type. The schema narrows that set by refining the reference (`meta.ref<meta.record>` under
  `meta.ref<meta.type>`). A free `meta.type_ref` sibling admits the kernel's types and every declared type, so it
  compiles in bind mode only where each of them has a class or the reference is refined; a free `meta.type_expr`
  sibling also admits a type written in place, which no class binds, so it never does ([TSON-SCHEMA] §5.2). The same
  set, as an accessor on the compiled schema, is what a consumer checking it at startup assembles by hand today
  (`ltr8-io-tson-java-http`'s `ChosenTypes`). Do the same in `tson-json`'s bind path.

- [ ] **A reference inside an annotation's value is not judged** ([TSON-SCHEMA] §5.12, §6). With `binds =>
  @meta.annotation [meta.ref<protocol>]`, a schema writing `@binds:[nothing_declares_this]` loads: the annotation
  value's shape is checked, but no name in it, so the name arrives unresolved. An annotation's value is judged against
  its declared type at load, and a name in it is judged as one in a field value is. So run the link's field-value check
  (`TsonSchemaLinker.checkFieldValues`, with `ValuesByName.reach` for a reference over values) over every annotation
  value in a schema document, the name resolved in the annotating document's namespace (§3.3.3) and reported at the
  annotation. Add `link/invalid` vectors for a type reference and a value reference that name nothing, and a
  `link/valid` one. A consumer pins today's behaviour (`ltr8-io-tson-java-http`,
  `UpstreamGapsTest.aReferenceInsideAnAnnotationValueIsNotJudged`).

- [ ] **A record written as `!meta.record` is not judged against the `meta.record_field` invariants**
  ([TSON-SCHEMA] §8.1). The field syntax cannot write a field that breaks them; the construction can, and each of
  these loads in `r => !meta.record { fields: { a => { … } } }`: `{ type: text  optional: true  role: DEFAULT }` and
  `{ type: text  optional: true  value: "x" }` (`value` is present exactly when `role` is not `FREE`), `{ type: int32
  role: DEFAULT  value: 5 }` (`DEFAULT` requires `optional: true`; `!r {}` then fails as a missing required field),
  and `{ type: int32  optional: true  voidable: true  role: FIXED  value: 5 }` (`FIXED` requires `voidable: false`).
  Verify the three per field wherever a `meta.record` value is resolved, at the declaration, with a `schema/invalid`
  vector for each.
- [ ] **`extension: FINAL` on a parametric record written as `!meta.record` is accepted** ([TSON-SCHEMA] §5.2).
  `box => final <T> { x: T }` is refused, the mark forbidding the composition every application exists for;
  `box => <T> !meta.record { fields: { v => { type: T } }  extension: FINAL }` is the same record and loads. Refuse
  it on the lowered form, so both spellings meet one check, and add a `schema/invalid` vector.
- [ ] **A name declared twice in one schema map is accepted** ([TSON-SCHEMA] §2.1, §2.2.3; [TSON-DATA] §2.6).
  `a => text` beside `a => integer` in one schema map loads, the later declaration standing; `geo => !schema { a =>
  … }` beside `geo => !schema { b => … }` loads, its members merged; and a map `thing` beside an entry `thing`
  loads in either order. The schema body is a map "in syntax and in semantics" (§2.1), so each repeated key is a
  duplicate (a resolver error); §2.2.3's union of a nested map is across the documents of a closure, each
  contributing by declaring the map once. Add a `schema/invalid` vector for each of the three.

- [ ] **A loop of aliases is reported as unproductive recursion** ([TSON-SCHEMA] §3.4.1 rule 4, §8.3). `a => b`
  beside `b => a` is refused with §5.10.1's message ("can never be satisfied by any document … nothing in that chain
  can be left out"); §3.4.1 says a loop of aliases is not a wait cycle and §8.3 refuses it as an alias chain with no
  terminal. The verdict is right; report the chain (`'a' is an alias of 'b', an alias of 'a', which names no type`)
  once, at the first entry, before the productivity check sees it.
- [ ] **A tag that names nothing is a mismatch below the root, not an unresolved name** ([TSON-DATA] §8.1;
  [TSON-SCHEMA] §3.3, §7.2). Under `outer => { inner: inner }` and `inner => { a: text }`, `!outer { inner: !nosuch {
  a: "x" } }` reports `TYPE_MISMATCH` ("'nosuch' is not admissible at a 'inner' position"), as does the tag at an atom
  position and as `"$type": "nosuch"` in JSON, where the same tag at the root is `UNKNOWN_TYPE` ("'nosuch' is not in
  this compiled schema"). So is a nested member's bare name: under `geo => !schema { address => { … } }` and `order =>
  { shipping: geo.address }`, `!order { shipping: !address { … } }` is a mismatch, though a bare name "names the
  root's `address` or fails to resolve" (§3.3). §8.1 makes an unresolved type name a resolver error: `UNKNOWN_TYPE_REF`,
  as the same tag already gets at a `meta.declared` position. Resolve the tag before judging admissibility at every
  typed position, in both encodings, and add `class2/validate` vectors for both names. A member-dispatched base
  judges the tag later still: under `pet => abstract { kind: text =?  name: text }`, `pet: !nosuch { kind: dog … }`
  reports "the discriminator of 'pet' selects 'dog', but this value is tagged 'nosuch'". The same step settles a
  tag naming a parametric record or an incomplete entry, which is a validation error in the right category today
  and is told what it names only at the root and at a `meta.declared` position (§5.5, §5.10).
- [ ] **`meta.declared` as a choice's variant loads, and no value reaches it** ([TSON-SCHEMA] §5.4, §7.8;
  [TSON-JSON] §3.3). Deferred past Revision 40 by the spec author. Under `c => ( int32 | meta.declared )` and `r =>
  { v: c }`, `!r { v: !text hello }` is refused ("'text' is not a declared variant of 'c'") and `!r { v: !c !int32
  5 }` is a parse error, a value carrying one tag. §7.8 says such a value "carries the choice's tag and its own",
  which no value can in either encoding. Refuse the choice at its declaration, as §5.4 refuses a nested choice that
  is not disjoint, the tag being spent naming the variant; or rule that a tag naming no variant selects the declared
  one. Then state the rule in §7.8 and add `schema/invalid` or `validate` vectors for it.
- [ ] **The order of a chain's `supertypes` and `subtypes` is stated three ways** ([TSON-SCHEMA] §4.1, §7.5, §8.1,
  §8.3). Deferred past Revision 40 by the spec author. Both are `meta.set_type<meta.type_ref>`. §4.1 and §8.1 say
  `supertypes` is written sorted and give `subtypes` no order; §7.5 says a set is written in source declaration
  order with no canonicalisation step, and a chain has no source; `meta-resolved.tn`'s note says both are sorted
  and that comparison tools canonicalise them. State one rule in §8.1 for both, sorted being what the fixtures
  write, except a derived set in §7.5, and bring the fixture notes into line.

- [ ] **A default or a pin does not bind at a constructor's field typed by a refinement of `meta.count`.** With
  `capped => !meta.count ^ { max: 80 }` and `c => unicode.text_type & { max_length?: capped ~ 10 }`, `a => !c {}`
  is refused as a `SCHEMA_ERROR`: "TextType rejected the value the schema admits: java.lang.ClassCastException:
  Cannot cast java.math.BigInteger to java.lang.Long". The pin `= 10` fails the same way. It loads where the field is
  typed `meta.count` or an alias of it, where the value is written (`!c { max_length: 9 }`), and where there is no
  default, so it is the injected value that is read without the field's `Long` binding. `SPEC-FEEDBACK.md` #17's
  upper bounds are written this way, so the kernel cannot state them until it is fixed.

- [ ] **No vector pins a refinement moving a bound between its group's options** ([TSON-SCHEMA] §5.7, §5.11;
  `SPEC-FEEDBACK.md` #37). Add `class2/schema/valid` vectors for `a => !integer ^ { min: 0 }` refined by
  `exclusive_min: 1` and by `exclusive_min: 0`, each resolving to the exclusive bound alone, and the `max` mirror;
  `class2/schema/invalid` vectors for `exclusive_min: -1` over `min: 0` and `min: 0` over `exclusive_min: 0`; a
  `class2/validate` vector reading the boundary value through each valid one; and one family each of decimal, float,
  rational and a temporal type.

- [ ] **No vector pins what a value's annotations and tag do to its identity** ([TSON-SCHEMA] §7.5, §7.7;
  `SPEC-FEEDBACK.md` #38). Add `class2/validate` vectors under `set<int32>` refusing `[@a 1 @b 1]` and `[!int32 1 1]`;
  under a `set<(cm | inch)>` accepting `[!cm 5 !inch 5]` and refusing `[!cm 5 !cm 5]`, `[@x !cm 5 @y !cm 5]` and an
  alias of `cm` beside `cm`; under `set<integer>` refusing `[!int8 1 !int16 1 1]`; a FIXED `int32` field stated `@a 5`;
  a `{int32 => text}` map refusing keys `@a 1` and `@b 1`, and a `{(cm | inch) => text}` map accepting `!cm 5` and
  `!inch 5`; and the JSON forms where they exist. A `class1` vector for the schemaless map `{ !int32 1 => a  1 => b }`,
  refused as one key.
- [ ] **A JSON tree does not keep a record family's member in a set element's identity.** `JsonValue` holds no tag,
  and `DispatchTagReader` and `DispatchMemberReader` supply no `ValueIdentity.Selected`, so under `set<shape>` two
  subtypes of `shape` with equal fields are one element in a JSON tree and two in a TSON tree and in bind mode
  ([TSON-JSON] §6.2). Each needs the written tag's member, an alias resolved, beside its route.

## Schema registry

A `TsonSchemaRegistry` holds whole schemas, each read from a document and linked: nothing empty, nothing half
loaded. `TsonSchema.contentHash` is an `Optional` only because of the four cases below.

- [ ] **A schema document with no line terminator after its `!!id` line is refused.** [TSON-DATA] §2.2.1 requires
  the terminator of a content-addressed document only, so a single-line schema document loads as a `TsonSchema` with
  no content hash, which no reference can pin (`TsonContentHash.sha256IfAddressable`). It is no schema: refuse it at
  load, naming the missing terminator, with a class 2 vector. Requiring the terminator of every schema document is a
  change to §2.2.1 and goes to `SPEC-FEEDBACK.md` with it.
- [ ] **A registry refuses a schema with no content hash.** `TsonSchemaRegistry.register` takes any `TsonSchema` but
  the kernel's bootstrap form, so one assembled by hand (the four-argument constructor) or linked through
  `TsonCompiledVocabularyRegistry.register(TsonResolvedSchema)` is held with an empty hash. Refuse it, and move the
  tests that register a hand-built schema onto documents.
- [ ] **The kernel's bootstrap form carries the kernel document's hash.** It is built with none, though it stands
  for `meta.tn`, an ordinary document whose digest the library holds (`TsonKernel.LIBRARY.sha256()`). A pinned
  reference to the kernel while only the stand-in is loaded is therefore verified by hashing the bundled bytes again
  on each lookup (`TsonCompiledVocabularyRegistry.loadVocabulary`).
- [ ] **The linker's intermediate forms are not `TsonSchema`s.** `TsonSchemaLinker.linkReady` returns a
  `TsonSchema` for the part of a schema ready so far ([TSON-SCHEMA] §3.4.1's wait order), and
  `TsonCompiledSchemaRegistry.get(List, …)` links a data document's several imports as one of no entries under an
  identity never registered. Neither is a loaded schema: each has no document, and names a registry it is not in.
  Give them a type of their own, which a compile reads and a registry cannot hold. With the three entries above
  done, `contentHash` is then a `String`.
- [ ] **A deployment reading only trees cannot lock while it holds a value entry no class binds.** `Tson.lock()`
  compiles every schema in both read modes, and the bind compile refuses such an entry (`UnboundValues`): with
  `create_order => !operation { … }` and no class for `operation`, the schema reads as a tree and the lock throws
  `MissingBindingException`. Rule how a lock learns the modes a deployment reads in (an argument to it, or a config
  that binds no class), and compile only those.
- [ ] **No vector pins two pins for one identity in a data document's header.** [TSON-SCHEMA] §2.2.3 makes them a
  resolver error and import order carry nothing, so `!!import:"…/a.tn?sha256=<right>"` with
  `!!import:"…/a.tn?sha256=<wrong>"` is refused in either order, alone and beside another import
  (`ImportCombinationTest`). Add a class 2 vector for each order.

## Schema entries (`Top`, `Namespace`)

The kernel types a schema map's values `meta.declared`, an open sum (`schema => !meta.namespace { key_type:
meta.type_name  value_type: meta.declared }`). The Java model holds them as `Namespace<Top>`, and `Top` is a closed
stand-in for `declared` that shares a name with the kernel's `top`. Neither entry is needed by the registry work in
`## Schema registry`; they are one redesign, and the second is easier once the first has named the arms.

- [ ] **The type of a schema's entries is named for what it is.** `sealed interface Top permits Type, Alias, Extern,
  ValueEntry, IncompleteEntry` holds every declared entry, and a value entry or an incomplete one is no constructor,
  so it is not the kernel's `top`. Give the entry type its own name (`Declared`) permitting `Top`, `ValueEntry` and
  `IncompleteEntry`, with `Top` narrowed to `Type`, `Alias` and `Extern`, and type the entries `Namespace<Declared>`.
- [ ] **A namespace-valued entry is held as the `Namespace` it is.** `myapi => !api { … }` and a nested `geo =>
  !schema { … }` are each a `ValueEntry(type, Namespace(type, …))`, the type stated twice, and `SchemaPaths` reads a
  nested map in both the wrapped form and the bare one a resolved form read as data holds. Make `Namespace` an arm of
  the entry type, so a schema map is a value of its own value type and the bare form is the only one. `ValueEntry`
  stays for a bound host object and a `TsonValue` tree, which cannot implement a sealed interface here. Two things to
  establish first: whether `ValueEntry.type` can differ from the held `Namespace.type` (an entry tagged through an
  alias), in which case the wrapper carries information; and how the binder reads an arm whose tag is its `type`
  field. Every site testing `instanceof ValueEntry` to mean "a value, no type" (`ExternTarget.noType`, the linker's
  type-ref checks) must take a `Namespace` too, through one predicate.

## Checked annotations

[TSON-SCHEMA] §6 defines the category and §5.4's `@meta.disjoint` is the precedent both follow: an annotation with
**no** decode force and load-time force, verified against a fact the resolver derives, two outcomes and no
third — verified silently, or a resolver error at schema load. §6 also settles what this implementation had to
guess at: a checked annotation is an assertion in *either* declaration position and a processor MUST consult
both spellings, which is what `@meta.disjoint` already does. `@meta.disjoint` is the category's only member, and the one
thing outstanding under it is unrelated to the check itself.

- [ ] **`ResolvedForm` normalises the `position` component away by regex over rendered text.** The pattern is
  `position=Optional\[Position\[[^\]]*\]\]`, which matches the record's *default* `toString()` -- so giving
  `Position` a `toString()` of its own silently stops positions being normalised and diverges seven fixtures
  on a component §8's resolved form has no field for. The model has the component (`@Unbound`, this
  resolver's own) and the comparison should drop it structurally, before rendering, the way it already drops
  `kind`. `CLAUDE.md`'s traps list carries the hazard meanwhile.

## Externs

A value through an extern ([TSON-SCHEMA] §7.9) is read, bound and written in TSON text, and read and bound in JSON
([TSON-JSON] §8.6). No JSON writer writes a `$type` at all, a boundary's included: listed under "JSON encoding".

- [ ] **Rule on whether an extern may name an entry of a schema the declaring schema already imports, directly or
  through its closure** ([TSON-SCHEMA] §5.13, §7.9). An extern is how a schema names a type an import cannot bring
  it; §5.13 nonetheless admits "an extern of it beside its imported name", and the cases that follow are where the
  readers have had to be taught the most. With `!!import` of `order-2.tn`, `o2 => !meta.extern { schema:
  "…/order-2.tn"  type: order }` and `mine => order & { at: text }` in one schema, the entry has two names with two
  scopes, `!mine` is admitted at an `o2` position and read under the declaring schema itself (§7.9), and a tag
  naming an extern at a position typed by the imported name is the entry below. Decide between keeping it, and
  refusing an extern whose foreign schema is in the declaring schema's import closure as a resolver error naming
  both; the refusal is a change to §5.13 and goes to `SPEC-FEEDBACK.md` with the cases it removes. The wider question
  the ruling opens is what an extern is for once the closure is a registry's: review §5.13 and §7.9 against
  `design/externs.md` as a whole when it is taken up.
- [ ] **Write the boundary tag at every position an extern types, in TSON text.** `ExternTags` names a subtype or a
  variant at a boundary where the extern types a record field, directly or through an array or a map written in
  place. A root typed by an extern, and an extern reached through an alias of a container, write no boundary tag, so
  an instance of a subtype there writes text that does not read back as that subtype ([TSON-SCHEMA] §7.9,
  "Writing").
- [ ] **A tag naming an extern at a position no extern types.** Where a schema imports another and also names one
  of its entries by an extern, `!rush_x` at a position typed by the imported supertype `order` is refused in both
  encodings (`'rush_x' is not admissible at a 'order' position`), though the extern reaches a subtype of `order` and
  [TSON-SCHEMA] §8.3 follows an extern where it follows an alias, subsumption included. The readers that judge a tag
  at an ordinary position (`VariantSchemaReader`, JSON's `DispatchTagReader`) follow the alias chain and stop at the
  extern.
- [ ] **A map key typed by an extern, in JSON, reports outside the foreign scope.** The key is parsed by the
  target's parser, and a diagnostic on it carries neither the foreign schema nor the scope suffix
  ([TSON-SCHEMA] §7.9, "Diagnostics").

## JSON encoding

[TSON-SCHEMA] §6 defines a representation directive — a mark whose force is confined to the encodings that claim
it — and no schema declares one, so nothing in this stack reads a schema-side annotation to decide how a value is
written. A record is closed under its type and open-ended data is a declared map-typed field, identically in both
encodings ([TSON-JSON] §6.1.1).

- [ ] **A `Json` over the kernel alone cannot bind a number into `long`, where a `Tson` over the kernel alone can.**
  `Json.of(config, List.of(TsonKernel.LIBRARY))` refuses a schemaless bind of `{"age": 36}` into `long` or `int` ("a
  number cannot be read into long") and binds it once `TsonNumeric.LIBRARY` is in the list;
  `Tson.builder().build()` binds TSON `age: 36` into `long`. Find which side is right for a processor holding no
  numeric library and make the two agree. `Json.of` also takes the kernel from its caller's list where
  `Tson.builder()` adds it: settle that with it.
- [ ] **No JSON writer writes a `$type`, so a value only its tag places has no JSON encoder** ([TSON-JSON] §9.2).
  `JsonObjectWriter` is directed by the class, which states no tag, and refuses a union; a schema-directed tree read
  drops every tag, so `JsonTreeWriter` writes the value back untagged. A value at an abstract position, a
  non-disjoint choice, a declared position, or a boundary naming a subtype or a variant ([TSON-JSON] §8.6) therefore
  writes JSON that does not read back. The work is a schema-directed JSON object writer, the peer of
  `TsonObjectWriter.describing(linked, root)`, writing each `$type` in the scope it is read in, the boundary's by
  the enclosing scope's name (`tson-schema`'s `ExternAdmission` says which), and one per value, a subtype by its
  own name and never inside a wrapper's `$value` ([TSON-JSON] §3.3).
- [ ] **A number held as text writes JSON that does not read back** ([TSON-JSON] §1.5, §9.2). A `String` component
  bound at an `int32` or a `number` reads the JSON number's lexeme, and `JsonObjectWriter` writes it back as a JSON
  string, since the class states no type: `{"n": "80"}` is then refused at the position (`TYPE_MISMATCH`), where the
  text encoding reads its `n: "80"` back. The same schema-directed writer as the entry above would write the text as
  the number token it spells, refusing one JSON's grammar cannot hold (`0x50`, `+80`, `1_000`) by name.
  `CrossEncodingParityTest.aNumberHeldAsTextIsWrittenAsText` pins today's output.
- [ ] **Relax [TSON-JSON] §3.3's leading-member rule, for Revision 41.** §3.3 requires `$type` (after any `$import`)
  to lead its object; with `meta.record.name_type` admitting `$ref`, `$id` and `$defs` as field names, those sort
  first, so RFC 8785 canonical output of a tagged value — `{"$ref": "#/a", "$type": "sub", …}` — is refused as a
  misplaced `$type`, which §3.3 states. The reader would admit the annotation members anywhere within the object's
  leading run of `$`-named members. Open, and why it waits for the sum types: at a choice or a declared position no
  record bounds the run, a subtype may declare `$` fields the position's type does not, and a map variant's
  `{"$ref": 1, "$type": 2}` is a map today (§8.3.1). The readers are `RecordPlan`, `DispatchChoiceReader` and
  `DispatchDeclaredReader`.

- [ ] **A JSON document has no in-band way to name its schemas — §3.4's second route.** The out-of-band route
  is built (`Json.of(schemaRegistry)`, `treeReader().withSchema(uri).readAs(...)`, and `tson validate --schema
  --type`), and it is the one the spec calls the expected production route. What is left is the in-band one: a root value
  that is or is wrapped by an annotation object led by `$import` — a non-empty array of schema references — and
  `$type`, both REQUIRED on that route. Today a root led by `$import` is declined as `NOT_IMPLEMENTED`
  (`InBandBinding`). The work: read the leading `$import`/`$type` before any schema is in hand, refuse an `$import`
  that is not a non-empty array of strings (a resolver error), read the root with the `$import` member consumed,
  and check agreement with an out-of-band binding — the two as **sets** of canonical identities, and the type by
  name (§3.4, §3.5); disagreement is a resolver error, never a precedence question.
  **Several imports need a linking seam first.** A read under several schemas is one namespace over their closures
  (§3.4), which takes the linker: `TsonCompiledSchemaRegistry.get(List, receiver)` links one on the TSON side, but
  `tson-json` holds only a `TsonSchemaRegistry` of already-linked schemas and cannot depend on `tson-compiler`. The
  JSON registry needs a seam that also links an import set (say a method taking several identities, implemented
  where `Tson` wires it), and the same seam gives the out-of-band route a `withImports` beside `withSchema`. One
  import needs none of this.

**`tson-json` is a stack of its own, not a second front end over `TsonEventSource`.** Reusing the TSON event
contract would make one encoding's layering decide the other's at the two points where JSON and TSON genuinely
disagree — the same shape as the compatibility claim Revision 35 withdrew ([TSON-DATA] §1.1, §6). TSON text tells a
record from a map syntactically (`a: 1` vs `k => v`), so `TsonDataStream` emits `RecordStart`/`FieldName` or
`MapStart`/`MapArrow` and each reader asserts which it got; JSON's `{"a": 1}` is one syntax for both and §4.1 makes
the *position* decide, which a pull-only event source has no channel to say. And `null` is a value in a JSON tree and
the void sentinel under a schema (§7), so a shared `TsonEvent` forces one meaning on the layer that does not hold
it. `design/json-encoding.md` has the argument; the entries below follow it. The tree model follows
[JEP 540](https://openjdk.org/jeps/540)'s shape and names, so a consumer learns one API and a bridge to
`jdk.incubator.json` is later a mapping rather than a rewrite.

- [ ] **The choice and declared families do not state their rules from `base.diagnostics`.** Records, arrays,
  sets, tuples and maps do. Each stack words them in its own dispatchers (`NamedDispatchReader` and
  `DeclaredReader`; `DispatchChoiceReader` and `DispatchDeclaredReader`), and `CrossEncodingParityTest` compares only
  their codes and pointers. A rule class for each, stated once, serves both encodings and lets the parity cases move
  to `sameRule`.

- [ ] **The JSON reader factories share their per-entry work, and the container loops their remaining rules.**
  Every container reads through a plan, one mode-free loop and a builder per mode (`RecordReader`, `MapPlan`,
  `BindTargets`). What is left of that restructure:
  - **The factory layer.** Every mode registers the same constructors from one list of parts, so one added later
    cannot be missed in one of them; and each factory is handed one per-entry record (name,
    display name, definition, schema location, the names that mean it) in place of each plan recomputing
    `EntryDisplayName.of` and `locationOf` — `DispatchFactories` and `RecordPlan` both build the display name for
    one OPEN record with subtypes today.
  - **Shared rules as helpers.** The refusal pattern (report, `EventSkip`, return nothing), still written
    out in each loop and dispatcher; the "annotation members but no `$type`" message written twice
    (`RecordPlan.admitsTag`, `DispatchChoiceReader`); the absence spelling `"null"` declared once per family
    (`RecordPlan`, `ArrayReader`, `TupleReader`, `MapEntries`); and failure detected by `ctx.reported() > before`
    (`TreeAtomReader`, `TreeAtomKeyedReader`, `RecordReader.verifyFixed`, `MapPairsReader`) taken from what the
    child returns -- a tree-mode child returns null only when it was refused.

- [ ] **`RecordReader.verifyFixed` parses a FIXED member twice.** The field's reader parses it, then the pin's
  parser parses the same content again for the comparison, because tree mode's atom reader answers only the node.
  `TreeAtomReader.keyed` already answers a set element's node with its parsed value's identity; the tree record
  factory reading a FIXED field at that reader lets `verifyFixed` compare `ValueIdentity.of(written)` and drop the
  second parse. Bind mode's bridged components (an enum class) answer the component's class, not the wire value,
  so the comparison needs the wire value there.

- [ ] **`tson-compiler`'s readers adopt the JSON dispatch design once it settles.** `RecordTagDispatchReader`,
  `RecordMemberDispatchReader`, `Subsumption.dispatching` and the choice's `NamedDispatchReader` still select by
  name at read time, and a concrete record reader still accepts a tag naming a subtype. The port: dispatchers
  wrapping object references resolved at compile, chains flattened through the family, concrete readers that only
  accept a tag restating themselves, and the JSON side's `Dispatch*Reader` names. Its diagnostics are the drift to
  close: every divergence the JSON restructure pins in `CrossEncodingParityTest` comes out of that test as the TSON
  side matches.

- [ ] **A JSON diagnostic names the type at the end of an alias chain, not the alias the author wrote.**
  `JsonSchemaCompiler` collapses an alias entry onto its target's reader ([TSON-SCHEMA] §8.3 permits
  exactly that when compiling for reading), and the target's reader carries the target's name — so a refusal at
  `day => date` says `date`. The schema *location* is already right, because the entry point seeds the root
  declaration (`JsonCompiledSchema.rootDeclaration`), but the name in the message is not. `tson-compiler` solves
  it with `UseSite.named` over `EntryDisplayName`, which also renders a type written in place as the form written;
  this stack has no counterpart. Owed with the facade, which is what will seed the root for a real read rather than
  a test doing it.

- [ ] **No "can this type receive JSON" answer for a schema author.** Which of an author's types a JSON document can
  validate against is discoverable only by sending one and reading the failure. The facts that decide it are all
  available at link time — an undiscriminated `choice` in a JSON-facing position, and a position whose only admissible
  values are ones JSON cannot spell (a `REQUIRED_FIXED` field fixed to a based-integer or to `.nan`/`.inf`, a `bytes`
  value) — so this is a report over the linked namespace or a property of a linked entry, not a new mechanism. What
  needs deciding is whether it is a diagnostic, a queryable property, or both.

- [ ] **The corpus has no way to state a fact about two encodings.** `class1/`/`class2/` are TSON-processor
  conformance classes, so a vector asserting that one schema yields one verdict over both encodings has nowhere to go
  — and §6's directive half, the place TSON text and JSON deliberately differ, is exactly what a single-encoding
  corpus cannot express. Needs the upstream decision on whether that is a layer, a further conformance class, or a
  per-vector encoding axis, before any vectors are owed; `RUNNER.md` is normative for whichever shape it takes.
  There are no Part 3 vectors at all yet, so the first set is owed as soon as the shape is settled, starting with
  what `meta.record.name_type` decided for JSON and Java tests alone pin today (`JsonFieldNameTypeTest`,
  `JsonTaggedValueReadTest`): `$ref`/`$id` read as declared fields; a declared `$type` obscured by the annotation
  member; an undeclared `$foo` as a validation error; a member outside its record's name type unknown, not refused;
  a member matched in a folding name type's form, its repeat a duplicate at its own spelling.

## Module structure

- [ ] **The encoding-neutral reader parts move into `tson-encoding`, in a package exported to the two stacks
  only** (`io.ltr8.tson.encoding.plan`, `exports … to io.ltr8.tson.compiler, io.ltr8.tson.json`). Which class an
  entry binds to is there already (`BindingTable`); everything else above the event level is encoding-neutral
  and exists twice, guarded by `CrossEncodingParityTest` rather than by being one thing. The JSON shape (a plan, one
  loop per encoding, a builder per mode) is what shares; `tson-compiler`'s base class with hooks shares only by
  making both stacks extend it. In order of value:
  - **The bind plan** — field-to-component matching, the FIXED exemption, `@Unbound`, the atom checks and
    `boundTo`, stated-value conversion, the argument map, and the union and labelled-group cases. The largest
    duplicated logic and the most correctness-sensitive, and the JSON gaps above close by moving across rather than
    by being written again.
  - **The bind builder** — construct from slots, fill a carrier, all-or-nothing, report a constructor's refusal.
  - **The field decisions** — what a stated absence and a written FIXED member become. The wording is already one
    (`base.diagnostics`), and so is what an omitted field yields (`RecordField.omitted`); the other two decisions
    are two copies, and so is the field-group judgement (each reader's `GroupPlan` and its pass over chosen options).
  - **The dispatch tables built at compile** — a sealed family's pin table keyed by `ValueIdentity`, the deeper
    names, the alias index (`AliasChain.namesMeaning` beside `Subsumption.admitting`), and
    `DiscriminationClass`. The lookahead that reads them stays with each encoding.
  - **The same-named pairs** — `ValueIdentity`, `AliasChain`, `DeferredTypeReader`, `ErrorReader`,
    `CompiledReaders`, and the compile loop itself (resolve, cycle, gap reader, the bind-exception order), which is
    one algorithm over two reader types.
  What stays per encoding is the event loop — TSON's positional records, `_` and annotations have no
  JSON counterpart — the tree builders, and the tag carriers.

- [ ] **The TSON encoding moves out of `tson-compiler` into `tson`, and `tson-compiler` imports it.** `tson-json`
  holds its whole encoding — lexer, stream, readers, writers — and depends on no schema engine; the TSON encoding is
  instead part of `tson-compiler`, beside the schema pipeline that parses, resolves and links. The end state mirrors
  JSON: the TSON lexer, event stream, readers and writers live in `tson`, and `tson-compiler` — the schema engine —
  depends on `tson` for the lexer and data parsing a schema document needs, rather than `tson` depending on
  `tson-compiler`. What constrains it: the `Tson` front door resolves schemas and so needs the engine, which puts it
  above both rather than in `tson`; the schema grammar parses TSON text and has to reach the lexer without the
  readers reaching the resolver; and `design/modules.md`'s boundaries are rewritten with it. Best done after the
  TSON records adopt the JSON shape and the shared module exists, so the move carries code already in its final
  form.

- [ ] **Each module checks its own pins.** A bundled schema is a resource of its library's module, but
  `scripts/restamp-bundled-schemas.sh` stamps all nine from one table in this repository, which a module in a
  repository of its own does not have. A module's document's `!!id` digest is to be its `SHA256`, and each `!!import`
  pin the digest the imported library's descriptor states; the script becomes a walk of the modules in import order,
  so a module restamps against the jars it depends on. Two more things must be true before a module is exported: the
  content hash is computed by `TsonContentHash` in `tson-compiler` and by the script's own `shasum`, and a library
  needs it beside `TsonLibrary`; and whatever publishes `https://tson.io/<year>/<revision>/m/` reads the documents from
  their modules.

- [ ] **No BOM: a consumer states the version of each module it names.** Ten modules publish under
  `io.ltr8` at one version, and a consumer depending on more than the front door (`tson` with `tson-json`, or
  `ltr8-bind` alone) repeats that version per module and can mix two. Add a `tson-bom` subproject applying
  `java-platform`, constraining every published module to the build's version and published with the rest by
  `publishToMavenLocal`, and show it in the README's and the `tson-java` skill's dependency snippets. Publishing to a
  remote repository is a separate decision (`design/build.md`).

- [ ] **Remove the four `@atom.*` annotations, and move `atom.specification` to `meta.atom_specification`**
  (`SPEC-FEEDBACK.md` #39; ruled, no replacement). The bundled schemas (123 uses of the annotations; 20 of the mixin
  over six documents), the `atom` map in `meta.tn` and `KernelNames.ATOM`, the specification record's package, the 13
  test files that read the annotations, [TSON-JSON] §1.6's mention, and a re-stamp of every bundled schema. The corpus
  moves first: three vectors name the mixin or a marker. To do once the `ltr8` libraries' `*Format` releases have
  landed and the atom work is committed.

## The `ltr8` libraries

Each library implements a published standard, says what it covers and refuses the rest, and behaves the same in
Java, TypeScript, Go, Rust, Python and C#. Each is in its own repository, `ltr8-bind` aside, whose own steps are in
`ltr8-bind/BACKLOG.md`; the entries below are libraries still to make, and what TSON has yet to take from those
made.

- [ ] **`ltr8-unicode-identifier`'s two exceptions disagree on a `default` arm.** `IdentifierLimitException`'s
  `limit()` says a caller that matches every limit keeps a `default` arm, since a minor version may add a `Limit`;
  `IdentifierParserException` says a switch over the sealed kinds needs no `default`. Side by side they read as a
  contradiction, though they are about different types: each says which it is about and why the other differs.
  A patch of the Java port (`ltr8-unicode-identifier-java`), and the hub's `docs/surface.md` if it repeats either.

- [ ] **`ltr8-http` holds the values an HTTP field carries.** The library holds the media type alone. Candidates: RFC 9651
  (structured fields), RFC 9110's field grammars (tokens, quoted strings, lists, quality values, entity tags, ranges,
  HTTP-date, challenges and credentials), RFC 6838 with the media type the module holds, RFC 8187 (extended parameters), RFC
  6266 (`Content-Disposition`), RFC 8288 (`Link`) and RFC 9111's directives. Awaiting rulings: that the scope is field values
  and never the protocol (framing, connections, caching behaviour); whether the IANA registries (methods, status codes, link
  relations, content codings) are data the library carries; and whether cookies (RFC 6265) are in or out. RFC 9651 comes
  first, since the HTTP working group publishes a corpus for it, then the RFC 9110 primitives with the media type, which is
  the part `ltr8-tson-http`'s media type atom needs.

- [ ] **`members` on `iri`, `uri` and `email` is not judged.** `!iri ^ { members: [...] }` and `!email ^ { members:
  [...] }` read and write a value outside the list: each constructor hands `TextFacets` its lengths and `pattern` and
  never its `members`. `uri_template` judges its own, a template being its text. Judge `members` in
  `IriTypeConstructor`, `UriTypeConstructor` and `EmailTypeConstructor`, a member being one by the type's value and
  not its spelling, with a test per type in `ltr8-tson-internet`.

- [ ] **A switch over a library's reason has no default arm.** Every `ltr8` library's reason and constraint enum says
  a minor version may add a constant and that a caller matching every one keeps a default arm, and each library is an
  `api` dependency a consumer may resolve newer. A refusal for a new reason then throws `MatchException` inside the
  read's refusal, an internal error where a form error was due. `MediaTypeDiagnostics`' two switches have the arm;
  these do not: `BytesTypeConstructor`, `MediaTypeTypeConstructor`,
  `HostnameTypeConstructor`, `IriTypeConstructor`, `UriTypeConstructor`, `UriTemplateTypeConstructor`,
  `NumberRefusals`, `TemporalRefusal` (two of seven), the kernel's `IdentifierTypeConstructor`. Give each an arm
  wording the refusal by its reason and index.

- [ ] **Types the libraries read that no bundled schema declares.** Each is a format of a released library with no
  type in the `ltr8-tson-*` module over it. Adding one is a type in that module's schema document (so a re-stamp and
  Part 2 §13.2's row), a constructor beside the module's others, and a `SPEC-FEEDBACK.md` entry for the Part 2 text.
  - `ltr8-datetime`: `EpochSecondsFormat`, a count of seconds from the epoch, for temporal.tn.
  - `ltr8-http`: `AcceptFormat`'s whole `Accept` field value (RFC 9110 §12.5.1), for http.tn, where a schema carries
    the field as one text and not as `[media_range]`.
  - `ltr8-http-structuredfields`: RFC 9651's items, lists and dictionaries. The library has no format yet, and its
    values are structured, so what TSON type each becomes is to design.

- [ ] **The `tson-java` skill's `references/api.md` describes the libraries' released `*Parser` classes.** This tree
  reads through their `*Format`s (`MediaTypeFormat`, `UuidFormat`, `IntegerFormat`), which no release holds yet, so
  the internet, http, uuid, datetime, bytes and number blocks name classes and options a consumer of this branch does
  not have. Rewrite each block from the release that names its classes.

- [ ] **Facets ahead of their format's options.** Each waits on a hub change, and is a change to one constructor when
  it lands.
  - `uuid_type.form`'s `COMPACT` and `BRACED` are refused as not implemented by `UuidTypeConstructor`: map `form` onto
    `UuidFormat`'s option, and word a brace's fault (ltr8-io/ltr8-uuid#62).
  - `refuse_relative`, `refuse_fragment` and `refuse_idn` reach `allowRelative`, `allowFragment` and `allowIdn`
    inverted: pass each straight through once the options are renamed (ltr8-io/ltr8-internet#80).
  - `decimal_type`'s `total_digits` and `fraction_digits` are judged by `DecimalTypeConstructor` beside the format:
    hand them to `DecimalFormat` once it counts a value's digits (ltr8-io/ltr8-number#74).

- [ ] **A language tag library (BCP 47), awaiting its name.** RFC 5646's tags and RFC 4647's matching, as
  `ltr8-language` or `ltr8-language-tag`. A valid tag, beyond a well-formed one, is judged against the IANA subtag
  registry, so the library states the registry date it carries as `ltr8-unicode-identifier` states its Unicode
  version. No bundled schema has a language atom, so nothing here consumes it.

## Write side

The read/write matrix in the README makes the asymmetry plain: the read side has a schemaless→object
reader, a schemaless→tree reader, a schema-driven *validating* reader, a pull-event stream, and both
fail-fast and collecting/diagnostics modes; the write side has the two schemaless writers and the
push emitter (`TsonDataEmitter`, the write-direction peer of `TsonDataStream`) and is missing the rest of
the mirror. What is left below is the schema-aware writer and diagnostics.

- [ ] **Nothing measures the write path.** `AllocationHarnessTest` and `JsonAllocationHarnessTest` both read
  and neither writes, so the write side has no number attached to it at all. That matters now rather than in
  principle: the byte path encodes UTF-8 itself through `Utf8Sink` instead of an `OutputStreamWriter`, and
  `ByteSink.block()` is a tuning knob with nothing to tune against — a deployment asking "what should my
  block be?" has no way to answer, and a regression in the encoder would be invisible. The shape is settled
  by the read side rather than open: bytes per document written, split by stage the way `whereAReadsBytesGo`
  splits a read, plus a per-record difference measured between a small document and a large one so the
  figure is not a fixed cost in disguise. `AllocationProbe` is already shared from `tson-base/src/testShared`
  and needs nothing new.

- [ ] **A union member bound by name writes a tag its read refuses.** `DataClassObjectWriter.memberTypeRef` tags a
  member by its `@Typename`, else its simple name lowercased, and never by the binding a read inverts, so a class
  bound by name alone, by a consumer's `DataNameBinder.ofMap` or a library's `binds(name, class)`, writes `!spot` at
  a choice of `geo.waypoint | geo.marker` and reads back as no member, `describing(TsonSchema, root)` included. A
  write inside a bind registry asks the binding first, as `ExternTags.tagFor` does at a boundary.

- [ ] **Key-position annotations are lost on the resolved-form round trip.** A schema *source* carries them
  through: §6's name-position channel — `@doc` before a declared name, and the resolver's own
  `@meta.application` — reaches `TsonResolvedSchema.entries()` as key annotations (`Namespace.getAnnotations`) and survives
  linking and the import merge. The *document* round trip is what does not: reading a resolved-form
  `{type_name => top}` document back binds the map with no key annotations at all, and nothing writes them, so
  `ResolvedFixtureTest` cannot compare the fixtures' `@meta.application` and `@atom.ordering`/`@atom.bounded`/
  `@atom.exact` key annotations and the entries compare equal for the wrong reason. Fixing the read side lets that
  test read those keys like anything else, which is the whole of the payoff — `ResolvedFixtureTest` is the only
  consumer, and the emit side behind it has none. §8.1 settles the shape: `@meta.application` read as stated,
  author-written key annotations preserved as data.

- [ ] **An object write picks its atom by the value's class, so a second instance of a constructor is written as the
  first.** With `fragment => !jsonpointer.json_pointer_type { form: FRAGMENT }` and `patch => { anchor: fragment }`,
  `objectWriter().describing(id, "patch")` writes a `JsonPointer` field as `!json_pointer "/a b"`: the class's named
  atom, its form and its tag, whatever the field's type. The same schema then refuses the document (`'json_pointer' is
  not admissible at a 'fragment' position`). It holds for every constructor with an instance beside its default and
  one natural class, `binary.bytes_type { encoding: BASE16 }` at a `byte[]` among them, and it is why `mac` offers no
  `byte[]`. The write of a described field is its position's atom, as the read is; `ltr8-tson-jsonpointer`'s bind
  round trip covers the text form alone until then.

- [ ] **No schema-aware (Class 2) writer — `TsonValueWriter`.** Only the schemaless `TsonObjectWriter`
  (object → TSON) and `TsonTreeWriter` (`TsonValue` → TSON) exist, both with documented lossy spots
  (integer width, tuple-ness). A writer symmetric to the
  compiled reader stack (`TsonSchemaCompiler`/`TsonTypeReader`) — checking output against a TSON schema
  and reporting what's wrong — is a whole missing half of the pipeline, and the natural home for
  round-tripping or producing guaranteed-conformant documents.
    - It is the only writer that can serve every field declaration. A bound object's null component has one
      spelling to choose between omission and `_`, and the declaration chooses: the schemaless writers omit,
      which is right at `a?: T` and `a?: T?` and wrong at `a: T?` (the re-read document misses a required key)
      and at `a?: T? ~ v` (it reads back as `v`). §5.2 makes writing `_` there an encoder
      MUST for an encoder that has the schema.
    - It is also where `describing(schemaUri, rootType)` stops needing its arguments. A bind-mode registry
      already holds the compiled schema and the class→type binding, so a schema-aware writer could derive
      both facts instead of having the caller name what the library already knows. The explicit form stays
      either way — a caller writing against a schema it did not compile here has nothing to derive from.
- [ ] **Writers are fail-fast only, no diagnostics — on both encodings.** Every writer throws
  `WriteException` at the first problem, with nothing symmetric to the read side's `DiagnosticsReceiver`,
  where both encodings' *readers* have carried one for a while. The `TsonValueWriter`
  above especially needs it, to report every schema violation in one pass the way the reader does — and
  the seam already exists and is write-direction-agnostic (`Diagnostic` carries a data path and both
  positions; nothing about `void report(Diagnostic)` assumes reading), so this is a matter of threading a
  receiver through the emitter, not designing a second error model.

## Documentation

- [ ] User-facing documentation on how to use the library, in `docs/` — `README.md` and the `tson-java` skill are the
  only consumer-facing prose; `design/` is internal.

## Miscellaneous

- [ ] **`bytes` and `text` refine an exact `length` by two rules** ([TSON-SCHEMA] §5.7, `SPEC-FEEDBACK.md` #13).
  `TextType.constraintsCheck` folds `length` into the effective range, so `!pair ^ { max_length: 5 }` over
  `length: 2` is refused; `BytesType.constraintsCheck` treats it as settable once and admits it. Once #13 is
  settled, give the two one rule, with a `class2/schema/invalid` vector; `BytesType.coherenceCheck`'s Javadoc also
  says the family carries no `length`, which it does.
- [ ] **A value past a narrower bind target escapes a TSON bind read as an `ArithmeticException`.** With
  `t => { n: int64 }` (or `meta.count`) bound to `record T(int n)`, `!t { n: 2147483648 }` throws
  `ArithmeticException` from `TsonObjectReader.read`, unclassified and past a collecting receiver.
  `AtomRefusal.of` words it as `ATOM_CONSTRAINT_VIOLATION`, "does not fit in int", but `AtomTypeReader.read` catches
  `AtomTypeException` alone. Catch it there with the bound target's class, add a test, and check `tson-json`'s
  atom reader.
- [ ] **A bind read does not judge an annotation on an atom, a container or an element** ([TSON-SCHEMA] §6). With
  `feed => { url: text  n: int32  tags: [text] }` bound to a host record, `url: @nosuch:"x" "/"`, `n: @nosuch:"x" 1`,
  `tags: @nosuch:"x" [a]`, `tags: [@nosuch:"x" a]` and `url: @title:{ a: 1 } "/"` all bind, in a data document and in
  a value entry's payload alike; a tree read refuses the first four as `UNKNOWN_TYPE_REF` and the last as
  `TYPE_MISMATCH`. An annotation on a record value or on the root is judged in both modes. Only the record, boxing
  and type-reference bind readers resolve an annotation (`AnnotationCapture.bound`); every other bind reader skips
  it unread. Judge the name and the value at each of them as the tree readers do, discarding what no component
  receives, add a `CrossEncodingParityTest`-style case per position, and check `tson-json`'s bind path for the same.
- [ ] **A name carrying an annotation is admitted at a reference over values** ([TSON-SCHEMA] §5.12). §5.12 refuses a
  framed name, "a name's type is its referent's, and an annotation on it would have nowhere to go". Under `call =>
  { m: meta.ref<method> }`, `!call { m: @doc:"x" orders.place_order }` reads with no diagnostic, in a data document
  and in a value entry; an undeclared annotation there is refused, and a tag is refused as inadmissible at the
  position. Refuse the annotated name in both encodings, with `class2/validate` and `schema/invalid` vectors. An
  annotation on a type's name at a type slot is kept and written back (`TypeRefAnnotationTest`), and §8.1 preserves
  author-written annotations at value positions, so settle first whether §5.12's sentence reaches a name at a type
  slot; if the text does not say, that is an entry for `SPEC-FEEDBACK.md`.
- [ ] **A choice's variant bound through a bridge delivers its wire value** ([TSON-SCHEMA] §7.4). With `color =>
  !enum [RED GREEN]` bound to a Java enum `Color implements Shade`, `size => { n: int32 }` to a record `Size implements
  Shade`, `shade => ( color | size )` and `holder => { s: shade }` to `Holder(Shade s)`, `!holder { s: RED }`, tagged or
  not, fails each read as `BIND_MISMATCH` ("Holder rejected the value the schema admits: java.lang.ClassCastException:
  Cannot cast java.lang.String to …Shade"), and JSON's `{"s": "RED"}` the same; a field typed `color` binds
  `Color.RED`, and the `size` variant binds. Both stacks' `BindTargets` wrap a field's reader in the target's bridge
  and read a choice as it is, so the enum variant arrives as its label. Bind each variant to its class through its
  bridge when the reader is built, refusing at compile a variant whose class the component cannot hold, with a
  bind-mode test per encoding. A key or an element is the same position: `{(cm | inch) => text}` bound to
  `Map<String, String>` holds `BigDecimal` keys with no diagnostic. Once a variant binds its own class, an atom
  variant's class joins a record variant's in `BindTargets.keepsVariants` (both stacks), so a union key class keeps
  `!cm 5` and `!inch 5` apart, and `BindingDiagnostics.variantsShareAClass` drops its atom clause.
- [ ] **A map's key type is one whose uniqueness is calculated** (`SPEC-FEEDBACK.md` #38; the owner's direction, to
  start once the `ltr8` libraries have landed). At first an atom alone; a tuple or a record holding atoms only, one
  level deep, may follow. A key type outside that is refused at link, [TSON-SCHEMA] §7.7's host-equality rule goes,
  and the bundled schemas' maps, the corpus and both stacks' key readers follow. The entries below on a record-typed
  key and a variant bound through a bridge are judged against it first.
- [ ] **A map keyed by a record type admits a token key** ([TSON-SCHEMA] §4.2, §5.3; [TSON-DATA] §2.5). §4.2 says
  "a map's keys may be records, tuples or arrays, each declared and named", and a key is a data value read at the
  key type. Under `order => { id: text }` and `r => { keyed: {order => int32} }`, `!r { keyed: { o => 1 } }` reads
  with no diagnostic, though `o` is no value of `order`. Read each key against the key type as an entry's value is
  read against the value type, in both stacks, and add a `class2/validate` invalid vector beside a valid one keyed
  by `{ id: a }`.

- [ ] **Schemaless `!integer` and `!regex` are refused** ([TSON-DATA] §5.5, §5.6). `{ a: !integer 5 }` and
  `{ a: !regex "^a+$" }` with no `!!import` report `UNKNOWN_TYPE_REF` ("not a built-in type"); both are rows of the
  built-in vocabulary (numeric.tn's `integer` and the kernel's `regex`), and `!int64`, numeric.tn's row beside it,
  is accepted. Add the two rows to the schemaless vocabulary, check the rest of §5.3–§5.6's table against it, and pin
  each: `!regex`, the kernel's, with `class1/vocabulary` vectors, and `!integer` with rows in `NumericValueFormsTest`.
- [ ] **A float format this library does not implement crashes as a schema error.** `!numeric.float_type { format:
  BINARY16 }` reports `SCHEMA_ERROR` wrapping `IllegalArgumentException: No enum constant …FloatType.Format.BINARY16`:
  `numeric.ieee_format` declares `BINARY16`, `BINARY128` and `BINARY256`, and `FloatType.Format` holds only
  `BINARY32` and `BINARY64`. The schema is valid, so this is a gap: either implement the three grids in
  `FloatTypeConstructor` or bind the three members and refuse a body naming one as `NOT_IMPLEMENTED`, never through the
  enum's lookup.
- [ ] **`tson compile` and `tson validate` refuse a schema with no `!!id`** ([TSON-SCHEMA] §2.2.1, §10.1).
  `compile` on an id-less schema reports `SCHEMA_ERROR` "!!id is required to register this schema", and a data file
  importing it by a relative reference (`!!import:"noid.tn"`) reports "schema noid.tn has no !!id". §10.1 lets an
  id-less schema be registered under an application-supplied identity — it has no published identity and cannot be
  hash-pinned — so the CLI, which holds the file, can register it under its file URI and resolve a relative import
  against the importing file's. A schema error is the wrong outcome either way; `SchemaResolver` throws it.

- [ ] **No corpus vector pins a float's bounds** ([TSON-SCHEMA] §5.5; numeric.tn's `float_type`). A bound is rounded
  once onto the format's grid and judges the value rounded there, orders the infinities and admits no NaN under one,
  and a bound the grid cannot hold is a schema error, pinned by `FloatParserTest`, `FloatTypeConstructorTest`,
  `NumericCoherenceTest`, `TypedFacetTest` and `CrossEncodingParityTest`. Add `class2/validate` vectors: `+.inf`
  above a `max`, `-.inf` below a `min`, `.nan` under a bound, `0.1` under `!float32 ^ { max: 0.1 }` and
  `0.10000000000000000001` under `!float64 ^ { max: 0.1 }`, both valid, `0.09999999999999999999` under
  `!float64 ^ { exclusive_max: 0.1 }`, invalid, and a schema-load vector refusing `!float32 ^ { max: 1e40 }`.

- [ ] **No test pins [TSON-SCHEMA] §5.9 rule 8.** A subtracted construction whose head is a constructor
  (`my_record => record - { groups }`) resolves with an empty chain, so it is no constructor, and `!my_record {
  … }` is read as a value of it, a value entry, rather than building a type; nothing in the suite or the corpus
  exercises it. Add a vector stating the outcome §5.9 rule 8 gives.
- [ ] **No test pins a tag at a position typed in place** ([TSON-SCHEMA] §7.2). Beside `text_list => [text]` and
  `r => { t: [text] }`, `!r { t: !text_list [a] }` is a validation error at `r.t`: a type written in place admits no
  tag, and the message names the position by its field path and its form (`[text]`), never a name it does not have.
  Pin it with a tree-mode, a bind-mode and a JSON test (`"$type": "text_list"`), and a `class2/data/invalid` vector.

- [ ] **Whether a closed set of text binds to a host enum.** [TSON-SCHEMA] §7.4 lets an enum bind to "a host enum by a
  mapping the binder owns". `text_enum` is gone from the kernel, and a closed set of text that is no name is now
  `unicode.text_type`'s `members` facet (`!text ^ { members: [...] }`), an atom rather than an enum, so a schema that bound
  such a set to a Java enum may have lost the mapping. Check what `ltr8-bind` does with a `unicode.text_type` carrying
  `members` at an enum-typed component; if it refuses, decide whether the binder maps a member set as it maps an
  enum's members, and pin the answer in a bind-mode test.


- [ ] **A map key's pointer step is the key's Java rendering.** `MapAbstractReader.readInto` replaces the `?`
  placeholder for any key that is not a single token with `ValueIdentity.nameOf(key)` or `String.valueOf(key)`, so
  `counts: { @doc:"x" 0x10 => oops }` reports `/counts/16` where the unannotated key reports `/counts/0x10`, and a
  compound key `grid: { {x: 1 y: 2} => oops }` reports `/grid/TsonRecord[fields={x=1, y=2}, …]` in tree mode and
  `/grid/Point[x=1, y=2]` when bound, naming the reading application's class; the duplicate-key message quotes the same
  rendering. A schemaless duplicate whose key is a reference (`set<text>` beside `set< text >`) is refused correctly
  and printed as `duplicate key '?'`; its spelling is the application's canonical text. An annotated single-token key
  takes its step from the token's spelling, which means keeping the key token's text across the annotations before it;
  a compound key keeps `?` until it has a pointer form. The JSON encoding writes such a map as pairs and reports
  `/grid/0/1`, so the two encodings disagree about the step too.

- [ ] **A tuple refused a scalar prints the event record.** `only: one_text` over `one_text => !meta.tuple [{
  element_type: text }]` given `a` reports `expected a tuple (array-shaped) for 'one_text', found TokenEvent[text=a,
  form=UNQUOTED, position=…]`: `TypeTagCheck.describe`
  names a record, map, array, `{}` and `_` and falls back to `String.valueOf` for anything else, so a scalar token
  arrives as its `toString`. It has 18 callers, all exposed the same way; a scalar
  wants its token text (and form, where quoting is the difference). `JsonAtoms.describe` is the JSON side's counterpart
  and `CrossEncodingParityTest` the check that the two describe one value alike.

- [ ] **A base-syntax diagnostic does not say whether it is a lexer error or a parse error.** [TSON-DATA] §8.1 makes
  them two categories, and [TSON-JSON] §9.4's table sorts JSON's failures into them (malformed text, invalid UTF-8 and
  ill-formed strings are lexer errors; grammar violations are parse errors). Both classifiers collapse the pair:
  `TsonDiagnostics.ofBaseSyntaxError`/`ofSchemaSyntaxError` and `JsonDiagnostics.ofBaseSyntaxError` report every case as
  `VALIDATION_ERROR`. On the TSON side the fact survives only on the thrown channel, as `LexException` against
  `ParseException` -- which is what `ConformanceSuiteTest` reads the category from -- so a collecting read, and every CLI
  envelope, loses it. The JSON stack has lost it on both channels, its lexer and stream raising the one shared
  `ParseException`. What a consumer routes on is the `Code`, so the fix is a code per category rather than a component
  beside it; what constrains it is that the JSON lexer has to state which kind it raised, and that
  `CrossEncodingParityTest` compares codes, so the two encodings must sort one malformed input the same way.

- [ ] **The shared corpus states little about [TSON-DATA] §2.2.1's content-hash pins.** One vector pins a fixture
  wrongly (`class2/link/invalid/one-identity-imported-under-two-pins`); one MUST goes unmeasured across
  implementations: a hashed reference whose target carries no id line is refused (the hash input having no boundary).
  It is expressible at the `class2/validate` layer, where a subject's own `!!import` names a corpus fixture the
  runner serves.
  What is *not* expressible is which registration route recorded the hash — a corpus subject always reaches
  its schema through the runner's `SchemaSource`, where a host application registering a schema from text it
  holds is the case this repo covers in `TsonValidateTest`. The category is settled for both: [TSON-SCHEMA]
  §10.2 makes a mismatch a resolver error, and the other is a §2.2.1 error with no category of its own, which
  [TSON-DATA] §8.1 gives to the layer that detects it -- the resolver, following the reference.

- [ ] **Counting the rest of [TSON-DATA] §9.1's resource limits, and [TSON-SCHEMA] §11.5's.** The whole table is
  stated: policy.tn's `policy.limits` declares all sixteen, optional with the spec's defaults, and `LimitsPolicy`
  and policy.tn's record `Limits` carry each one, so every limit is configured and reported. Nesting depth, numeric literal
  length and wait depth are counted.
  What is left, per limit, is the counter, a `LIMIT_EXCEEDED` refusal naming the limit and the configured threshold,
  and a `--max-…` flag beside `--max-depth` in `PolicyOptions`. Document side: **token length**, **decoded text
  length** after escape processing, a `--max-numeric-literal-length` flag, **decoded binary size** per `!bytes` value
  (the bytes parser is built at `ltr8-bytes`'s default, the policy's, and not from a configured figure), **document
  size**, **elements** per array or set, **entries** per map, **fields** per record, **annotations** on one value, and
  **total values**. Schema side: **import closure** (every schema document reachable
  from one header by `!!import` or by an extern, [TSON-SCHEMA] §5.13), **entries** in one schema map,
  **alias chain** and **supertype chain**. (Wait depth is counted, by `WaitOrder`, with its `--max-wait-depth` flag.) What
  still needs deciding per limit is *where it is counted*: the ones that bound shape are per-container state the
  stream does not keep, where depth was a counter it already had, and the aggregate (total values) needs its own
  counter since §9.1 is explicit that the total is not bounded by the parts.

- [ ] **A document of a million errors holds a million diagnostics** (`SPEC-FEEDBACK.md` #19). A reader continues
  past each error and keeps every diagnostic, and an atom's refusal is an exception with its stack trace, so a
  16 MB document of small faults costs memory and time by its errors. Two changes: a `maxDiagnostics` limit in
  `LimitsPolicy` (default 1,000, a `--max-diagnostics` flag, `LIMIT_EXCEEDED` when reached, the read then stopped);
  and the refusal TSON binds into each `ltr8` parser throws a stack-free `AtomParseException`
  (`super(message, null, false, false)`, as `PendingTypeReader` does) that words its message only when the
  diagnostic is rendered. Where a refusal is to report into the reader's collector without throwing, the collector
  reaches the refusal built once at compile time through a `ScopedValue` bound for the read, and the refusal returns a
  sentinel the reader checks. The validate path takes this furthest: a reader family beside tree and bind whose atom
  parsers are built at `Boolean`, the value function answering `Boolean.TRUE` and the refusal reporting and answering
  `Boolean.FALSE`, so a valid value allocates nothing and an invalid one reports its reason and index, which
  `isValid` cannot. Measure a document of 1,000 invalid values, and one of 1,000 valid ones on the validate path,
  with `:tson:allocationReport` before and after.

- [ ] **A name of combining marks holds a reader for minutes.** Putting a run of marks in canonical order is quadratic
  in the JDK's `Normalizer`, and a name is put in NFC, or asked whether it is, before any length is judged:
  `Lexer.checkNfc` for an unquoted token, `TsonDataStream`'s field names and `ReferenceGrammar` for a quoted one,
  `RecordReader` (`tson-json`) for a JSON member. `tson validate` of `{ "a…": 1 }`, the name `a` and then U+0301 and
  U+0316 in turn, takes 29 s at 262,144 characters and 7 min 37 s at 1,048,576, a 2 MB document; the same name
  unquoted takes half as long. The cost is the run and not the length, 1,048,576 characters in runs of 30 taking 21
  ms. Two things are needed, both stated in `SPEC-FEEDBACK.md` #17: a name's maximum length, judged before the form;
  and for what is normalized and is no name -- an unquoted token, a map key, a set's element, a text atom with a
  `normalization` -- a `LIMIT_EXCEEDED` for a run of more than 30 combining marks, found before the text is
  normalized, in both encodings. Counting the token length (the entry above) is not enough, its default admitting the
  worst case here. An `identifier_type` value is guarded already, by `ltr8-unicode-identifier`'s parser
  (`IdentifierLimitTest`); the library exposes no guard for the other paths, by ruling, so their plan is this
  repository's. Measured at 65,536 marks in descending combining class: 3 to 7 s each for a data field name, a map
  key, a schema type name and a JSON key read against a schema, quadratic in `Lexer.checkNfc`, in `Unicode.nfc` and in
  `Unicode.skeleton`, the last on the confusable check of a name; a schema field name, read through the parser, takes
  2 ms. When the plan lands, `ltr8-unicode-identifier` may take a release that carries what it needs.

- [ ] **A caller's decimal of a large exponent holds a writer for memory.** A read holds an exact decimal to
  decimal128's exponents (`SPEC-FEEDBACK.md` #17), and a writer takes the caller's `BigDecimal` as it is:
  `JsonDataEmitter` and `JsonNumber.of` call `toPlainString()`, which writes `1e80000000` as
  eighty million digits and runs out of memory at `1e2147483647`. Refuse a value outside the range a read takes, or
  write it with its exponent.

- [ ] **The schema parser reads at the default limits, and an argument list's depth is unbounded** ([TSON-DATA] §9.1;
  [TSON-SCHEMA] §11.5, §5.2). §9.1 wants a refusal naming the limit and its threshold "rather than … a stack
  overflow", and §11.5 applies its counters to a schema document as written. The schema parser reads at the default
  limits whatever is configured (`new TsonSchemaParser(schemaText)` in `Tson`), so `compile --max-depth 100000`
  refuses at 64. An argument list opens no container, so nothing counts it: `meta.array<…<text>…>` 1,000 deep
  compiles, `set<…>` 1,000 deep overflows the stack where the resolver reads the construction (`TypeInlineReader`
  through `RecordBindReader`), and either at 5,000 overflows in `TsonSchemaParser.parseTypeArgs`; the
  `StackOverflowError` escapes the CLI, which exits 1, the code for a rejected document. Hand the parser the
  configured `LimitsPolicy`, and bound an argument list's depth (§5.2's nesting limit on inline forms) so that no
  schema reaches a host fault.

- [ ] **A `pattern` facet is parsed again for every member it judges.** `TextType.coherenceCheck` (`tson-schema`) calls
  `IRegex.parse(p).matches(member)` per member of a `members` facet, so a type of a thousand patterned members builds
  the same automaton a thousand times at load. An `IRegex` is immutable and safe to share: parse it once per check.
- [ ] **A second root in the process adds about 280 B to every schema-driven read.** The allocation harness's two
  processors share one root and read 19,784 B per read and 3,158 B per bound record; built over two lists, so that
  the process holds two roots, the same reads through the first processor take 20,064 to 20,088 B and 3,238 B. The
  binder's shared `Vocabulary` is not the cause, and JFR's sampled allocation sites do not resolve a difference that
  small. Find what a read reaches through a root that changes when there are two, with `:tson:allocationReport` and
  the restricted processor built over a list holding a copy of one of `BundledLibraries.LIBRARIES`.
