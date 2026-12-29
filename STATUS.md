# Status

← back to the [README](README.md)

Built against TSON Part 1 (lexer + data format), a working draft: https://tson.io/raw/2026/40/tson-part1-data.md,
and Part 2 (schema grammar + type system), also a working draft: https://tson.io/raw/2026/40/tson-part2-schema.md

This is the spec's first implementation. Issues and ambiguities found in the spec while implementing are
recorded in [SPEC-FEEDBACK.md](SPEC-FEEDBACK.md); Revision 40 answered every entry raised against Revision 39.

**Implemented:**

- [x] Lexer and structural parser — records, maps, arrays, annotations, and the one header grammar for every
      document, an optional `!!id` then any number of `!!import`s (arguments validated as URIs, not just
      single-line tokens); a document is a schema exactly when its root is tagged `!schema`
- [x] Base types — boolean, string, numbers (integer, float, hex-float, based-integer), and the absent
      sentinel `_`
- [x] Integer types — `int8`–`int256`, `uint8`–`uint256`, and `integer` with its bounds
- [x] Decimal/float types — `number`, `float32`, `float64`, `rational`, `complex`
- [x] Identifier/network/text types — `uuid`, `uri`, `uri_reference`, `iri`, `iri_reference`, `uri_template`
      (RFC 6570), `ipv4`, `ipv6`, `cidr4`, `cidr6`, `mac`, `eui64`, `hostname`, `host`, `host_port`, `media_type`,
      `media_range`, `email`, `text`, `regex` (RFC 9485 I-Regexp); `text` and
      `regex` are the kernel's, `uuid` uuid.tn's, `media_type` and `media_range` http.tn's and the rest net.tn's, each a
      library a processor is built with (Part 1 §5.5, §5.6; Part 2 §9; SPEC-FEEDBACK.md #29), `hostname` is IDNA2008's,
      in either label form, `media_type` is RFC 6838's, with RFC 9110 parameters, and `media_range` one element of RFC
      9110's `Accept`, with its weight
- [x] JSON Pointer — `json_pointer` (RFC 6901), its reference tokens, in the pointer's own text or, by the type's
      `form`, its URI fragment: jsonpointer.tn, a library of its own (`TsonJsonPointer.LIBRARY`, which the `tson`
      command composes)
- [x] Binary type — `bytes`, with its encoding (`base64`, `base64url`, `base32`, `hex`) chosen by the type: binary.tn,
      a library of its own (`TsonBinary.LIBRARY`), and not the kernel's (SPEC-FEEDBACK.md #31)
- [x] Temporal types — `date`, `time`, `datetime`, `duration`, `period`: temporal.tn, a library a processor is
      composed with (`TsonTemporal.LIBRARY`, which the `tson` command composes)
- [x] Object binding — Java records, hand-written immutable classes, `Map<K, V>`, tuples, plain
      enums, sealed interfaces/unions
- [x] Typed field names — `meta.record.name_type` names the identifier family a record's field names belong to, as
      `meta.enum_type.name_type` does an enum's members, so a record declares `@id`, `$ref` or `first name` as written,
      judged under its own name type in both encodings (Part 2 §5.2)
- [x] References (Part 2 §4.2) — one atom, `!meta.ref { of: T }`, spelled
      `meta.ref<T>` whatever `T` is, admits a name exactly when the named entry's value, past
      its alias hops, is of a type IS-A `T`. Over a constructor (`meta.ref<uuid_type>`) its values are the names of
      the types in the schema's closure built with it: computed at link, never listed or written, and judged by
      membership in both encodings. Over any other type its values are qualified names of values. The kernel types
      `meta.enum_type.name_type` and `meta.record.name_type` by its `meta.identifier_ref`, a refinement of
      `meta.type_ref`, and judges a name type by membership (Part 2 §4.2). A refinement narrows `of` to the source's or
      a type IS-A it, judged at link (Part 2 §5.7)
- [x] A reference is a name (Part 2 §4.2, §5.10) — an application is schema grammar, the construction `meta.apply`
      written in place, and an argument list is no data form ([TSON-DATA] §7.2.5): `t: set<text>` in a data document or
      a schema value's payload is a parse error, the grammar's ordinary one, whether or not the schema closes the
      application. A type's name reads to a `TypeRef` whose `referent()` is the entry's value, and a value's name to a
      `ValueRef` delivered with the value it reaches. In JSON a reference is the string
      of a qualified name, and `"set<text>"` is refused as a string outside its grammar. A quoted token is the
      reference its text spells, each segment a name of the family of what it enters (Part 2 §5.12), so
      `"main.public api.ping"` reaches a field named `public api`; no record's `name_type` or namespace's `key_type`
      admits `.`
- [x] A dependent field's type is a sum written in place (Part 2 §5.2) —
      `{ of: !meta.dependent { on: kind } }` at a record field's type, `kind!` in schema-grammar sugar, which parses at
      a field's or group member's type and nowhere else; a `meta.dependent` declared or at any other slot is refused at
      link. `kind!` is no data form in either encoding
- [x] A record written in place (Part 2 §5.2) — a record body at a field's type, a group member's, an array's
      element, a map's value, a tuple's element or a choice's variant (`at: { x: int32 }`) is the record an
      application of a parametric record closes to in place, read untagged in tree and bind mode in both encodings; one
      over a parameter of its parametric record is `NOT_IMPLEMENTED`
- [x] Dependent fields (Part 2 §5.2) — `v?: kind!` is read per instance
      against the type its sibling's value names, in tree and bind mode (an `Object` component) and in JSON. The
      sibling's rules are checked at the declaration against the flattened record: declared first, typed by a reference
      to types, there to read whenever it is (a field group's member only beside an optional dependent field, which is
      refused where it is read without it), its pin or default no parametric record; the dependent field never voidable,
      carrying no value, restated only as itself. A pinned sibling gives the field a fixed reader, a discriminator a
      member's, and a free sibling is written before its dependent field. A value's qualified name going on through one takes
      the type its sibling names in that value (Part 2 §5.12). The kernel's `record_field.value` is `type!`. A value
      entry's dependent value, of any form, is held as written and
      judged when the schema links against the type its sibling names in the schema's own namespace
- [x] Every `!schema` value declares (Part 2 §4.1) — `geo => !schema { address => { … }
      }` is a schema map nested as an entry, its members declarations that resolve, link and compile as root
      entries do, each named by its path from the root (`geo.address`). A nested map is open: several documents of a closure
      declaring `geo` contribute to one map, the union of their members, and only a member path declared twice
      collides.
      Every name resolves from the root, with no lexical scope, and a qualified name stands at every type position,
      an application's head (`geo.box<text>`) and a reference's `of` (`meta.ref<geo.address>`) included; a value's name
      walks through nested maps (`geo.home.at`). A data tag is a qualified name (`!geo.address { … }`, `"$type":
      "geo.address"` in JSON), and resolved output writes a nested map nested
- [x] A bundled document's root holds only what an author writes (Part 2 §9) — the
      one kernel document, meta.tn, pre-loaded and importing nothing, is its wait cycle's closure plus the map, tuple,
      choice, parametric record and reference vocabulary and the classifying annotations; its root is `void`,
      `boolean`, `text`, `regex`, `doc`, `enum` (`!enum [A B]`) and
      `set<T>`, each completing an incomplete entry, and `schema`, the alias of `meta.schema` every schema map's tag
      names, and all its machinery sits under the open namespace `meta` (`meta.record`, `meta.identifier`,
      `meta.type_ref`, `meta.ref<meta.record>`,
      `@atom.ordering:TOTAL`, `@meta.application`, `@meta.completion`); its one number is the count,
      `meta.count`, and a schema importing it alone has no `integer` and no `bytes`.
      The data-format libraries numeric.tn, binary.tn, temporal.tn, net.tn, uuid.tn, http.tn and jsonpointer.tn each
      import the kernel alone, hold their instances at their root (`integer`, `int32`, `bytes`, `date`, `uuid`,
      `json_pointer`) and their constructors under a map of their own (`numeric.decimal_type`, `binary.bytes_type`,
      `temporal.date_type`, `http.media_type_type`, `jsonpointer.json_pointer_type`), uuid.tn's `uuid_type` at its root.
      docs.tn imports the kernel alone and holds the documentation annotations at its root (`@title`, `@deprecated`,
      `@comment`, `@examples`). A schema imports the libraries whose names it writes and reserves the prefixes
      and root names of its import closure (`meta`, `atom` and `unicode` with the kernel, `numeric` with numeric.tn),
      so `record`, `identifier`, `type_ref` and `kind` stay free; one importing only temporal.tn sees `date` and no
      `int32`.
      Any schema may contribute a member to a nested map, which stays its own
- [x] A constructor is an ordinary record type (Part 2 §4.1) — `uuid_type`'s value is
  a record, so `meta.type_ref` and `meta.ref<meta.record>` hold it and a field typed `uuid_type` holds a declaration
  body as data, in TSON tree and bind mode and in JSON
- [x] Wire-format annotation access — a bound record's own `@name[:value]` annotations, via an
      opt-in carrier component
- [x] Full document binding — TSON text straight to Java objects, dispatching into all of the above,
      and back again (`toTson`) — mainly a debugging tool, not a guaranteed-lossless round trip
      (e.g. the integer family's exact width isn't recoverable schemaless; see [CONFORMANCE.md](CONFORMANCE.md))
- [x] Streaming reads throughout — the lexer reads from an `InputStream`, and both the schemaless
      binder (`TsonObjectReader`) and the schema-validating reader (`TsonTypeReader`) pull events one
      at a time rather than materializing a whole document tree first
- [x] Streaming writes to match — both writers take an `OutputStream`/`Appendable` and emit as they go,
      so a large or open-ended document is never built as a `String` first (`toTson` is that call over
      a buffer)
- [x] Self-describing output — a writer can emit the `!!id`/`!!import` header the readers already
      honour (`describing(…)`/`identifiedBy(…)`, off by default), so a document this library reads it
      can also reproduce, and a response body says what governs it without anything out of band
- [x] Reading a self-describing document with nothing named up front — `tson.treeReader().read(text)`
      resolves the document's own `!!import`s (several read as one namespace), picks the type from its root
      type-ref (`!person`) and validates against it; `tson.validate(text)` is the same read returning only the
      problems
- [x] Consumable as an ordinary dependency — `./gradlew publishToMavenLocal` installs every module as
      `io.ltr8:<module>`, with sources and javadoc, usable on the class path or the module path (see
      the README's [Use it from another project](README.md#use-it-from-another-project))
- [x] Part 2 schema grammar — full schema document parsing into a faithful AST (records, compositions,
      atom refinements, applications and container sugar, field groups, and more), verified end-to-end against
      the spec's own real `meta.tn`/`numeric.tn`/`temporal.tn`/`net.tn`/`uuid.tn`/`http.tn` fixtures
- [x] Part 2 schema resolution — composition (`&`) including a restated field's tightening, names and
      applications, field modifiers/defaults/fixed values, type parameters, array sugar,
      and generalized constructor-application/atom-refinement resolution (`!C value`), every declaration
      made ready in wait order whatever order it is written in, so a constructor, a type or an annotation
      type may be used in the document that declares it; every declaration in `meta.tn`, `numeric.tn`,
      `temporal.tn`, `net.tn`, `uuid.tn`, `http.tn` and `policy.tn` resolves end to end (see
      [BACKLOG.md](BACKLOG.md) for the specific constructs still out of scope)
- [x] Part 2 schema linking and registration — validates a document's own `!!id`/`!!import` header
      directives during resolution, closes each argument-bearing type reference into its declaration or in place
      (a construction, or the record a parametric record's application closes to, with no name), merges every
      `!!import`'s namespace into one per schema
      (Part 2 §2.2.3, §3.3), validates every reference in a schema actually resolves, and
      locks a schema into a registry keyed by its canonical `!!id`
- [x] Value entries (Part 2 §4.1) — an entry whose tag names an ordinary type
      (`create_order => !operation { … }`, `orders => !api { … }` over a namespace type `api => !meta.namespace { … }`)
      is a value of it, no type and in no kind, named by a reference over its type and walked by key and field;
      bound through the one bind context, or held as a tree where no class binds its type, so the schema loads and
      validates
- [x] Incomplete entries (Part 2 §5.5) — `!C ^ { … }` over a constructor of types with a
      required field absent, refined by fields it has not written and completed by `!X { … }`, `!X value` or `X<…>`
      into the plain construction; refused wherever a type is named, imported like any entry, and left out of the
      resolved form. An array, a map or a namespace type refines by its facets' kinds, `!tags ^ { min_items: 2 }` (§5.7)
- [x] Externs (Part 2 §5.13, §7.9) — `order_v1 => !meta.extern { schema: … type: order }`
      names one entry of another schema, whose schema loads with the imports and none of whose names enter the
      namespace; judged through the hop by the foreign entry's identity, and sealed. A value through one is read in
      TSON text, in tree mode, by the foreign schema's own compiled reader: the tag and the annotations in front of it
      in the enclosing scope, every name inside in the foreign schema's, at every position a type's name stands, the
      root and an annotation's value included, and scopes nest; bound in bind mode, each class by its entry's
      identity, and written back by `TsonObjectWriter.describing(linked, root)` under the enclosing scope's names.
      In JSON ([TSON-JSON] §8.6) a foreign value is read in tree mode and bound at every position an extern types:
      the `$type` leading its object or wrapper in the enclosing scope, every other name in the foreign schema's. No
      JSON writer writes a tag, a boundary's included
- [x] Binding by entry identity — a `DataNameBinder` is asked `resolve(namespace, name)`, the namespace the
      canonical identity of the schema declaring the entry, so two schemas' `order` bind two classes through one
      context (`DataNameBinder.byNamespace`); a binder answering by name alone answers every schema alike
- [x] A compiled, schema-validating data reader (Class 2, §1.5) — compiles a linked schema into real
      Java object references between per-type parsers (DOM or object-binding mode) for fast repeated
      reads against real TSON data documents (see the README's [Schema pipeline](README.md#schema-pipeline))
- [x] The full pipeline verified end-to-end, three schemas deep — an ordinary, user-defined schema
      can `!!import` `numeric.tn`, `net.tn`, `uuid.tn` and `http.tn` (each importing the kernel, `meta.tn`) and
      compile cleanly with real, manually-registered Java classes bound against records composed
      from its imported vocabulary, reading real TSON data through the whole chain
- [x] Resource limits (§9.1, §11.5) — nesting depth is bounded (64 by default, `ProcessorConfig.withLimits`,
      `tson validate --max-depth`), and so is a schema's wait depth (64 by default, `--max-wait-depth`); a
      refusal is reported as `LIMIT_EXCEEDED` rather than as a verdict on the document or schema
- [x] The JSON encoding ([spec/tson-part3-json.md](spec/tson-part3-json.md), drafted here) — a stack of its
      own in `tson-json`: lexer, event stream, `JsonValue` tree, schemaless binding, and schema-directed
      tree reads against the same TSON schemas; `tson validate` reads `.json` files with `--schema`/`--type`

**Not yet implemented:**

See [BACKLOG.md](BACKLOG.md) for the actively-tracked engineering backlog, and
[STRUCTURED-OUTPUT.md](STRUCTURED-OUTPUT.md) for the target-use-case plan (LLM structured-output
validation, JSON compatibility).

See [CLAUDE.md](CLAUDE.md) for orientation, [design/](design/) for the per-area design notes, and
[CONFORMANCE.md](CONFORMANCE.md) for edge-case behavior worth knowing about.
