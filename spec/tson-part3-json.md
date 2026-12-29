---
title: "TSON Part 3: JSON Encoding"
draft: "2026"
status: "Working Draft"
part: 3
description: >
  The JSON encoding of the TSON schema system: how schema-governed TSON values are
  carried in RFC 8259 JSON — the annotation member namespace, the annotation object,
  atom lexical forms, container syntax, the treatment of void, and the
  discrimination predicate over the derived disjointness fact.
---

# TSON Part 3: JSON Encoding

## 2026 Revision 40

**Status:** Working revision. The 2026 revision series is subject to change without compatibility guarantees. When finalised, this specification will be published as part of **TSON version 1** and frozen on the terms of [TSON-DATA] §1.2 principle 6. This is the fifth published revision of Part 3. It is written against Revision 40 of [TSON-DATA] and [TSON-SCHEMA] and published with them; §1.6 lists every type-system change it depends on and where each now lives.

**Series:** TSON Specification, Part 3 of 3

**Copyright:** © 2026 Litterat Pty Ltd. This document is licensed under the Creative Commons Attribution-ShareAlike 4.0 International License (CC BY-SA 4.0): https://creativecommons.org/licenses/by-sa/4.0/


## 1. Introduction


### 1.1 Purpose and Scope

TSON is a schema system with multiple encodings. The type system of [TSON-SCHEMA] is encoding-independent: schemas define values — atoms with parsing contracts, products whose fields carry their marks, sums with a derived disjointness fact — and each encoding states, in its own encoding-rules document, how those values are carried. [TSON-DATA] is the notation and the reference encoding. This document is the second encoding: it defines how schema-governed TSON values are carried in RFC 8259 JSON. A binary encoding is anticipated as a further part and is not published with this revision.

The document is shaped by [TSON-SCHEMA] §7's model of what an encoding owes: its atom lexical forms (§5), its container syntax (§6), its treatment of void (§7), and its discrimination predicate over the resolver-derived `disjoint` fact (§8). To those four it adds the two things JSON lacks that TSON text has natively — a document header and an annotation slot — supplying both through one mechanism, three annotation member names the encoding gives a meaning to (§3).

This document defines **encoding rules only**. It does not define a conversion between JSON Schema and TSON schemas; that mapping is a tooling concern, produced against this document and [TSON-SCHEMA] but normative in neither. It does not define a JSON form for schema documents: schemas are authored, published, and hash-pinned as TSON text ([TSON-SCHEMA] §10.1), and this document's subject is data.


### 1.2 Position in the Series: JSON Interoperability Lives Here

Through Revision 34, JSON interoperability was carried by [TSON-DATA] as a syntactic claim: valid JSON is (with two character-level exceptions) valid TSON text, maintained as a design principle of the text format itself. That claim taxed the text format everywhere the two designs disagree — it is why schemaless field names were lexical rather than identifier-constrained, why `null` held keyword status in base type resolution, and why the string grammar carried JSON's escape inventory — and the tax bought a weaker property than it appears to: pasting JSON into a TSON parser yielded untyped structure under base type resolution, not typed data. Revision 35 withdrew the claim ([TSON-DATA] §1.1, §6) and, with it, every rule that existed only for it: `null` is no longer a value in the notation, a field name is a value of its record's name type — an identifier unless a schema says otherwise, and always in a schemaless document (Revision 38, [TSON-DATA] §2.5) — the string grammar escapes scalar values and has no surrogate pairs, and a comma may follow a value. [TSON-DATA] §6 now says what is JSON-*shaped* and stays, and names this document as the reader through which a JSON document reaches the model.

From this revision, **this document is the normative JSON interoperability surface of the series.** "TSON reads and writes JSON" is answered here, as a mapping between the type system's values and JSON texts — schema-directed, lossless within its stated bounds, and stronger than the syntactic claim ever was, because what comes out of a decode is typed, validated data rather than a token tree. The notation stays JSON-like by design and is not a JSON superset; JSON compatibility is this reader's job, done properly, rather than a property the notation kept at the cost of its own consistency.

The two documents' encodings divide cleanly. TSON text is the **self-describing** encoding: a text document can be read without its schema (base type resolution, the built-in vocabulary), and schemas themselves are written in it. The JSON encoding is **schema-directed**: a JSON text is read against a schema, and without one it is just JSON. That asymmetry is deliberate and load-bearing — it is what lets the JSON encoding serve plain JSON to JSON consumers (§1.3, principle 2) instead of serving TSON syntax smuggled into strings.


### 1.3 Design Principles

In addition to the principles of [TSON-DATA] §1.2 and [TSON-SCHEMA] §1.2:

1. **The schema is the reader.** Decoding is defined only against a schema: every rule in this document reads a JSON value *at a typed position*, and what a JSON form means is determined by the position's declared type, never by inspecting the value twice. This is the JSON restatement of the once-only reading of form ([TSON-DATA] §2.4): the encoding consults the JSON value kind exactly once, where the type system's discrimination rules ask for it (§8), and nowhere else.

2. **Plain JSON out.** The common case — records of atoms and containers, no subsumption, no non-disjoint sums — encodes to JSON with no TSON-specific apparatus at all: no annotation members, no wrappers, no in-band type names. A JSON consumer with no knowledge of TSON reads the document as ordinary JSON, and an OpenAPI-style contract describes it. The annotation members of §3 appear on the wire only where the type system carries information JSON's own forms cannot: a schema binding, a subtype selection, a tag the discrimination predicate requires.

3. **Three names, spelled as JSON's own vocabularies spell theirs.** The encoding gives a meaning to three member names — `$import`, `$type` and `$value` (§3.2) — and to no others. The names are *used*, not reserved: a record's `name_type` may admit a `$`-initial field name ([TSON-SCHEMA] §5.2), so a record translated from JSON Schema or OpenAPI declares `$ref` and `$id` as ordinary fields. A record that declares one of the three obscures it, since the encoding's reading of the name comes first (§3.2). No escaping rule is defined: a field so named cannot be read from JSON at all, which a schema avoids by not declaring one (§3.2).

4. **JSON null is the void sentinel.** The model has exactly one no-value concept — void — and JSON's one gap-shaped token is its spelling: `null` is admitted exactly where the text encoding admits `_` under a schema, with the same meanings, and is an error everywhere else (§7). The notation holds no null value ([TSON-DATA] §2.9, §4.4), so there is no second gap concept to disambiguate and no position is ever read by weighing two meanings of one token.

5. **No silent loss.** Wherever the JSON encoding cannot carry something the model holds — today, an annotation (§4.3) — the encoder refuses with a categorized error. Stripping is available only as an explicit, code-level configuration, on the terms of [TSON-DATA] §8.2's relaxation rule: greppable, attributable, never ambient.

6. **Derived facts, not declarations.** The wire rules consume what the resolver derives — the `disjoint` fact in each choice body, a record's own extension fact, the value→variant mapping of a sealed family reconstructed from its FIXED pins — and never introduce wire-only declarations that could drift from the schema. A schema fully determines its JSON encoding; there are no encoder dialects.

7. **Values, not spellings.** Equality, identity and content addressing are over value spaces ([TSON-SCHEMA] §5.5), and this encoding's forms are spellings of values: what it promises to preserve beyond the value — an exact number's digits and scale (§5.3), a rational as written (§5.5), an instant's offset (§5.6) — is a round-trip courtesy of this encoding, never a claim about the type.


### 1.4 Notation and Keywords

The key words "MUST", "MUST NOT", "REQUIRED", "SHALL", "SHALL NOT", "SHOULD", "SHOULD NOT", "RECOMMENDED", "MAY", and "OPTIONAL" in this document are to be interpreted as described in RFC 2119.

"JSON value", "object", "array", "member", "name", "number", "string", `true`, `false`, and `null` are used in the sense of RFC 8259. Where this document must distinguish, a JSON construct is italicized or prefixed ("JSON `null`") and a TSON construct is named by its series term ("the void sentinel", "the void contract"). The **JSON value kinds** are the six syntactic categories of RFC 8259: null, boolean, number, string, array, object.

Error categorisation follows [TSON-DATA] §8.1; §9.4 maps this document's rules into those categories.


### 1.5 Conformance

This document defines the series' third conformance class.

A **Class 3 processor** (JSON-encoding processor) is a Class 2 processor ([TSON-SCHEMA] §1.3) that additionally implements this document. Decoding is schema-directed (§1.3, principle 1), so there is no JSON-encoding counterpart of Class 1: a processor that cannot resolve schemas cannot implement these rules. Such a processor:

- MUST accept exactly the JSON profile of §3.1 and reject documents outside it with categorized diagnostics;
- MUST implement the annotation members (§3.2) and the annotation object (§3.3), including the leading-member rule and the recognition and escape rules at map and choice positions;
- MUST decode every JSON value by the rules of §5–§8 for its position's declared type, producing decoded output equivalent to the same value's decode from TSON text — defaults injected, fixed fields verified, group presence counted;
- MUST implement the discrimination predicate of §8.2 exactly — neither proving more (no structural heuristics beyond the stated class dispatch) nor less;
- MUST, when encoding, emit only documents this document's decode rules accept, and MUST refuse rather than silently drop anything §4.3 declares uncarryable;
- MUST report errors in the categories and phrasings of [TSON-DATA] §8.1, per the mapping of §9.4.

An implementation MAY be encode-only or decode-only; each side's obligations stand alone.

**Equivalence with the text encoding.** The two encodings carry the same model. For every schema and every value the JSON encoding can carry (§4.3), decode-from-JSON and decode-from-text MUST produce equivalent decoded output — same fields, same marks resolved, same host values under each atom's contract. The encodings differ in what they can carry (annotations, §4.3) and in spelling latitude (radix, quote forms), never in the meaning of what both carry.

The rule reaches bound output (§9.1). Which host type a binding — a binding map ([TSON-SCHEMA] §8.2), or whatever a processor binds by — chooses for an entry is the processor's; which encoding a value arrived in is not an input to it. Under one binding, both encodings bind every value the JSON encoding can carry to the same host value: a host type that holds a value read from text holds the same value read from JSON. A text target — a string bound at a number position — holds the document's spelling of the value, which is the spelling latitude above: the JSON number's lexeme as written (`80`, `1.50`, `6.02e23`, `-0`), or the string's content where the family's form is a string (`".inf"`), once the atom's own reading has judged the value, so a value the atom refuses is refused there too. It differs between the encodings only where one has a spelling the other cannot write (`0x50`, `1_000`, `+80` in text). A reading that let the binding vary by encoding would make a host type's validity a property of the wire, so a deployment could not change encoding without changing its classes.


### 1.6 The Type-System Changes This Document Consumes

This document was drafted against four type-system changes: three landed in Revision 35 and the fourth, item 3, in Revision 36, which also brought items 5 and 6. Items 7 to 14 are Revision 37's, items 15 to 19 are Revision 38's, items 20 to 22 are Revision 39's, and items 23 and 24 are Revision 40's, each listed against the sections it changes. Each is listed with where it now lives and what this document consumes; the owning documents define them, and nothing here restates a rule they carry.

1. **No `null` value in the notation** ([TSON-DATA] §2.9, §4.4, §6; [TSON-SCHEMA] §4.2, §7.3). Base type resolution is boolean → number → string and applies only at a position nothing types — Revision 36 restates its applicability over the position rather than the header ([TSON-DATA] §4.1), which is the reading §4.1 here already took; `void` admits `_` alone. Consumed by: the whole of §7 — this document reads JSON `null` as the void sentinel's spelling, which is coherent only in a model that holds no null value — and by [TSON-DATA] §6, which names this document as the JSON reader.

2. **`members` on the exact numeric tiers** ([TSON-SCHEMA] §7.4, §9): `numeric.integer_type.members` and `numeric.decimal_type.members`, a sparse-value-set facet under §5.7's member-set tightening, compared by the family's value identity. Listed for the record rather than consumed: member-set-constrained numerics encode as ordinary numbers (§5.3), and JSON Schema's mixed-scalar enums convert to a choice over an identifier enum and a member-set numeric, disjoint by class and therefore tag-free here by §8.2's ordinary route.

3. **Record extension, and the discriminator field** ([TSON-SCHEMA] §5.2, §8.1, §9) — the Revision 36 change, and the one this document was drafted ahead of. A record states how it may be realised — OPEN, ABSTRACT or FINAL — and an abstract record may name one or more of its fields as discriminators. Both are facts of the resolved body, not annotations: the author writes `abstract` on the declaration and `=?` on each selector field, and resolved output carries the body fields alone. A **sealed family** is the abstract case naming one or more such fields — how a record may be realised and how its members are selected being two facts, the second read off `discriminators` rather than spelled as a fourth extension member: the base declares them unpinned, every subtype pins them FIXED, the pins are pairwise distinct as values under the field type's own equality (as tuples, where there is more than one), and the value→variant mapping is reconstructed from those pins and never declared. Consumed by: §6.1.5, which reads the members to recover the subtype, and §8.2, whose predicate is one route shorter for it. **This document maps a type-system capability rather than defining a JSON mechanism**: the base's instantiability and the selector's identity are facts of the model, so both encodings read them and every rule here is a spelling. That both encodings read them is also why neither fact is an annotation — a mark no encoding can erase without changing what documents are valid is not confined to the encodings that claim it, which is the test [TSON-SCHEMA] §6 sets for the directive category. Revision 35 stated `@discriminator` over choice declarations, where the mechanism it names cannot reach; the retargeting to record families, the field spelling `=?`, and the two kernel fields it needs are what Revision 36 landed.

4. **The value-space clause** ([TSON-SCHEMA] §5.5): a type denotes a value space, an encoding a lexical space over it, and equality, ordering, refinement, disjointness and content addressing are over values only. Consumed by: §5.3, §5.5, §5.6 and §6.4, which distinguish what this encoding *preserves* from what the type *is*. Revision 36 confines it to atoms: a compound set element or map key compares by the processor's host equality ([TSON-SCHEMA] §7.5, §7.7), which §6.2 and §6.4 inherit.

5. **Three slots per field** ([TSON-SCHEMA] §5.2, §7.6, §8.1) — a Revision 36 change this document was edited for as it landed. `?` on a field's name says the member may be omitted, `?` on its type says it may be null, and the modifier says what a value may be; the resolved `meta.record_field` stores `optional`, `voidable`, `role` and `value`, and omission's meaning is derived. Consumed by: §6.1.2, §6.1.3 and §7, which are written over the marks and not over the six states they replace.

6. **`disjoint` carries class stability** ([TSON-SCHEMA] §5.4) — a Revision 36 change this document asked for. The two forms that leak across JSON's value kinds — an approximate atom still admitting NaN or the infinities, and a map whose key type forces the pairs form — now have no discrimination class in the model, so the resolver's `disjoint` fact is false wherever this encoding would have needed a second condition. Consumed by: §8.2, whose predicate is the one derived fact, and §8.3, which is now a note on why the two kinds have no class.

7. **An enum's type** ([TSON-SCHEMA] §7.4): an enum's members are drawn from the text family its `type` names, so an enum over a text family is string-class whatever its members spell. Revised by item 15, which names the family `name_type` and restricts it to identifier families. Consumed by §5.2, as item 15 restates it.

8. **`meta.identifier` is a text family** ([TSON-SCHEMA] §4.2, §7.4, §11.4). `unicode.identifier_type` states a UAX #31 profile as data, `meta.identifier` is its instance and is string-class, and a value typed by an identifier family is a name: the name-hygiene mechanisms reach it, and the keys of a map keyed by one, and the elements of a set of one, are look-alike scopes. Consumed by §5.6, by §6.4, where an identifier-keyed map takes the object form, and by §9.4.

9. **`normalization`** ([TSON-SCHEMA] §5.5): a text value is its string's content put into the form its type states — `NONE` unless the type says otherwise — and every facet and every comparison judges that value. Consumed by §3.1's duplicate rule at map positions, §5.2, §5.6 and §6.4.

10. **The URI and IRI atoms** ([TSON-DATA] §5.5; [TSON-SCHEMA] §5.5): `uri` requires a scheme and is US-ASCII, and `uri_reference`, `iri` and `iri_reference` stand beside it. Consumed by §5.6.

11. **Field-group options** ([TSON-SCHEMA] §5.11): a group lists options, an option holds one or more members, a member may be optional within its option, and a group is optional or it is not. Consumed by §6.1.4.

12. **`optional` and `voidable`** ([TSON-DATA] §2.9; [TSON-SCHEMA] §5.2, §5.3, §7.6): a slot that may be missing is optional and a slot whose value may be void is voidable, the sentinel is the void sentinel, and a container's part is never missing. This document's vocabulary throughout; consumed by §6.1.2, §6.2–§6.4 and §7.

13. **Order is a facet, and a set may be empty** ([TSON-SCHEMA] §5.3, §7.5): `meta.array` and `meta.map` state `ordered`, a set is the unordered case, `ordered: false` and `unique_items: true`, and `set<T>` writes no bound of its own. Consumed by §6.2 and §6.4.

14. **`void` has a constructor, and so does `declared`** ([TSON-SCHEMA] §4.2, §7.8): `unit` is gone, so §6.4 names the atom it excepts rather than a constructor's instances; and the kernel's `meta.declared` is the one instance of `meta.declared_type`, the open sum whose value names its own type from the document's closure, which §5.7, §8.5 and §9.4 state.

15. **A record's name type** ([TSON-SCHEMA] §5.2, §5.4, §7.4): a record's field names are values of an identifier family it names in `name_type`, as an enum's members are — absent, its supertypes' one name type, and the kernel's `meta.identifier` where there is none — and a document's name is matched against the declared ones in that family's `normalization`, which for a name type implies NFC. The enum's field is renamed to match, `enum_type.type` becoming `name_type`, which must name an identifier family; `text_enum` is removed, a closed set of text being `unicode.text_type`'s `members` facet. Consumed by: §1.3 principle 3, §3.2 and §3.3, where `$ref`, `$id` and `$defs` are ordinary fields under a name type admitting a leading `$` and the three annotation members are used rather than reserved; §5.2, whose members are names of the enum's name type; §6.1.1, which matches a member in the name type's form and makes one that is no value of it a closure error; §8.3.1, whose recognition tests the closed set only; and §9.4, whose identifier policy reaches an undeclared member name only when it is a value of the name type.

16. **References and kinds** ([TSON-SCHEMA] §4.2, §5.12, §7.4, §8.1, §9): the kernel's `meta.ref` is an atom whose values are names, each naming an entry whose value's type is the reference's `of` or IS-A it, and `meta.ref<T>`, the construction `!meta.ref { of: T }`, is the one inline spelling, whatever `T` names. Where `of` is a constructor the names are types' names, and the set a position admits is derived over the closure and never written; the kernel's `meta.identifier_ref` types both `name_type` slots, and a schema importing core reaches the kernel's `meta.ref` through core's imports, so may type a field by one. Where `of` is any other type the names are qualified names of values, declared in any schema; a value at a position it types is a string holding the qualified name, and what the name reaches is judged as [TSON-SCHEMA] §5.12 states. Consumed by §5's table and §5.6, which read a kind as a string holding a type name, never as a choice over its members.

17. **The network library** ([TSON-DATA] §5.5, §5.6; [TSON-SCHEMA] §9): `ipv4`, `ipv6`, `cidr4`, `cidr6` and `mac` leave core for a companion artifact of their own, `net.tn`, beside two atoms new to the series — `hostname`, a domain name in either label form and equal by name; and `host`, a host name or an IP address, an IPv6 address with or without brackets — and a third new atom, `media_type`, an RFC 6838 media type admitting parameters only where an instance permits them, is `http.tn`'s, beside `media_range`, an element of an `Accept` field (RFC 9110 §12.5.1), as `uuid` is `uuid.tn`'s; each is string-class, and each a schemaless annotation naming the type its library declares. Consumed by §5's table and §5.6, which read the eight as string content under §5.1's boundary rule.

18. **An identity's host, and a reference's spellings** ([TSON-DATA] §2.2.1): an identity is an IRI whose host is a `host` value and whose path is NFC, and its canonical form is the host's canonical text and that path; `!!id` is written only in canonical form, while a reference may use any spelling of the same identity — A-labels, ASCII case, its URI spelling — and is read to canonical form before it is compared. Consumed by §3.4 and §3.5, which compare schema references by canonical identity, and by §3.5's carrying of a reference beyond US-ASCII in its URI spelling.

19. **Refused and undetermined** ([TSON-DATA] §8.1, §8.2, §9.1; [TSON-SCHEMA] §10.1, §11.2) — not a type-system change but the outcome model [TSON-DATA] §8.1 carries, listed because this document reports in it. Beside the four categories, a document this processor declines under its own configuration — its name policies, its limits, a schema it does not hold and will not fetch or one past its size limit — is **refused**, a rejection here and never a finding about validity; one whose schema it could not obtain, with nothing at the reference or no answer, is **undetermined**, and nothing was judged. Consumed by §9.4 and §10.1.

20. **One directive** ([TSON-DATA] §2.2, §3.3; [TSON-SCHEMA] §2.2.3, §7.1): a header is an optional `!!id` followed by zero or more `!!import`s, and `!!import` is the one directive that binds — a document is a schema exactly when its root is tagged `!schema`, and a data document may import several schemas, its values read under one namespace over their closures with the ordinary collision rule between them, its root naming its type. The binding member follows the directive: `$import`, a list of references where a single one stood. Consumed by §3.2–§3.5, §8.5 and §10.4.

21. **Dependent fields** ([TSON-DATA] §2.5; [TSON-SCHEMA] §4.2, §5.2, §5.12, §12.1): a record field may be typed by a sibling field of the same record, `value?: type!` in the schema grammar, so that each instance's dependent field is read against the type its sibling's value names; the sibling is required, defaulted, pinned or a group member, never voidable, and a free sibling — one neither pinned nor a discriminator — is written before the dependent field, since the reader reaches it with the sibling's value in hand and holds nothing back. The field's type is a sum written in place, `{ of: !meta.dependent { on: kind } }`, and no reference, so no value of this encoding spells it as a string. Consumed by §6.1.6, whose member-order rule gains its one exception — a free sibling MUST precede its dependent member, the one ordering constraint this encoding places on members after the selectors, and one JSON's own model does not have.

22. **Qualified names, from the root** ([TSON-DATA] §3.1, §3.2, §7.4, §7.7; [TSON-SCHEMA] §3.3, §4.1, §5.12): a schema's namespace is one flat set — its own entries and its import closure — in which every name resolves from the root; a schema map may be nested as an entry (`geo => !schema { … }`), its members named by their paths (`geo.address`); a tag, an annotation name and a reference are qualified names, segments joined by `.`; and the kernel is one pre-loaded document, `meta.tn`, its common vocabulary at the root and its machinery under three maps (`meta.record`, `unicode.text_type`, `atom.ordering`), beside six data-format libraries (`numeric.tn`, `binary.tn`, `temporal.tn`, `net.tn`, `uuid.tn`, `http.tn`), each imported by a schema that writes its names. Consumed by §3.3, where `$type` is a qualified name resolved from the schema's root, and by §5.6, where a kind's string holds one and a reference naming values holds the qualified name of a value.

23. **A parametric record is a record with parameters, and a reference in data is a name** ([TSON-DATA] §7.4; [TSON-SCHEMA] §4.2, §5.3, §5.10): a parametric record is a record carrying `parameters`, named only as the head of an application and never as a type a value is read against; an application over a constructor constructs it (`meta.array<text>` is `!meta.array { element_type: text }`); and a reference is a name, an argument list being schema grammar and no part of a value in either encoding, so a document names the entry a declaration gives an application (`names => set<text>`, then `names`). Consumed by §3.3 and §3.4, where a `$type` or a supplied root type naming a parametric record is refused, and by §5's table and §5.6, where a string holding anything but a qualified name is outside a reference's grammar.

24. **Externs** ([TSON-SCHEMA] §5.13, §7.9): a schema names one entry of another schema under a name of its own, `order_v1 => !meta.extern { schema: "…"  type: order }`, without importing that schema, and a value at a position so typed is read under the foreign schema: every name inside it is the foreign schema's, and the tag in front of it is the enclosing scope's. The schema states where a scope begins and the data names no schema. Consumed by §3.3, §8.6 and §9.2.

Three things this document once anticipated did not land as drafted and are recorded so that no reader looks for them. An `@rest` annotation designating a record field to be flattened was declared in Revision 35 and is retired in Revision 36: this encoding has no flattened tail, undeclared members are §6.1.1's closure error, and open-ended data is carried by a map-typed field written the same way in both encodings. A `required_keys` facet on `map` is deferred for the same reason: named required keys are declared record fields, open-ended ones are a map-typed field beside them (§6.1.1), and maps stay homogeneous. And `unknown`, a position admitting an untyped value of any shape, has no successor: the open sum is the kernel's `meta.declared` ([TSON-SCHEMA] §7.8), drawing its value's type from the document's closure under a rule this encoding consumes directly — *a value at a declared position must name its type* (§5.7, §8.5) — and a value of a schema the document does not import is not admitted at any position.


### 1.7 Terminology

- A **JSON document** (in this document's sense) is a single RFC 8259 JSON text carrying a TSON value under a schema binding (§3.4).
- The **annotation members** are the three JSON member names this encoding gives a meaning: `$import`, `$type`, `$value` (§3.2). The set is closed; every other member name is a field name or a key.
- An **annotation object** is a JSON object using annotation members to carry what TSON text carries beside a value: a type annotation, and at the root the document's schema binding (§3.3, §3.4). It has an **inline form** (annotation members beside a record's own members) and a **wrapper form** (annotation members plus `$value`).
- A **tag** is an in-band record of a variant or subtype selection — the JSON counterpart of TSON text's `!name` annotation, carried by `$type` or by a discriminator member.
- A position's **effective type** is the position's declared type after following its alias chain ([TSON-SCHEMA] §8.3), or the type a tag at that position selects, once admitted.
- A **declared position** is one whose effective type is a `meta.declared_type` instance ([TSON-SCHEMA] §7.8) — the kernel's `meta.declared`.
- **Class-stable** describes a type every one of whose values encodes in that type's own discrimination class — which is every type that has a class (§8.3).


## 2. A Complete Example

A schema exercising a sealed record family, defaults, optional fields, and a non-text-keyed map:

```
!!id:"https://example.com/pets.tn"
!!import:"https://tson.io/2027/41/m/numeric.tn"
!!import:"https://tson.io/2027/41/m/temporal.tn"
!!import:"https://tson.io/2027/41/m/uuid.tn"
!schema {
  pet => abstract { pet_type: text =?  name: text  nickname?: text? }
  cat => pet & { pet_type: = cat  hunting_skill?: text ~ lazy }
  pack => !integer ^ { min: 1 }
  dog => pet & { pet_type: = dog  pack_size: pack }
  registration => {
    id:      uuid
    pet:     pet
    tags?:   [text]
    weights: {date => number}
  }
}
```

The same value in the two encodings. TSON text:

```
!!import:"https://example.com/pets.tn"
!registration {
  id:  9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09
  pet: { pet_type: dog  name: Rex  pack_size: 3 }
  weights: { 2026-07-01 => 12.5  2026-08-01 => 13.1 }
}
```

JSON encoding:

```json
{
  "$import": ["https://example.com/pets.tn"],
  "$type": "registration",
  "id": "9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09",
  "pet": { "pet_type": "dog", "name": "Rex", "pack_size": 3 },
  "weights": { "2026-07-01": 12.5, "2026-08-01": 13.1 }
}
```

Everything TSON text carries out-of-band has moved in-band or into the schema. The root's `$import` and `$type` are the inline annotation object (§3.3) standing in for the header's `!!import` and the root annotation; below the root, no annotation member appears. The `pet` value is **tag-free in both encodings**, and for one reason rather than two: `pet` is a sealed family — no direct instances, one discriminator field — so at a `pet` position the `pet_type` member selects the subtype, matched against the variants' pinned values to yield `dog` (§6.1.5). Neither document needs a tag; either MAY write one (`!dog`, `"$type": "dog"`), and a written tag MUST name the dispatched subtype. Note what the schema does *not* contain: no choice enumerating `cat` and `dog`, and no mapping table. The family is the composition, and the selector values are the pins. `nickname` carries no value — it is omitted here, though a member with value `null` would have said the same, because JSON null is the void sentinel (§7); a bound value records neither spelling, and a tree keeps whichever arrived (§7.2). `hunting_skill` never appears — the value is a `dog` — and `tags`, optional, is missing. `weights` is a date-keyed map in object form: member names are parsed by the key type's contract, so `"2026-07-01"` is a `date` key, not text (§6.4). Decoding this JSON document and decoding the TSON text produce the same value.


## 3. Documents and Schema Binding


### 3.1 The Accepted JSON Profile

A document under this encoding is a single JSON text conforming to RFC 8259, with the following requirements resolving what RFC 8259 leaves open — each an error, in the category noted, never implementation latitude:

- **Encoding.** The document MUST be UTF-8. RFC 8259 §8.1 exempts exchanges within closed ecosystems from its UTF-8 rule; this encoding defines interchange, so the exemption does not apply here. A byte order mark MUST NOT be emitted; a decoder MUST accept and discard a single leading U+FEFF. Invalid byte sequences are lexer errors on [TSON-DATA] §7.1's terms — no replacement characters, no continuation.
- **String well-formedness.** An unpaired surrogate escape, and any escape or raw sequence that would decode to a surrogate code point, is a lexer error. TSON values are Unicode scalar sequences ([TSON-DATA] §7.2.2, whose own escape names a scalar value or nothing); JSON texts that encode data no string can hold are rejected, not repaired. This is the I-JSON (RFC 7493) reading, which RFC 8259 permits. A JSON `\uD83D\uDE00` pair is one character here, as RFC 8259 defines it — the surrogate-pair mechanism is JSON's, and this profile accepts JSON's grammar; only the ill-formed halves are refused.
- **Duplicate member names.** RFC 8259 leaves duplicate names to the implementation; this encoding does not. A repeated member name within one object is an error at the repeated occurrence — the category follows the position's type, per the same layering as [TSON-DATA] §2.5/§2.6: a resolver error at record positions (duplicate field) and at map positions under textual or decoded-key identity, a validation error where only the declared key type relates the pair ([TSON-SCHEMA] §7.7). Name identity for this rule is the NFC-normalized decoded string at a record position, matching [TSON-DATA]'s identity rules, and at a map position the key as the key type reads it — a text key in its type's normalization form, compared in NFC ([TSON-SCHEMA] §5.5, §6.4).
- **Numbers.** JSON's number grammar imposes no precision limit and neither does this encoding. A decoder MUST preserve a number's digits into the host value the position's atom contract defines; an implementation that cannot represent the digits MUST error, never round silently. Length limits are the configurable resource bounds of [TSON-DATA] §9.1, reported as such.

Nothing else is added and nothing is taken away: any JSON text within this profile is structurally acceptable, and everything beyond structure — what the values mean — is the schema's, per the rest of this document.

Documents use the media type **`application/tson+json`** (intended for IANA registration, structured-syntax suffix per RFC 6839). No file extension of its own is defined: a JSON encoding of TSON data is a JSON file, and `.json` is its extension — the TSON contract travels as the schema binding, not the filename.


### 3.2 The Annotation Members

Three member names carry this encoding's meaning **at every position where member names are field names** — that is, wherever this document reads an object as a record or as an annotation object. They are the **annotation members**:

| Member | Value | Carries |
|---|---|---|
| `$import` | array of strings (schema references) | The document's schema binding, at the top of the document alone — the JSON counterpart of the header's `!!import` directives ([TSON-DATA] §3.3; [TSON-SCHEMA] §7.1) |
| `$type` | string (a type's qualified name) | A type annotation — the JSON counterpart of `!name` ([TSON-DATA] §3.2) |
| `$value` | any JSON value | The annotated value, in the annotation object's wrapper form (§3.3) |

**The set is closed**, on the same terms as the directive name set ([TSON-DATA] §3.3): there is no fourth and no extension mechanism; new capability arrives through the type system, not through the wire vocabulary. **Every other member name is a field name**, `$`-initial or not: `$ref` at a record position is the record's field `$ref` when the record declares it — its `name_type` admitting a leading `$` ([TSON-SCHEMA] §5.2) — and an unrecognized member under §6.1.1 when it does not.

**The three are used, not reserved.** No rule stops a record from declaring a field named `$import`, `$type` or `$value`, and nothing about such a schema is an error. But wherever an object at a record position leads with one of them, it is read as the annotation member (§3.3) and never as the field, and one standing anywhere else is the misplaced-member error of §3.3 — so the field can never be read, and a value carrying it encodes to an object that reads back as something else. A schema SHOULD NOT declare them; a translation from a vocabulary that uses them (the `$type` a .NET polymorphic payload writes) renames the field or reads the object as a map.

**Where the names mean nothing.** Map keys are data, not names ([TSON-DATA] §2.6): at a map-typed position, every member name — the three included — is an ordinary key, parsed by the declared key type's contract (§6.4). The one place the two readings could collide — a map standing as a choice variant, where the decoder must first decide whether the object is a tagged form — is settled by the escape rule of §8.3.1. Everywhere else the split is total: at a record or annotation position the three are the encoding's; at a map position they are keys.


### 3.3 The Annotation Object

TSON text attaches a type annotation *beside* a value (`!claim { … }`), and binds a document's schemas in its header (`!!import:"…"`); JSON has neither. The **annotation object** is the JSON carrier for both, in two forms:

**Wrapper form.** An object whose members are annotation members only, with `$value` present:

```json
{ "$type": "age", "$value": 42 }
{ "$type": "tags", "$value": ["urgent", "billing"] }
```

The annotated value is the `$value` member, read at the type `$type` selects (in the namespace `$import` binds, on a root that carries one, §3.4), and carrying no annotation member of its own (below). In wrapper form, any member other than the three annotation members is a resolver error — the wrapper is apparatus, not a record, and admits nothing else. The wrapper form carries an annotation for a value of **any** shape: atoms, arrays, tuples, maps, and records alike.

**Inline form.** When the selected type reads the value as a record, the annotation members MAY instead stand beside the record's own members, and `$value` is absent:

```json
{ "$type": "employee", "name": "Ada", "department": "Engines" }
```

The record is the object minus its annotation members. The two forms denote the same value; the inline form exists because wrapping every subtyped record would bury the common case (§1.3, principle 2), and it is unambiguous because a record field named `$import` or `$type` is obscured rather than read (§3.2). Encoders SHOULD use the inline form for record-shaped values and MUST use the wrapper form for everything else — a map's members are data and cannot share an object with annotation members (§3.2), so a map, like every non-record value, always rides in `$value`.

**The annotation members lead.** In an annotation object, `$import`, when present — on the root alone (§3.4) — is the object's first member, and `$type`, when present, immediately follows it — or is the first member where there is no `$import`. An `$import` or `$type` anywhere else, and a `$value` in an object that does not lead with `$type`, is a resolver error. `$value` itself has no place: once the leading members have named the type, the reader for that type knows whether it takes a wrapper, and meets `$value` wherever it sits. The order is the order of dependence — the schemas have to be in scope before a type name can resolve in them, and the type has to be known before any other member can be read at it — so a decoder recognises the form, and knows which reader owns the object, from its opening members alone. It is also the order code-point sorting produces over a record whose field names are `meta.identifier`s — `$` precedes every character one can begin with, and `$import` sorts before `$type` — so tooling that sorts member names preserves it there. A record whose name type admits a `$`-initial name ([TSON-SCHEMA] §5.2) may declare one that sorts ahead of them, `$ref` before `$type` and `$id` before both, and sorted output of its tagged value, `{ "$ref": "#/a", "$type": "sub" }`, is not this encoding: an encoder writes the annotation members first, whatever orders the rest. A rule that let the annotation members sit anywhere would have every decoder read every member name of every object at a position that admits a tag before reading any of them, to recover information an encoder can always put first at no cost; that is the lookahead this rule exists to remove (§4.1), and the memory a decoder would otherwise hold at the sender's choosing (§10.1).

**Recognition.** An object is read as an annotation object exactly where a tag or a binding is *meaningful*, and nowhere else:

- at any position, when the position's rules require a tag (§8) or the position is a declared one (§8.5) — there the annotation form is mandatory, not merely recognized;
- at any typed position other than a map-typed one, a wrapper's `$value` excepted (below), when the object's first member is an annotation member — this is what admits voluntary tags: a redundant `$type` restating the position's own type, or a subtype selection under subsumption (§6.1.5);
- **never** at a map-typed position: the members are keys, and an enclosing choice's escape rule (§8.3.1) is the sole route by which a map value can carry one of the three as a key.

`$type` MUST resolve in the document's namespace ([TSON-SCHEMA] §3.3.4) — inside a value at an extern position, in the foreign schema's (§8.6) — and MUST be admissible at the position under [TSON-SCHEMA] §7.2's subsumption rule, at an extern position as [TSON-SCHEMA] §7.9 admits a tag (§8.6) (the position's type or a subtype of it, at a choice position a variant or a subtype of exactly one variant, or any type of the document's closure at declared positions — §8.5); the admitted value then validates in full against the selected type. Its value is a type's name as [TSON-DATA] §7.4's `tag` writes it after the `!`, a qualified name: `"$type": "order"`, or `"$type": "geo.address"` for the member `address` of a schema map nested as `geo` ([TSON-SCHEMA] §4.1), resolved from the schema's root as every name is, and a name whose walk reaches no member is unresolvable like any other. The text is the same text so that a tag means one thing in both encodings; a JSON-only spelling, a path array say, would make the two disagree on what names a type. An application is unwritable here for a lexical reason — a qualified name carries no argument list, so `box<text>` is not a value `$type` can take — and a generic type reaches a JSON document the way it reaches a text one: through a name some declaration gave it (`a => box<text>`, then `"$type": "a"`). A declaration naming an application *is* that application's entry ([TSON-SCHEMA] §8.2), so `"$type": "a"` names the closed record itself and not a hop. A `$type` naming the parametric record itself, `"box"`, is a validation error: a parametric record is no type a value is read against ([TSON-SCHEMA] §5.10). A type written in place — `[text]` at a field, or an application of a parametric record closed there — has no name at all ([TSON-SCHEMA] §4.2, §8.2), so no `$type` names it, and a value at a position it types carries no `$type` naming it and admits none ([TSON-SCHEMA] §7.2). `$import` is the header's `!!import`s ([TSON-DATA] §3.3; [TSON-SCHEMA] §7.1) in the only slot JSON has: it stands at the top of the document, on the root's annotation object, and binds the document (§3.4), and anywhere else — a field, an element, a map entry's value, a declared position included — it is a resolver error, as an `!!import` at a value position is a parse error in text ([TSON-DATA] §3.3). Its value is a JSON array of one or more strings, each a schema reference: one member where the text header has one `!!import`, several where it has several, so that every header a data document can carry has exactly one JSON spelling. Any other value — a bare string, an empty array, an element that is not a string — is a resolver error. A document's values are read in the one namespace its root binds; no value opens a schema of its own.

**One value, one type name.** `$value` is the annotated value itself, as the value after a tag is in text ([TSON-DATA] §7.4), and is no annotation object: where the selected type is not map-typed, an object there that leads with an annotation member is a resolver error, in either form, a value's type being written once. A subtype is named by the one `$type` — `{ "$type": "circle", "radius": 2 }` at a choice holding `shape`, never `{ "$type": "shape", "$value": { "$type": "circle", "radius": 2 } }` — so a value has one spelling of its type, and the two encodings carry the same documents: a second name would say what a second tag in text would, and text has none. The values `$value` holds at its own positions — an array's elements, a map's values, a record's fields — are annotated as at any position. Annotation members do not cascade — each annotation object's members apply to that object alone.


### 3.4 Root Binding and the Validation Posture

A JSON document's binding — which schema, which root type — arrives by exactly one of two routes:

1. **Out-of-band.** The application supplies the schema and root type (an API contract, a registered media-type profile, a function argument). The document is then a bare value: its root is read directly at the supplied type, and annotation members appear only where the value's own rules put them. A supplied type naming a parametric record is refused as `$type` naming one is (§3.3). This is the expected production route, and it is why principle 2 holds — a contracted endpoint's payloads carry no TSON apparatus at all. For HTTP, §3.5's header field is this route's standard carrier.
2. **In-band.** The root value is or is wrapped by an annotation object carrying `$import` and `$type`: the document names its own binding, as a TSON text document's header and root annotation do. Both are REQUIRED on this route: under a schema the root names its type or the document is invalid ([TSON-SCHEMA] §7.1), in every mode — there is no vocabulary-only reading, since a value read by no type is a schemaless value and this encoding has none.

**Several imports are one namespace.** A binding names one or more schemas, and the document's values are read under one namespace over their closures, exactly as a TSON text data document's several `!!import`s are read ([TSON-DATA] §2.2; [TSON-SCHEMA] §2.2.3): a schema reached through more than one reference, or named twice under two spellings of one canonical identity, contributes once, and two different schemas declaring one name is a resolver error. Order carries nothing — the collision rule leaves no name for an earlier import to win — so a binding is a *set* of canonical identities, and a list is only how one is spelled.

Where both routes supply a binding, they MUST agree — the schemas as sets of canonical identities ([TSON-DATA] §2.2.1), every reference in each naming an identity the other names, and name agreement for the type; disagreement is a resolver error, never a precedence question. The sets are compared whole rather than the supplied schema being sought among the document's: a document importing one schema more than its contract names would be read under a wider namespace than the one agreed — every declared position admitting the extra closure's types (§8.5) — so membership would let a sender widen what a contract accepts by adding a reference. Schema references resolve through the schema library under [TSON-SCHEMA] §10 unchanged: URLs are logical identifiers, fetching is opt-in, hash-pinned references (`?sha256=`) verify per [TSON-DATA] §2.2.1.

**JSON documents are not content-addressed artifacts.** The encoding defines no `$id`, no id-line convention, and no hash-input rule: JSON tooling re-serializes freely (member order, whitespace, number spelling), so byte identity is not a property this encoding can promise, and a hash convention that most tooling would silently break is worse than none. Identity and pinning belong to TSON text documents, where [TSON-DATA] §2.2.1 defines them; a system that needs a pinned artifact pins the text encoding of the value.


### 3.5 The `TSON-Schema` Header Field

When a document travels over HTTP, the out-of-band route of §3.4 has a standard carrier: the **`TSON-Schema`** header field, defined here for every TSON-carrying body and closing the question [TSON-DATA] and [TSON-SCHEMA] left to the encodings. The field is an RFC 9651 structured field whose value is a List of Strings, each member holding a schema reference exactly as an `!!import` and each element of `$import` hold one, resolved and verified on their terms ([TSON-SCHEMA] §10; [TSON-DATA] §2.2.1). It is a List because the binding it projects is: a field holding a single reference could not carry a document importing two schemas, which would leave such a document with no transport carrier or force a rule under which the field names only part of what governs the body — and a field that names part of the binding cannot be routed by. A List of one String is serialized exactly as the single String Item is, so the common one-schema message spells the field the same either way. The String type is load-bearing, not style: a hash-pinned reference carries `?` and `=`, which RFC 9651's unquoted Token grammar cannot hold — a Token-typed field would parse in every unpinned test and fail on exactly the references the series recommends most strongly. A String also holds printable US-ASCII only, so a reference beyond US-ASCII is carried in its URI spelling (RFC 3987 §3.1: the host by ToASCII, every other character beyond US-ASCII as its percent-encoded UTF-8), which names the same identity as the IRI does ([TSON-DATA] §2.2.1); a receiver compares the field with `!!import` by that identity, never by spelling.

```
Content-Type: application/tson+json
TSON-Schema: "https://example.com/pets.tn?sha256=c4d5e6f7a8b9c0d1e2f3a4b5c6d7e8f9a0b1c2d3e4f5a6b7c8d9e0f1a2b3c4d5"
```

Four rules, each mirroring one the series already has:

- **Projection, not alternative.** The field projects the document's binding into the transport, so that intermediaries — gateways, routers, caches, none of which parse bodies and some of which cannot (`Content-Encoding`) — can route by schema without opening the message. It binds the document exactly as §3.4's out-of-band route does, and it is defined for any TSON-carrying body: `application/tson+json`, where it is the only possible out-of-band channel a wire message has, and `application/tson`, where it accompanies the directive.
- **Agreement.** Where the field and an in-band binding (`$import`, or the `!!import`s on a text body) are both present, they MUST agree as sets of canonical identities, on §3.4's terms ([TSON-DATA] §2.2.1) — scheme and hash pin excluded from the comparison as always, and order and repetition carrying nothing. Disagreement is an error, never a precedence question: the same posture as [TSON-DATA] §2.2.1's two-digest conflict rule, and for the same reason — silent precedence is how a document gets validated against a schema nobody chose.
- **A sender's claim, never a receiver's instruction.** The field states what the sender says governs the body. It is not license to validate an unmarked document against a schema of the receiver's choosing — that applies a contract nobody agreed to. A body naming no schema through any channel is simply unbound (§3.4); whether an endpoint accepts one is endpoint policy, not a property of the media type or of this field.
- **The reverse direction.** A client states which schemas it can read back with **`TSON-Accept-Schema`**: an RFC 9651 List of Strings, each optionally weighted with a `q` parameter, standing to `TSON-Schema` as `Accept` stands to `Content-Type` — a second field rather than a second meaning, because one message routinely asks both at once.

Field names follow RFC 9110 §16.3's registry (provisional registration on expert review suits the working-revision status) and RFC 6648's rule against `X-` prefixes; registration is intended alongside the media types.


## 4. The Encoding Model


### 4.1 Schema-Directed Reading

Every rule in §5–§8 has one shape: *at a position whose effective type is T, JSON form F carries value V.* The decoder walks the JSON value and the schema together, and each JSON value is read exactly once, by the contract of its position's type — atoms by their parsing contracts (§5), containers by their constructors' shapes (§6), sums by the discrimination rules (§8). Nothing is ever read speculatively: where two readings could apply to one form (object as record, map, annotation object, or tagged variant), a stated rule — the position's type, the annotation-member test, the discrimination predicate — selects one before the value's content is touched.

**Every test that reads member names reads the leading ones.** Three of the tests above read an object's *members* rather than its kind — the annotation-member test (§3.3), a choice's `$type` (§8.2), and a sealed family's discriminator members (§6.1.5) — and each selector has a fixed place at the front of the object: `$import` then `$type` (§3.3), then a sealed position's discriminators (§6.1.5). So the first two are answered by the object's first member, or its first two where an `$import` leads, and the third by the first *k* members after them, *k* being the number of discriminators the family declares. A decoder looks ahead a bounded number of members fixed by the schema and never the whole object, and a selector found anywhere else is an error rather than a case to recover. Each test is decided once and never revisited.

The base type resolution of [TSON-DATA] §4 has **no role** in this encoding: it applies only at a position nothing types ([TSON-DATA] §4.1), and every position this document reads is typed — a JSON text without a binding is outside this document (§3.4).


### 4.2 JSON Value Kinds and Discrimination Classes

The resolver's discrimination classes ([TSON-SCHEMA] §5.4) exist so that every encoding can state how much of a value's class its own forms recover. JSON has six value kinds and the type system five classes; the null kind carries no class at all — it is the void sentinel (§7), spent before any class question arises — and the remaining five nearly map one-to-one:

| Discrimination class | JSON value kind(s) |
|---|---|
| `boolean` | true / false |
| `number` | number — **and string, for the approximate atoms' special values and hex-floats (§5.4)** |
| `string` | string |
| `brace` | object — **and array, for maps in pairs form (§6.4)** |
| `bracket` | array |

The two bolded leaks are exactly the two kinds [TSON-SCHEMA] §5.4 gives no discrimination class — an approximate atom, and a map whose key type forces the pairs form — so the mapping is one-to-one for every type that has a class, and the JSON value kind *is* the discrimination class, which is what makes tag-free disjoint choices decodable from the wire alone (§8.2). §8.3 records why the two kinds are classless.


### 4.3 What the Encoding Does Not Carry

Two things the model holds have no JSON carrier, by design. Each is an encode-side refusal under principle 5 — a categorized error, never a silent drop — and a bound worth knowing before choosing this encoding for a document:

- **Annotations.** TSON data values carry ordered `@name` annotations ([TSON-DATA] §3.1); this encoding defines no channel for them. A wire channel was considered and declined for v1: annotations are ordered, repeatable, and positioned (map keys, values, fields), and a faithful carrier would bolt a second document structure onto every value — the apparatus principle 2 exists to keep off the wire. Encoding a value that carries annotations is an **encode error**; an implementation MAY offer stripping as an explicit code-level configuration ([TSON-DATA] §8.2's relaxation terms), and documents whose annotations are content belong in the text encoding.
- **Spelling.** Radix (`0xFF`), digit separators (`1_000`), quote form, multi-line form, and layout are text-encoding spellings, not information content; they are not preserved across encodings, and their loss is not an error. What is preserved is each atom's information content on [TSON-DATA] §5.2's terms — a `number`'s digits and scale, a `uuid`'s 128 bits.

Type annotations are *partially* carried, and deliberately so: a tag reaches the JSON wire exactly where it carries information — subsumption, non-tag-free choices, declared positions — and is recoverable nowhere else (an unannotated value at a typed position is exactly the position's type, [TSON-SCHEMA] §7.2). A redundant tag is never wrong (§3.3 admits it) but is not owed preservation: round-tripping a text document that annotates redundantly MAY lose the redundant annotations.


## 5. Atoms

Each atom family's JSON form is stated against its parsing contract ([TSON-DATA] §5, [TSON-SCHEMA] §7.4). One rule covers decode for every family: where a family's rules below admit a **string**, the string's content is handed to the atom's own parser exactly as a TSON quoted token's text would be — the contracts of [TSON-DATA] §5 apply verbatim, escape-processed content in, host value out; where they admit a **number or boolean**, the form is the value. JSON null never reaches an atom's reading at all: it is the void sentinel, judged by the position's own void rules (§7) before any family rule applies. Which JSON kinds a family admits is stated per family; a kind a family does not admit is the wrong-form validation error below. Validation (range, length, pattern, and the rest of the constraint vocabulary) is unchanged from [TSON-SCHEMA] §7.4: it applies to the parsed host value and knows nothing of the encoding.

A JSON value of the wrong kind at an atom position — an object where a number is due, a number where the contract wants string content — is a validation error (*value of the wrong form*, the [TSON-SCHEMA] §7.7 category), except that an object carrying annotation members is first given the annotation-object reading of §3.3.

The families:

| Type(s) | JSON form (encode) | Notes |
|---|---|---|
| `boolean` | true / false | §5.2 |
| enums | each member in its token's form: a string, a JSON boolean for `true`/`false`, a number for a number-class member; read from any of the three | §5.2 |
| `integer` and the fixed-width/bounded family | number, no fraction or exponent | §5.3 |
| `meta.count` (every count facet) | number: decimal digits, no sign, fraction or exponent | §5.3 |
| `number` (exact tier) | number | digits and scale preserved by this encoding, §5.3 |
| `float32` / `float64` | number; strings for special values | §5.4 |
| `rational`, `complex` | string (`"2/3"`, `"3+4i"`) | §5.5 |
| `text` and refinements; identifier families | string | §5.6 |
| kinds (`meta.ref<uuid_type>`, the kernel's `meta.identifier_ref`) | string: a member's type name | §5.6 |
| references naming values (`meta.ref<order>`, `of` no constructor) | string: a value's qualified name | §5.6 |
| `uri`, `uri_reference`, `iri`, `iri_reference`, `uri_template`, `regex`, `email`, `uuid`, `mac`, `eui64`, `json_pointer` | string | §5.6 |
| `meta.schema_reference` (an extern's `schema`) | string: a schema reference | §5.6 |
| `date`, `time`, `datetime`, `duration`, `period` | string | §5.6 |
| `ipv4`, `ipv6`, `cidr4`, `cidr6`, `hostname`, `host`, `host_port`, `media_type`, `media_range` | string | §5.6 |
| `bytes` and its instances | string, in the type's `encoding` alphabet | §5.6 |
| `void` | null (the void sentinel — its sole value) | §5.7 |
| declared positions (`meta.declared`) | an annotation object naming the type | §5.7, §8.5 |


### 5.1 The Contract Boundary

The string rule above is the whole interface: this encoding adds no atom grammar of its own. `"2026-07-01"` at a `date` position, `"9f1c8e2a-…"` at a `uuid` position, `"AQID"`… at a `bytes` position — each string's content faces the same parser, the same acceptance set, and the same error split (contract rejection is a resolver error; constraint violation after parsing is a validation error, [TSON-DATA] §5.2) as the equivalent TSON token. Quoting questions do not arise: JSON strings are the only string form, so the text encoding's always-quote content kinds ([TSON-DATA] §7.1) need no counterpart rule here.

Two text-side lexical concessions do not carry over, because they were properties of the TSON lexer, not of the atoms: based-integer and separator spellings are not part of any atom's *content* grammar reachable from JSON (a JSON number has one grammar), and there is no unquoted form to profile. The atoms' content grammars that live above the lexer — the rational, complex, hex-float, and special-value productions of [TSON-DATA] §7.6 — remain reachable, as string content, exactly where the family's rules below invoke them.


### 5.2 Booleans and Enums

`boolean` — the kernel's `boolean`, `!enum [true false]` — encodes as JSON true/false. This is the general enum rule applied, not an exception to it:

**Encoding: an enum member's JSON form is the form of its discrimination class.** Every enum's `name_type` is an identifier family, and an enum has its members' shared class, read off each member's token ([TSON-SCHEMA] §5.4, §7.4): an identifier member encodes as a JSON string of the member's NFC text (`"ACTIVE"`); `true`/`false` encode as JSON booleans. A member a profile admits beyond the identifier grammar's token spelling — one that is no single token, such as `"lightly active"` under an identifier type whose profile admits the space — is string-class and encodes as a JSON string of its text. A member whose token is number-class, under a name type admitting a leading digit (`!meta.enum_type { name_type: digits  members: ["80" "443"] }`), encodes as a JSON number, exactly as the same set declared as `numeric.integer_type.members` does: the two declarations are both valid, and each member's form is its own token's. An enum whose members span classes therefore encodes each member in its token's form; what it lacks is the one shared class disjointness needs ([TSON-SCHEMA] §5.4), not an encoding. A closed set of text values is not an enum but a text atom's `members` facet, and every value encodes as a JSON string (`"80"` for a member written `"80"`). (Sparse *numeric* value sets are not enums but member-set-constrained numeric atoms — [TSON-SCHEMA] §7.4 — and encode as ordinary numbers under §5.3.)

**Decoding does not invert it, and the asymmetry is the point: an enum position matches on content, not on kind.** The arriving JSON value's content is compared against the member set as text, in the name type's normalization form ([TSON-SCHEMA] §5.5, §7.4) — a string contributes its escape-processed content, `true` and `false` contribute their literals, a number its lexeme — and the host value is then the natural parse of the *member* that matched ([TSON-SCHEMA] §7.4). So `{"flag": "true"}` and `{"flag": true}` are both the host boolean `true` at a `boolean` position, and `"ACTIVE"` matches the member `ACTIVE`. A value whose content matches no member is a validation error, and an object or array at an enum position is the wrong-form error of §5 (having no content to compare).

This is not a concession to loose producers; it is what [TSON-SCHEMA] §7.4 requires, and reading the kind here would be the defect. Under a schema "every value is typed by its position or by its tag", base type resolution does not apply, and the tokens `true` and `false` "have no special status when a schema is in scope — their meaning is determined entirely by the position's type". [TSON-DATA] §4.2's ordering of the two tokens ahead of the number grammar is a *base type resolution* rule, which a typed position never reaches; it earns its keep by fixing the discrimination class [TSON-SCHEMA] §5.4 derives, and that is a fact about untagged *variant selection*, not about what a declared position admits. A JSON string at a declared `boolean` therefore decodes exactly as the TSON text `{ b: "true" }` does, and the two encodings read one document to one value — which matching on kind would break for the one type whose members are not strings.

Uniqueness and the at-least-one-member rule are schema-load facts ([TSON-SCHEMA] §7.4) and need nothing from the encoding.


### 5.3 Exact Numerics

The exact tier — `integer` and its fixed-width and bounded refinements, and `number` — encodes as JSON numbers. JSON's number grammar is a subset of the tier's value spellings and a superset of none of them, so both directions are total:

- **Encode.** An integer encodes with no fraction and no exponent, in decimal — based-form spellings do not survive (§4.3), the leading `+` is dropped (JSON admits none), and separators are dropped. A `number` encodes preserving its **digits and scale**: `199.90` encodes as `199.90`, not `199.9`. Scale is *not* part of the value — `199.90` and `199.9` are one `number`, and every comparison, bound and `members` check is over that one value ([TSON-SCHEMA] §5.5) — so this is a promise of the encoding, not of the type: JSON's grammar carries the digits as written, and this encoding carries them through, because a document read by schema-less JSON consumers should show what was sent. An encoder MUST NOT re-spell an exact value through a binary intermediate; the digits are what is preserved.
- **Decode.** A JSON number with no fraction or exponent part decodes at integer-family positions by the integer contract; one with either part is not an integer — `1.0` at an `integer` position is a resolver error (contract rejection), exactly as the token `1.0` is in text. At `number` positions any JSON number is accepted and its spelling retained for re-encoding, exponent form included (`6.02e23` is a fine `number`); width, range and `members` validation then apply to the value per the constraint record, and `1` and `1.0` are one member of a set and one key of a map (§6.4).

A `meta.count` — the kernel's count, every length, item, digit and prefix facet's type ([TSON-SCHEMA] §9) — is no integer but a family of its own, and its one spelling is a JSON number's: decimal digits, `0` or a digit 1 to 9 then digits. It encodes so and decodes by its own contract, under which a JSON number with a sign, a fraction or an exponent (`-1`, `-0`, `1.0`, `1e2`) is a resolver error, as the same token is in text, and one past 2⁶³−1 a validation error.

Precision is the profile rule of §3.1: arbitrary, preserved, and error-over-round. Interoperability with ecosystems that funnel JSON numbers through IEEE 754 binary64 (I-JSON, RFC 7493, and every stock JavaScript parser) is a real deployment concern and is addressed as one in §10.3 — by warning, not by weakening: this encoding does not stringify large integers, because a rule that moves `uint64` to strings re-types the wire by consumer limitation, forks every consumer's reading of one schema, and helps only consumers that could as easily use a digit-preserving parser.


### 5.4 Approximate Numerics

`float32` and `float64` values divide into the finite grid and the special values, and the JSON forms follow the divide:

- **Finite values** (signed zeros and subnormals included) encode as JSON numbers. `-0.0` is a valid JSON number and MUST round-trip with its sign, per the family's value set ([TSON-DATA] §5.6). Decode accepts any JSON number and rounds it onto the format's grid — roundTiesToEven, loss of precision expected, per the family's contract; integer-form numbers are accepted, as the text atoms accept integer tokens.
- **Special values** — the two infinities and NaN — have no JSON number spelling and encode as JSON **strings** holding the special-value production of [TSON-DATA] §7.6: `".inf"`, `"-.inf"`, `".nan"`. Decode at an approximate position hands string content to the family's parser, as a quoted token's text: the special-value forms, the hex-float production and, as in text, a decimal spelling; any other string content is a resolver error. The TSON spellings are used rather than an IEEE-flavored `"NaN"`/`"Infinity"` so that the two encodings share one grammar and one parser for the same content — no third spelling of infinity enters the series.

The string forms are the first of the two class leaks (§4.2): an approximate atom is read from JSON's string kind whatever its facets — a narrowing setting `refuse_nan` and `refuse_infinity` still reads a hex-float from a string — so no instance has a discrimination class, in every encoding, and a choice listing one carries its tag.


### 5.5 Rational and Complex

`rational` and `complex` encode as JSON strings holding the corresponding [TSON-DATA] §7.6 production (`"2/3"`, `"3+4i"`, `"-1.5-2i"`), decoded by the same atoms' contracts. Rational tokens are string-shaped in the text encoding already (the `/`); complex gains quotes it did not need there, which is the cost of JSON having no second unquoted class. As in text, this encoding preserves a `rational`'s spelling (`"2/4"` round-trips unreduced) while the value is the fraction — `"2/4"` and `"1/2"` are one value for every comparison ([TSON-SCHEMA] §5.5).


### 5.6 String-Content Atoms

The remaining families — `text` and its refinements, `uri`, `uri_reference`, `iri` and `iri_reference`, `meta.schema_reference`, `regex`, `email`, `uuid`, `mac`, `eui64` and `json_pointer`, the temporal families, the network families, and `bytes` — encode as JSON strings whose content is exactly the token content the family's [TSON-DATA] §5 contract defines: RFC 3339 forms for the temporal atoms, RFC 4648 with required padding for `bytes` unless the type sets `allow_missing_padding`, and so on. Nothing family-specific is added; §5.1's boundary rule is the entire specification, and every MUST in the text contracts (padding, the email dot-atom core, nonzero host bits under a CIDR prefix) binds identically here. Some families want a sentence on what the value is, since the value-space clause ([TSON-SCHEMA] §5.5) decides what this encoding compares and what it merely preserves:

- **A text family's value is the string's content put into the type's `normalization` form** ([TSON-SCHEMA] §5.5) — `NONE` for `text` itself, so the content as sent; `NFC` for an identifier family unless its instance says otherwise; a case fold where a type states one. A decoder puts the content into the form before any facet judges it, and compares the result wherever values are compared: pins, map keys (§6.4), set elements, enum members (§5.2). A bound value is the normalised text and an encoder writes the value, so `"Content-Type"` under a folding type re-encodes as `"content-type"`; a tree's node keeps the spelling that arrived, as it keeps an instant's offset. A refusal SHOULD quote the string as sent and then the value it was judged as.
- **An identifier family** is a text family whose values are names: the string's content, in the family's form, is matched against the family's profile, and the name-hygiene mechanisms reach it (§9.4).
- **A kind** — an instance of the kernel's `meta.ref` whose `of` is a constructor, `meta.ref<uuid_type>` — is an atom whose values are type names: the string's content is read as the kernel's `meta.type_name` reads it ([TSON-DATA] §7.7) and conforms when it names a member of the kind, an entry of the document's closure whose value's type is the kind's `of` or IS-A it. The value is the name, so `meta.ref<uuid_type>` takes `"stock_id"`, and a uuid, a value of the type the name names, is no type name and is refused. The string's content is a qualified name, the text the text encoding writes unquoted, and nothing else ([TSON-SCHEMA] §4.2): an argument list is schema grammar ([TSON-DATA] §7.2.5), so `"set<text>"`, `"pair<box<text> int32>"` and `"kind!"` are strings outside the kind's grammar and each is a resolver error, as any string outside an atom's grammar is, whether or not the document's closure closes that application. A document names the entry a declaration gives the application (`names => set<text>`, then `"names"`), so a kind's value is always a member's name and no reader resolves an application against what the schema closed. The text encoding refuses the unquoted `set<text>` earlier, as the parse error its grammar makes it; JSON has no unquoted form, so the string reaches the kind and is judged there, as the quoted text token `"set<text>"` is. A kind is never a discrimination case (§8): reading it as a sum over its members would make `"stock_id"` and a tagged uuid two spellings of one position, and the kind would then judge values where its purpose is to judge which type may be named; a position taking a value of any member is a choice over the members, tagged as §8 states.
- **A reference naming values** — an instance of `meta.ref` whose `of` is no constructor, `meta.ref<order>` over a record type — is an atom whose values are qualified names of values ([TSON-SCHEMA] §4.2, §5.12): the string's content is read as a qualified name, segments between dots, each a name of the family of what it enters ([TSON-SCHEMA] §5.12), and conforms when the name reaches, in the document's namespace, a value whose type is `of` or IS-A it — a value entry, or a key of a namespace value or a field of a record value a further segment selects, as [TSON-SCHEMA] §5.12 walks it. A name reaching nothing, a type, or a value of another type is a validation error, as in the text encoding. The value is the name, never the referent: the referent is the imported schema's own value, which the document only names, so `{"which": "o1"}` and the text `{ which: o1 }` read one document, and an object holding a copy of the referent is the wrong form. The string carries no argument list, a value being named and never applied.
- **`uri` and `uri_reference` are US-ASCII, and `uri` and `iri` require a scheme.** A JSON string may hold any character, so the rule bites here as it does in a quoted text token: a character beyond US-ASCII at a `uri` or `uri_reference` position is outside the family's grammar and is a resolver error, the atoms for such content being `iri` and `iri_reference`; a relative reference at `uri` or `iri`, a scheme outside the type's `schemes`, and a fragment where `refuse_fragment` is set are validation errors. The value is the text as sent — nothing is normalised and no case is folded.
- **`meta.schema_reference`** is a schema document's identity and an optional `?sha256=` pin, read from any spelling [TSON-DATA] §2.2.1 admits for an `!!import` value: `"http://Example.COM/order.tn"` and `"https://example.com/order.tn"` are one value, the scheme is no part of it, and an encoder writes the canonical text. A string that is no schema reference is outside the family's grammar.
- **`bytes`** is an octet sequence, and the string is a spelling of it in the alphabet the type's `encoding` selector names — base64 for `binary.tn`'s `bytes`, another RFC 4648 alphabet for an instance that selects one (`hexdigest => !binary.bytes_type { encoding: BASE16  length: 4 }`). An encoder writes the selected alphabet, padded; a decoder reads it, and reads a base64 or base64url string short of its padding only where the type sets `allow_missing_padding`; length facets count octets. Two spellings of one octet string are one value wherever values are compared.
- **`uuid`** is its 128 bits, and the string is a spelling of them in the text the type's `form` selector names — RFC 9562's 36 characters for `uuid.tn`'s `uuid`. An encoder writes that form and a decoder reads it; `variants` and `versions` judge the bits, never the spelling, and two spellings of one UUID are one value wherever values are compared.
- **`mac` and `eui64`** are an address's octets, six and eight, and the string is a spelling of them: hex pairs of either case, separated by `:` or by `-`, one separator throughout. Two spellings of one address are one value wherever values are compared, so `"AA-BB-CC-DD-EE-FF"` and `"aa:bb:cc:dd:ee:ff"` are duplicate set elements and one map key; the string as sent is preserved, since neither separator is canonical. An EUI-48 address is never an EUI-64 one, the EUI-64 that RFC 9542 maps it to included.
- **`json_pointer`** is its reference tokens (RFC 6901), and the string is a spelling of them in the text the type's `form` selector names: the pointer's own text for `jsonpointer.tn`'s `json_pointer`, in which a pointer has one text, or its URI fragment identifier without the `#`, percent-decoded to UTF-8, in which `"/%61"` and `"/a"` are one value wherever values are compared. Length facets count the code points of the string as sent. An encoder writes the form's canonical text, the fragment with the fewest percent-encodings, in upper case.
- **`time` and `datetime`** are instants: the offset is a spelling, `"2026-01-01T10:00:00+01:00"` and `"2026-01-01T09:00:00Z"` are one value, and both families are totally ordered. This encoding preserves the offset as written, as the text encoding does; an encoder re-emitting a decoded value MAY normalise to `Z` and is not required to. The fraction is at most nine digits, and second 60 — a leap second — is refused by both families' parsers, a resolver error ([TSON-DATA] §5.4).
- **`duration` and `period`** are a signed count of seconds and a signed count of months, in RFC 3339 Appendix A's `duration` grammar split as [TSON-DATA] §5.4 splits it: `"PT36H"`, `"P2W"`, `"-PT0.5S"` at `duration`; `"P3M"`, `"P1Y6M"` at `period`. An encoder writing a `duration` emits `PTnHnMnS`, the week and day designators being accepted and not produced.

`text` accepts every JSON string. A JSON string is a sequence of Unicode scalar values by §3.1's profile, which is precisely the `text` value set; content that the text encoding could carry only in a multi-line token (raw newlines, mixed quotes) is ordinary escaped content in JSON, and no information distinguishes the forms.


### 5.7 Void and Declared Positions

**`void`** — the atom whose sole value is void, the instance of `meta.void_type` — needs almost no rule of its own here: at a `void`-typed position the void sentinel is the only conforming value, and JSON null is its spelling (§7). A `void?` field whose name has no `?` is encoded as a member with value null; decode at a `void` position accepts null and nothing else, and at a `void` field whose type has no `?` accepts nothing, so `a: void` admits no document and `a?: void` only the member's omission. The rule is one instance of §7's general one, not a concession: [TSON-SCHEMA] §7.3 admits `_` and nothing else at `void`, and this document is where JSON-shaped data meets that rule.

**Declared positions.** No type in the series admits an untyped JSON value of any shape. The open sum is the kernel's `meta.declared` ([TSON-SCHEMA] §7.8), and *a value at a declared position must name its type*: in this encoding it MUST be an annotation object (§3.3) whose `$type` names a type of the document's closure, inline when the named type reads the value as a record and wrapper otherwise, and a bare JSON value there is a validation error in every mode. The rules are §8.5's; what this section records is the consequence for a contract that wants any value at all. A contract that must carry *arbitrary JSON* declares it, and the declaration is short:

```
json        => ( text | number | boolean | [json?] | json_object )
json_object => {text => json?}
```

The choice is `disjoint: true` by construction — string, number, boolean, bracket, and brace, one variant per class — so a JSON value of §3.1's profile decodes at a `json` position tag-free by §8.2's condition, nulls inside arrays and objects landing as void values, and re-encodes to the JSON it was: arbitrary JSON, obtained from an ordinary declaration the schema controls rather than from a permissive type the encoding has to interpret. One object is the exception, the one holding a key that spells an annotation member (§3.2): it is written wrapped, `{ "$type": "json_object", "$value": { "$type": 1 } }`, and an object that leads with such a key is read as an annotation object, never as a map (§8.3.1). The map variant is declared under a name so that the wrapper has a type to name.


## 6. Containers


### 6.1 Records

A record encodes as a JSON object: one member per present field, member name = field name (the name's NFC text, a value of the record's name type), member value = the field's value at the field's declared type. Everything [TSON-SCHEMA] defines about records binds unchanged; the encoding adds only the member mapping. Point by point:

**6.1.1 Closure.** Records are closed under their type ([TSON-SCHEMA] §7.2): a member whose name matches no declared field is a validation error, unless it is one of §3.2's annotation members, which §3.3's rules take. Member names are NFC-normalized, per [TSON-DATA] §7.2.1's resolver rule, and then matched in the record's name type's `normalization` ([TSON-SCHEMA] §5.5), the equality its declared names are distinct under: under a case-folding name type `NAME` is the field `name`. Two members that are one name under that equality are the §3.1 duplicate error, reported at the second. A member that is no value of the record's name type can be no declared field, and is a closure error like any other undeclared member (§9.4).

**Undeclared members have one home, and it is a map.** This encoding has no flattened tail: nothing in a schema makes a record absorb members its type does not declare, so closure is the whole answer at a record position. This is worth stating rather than leaving to inference, because JSON Schema's `additionalProperties` defaults to *open* — a contract converted without attention describes documents this encoding refuses. A schema carrying open-ended data declares it where the model already holds it, in a map-typed field:

```
config => { name: text  extras: {text => text} }
```

```json
{"name": "svc", "extras": {"x-trace": "abc", "@context": "…"}}
```

The tail's entries are map keys, so they are data rather than names ([TSON-DATA] §2.6): no identifier rule reaches them, arbitrary member names are carried, and both encodings write them identically. What this costs is a producer already sending `{"name": "svc", "x-trace": "abc"}` — those members are undeclared and the document is refused. That is a deliberate boundary and not an omission: a record's fields are the named members of a shape, and *a key that is not a name belongs in a map* ([TSON-DATA] §2.5). Where the producer cannot be changed, the honest schema types the position as a map throughout and forgoes per-field validation, rather than a record half-open to members it cannot describe.

**6.1.2 Missing and void.** A field answers the two questions separately ([TSON-SCHEMA] §5.2): `?` on its name says the member may be omitted, and `?` on its type says it may be null. A missing member at a field whose name is unmarked is a validation error; a null member at a field whose type is unmarked is one too, precisely as `_` is in text ([TSON-SCHEMA] §7.6) — at a defaulted field the fix is omission, which injects the default. Where a field admits both and states no default (`a?: T?`), a void value has two spellings — the member omitted, or present with value null — exactly as text has omission and `_`, and on the same license: [TSON-DATA] §2.9 rules the choice a serialisation concern where the declaration gives both the same meaning. Encoders SHOULD omit there. Two declarations give them different meanings, and each binds an encoder that has the schema: at `a: T?` a void value MUST be written as a member with value null, omission being the missing-member error; and at `a?: T? ~ v` it MUST be written as null, omission decoding to the default — the one declaration where omitting a void value changes it. An encoder without the schema cannot tell these from `a?: T` (where null is refused), so it writes a void value by omitting the member, which is right wherever the two spellings mean the same and is why those two declarations need the schema to be written at all. A voidable member of a field group is the third case where the two differ: written null it is present and chooses its option, and omitted it chooses nothing — a member's presence is the group's information, which is why a group never injects one.

**6.1.3 Defaults and fixed values.** Unchanged from [TSON-SCHEMA] §5.2, restated against members: a missing member at a field whose name carries `?` and that states a default or a pin injects on decode, so decoded output is fully populated, and one at a field whose name is unmarked is refused, a pin there being a marker the document states itself; a present member at a FIXED field MUST be verified against the pin — **against the decoded value and not the spelling**, since §5.3 makes `1` and `1.0` one number, so comparing the JSON literal to the schema's token would refuse a conforming document — a contradiction being a validation error, never a silent overwrite. An injected value's JSON form is the form §5 gives its type, taken from the **value** the schema states and not from the token that states it: §4.3 makes radix and digit separators text-encoding spellings that do not survive, so a field declared `= 0xFF` injects `255` and one declared `~ 1_000` injects `1000`, while a string-content family injects its token, the token being the spelling there (§5.6). Encoders SHOULD write defaulted fields' values — a JSON document read by schema-less JSON consumers is exactly the document that must state its defaults — and MAY omit a member whose value equals the field's default as a size optimisation, lossless because decode injects. A discriminator field is the exception: it is never omitted, in either encoding (§6.1.5).

**6.1.4 Field groups.** No wire form: grouping is invisible in the instance ([TSON-SCHEMA] §5.11), so members of a group encode and decode as ordinary fields, and the validator judges each group after field validation, identically to text: an option is chosen when any of its members is present (a member written `null` is present, as `_` is in text), a chosen option must contain every member its group does not mark optional, and the chosen options are counted — a group that is not optional admits exactly one and an optional group at most one. The `+` form lowers to one option holding every member, each marked optional, so it admits any non-empty subset of its members by the same two rules. The validator reports each chosen option's missing members before the count, so one document yields the same diagnostics in the same order in both encodings.

**6.1.5 Subsumption.** At a position whose declared type is `T`, an object MAY carry `$type` naming `S` where `S` IS-A `T` under [TSON-SCHEMA] §7.2 — the inline annotation form (§3.3) — and the value then validates as `S` in full. This is the JSON spelling of `!employee` at a `person` field. **What an untagged object at such a position means is decided by `T`'s own extension fact** ([TSON-SCHEMA] §5.2) and not by this encoding, so the three readings below are one Part 2 rule spelled in members:

- **OPEN or FINAL** — the value is exactly `T`. There is no structural recovery of `S`: an object whose members happen to match a subtype is a `T`, and a subtype's own members are §6.1.1 closure violations. The tag is the only selector, and is required exactly when text's annotation would be informative.
- **ABSTRACT** — `T` has no direct instances, so there is no value for an untagged object to be, and `$type` is **REQUIRED**. A missing tag is a validation error naming `T` and SHOULD name its subtypes. Nothing about the object's shape is consulted: an abstract position with no tag fails before its members are read, which is the same refusal text gives a missing `!variant`.
- **ABSTRACT, naming discriminators** — `T` is abstract and names one or more discriminator fields ([TSON-SCHEMA] §8.1), which is what makes the family member-dispatched rather than tag-dispatched. **The discriminator members lead the object**, after any annotation members (§3.3) and in any order among themselves, so the decoder reads exactly as many members as the family declares discriminators before it knows the subtype. The restriction is a resource bound and not a style rule (§10.1): a selector allowed anywhere would oblige a decoder to hold everything before it. It takes their values **at the fields' declared types in `T`** — the one set of types known before dispatch, `T` declaring them and every subtype inheriting them — and matches the value, or the tuple of values in declaration order where there is more than one, against the mapping derived from the subtypes' pins. The matched subtype becomes the effective type and the whole object validates against it, which re-verifies each pin as an ordinary FIXED-field check ([TSON-SCHEMA] §5.2) and makes the dispatch read and the validation read agree by construction. A **missing** discriminator member — including one that appears only after a member that is not a discriminator — is a validation error (*discriminator missing*), never an occasion to fall back to the tag; an **unmatched** value or tuple is a validation error naming what was received and SHOULD name the pinned alternatives.

**The wrapper form places the value by its tag, at an abstract position and a sealed one alike.** §3.3's wrapper is apparatus rather than a record — the value is the `$value` member — so a sealed position's discriminator members are inside it and not at the level being read, and there is nothing there to dispatch on. `$type` is therefore REQUIRED in the wrapper form wherever it is required in the inline one, and at a sealed position it becomes required rather than asserting: it MUST name a member of the family, and the value read at that member re-verifies the pin as an ordinary FIXED check exactly as the inline reading does. This is the ordinary wrapper rule and not a second dispatch — a family still has one selector per position, and which one it is follows from where the members are.

**A tag naming the base is refused, at an abstract position and a sealed one alike, and §8.1's redundant-tag rule does not reach it.** That rule admits a tag restating the position's own declared type, and it holds wherever that type has direct instances — where the tag says something true and adds nothing. An abstract base has none, whether or not it names discriminators, so a tag naming it asserts what no value satisfies: at an abstract position it selects nothing where the tag is the only selector, and at a sealed one it contradicts nothing while still naming a type the value cannot be. Both are validation errors naming the members, and the remedy is the same in both — name the member the value is, or, at a sealed position, omit the tag and let the discriminator place it. This is the one place §8.1's "a tag is never wrong" is narrower than it reads, and the narrowing is the extension fact's rather than this encoding's: it applies in text on the same terms.

**A sealed position's tag can only assert.** `$type` MAY be present — the object is then the inline annotation form, and annotation-member recognition ran first (§3.3) — and the named type MUST be the dispatched subtype or a subtype of it, a mismatch being a validation error and never a precedence question. There is one selector per position and the FIXED check is what forces the two to agree wherever both appear. **The text encoding reads a sealed position the same way**: `!variant` is not required there and MUST agree where written, so the discriminator is a field the reference encoding reads rather than one it declares and ignores, and the two encodings differ in spelling alone.

**Encoders.** At a sealed position every discriminator member MUST be written, and written first after any annotation members: §6.1.3's elision latitude does not reach them and neither does a pin's injection route, since selection here happens by reading the member and injection would put the selector behind the selection. At an abstract position the tag MUST be written. Everywhere else §6.1's ordinary rules apply.

**Deeper than one level.** A record whose `$type` names a proper subtype of a dispatched subtype validates as that type; its discriminator members carry the pins inherited, a restatement being unable to change a pin ([TSON-SCHEMA] §5.8). So a sealed family dispatches one level by member and every level below it by tag — which is not a limitation this encoding imposes but the pins' own arithmetic, and an intermediate type meaning to dispatch its own subtypes declares a discriminator of its own.

**6.1.6 Member order.** Selectors lead: the annotation members (§3.3), then a sealed position's discriminators (§6.1.5), which is what lets a decoder know which reader owns an object from its opening members. Beyond them order is presentation, with one exception. Encoders SHOULD emit the remaining declared fields in declaration order; decoders MUST NOT ascribe meaning to the order of the members that follow the selectors, except that a dependent field's free sibling — one neither pinned nor a discriminator ([TSON-SCHEMA] §5.2) — MUST precede the dependent member: the member is read against the type the sibling's value names, so a dependent member before its free sibling is a validation error naming both, and so is a free sibling written after a dependent member that was read against the sibling's default. A free sibling that never arrives is no order broken: where a field group's member is the sibling, absent because another option is chosen or none, a dependent member written without it has no type to be read against and is a validation error at the member, known once the object closes; a required sibling is the missing-field error. A pinned sibling's pin types the member wherever the sibling stands, and a discriminator is a selector, so neither orders anything. **The exception is a constraint JSON itself does not have**: RFC 8259 §4 makes an object an unordered collection of members, so a producer that sorts its keys, or serialises a map in hash order, writes a document this rule refuses, and nothing in the JSON tells it why. A schema meant for such producers types its dependent members by a pinned sibling, which orders nothing, or by a discriminator, which asks only the selector order every sealed position already asks (§6.1.5). A free sibling is for producers that control member order, as a text encoder does. The exception is the text encoding's ([TSON-DATA] §2.5); the alternative, holding a member until its sibling arrives, would give every dependent record a second decoding path, and a streamed reader would buffer what it cannot type.


### 6.2 Arrays and Sets

An array type `[T]` encodes as a JSON array, elements at `T`, in order; size facets validate the slot count. An element-voidable array `[T?]` admits JSON null at any slot as a **void element** — the slot exists and counts ([TSON-DATA] §2.9). Under `[T]` (elements not voidable), null at a slot is a validation error, as `_` is in text ([TSON-SCHEMA] §7.6); it is never a value (§7).

A set-typed position uses the same JSON array form. Duplicates under the element type's equality contract are validation errors at the repeated occurrence ([TSON-SCHEMA] §7.5) — an atom's value space, and for a compound element the processor's host equality over what it built, on that section's terms. A tag is part of an element's identity only where it selected the type that read the value — a choice's variant, a record family's member — and then as the type it selected, beside the value that type read: at a choice, `{"$type": "cm", "$value": 5}` and `{"$type": "inch", "$value": 5}` are two elements of a set of `(cm | inch)`, while `cm` and an alias of it select one variant and so make one element of one value; a `$type` naming the position's own type selects nothing and is no part of it. The element's value is its atom's, whatever host class a binding gives it, so a binding whose class tells two spellings of one value apart cannot make them two elements. The same holds of a pairs-form key (§6.4). A set may be empty unless its type states `min_items: 1`, and `[]` is the empty set. A set is the array whose `ordered` is `false` ([TSON-SCHEMA] §5.3), so element order on the wire carries no meaning, an encoder SHOULD emit a stable order, and an encoder writing resolver output emits a set-typed field in source declaration order, as the text encoding does ([TSON-SCHEMA] §7.5).


### 6.3 Tuples

A tuple encodes as a JSON array of exactly its declared length — short or long arrays are validation errors regardless of trailing voidable positions, matching [TSON-SCHEMA] §5.3. Each slot decodes at its position's element type; a voidable position's void value is JSON null in its slot (the `_` of the text form); at any other position null is a validation error (§7). A one-position tuple, declared `!meta.tuple [{ element_type: text }]` ([TSON-SCHEMA] §5.3), encodes as a JSON array of exactly one element — `["a"]`, and `[null]` where the position is voidable.


### 6.4 Maps

A map type `{K => V}` has two JSON forms, selected by the schema — by `K`, never by inspecting the value:

**Object form** — when `K` resolves, after following its alias chain and any extern to its target (§8.6), to a type whose **parsing contract reads token content**: every atom family and every enum, which are the types a single scalar token denotes directly, the same line [TSON-SCHEMA] §5.2 draws for value modifiers. The test is the contract and not the position in the type hierarchy, because one kernel atom sits in the atom family and has no such contract: `void`'s sole value is the void sentinel, which [TSON-DATA] §2.9 excludes from a key outright. It therefore takes the pairs form, where a key is an ordinary value position. An identifier family is a text family with a content grammar and takes object form like any other, its keys being names as well as keys (§9.4). The map is a JSON object; each member name is a **key token**: its string content is handed to `K`'s parsing contract exactly as §5.1 hands value strings — `{"2026-07-01": 12.5}` under `{date => number}` carries a date key; `{"42": "a"}` under `{integer => text}` carries the key 42. A member name `K`'s contract rejects is a resolver error. Encoders MUST emit each key's canonical content — for the numeric families, the plain decimal spelling; for a text family, the value in its type's normalization form — so that textual and decoded key identity coincide on the wire; decoders MUST apply decoded-key identity regardless — identity under a declared key type is over its value space ([TSON-SCHEMA] §5.5): `"42"` and `"042"`… the second fails the integer grammar, but `"1"` and `"1.0"` under a `number` key are one key, two spellings of one octet string under a `bytes` key are one key, `"Content-Type"` and `"content-type"` under a key type that folds case are one key, and the duplicate is the [TSON-SCHEMA] §7.7 error. Member names at map positions are never reserved (§3.2): `"$import"` under `{text => text}` is a key, with the single carve-out of §8.3.1.

**Pairs form** — when `K` is anything else (a record, tuple, array, map, or choice — the compound keys [TSON-DATA] §2.6 admits): the map is a JSON array of two-element arrays, `[[k₁, v₁], [k₂, v₂], …]`, each `kᵢ` encoded at `K` and each `vᵢ` at `V`. A pairs-form element that is not a two-element array is a validation error. Duplicate keys under `K`'s equality contract are errors as above — for a compound key, the processor's host equality over what it built ([TSON-SCHEMA] §7.7). The pairs form is the second class leak of §4.2 — a brace-class shape wearing bracket clothing — which is why a map whose key type forces it has no discrimination class in the model ([TSON-SCHEMA] §5.4, §8.3).

An empty JSON object at an object-form map position, and an empty array at a pairs-form one, is a map of **no entries**, and faces the size facets as any other count does. [TSON-DATA] §2.6's "at least one entry" and the empty-brace reading of §2.8 are text-grammar rules with no counterpart here: JSON's `{}` and `[]` are unambiguous, the position having already fixed which of them a map is spelled as.

**An ordered map.** A map is unordered unless its type says otherwise ([TSON-SCHEMA] §5.3), and the order of an object's members or of a pairs array then carries no meaning. Where the type states `ordered: true`, entry order is part of the value: an encoder MUST write the entries in the value's order and a decoder MUST deliver them in the order read, in whichever form `K` selects. RFC 8259 calls an object an unordered collection and much JSON tooling re-orders members, so an ordered map in object form keeps its value only through intermediaries that keep member order.

In both forms: an entry-value-voidable map `{K => V?}` admits JSON null as an entry's **void value** — the entry is present, counts toward size bounds, and carries no value; under `{K => V}` a null entry value is a validation error, as with array elements (§7). Size facets count entries. There is no per-key presence facet: a schema that must name required keys declares them as record fields, with a map-typed field beside them for the open-ended remainder (§6.1.1) — named keys are structure, and maps stay homogeneous. There is no inline form of the annotation object at a map position, and the three annotation members are ordinary keys there (§3.2); a map that must carry a tag rides in a wrapper's `$value` (§3.3).


## 7. Void and Null

JSON has one gap-shaped token, and so does the model ([TSON-DATA] §2.9): the void sentinel. **JSON null is this encoding's spelling of `_`.** There is no null value for it to also mean, so this section is one rule and its corollaries rather than a precedence scheme.

**The rule.** JSON null is admitted exactly where [TSON-SCHEMA] §7.6 admits the void sentinel under a schema, with the same meanings: at a voidable element slot (`[T?]`) — the slot exists and counts; at a voidable tuple position; at a voidable entry value (`{K => V?}`) — the entry is present with a void value; at a record field whose type carries `?`, whatever its name's mark; and at a `void`-typed position that admits `_`, whose contract admits nothing else. At every other position — every field whose type has no `?`, every element, entry value, or tuple position not marked voidable, every atom slot — JSON null is a **validation error**, precisely as `_` is in text. One table, [TSON-SCHEMA] §7.6's, answers both encodings; void is a model concept, and each encoding merely spells it.

**7.1 Fields have two spellings.** A record field, unlike a slot, can also be omitted, so a void value at a field whose name and type both carry `?` has two equivalent forms — member omitted, member null — per §6.1.2, on [TSON-DATA] §2.9's serialisation-concern license. Encoders SHOULD omit.

**7.2 Round-tripping void.** `_` in text and null in JSON are one spelling of a field with no value, and omission is the other, where the declaration admits both. **Bound output never records the spelling** — a host value has one null, so a field written void and a field never written deliver alike — and **a tree does, in either encoding**: a member written null stands in the tree as the void node, exactly as a field written `_` does in the text tree, and a member never written is missing ([TSON-DATA] §2.9's "present with a void value — distinct from a key that is missing"). The declaration decides whether both spellings are admitted (§6.1.2); the mode decides only what is handed over. A tree that dropped the null would leak a field's marks into its shape, keeping the spelling where one declaration made it the information and discarding it everywhere else.

**7.3 What became of JSON's null value.** A JSON document's nulls, read through this encoding, are void values, and each position's declaration decides whether one is admitted there — the JSON-reader posture [TSON-DATA] §6 states and this document carries out. A contract that needs a *distinguished*, in-band no-value marker — "explicitly cleared", "checked and empty" — models it as data, because it is data: an enum member, or a labelled group alternative ([TSON-SCHEMA] §5.11), each of which survives every encoding and reads back as the fact it is. For converted JSON Schema, each keyword decides one slot: `required` decides the name's `?`, `null` in the type decides the type's `?`, `const` is `= v` and `default` is `~ v` ([TSON-SCHEMA] §5.2). So a nullable union `[X, "null"]` maps to `X?`, `type: "null"` alone to `void?`, and a member that must be present yet may be null to an unmarked name over `X?` — the declaration, not the spelling, deciding what omission means. The one shape with no mapping is a pin beside null (`const` or a one-member `enum` together with `"null"`), a pin on a voidable type, and a converter meeting it reports rather than invents.


## 8. Sums and Discrimination

This section is the encoding's discrimination predicate — the rule [TSON-SCHEMA] §5.4 requires each encoding to state over the resolver-derived `disjoint` fact — together with the wire forms of the tag. It governs choice-typed positions; declared positions, the open sum, follow in §8.5, and extern positions in §8.6.


### 8.1 The Tag and Where It Lives

In TSON text the tag is the out-of-band `!variant` annotation. In JSON it is in-band, and at a choice position it has exactly one carrier: **the annotation object** (§3.3), `$type` naming the variant, or a type that IS-A exactly one variant ([TSON-SCHEMA] §5.4) — inline for record variants, wrapper form for everything else. It is available at every choice position and required where §8.2 says so, and a tag is never wrong: a decoder MUST accept a `$type`-tagged value at any choice position, including positions where the tag could have been omitted. **Member dispatch is not a choice mechanism** — it belongs to a sealed record family (§6.1.5), where the position has an expected record type whose discriminator fields the decoder knows before it reads anything. A choice position has no such type, so the tag is the whole of its in-band selection, and the converted OpenAPI contract that wires as plain JSON does so as a family and not as a choice (§6.1.5).


### 8.2 The Discrimination Predicate

A value at a choice-typed position MAY omit the tag **if and only if** one condition recovers the variant from the schema and the JSON form alone:

- **The choice is `disjoint: true`.** Selection is by the JSON value kind: the arriving value's kind names a discrimination class (§4.2), and the variant bearing that class is selected. The `disjoint` fact guarantees at most one variant per class and that every variant has one ([TSON-SCHEMA] §5.4) — and a class is given only to types whose every value lands in it in every encoding, so the fact carries class stability itself (§8.3). Enum-classed variants dispatch by kind like any other — content matching against the member set is that variant's ordinary validation, not a second dispatch. A variant that is an extern has its target's class ([TSON-SCHEMA] §5.13).

Where it does not hold, the tag is REQUIRED, and a value without one is a validation error at the position. The predicate consumes the derived `disjoint` fact and the schema's declared facets; it MUST NOT be extended by implementation cleverness — no member-shape matching among record variants, no value-set separation (disjoint bounds, disjoint patterns), no trying variants in order. [TSON-SCHEMA] §5.4's closed derivation has an exact counterpart here: a decoder proves neither more nor less than this one condition.

**A choice of records is therefore always tagged**, every record sharing the brace class. That is not a gap in the predicate but a signpost: alternatives an author expects to dispatch on a member are a sealed family (§6.1.5), and alternatives told apart by label are a single-group record ([TSON-SCHEMA] §5.11, whose labelled sum reads here as an ordinary record and reaches this predicate not at all). A choice is the construct for alternatives told apart by *type*, and its selector is the tag.

Decode order at a choice position, restated as the decoder walks it: an object whose first member is an annotation member is the tagged form — read `$type`, dispatch, validate as the named type; otherwise, if the condition above holds, dispatch on the value kind; otherwise the tag is missing, a validation error. Each step is a single test, and neither tries a variant: no step reads a value at a candidate type to see whether it fits, which is the thing this predicate exists to forbid. The first step reads one member name (§3.3), never the object.

For an encoder the rule is one sentence, and it is text's sentence: *if the choice is disjoint, a tag is optional; otherwise tag every value.* A choice's untagged values are the same set in both encodings.


### 8.3 Class Stability

This section is informative.

A type is **class-stable** when every JSON encoding of every one of its values is of its own discrimination class's value kind — when the §4.2 mapping does not leak for it. [TSON-SCHEMA] §5.4 gives no discrimination class to the two kinds of type whose values would leak on this wire:

1. **Approximate atoms.** A `numeric.float_type` instance is read from JSON strings (§5.4) — number-class values in string clothing — whatever its facets.
2. **Maps in pairs form.** A map whose key type forces the pairs form (§6.4) encodes as a JSON array — a brace-class value in bracket clothing.

Neither is special to JSON in kind: an encoding without a number spelling for the specials, or without a delimiter pair for compound-keyed maps, meets the same two. So `disjoint` is false for any choice that lists one, in every encoding, and a choice's untagged values are one set wherever it is read. Every type that has a class is therefore class-stable here: booleans, the exact numeric families, `rational` and `complex` (strings, §5.5, and string-class), every string-content family (§5.6), identifier families among them, enums (§5.2), records, object-form maps, arrays, sets, and tuples. Types with no discrimination class (the two kinds above, nested choices, `declared`) never reach the untagged route: a choice containing one is not disjoint.

The predicate's verdict is a fact of the schema, and an implementation SHOULD read it per choice at schema load, in the manner of [TSON-SCHEMA] §5.11's compiled group lookup — the wire decision is then a table hit, not a per-value derivation.


#### 8.3.1 The Map Escape Rule

The untagged route can put a bare map on the wire (a disjoint choice whose brace-class variant is an object-form map — the arbitrary-JSON declaration of §5.7 is one), and a map's keys are data that may legitimately spell an annotation member (§3.2). It is the one combination in which an untagged object could be misread as an annotation object: a record variant's field named like one is obscured rather than read (§3.2), a declared position admits no untagged value (§8.5), and every other variant is not an object. One rule closes it, stated from both sides:

- **Decoder:** at a choice-typed position, an object whose first member is one of §3.2's three annotation members is read as an annotation object — always, before any other reading. Any other object takes the untagged route, and one of the three among a map variant's later keys is an ordinary key.
- **Encoder:** a map value emitted at such a position MUST use the tagged wrapper form if any of its keys' encoded member names is one of the three; bare emission is permitted otherwise.

The encoder's rule tests every key and not only the first, because a map's key order carries no meaning, and a rule about which key comes first would give it one; wrapping puts every key where the three mean nothing (`{ "$type": "…", "$value": { … } }`). The rule costs a wrapper on a vanishing case and buys determinism on every case, at a decoder cost of one member name. Keys beginning with `$` that are *not* among the three trigger nothing: recognition tests the closed set only.

**The escape names the variant.** The wrapper's `$type` is the map variant's name, so a choice that is to carry such a key declares its map variant under one: `json_object => {text => json?}`, and not the map written in place, which has no name and takes no `$type` (§3.3). A map value holding one of the three as a key at a variant written in place has no encoding, and an encoder MUST refuse it.


### 8.4 Why a Choice Has No Discriminator

A choice carries no member-dispatch mechanism, and the reason is structural rather than a restraint this document chose. Member dispatch needs an expected record type whose selector fields are known before the value is read; a choice-typed position has no such type, its expected type being a set of alternatives. Recovering one would mean computing the variants' common supertype, which [TSON-SCHEMA] does not derive and this document may not invent. So the discriminator is a property of a record family and lives with the records (§6.1.5), and §8.2's predicate is one condition rather than two.

What that leaves an author who wants the plain untagged object with a `"kind"` member — the converted OpenAPI shape — is the sealed family, which gives exactly it: `pet => abstract { pet_type: text =? … }` with each subtype pinning `pet_type`, and every position typed `pet` reading the member. **The choice is not the construct for that shape, and the difference is not cosmetic:** a family names an open set, extensible by an importing schema under the pinning obligation, where a choice names a closed set that only its own declaration may change. An author choosing the closed spelling has said something, and the tag is what a named set is selected by.

A choice whose variants happen to be members of one sealed family is still a choice: its position is a choice position, its variants are records, and §8.2 requires the tag. Typing the position by the family instead is the edit that buys member dispatch, and it also removes a declaration.

### 8.5 Declared Positions

A declared position ([TSON-SCHEMA] §7.8) — one whose effective type is a `meta.declared_type` instance, the kernel's `meta.declared` — is the open sum: where a choice enumerates its variants, a declared position admits every type of the document's closure — its own declarations and its imports ([TSON-SCHEMA] §2.2.3) — and *the value names its own type*. In text a value there carries `!type`; in JSON the type rides the annotation object (§3.3):

- an annotation object led by **`$type`** names the type: `$type` resolves in the document's namespace as at any other position, and the value validates in full against the type it names. A `$type` naming no type of the closure is a resolver error, as an unresolvable `$type` is anywhere (§9.4).
- a JSON value that is **not an annotation object** — a bare scalar, array, or object with no annotation member — is a **validation error** in every mode: the position promises no type for an untagged value to be read as, and there is no permissive reading of it. An annotation object with no `$type` is the same error.

The annotation object is inline when the named type reads the value as a record and wrapper otherwise (§3.3):

```json
"attachments": [
  { "$type": "claim", "claim_id": "CLM-5678", "amount": 450.00 },
  { "$type": "tags", "$value": ["urgent", "billing"] }
]
```

An `$import` at a declared position is a resolver error, as at every position but the top of the document (§3.3): the closure a declared position draws from is the namespace the document's binding names, and a value cannot widen it.


### 8.6 Extern Positions

A value at a position typed by an extern ([TSON-SCHEMA] §5.13) is a foreign value, read on [TSON-SCHEMA] §7.9's terms: its body under the foreign schema, and the type written in front of it in the scope that holds it. In text the two are apart, the tag before the value and the body inside it; in JSON one object carries both, so this section says which is which:

- **The boundary's `$type` is the annotation object's own.** The `$type` that leads the object at the extern position, or its wrapper, resolves in the enclosing scope: it names the extern, or a name of the enclosing scope admitted there as [TSON-SCHEMA] §7.9 admits a tag. A name of the foreign schema is unresolvable there, as it is in text.
- **Every other name in the value is the foreign schema's.** The `$type` of every annotation object at a position inside the value — a field's, an element's, a map's value — resolves in the foreign schema's namespace, and so does a name at a reference-typed position and the type a value names at a declared position inside it (§8.5). Member names are matched against the target's fields as at any record position (§6.1), and the selectors of a member-dispatched target are the foreign schema's, read as §6.1.5 reads them.

```json
"body": { "$type": "order_v2", "sku": "A", "payment": { "$type": "card", "number": "4111" } }
```

`order_v2` is the document's name for the extern, and `card` is the foreign schema's. Scopes nest as values do.

**Where a choice or a declared position selects an extern**, the `$type` that selects it is the boundary's, and the `$value` of its wrapper is the foreign value. The value carries one type name (§3.3), the boundary's: a subtype of the target is named there by a name of the enclosing scope, as it is in text, and the foreign schema's own name for it is written nowhere ([TSON-SCHEMA] §5.13); a boundary `$type` naming an abstract target that names no selectors is refused in either form, whatever the wrapper holds. **A position whose extern's target is a map is a map-typed position** (§3.3, §6.4): its members are keys and no annotation object is recognised there, so a tag reaches such a value only from an enclosing choice or declared position, in wrapper form. An `$import` inside a foreign value is a resolver error, as at every position but the top of the document (§3.3): the schema states where a scope begins, and the data names no schema.


## 9. Processor Contracts


### 9.1 Decoding

The decode pipeline, assembled from the rules above: parse the JSON text under §3.1's profile; establish the binding (§3.4); walk value and schema together (§4.1), at each position applying the annotation-member recognition of §3.3, then the position's family rule (§5–§8). Decoded output is populated on the same terms as the text encoding's: defaults and fixed values injected (§6.1.3), void normalised in bound output (a bound value never records whether a field with no value was spelled by omission or by null, where a tree keeps the member written null, §7.2), group presence counted (§6.1.4), set and key uniqueness enforced (§6.2, §6.4). The Class 3 equivalence rule (§1.5) is the acceptance test: for any value both encodings carry, the two decodes are indistinguishable to a consumer of decoded output, but for the spelling a text target holds (§1.5).

A decoder MUST be built on JSON parsing it can hold to §3.1 — in particular, a stock parser that silently keeps one of two duplicate members, rounds long numbers through binary64, or repairs ill-formed strings cannot underlie a conforming implementation, however convenient (§10.2).


### 9.2 Encoding

Encoding is decode's inverse over the carryable subset (§4.3), with the latitude and obligations already stated, gathered here:

- **MUST**: refuse the uncarryable (§4.3) with categorized errors; lead an annotation object with its annotation members, `$import` then `$type`, and write one `$type` for a value, never inside a wrapper's `$value` (§3.3); write discriminator members always, leading the object after any annotation members, and tag at an abstract position (§6.1.5); tag wherever §8.2 requires; write each `$type` in the scope it is read in, the boundary of a foreign value by the enclosing scope's name and every name inside it by the foreign schema's (§8.6); use wrapper form for non-record annotated values and for the map escape (§8.3.1); emit canonical key content in object-form maps (§6.4); preserve exact-tier digits and scale (§5.3); emit UTF-8 without a byte order mark (§3.1).
- **SHOULD**: inline annotation objects for record-shaped values (§3.3); write defaulted fields' values (§6.1.3); emit declared fields in declaration order (§6.1.6); omit tags the predicate makes optional (principle 2 — the plain document is the better document); emit set elements in a stable order, and in source declaration order for resolver output (§6.2).
- **MAY**: omit members equal to their field's default (§6.1.3); write redundant tags (§8.1).

An encoder's output MUST be accepted by this document's decode rules against the same schema, and MUST decode to the value encoded — the round-trip is the conformance test, not a separate rule set.


### 9.3 Round-Trip Guarantees

**JSON → model → JSON** (one schema, one implementation) is stable up to the stated latitude: insignificant whitespace, the order of members after the leading selectors, a free sibling still preceding its dependent member (§6.1.6), presence of optional tags, defaulted-member elision, string escape choices, the order of a set's elements and of an unordered map's entries, and — in bound output — the spelling of a text value whose type normalises it (§5.6). Digits, scale, and all value content are fixed points.

**Text → model → JSON → model → text** preserves values exactly over the carryable subset: every atom's information content ([TSON-DATA] §5.2), every structural relationship, every void value. Lost by design: annotations (refused, not dropped — §4.3), spelling (radix, separators, quote and multi-line forms, layout), and redundant type annotations. A document that must round-trip its annotations or its spelling lives in the text encoding; that sentence is the whole trade.


### 9.4 Errors

The four categories of [TSON-DATA] §8.1 apply; nothing here adds a category or a severity. The mapping:

| Rule violated | Category |
|---|---|
| Malformed JSON text; invalid UTF-8; ill-formed strings (§3.1) | lexer error |
| JSON grammar violations (unclosed structures, bad tokens) | parse error |
| Duplicate member names at record positions; duplicate map keys (textual/decoded identity); an `$import` or `$type` that does not lead its object, an `$import` anywhere but the root's annotation object, an `$import` whose value is not a non-empty array of strings, and a `$value` in an object not led by `$type` (§3.3); wrapper-form objects with extra members, and an object leading with an annotation member at a wrapper's `$value` where the selected type is not map-typed (§3.3); an unresolvable `$type`; binding disagreement, in-band or header (§3.4, §3.5); map member names rejected by the key contract (§6.4); string content rejected by an atom's parsing contract (§5.1) | resolver error |
| Wrong-kind values at typed positions; JSON null where a void value is not admitted (§7); a relative reference, a scheme or a fragment a URI or IRI type does not admit (§5.6); constraint violations after parsing; closure violations (§6.1.1); FIXED-field contradictions; missing or unmatched discriminators, a discriminator not among the leading members being missing (§6.1.5); tag/assertion mismatches; missing required tags at an abstract position (§6.1.5) or a choice (§8.2); a value at a declared position that is not an annotation object, or names no `$type` (§8.5); duplicate keys only a declared type relates; group presence violations; set duplicates; size and length facet violations | validation error |

Positions in error reports are JSON source positions (line, column, byte offset), per [TSON-DATA] §8.1's reporting requirements; a decoder SHOULD additionally report the schema position (type and field) whose rule fired. The name-hygiene layer ([TSON-DATA] §8.2) applies to this encoding on its existing terms, and its reach is narrower than "every name" because most names inherit a verdict already given. The **identifier policy** reaches every `$type`, and every member name read as a field name that matches no declared field of the position's type and is a value of the record's name type ([TSON-SCHEMA] §5.2), under that type's profile — a member name matching a declared field carries that declaration's verdict, judged when the schema loaded, and one that is no value of the name type is no name, and is a closure violation (§6.1.1) like any other undeclared member, since every declared field name is a value of it. It also reaches every value whose type is an **identifier family** ([TSON-SCHEMA] §7.4's `unicode.identifier_type`): such a value is a name wherever it stands — a string at a member typed by one, or a member name keying a map whose key type is one — and is judged under that family's own profile, so a character the profile adds is the profile's and meets no restricted-character rule. The keys of one such map are a scope for the look-alike rule ([TSON-SCHEMA] §11.4), refused at the second key as a pair of field names is, and so are the elements of one array whose elements are unique (a set, or any array stating `unique_items`) and whose element type is an identifier family, refused at the second element; an array that admits repetition is not a scope. Any other map key is data and never reaches it (§6.4): a name is decided by the type at the position, which is the schema's, never by the member name's spelling. The **token policy**, when a deployment sets one, reaches map keys and string values.

**A look-alike member name MUST be refused under [TSON-DATA] §8.2 and MUST NOT be reported as a closure violation.** The distinction is not presentational. Take a record declaring `password` and a document sending `pаssword` with U+0430 CYRILLIC SMALL LETTER A: the name matches no declared field, so the closure rule (§6.1.1) would make it a validation error — one of [TSON-DATA] §8.1's four categories, which [TSON-DATA] §8.2 forbids outright for these rules, because they read data the UCD does not freeze and so may not decide validity. A decoder that reaches for §6.1.1 before [TSON-DATA] §8.2 refuses a document under a verdict category for a policy rule, in exactly the case the look-alike rule exists for. So the order at a record position is: declared fields, then the name type over what is left, then hygiene over the names among it — and only the last reaches the identifier policy. A member name the name type refuses is a closure violation without reaching the policy: a policy that judged it as a name, under a profile not its record's, would refuse `$ref` at a record whose names admit no `$` for a restricted character, which is neither the rule it breaks nor the repair it needs.

A JSON document read with **no** schema binding is outside this document (§3.4) and applies neither policy: its member names are data rather than names, and there is no declaration for them to be look-alikes of. A refusal under either — or under the limits policy of §10.1 — is [TSON-DATA] §8.1's **refused** outcome: a rejection by this processor under its own configuration, reported in the same report as the four categories and distinguishable from them, naming the rule or limit that refused, with the report carrying the UCD version and the policies it was judged under; it is never a finding about validity, and a processor configured otherwise may accept the same document. A schema reference reaches the same two outcomes through `$import` and the header field ([TSON-SCHEMA] §10.1, §11.2): a schema this processor does not hold and will not fetch, or one past its size limit, is refused at the reference, and one it could not obtain — nothing at the reference, a host that did not answer or timed out — leaves the document **undetermined**, since nothing was read to judge it by; a pin that was obtained and does not match stays a resolver error ([TSON-SCHEMA] §10.2).


## 10. Security Considerations

The considerations of [TSON-DATA] §9 and [TSON-SCHEMA] §11 apply. This encoding adds the following.


### 10.1 Resource Bounds

JSON nesting depth, member and element counts, string lengths, number lengths, and decoded binary sizes are the limits of [TSON-DATA] §9.1's **limits policy** in JSON clothing, and the same policy applies with the same defaults: every limit configurable or documented, its threshold named on refusal, a refusal that is [TSON-DATA] §8.1's refused outcome and never a validity error. The number-length limit applies to JSON numbers exactly as to text numeric literals; the decoded-binary limit counts a `bytes` value's octets. Schema-directed decode adds one amplifier: default injection (§6.1.3) means a small document against a default-heavy schema decodes to a larger value; implementations bounding decoded-output size SHOULD count injected content.

**Selectors lead so that lookahead is bounded by the schema.** A decoder cannot read an object's members until it knows the reader that owns them, and a lookahead that is to be replayed must hold every event it passes over. Were a selector free to sit anywhere, `{ "value": { … a megabyte … }, "kind": "x" }` would oblige a decoder to buffer the megabyte before reading its first member — memory chosen by the sender rather than by the schema, compounding wherever a nested position looks ahead again inside what is already held. The leading-member rules of §3.3 and §6.1.5 close that route: the most a decoder holds before dispatch is the annotation members and a sealed position's discriminators, a count the schema fixes, whatever the document contains. A document that places a selector late is refused as invalid, not as a resource refusal: the bound is a rule of the encoding, the same for every decoder, and not a limit a deployment configures.


### 10.2 Parser Substrate

Most deployed JSON parsers are RFC 8259-lenient in ways §3.1 forbids: last-duplicate-wins member handling, binary64 number funnels, replacement-character repair of ill-formed input. A Class 3 processor built over such a parser inherits silent divergence from this specification at exactly the points attackers probe — duplicate-member smuggling (two `$type` members, two discriminator members, one seen by a security filter and the other by the decoder) is the canonical case, and the §3.1 duplicate rule exists to close it. Implementations MUST verify their substrate's behavior on these points rather than assume it; a conforming processor cannot be assembled from an unconforming parser plus intentions.


### 10.3 Numeric Interoperability

This encoding transmits exact numbers at full precision (§5.3). Consumers that funnel JSON numbers through IEEE 754 binary64 — stock JavaScript, and any I-JSON-constrained (RFC 7493) pipeline — will corrupt integers beyond 2⁵³ and long decimal fractions *before any TSON rule runs*. Deployments exposing such consumers SHOULD constrain the relevant schema positions to types the consumers can hold (`int32`, `float64`, bounded refinements) — stating the limitation in the contract, where it is visible and validated — rather than relying on wire-level workarounds this encoding deliberately omits (§5.3). The schema is the right place for a precision commitment; a stringified integer is a precision commitment hidden in a type change.


### 10.4 In-Band Bindings

A root `$import` is the directive control channel of [TSON-DATA] §9.3 in member form — the one directive that selects a document's vocabulary — and inherits its posture: references resolve through the schema library, fetching is opt-in and off by default, and applications processing untrusted input SHOULD restrict which bindings are honoured — for in-band roots, the out-of-band contract of §3.4 route 1 is the restriction, since a supplied binding must agree with any in-band one as a whole set, so a document cannot add a schema to the namespace its contract names (§3.4). `$type` admits only types the position admits (§3.3): subsumption bounds it at fields, variant membership at choices, the document's closure at declared positions — an attacker naming a type cannot widen what a position accepts, only select within what the schema already offered. The three annotation members are the encoding's own at every record and annotation position: a schema that declares one obscures its own field and changes nothing about how the member reads (§3.2, by construction), and a document cannot add a fourth (§3.2, closed set).


## 11. References


### 11.1 Normative References

| Reference | Title | URL |
|-----------|-------|-----|
| RFC 2119 | Key words for use in RFCs to Indicate Requirement Levels | https://www.rfc-editor.org/rfc/rfc2119 |
| RFC 8259 | The JavaScript Object Notation (JSON) Data Interchange Format | https://www.rfc-editor.org/rfc/rfc8259 |
| RFC 6839 | Additional Media Type Structured Syntax Suffixes | https://www.rfc-editor.org/rfc/rfc6839 |
| RFC 9110 | HTTP Semantics | https://www.rfc-editor.org/rfc/rfc9110 |
| RFC 9651 | Structured Field Values for HTTP | https://www.rfc-editor.org/rfc/rfc9651 |
| RFC 3986 | Uniform Resource Identifier (URI): Generic Syntax | https://www.rfc-editor.org/rfc/rfc3986 |
| RFC 3987 | Internationalized Resource Identifiers (IRIs) (§5.6) | https://www.rfc-editor.org/rfc/rfc3987 |
| UAX #15 | Unicode Normalization Forms (NFC) | https://www.unicode.org/reports/tr15/ |
| RFC 4648 | The Base16, Base32, and Base64 Data Encodings (the alphabets `bytes` selects, §5.6) | https://www.rfc-editor.org/rfc/rfc4648 |
| RFC 3339 | Date and Time on the Internet: Timestamps (Appendix A for `duration`/`period`, §5.6) | https://www.rfc-editor.org/rfc/rfc3339 |

The atom parsing contracts this document reaches through §5.1 carry their own normative references in [TSON-DATA] §10.1 and [TSON-SCHEMA] §13.1; they are not repeated here.

### 11.2 Series References

| Reference | Title | URL |
|-----------|-------|-----|
| TSON-DATA | TSON Part 1: Text Data Format | https://tson.io/2026/40/tson-part1-data |
| TSON-SCHEMA | TSON Part 2: Type System and Schema | https://tson.io/2026/40/tson-part2-schema |
| TSON-GUIDE | TSON Developer Guide (non-normative) | https://tson.io/2026/40/tson-guide |

### 11.3 Informative References

| Reference | Title | URL |
|-----------|-------|-----|
| RFC 7493 | The I-JSON Message Format | https://www.rfc-editor.org/rfc/rfc7493 |
| RFC 6648 | Deprecating the "X-" Prefix in Application Protocols | https://www.rfc-editor.org/rfc/rfc6648 |
| JSON Schema 2020-12 | JSON Schema: A Media Type for Describing JSON Documents | https://json-schema.org/specification |
| OpenAPI 3.1 | OpenAPI Specification | https://spec.openapis.org/oas/v3.1.1 |


## Authors

- David Ryan
