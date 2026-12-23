# Modules and dependency direction

One entry per module: what it holds, what it depends on, and why the boundary is where it is. Current form only;
history lives in git.

**Invariants**

- Java 25. The external runtime dependencies in main code are the `io.ltr8` libraries, each of its own repository and
  none depending on TSON: `ltr8-iregex`, `ltr8-unicode-identifier`, `ltr8-unicode-units`, `ltr8-internet`,
  `ltr8-http`, `ltr8-uuid`, `ltr8-datetime`, `ltr8-bytes`, `ltr8-number` and `ltr8-jsonpointer`.
- `tson-compiler` depends on `tson-schema`, not the reverse; `schema.meta` names no `tson-compiler` type.
- `tson-schema` holds the kernel's library and knows no other: it names no `ltr8-tson-*` module and no standard list.
- `ltr8-bind` is a leaf, `tson-tree` depends only on `ltr8-jsonpointer`, and `tson-base` only on `ltr8-bind`,
  `ltr8-internet`, `ltr8-unicode-identifier` and `ltr8-unicode-units`; `tson-json` has no dependency on
  `tson-compiler`, and `tson-encoding` names no type of either stack.
- Both stacks take which class a schema entry binds to from `tson-encoding`'s `BindingTable`; neither asks the bind
  context for an entry itself, so a read's answer and a compiled schema's `binding(...)` cannot differ.
- `Tson`/`Json` prefix only what a consumer names; unexported packages hold bare names.
- No `opens` directives; an unexported package is genuinely unreachable.
- A resolver never names a facade (`TsonObjectWriter`) — only the engine beneath it.

Related: `design/tson-base.md` (the shared vocabulary, package by package), `design/json-encoding.md` (the `tson-json`
stack and why it is separate).

Package group is `io.ltr8` (reverse-DNS identifies who *publishes* the artifact — this is one
implementation of the spec published under the `ltr8.io` banner, not *the* tson.io-blessed one). Every
module has a real `module-info.java`; module names mirror each module's root exported package.

- **`tson-base`** — how a problem is stated (`Diagnostic`, the receivers, `SourcePosition`, `SchemaReference`, the
  processor's exceptions), what a processor admits and spends (`policy`), where a schema comes from (`source`), what
  a deployment binds with (`bind`), what a rule says when broken (`diagnostics`), byte I/O (`io`), plus
  `ProcessorConfig`. A pure leaf but for
  `ltr8-bind`, `ltr8-internet`, `ltr8-unicode-identifier` and `ltr8-unicode-units`.
  `design/tson-base.md` has each package and its rationale.
- **`ltr8-bind`** — the generic `DataValue`↔Java-object binding engine (`DataBindContext`, `DataClass`
  descriptors, `DataNameBinder`, bridges), and in `io.ltr8.bind.annotation` what it reads off a class under
  analysis: `@Typename`/`@Field`/`@Record`, the binding annotations, plus `Annotations`/`Annotation`, the
  wire-annotation carrier a bound class declares a component of. Depends on nothing. A context may name a **binding profile**
  (`DataBindContext.Builder.profile`), selecting among a class's `@Profile` constructors so one class binds
  several shapes — one context per schema version, descriptors still cached per context. The name is opaque
  here: matched by equality, with nothing in the module knowing what it stands for, which is what keeps
  selection out of the schema layer. A `DataNameBinder` is asked a name within a **namespace**, opaque on the same
  terms: the engine passes the declaring schema's identity, and `ltr8-bind` only routes by equality
  (`byNamespace`). **A cyclic type graph resolves** — a record reaching itself, directly or
  through others: `getDescriptor` hands a re-entrant call a deferred supplier and each holder keeps it in a
  final `Memoized`, so laziness is confined to the cyclic edge and every other component still resolves
  eagerly. The AST is the case that needs it (`DataValue` → `CoreValue` → `RecordValue` →
  `DataValue`), which is what lets a value carrying a parsed AST be written at all. **A generic record is described at its
  arguments**: a component's declared type has the class's type parameters replaced by the arguments it is
  described at (`TypeArguments`, `RecordBinder.resolveRecord(context, class, parameterizedType)`), so
  `Namespace<RecordField>` binds `entries` as a map of `RecordField`; a type variable left in place has no
  descriptor, so a raw generic record is still not describable.
  **It also describes an interface**, as a `DataProtocol` of `DataExchange`s whose requests, responses and errors are
  its descriptors, so a call arriving as data is dispatched to a method; it knows no schema and carries no transport.
- **`tson-schema`** — the resolved-schema *value* model — pure records/sealed interfaces/enums, §8's `Top` and its
  bodies; `Top` is sealed all the way down, a schema's value entry arriving as a `ValueEntry`
  whose value binds to the consumer's classes or is held as a tree.
  One package per namespace its entries are declared in, so a
  kernel name binds by its path (`unicode.text_type` to `schema.unicode.TextType`): `schema.meta` (`Top`, the
  constructor bodies, `TypeRef`, `Namespace`, the resolver's own model), `schema.unicode` (the atom families), and
  `schema.atom` (what every family
  shares: the contract a library states, `AtomType`, `AtomFamily`, `AtomLibrary` and `AtomVocabulary`, held below the
  parsers so a registry can carry a vocabulary; what a parser is written with, `AtomTypeParser`, `LengthRefusal` and
  `TextRefusal`, so a library's parsers need no module but this one; the number token, `DataNumbers` (§7.6's grammar)
  and `NumberNarrowing`, held below `ltr8-tson-numeric` for the reason its entry gives; and the facet-comparison
  mechanics, `AtomNarrowing` and `AtomCoherence`). **And the kernel's library, shaped like every other**: `TsonKernel`
  (`LIBRARY`), meta.tn's parsers in the unexported `schema.atom.parser`, and in `schema.atom` `AtomParsers` (a
  resolved body to its parser), `AtomRefusal`, `IdentifierGrammar` (§7.7's name grammar, built from the kernel's
  `meta.identifier`) and `ReferenceGrammar`. The vocabulary is the type system's and not an encoding's, because
  [TSON-JSON] §5.1 hands a JSON string's content to the atom's own parser exactly as a TSON quoted token's text would
  be; **what stays out is everything that depends on *how* a token was written**: `AtomType` takes a `String`, and §4
  base type resolution and `Token` stay in `tson-compiler` with `TokenValue`, JSON having no token forms. **The host
  value types are not here**: `Rational` and `Complex` are `ltr8-number`'s and the `CidrNetwork` pair `ltr8-internet`'s,
  because *what do I get back from `!rational`?* is a question about the type system rather than about §8's model, and
  they depend on nothing. It requires `ltr8-number` transitively for the number token's grammar, `DataNumbers.GRAMMAR`
  being a `NumberGrammar`, and names neither value. Plus the schema registry
  (`TsonSchemaRegistry`/`TsonSchema`/`TsonSchemaLoader`), `TsonBundledSchemas`, `KernelNames` (the kernel's
  machinery is named by its path under one of three maps, `meta.record`, `unicode.text_type`; its root holds the eight
  names an author writes), and `SchemaPaths`, which keeps a nested schema map's value in step with its members' path
  entries wherever a schema record is built, the writer and the test side included. **`schema.resolved` is exported to
  `tson-compiler` alone**: `TsonResolvedSchema`, one document as the resolver produced it, and the facts its reads
  hand the linker (`ValueByName`, `HeldValue`, `SlotType`). It is the linker's input and nothing else's; every phase
  after link reads `TsonSchema`, which holds its own fields, so no consumer or other module's main code can
  hold the resolver's output. The linker's public `link` overloads take one, an accepted `-Xlint:exports` warning.
  **The linker is not here** — it is an
  engine, not a value model, so `TsonSchemaLinker`/`ChoiceDisjointness` live in `tson-compiler` with the rest of the
  pipeline; what stays is storage and the identity algorithm lookups compare by. Depends on `ltr8-bind`, whose
  client it is: its model classes are bind targets, each bound to its schema version. Also on `tson-base`
  (`requires transitive`) and `ltr8-iregex` — the last so that `unicode.text_type`'s member-against-pattern coherence
  sits on the family with the length checks it shares a rule with, rather than being split across modules by which
  engine each half needs. The engine is an internal library like any other; the boundary worth keeping is the one that stops
  a value model depending on the *pipeline*, and `ltr8-iregex` depends on nothing. **`tson-compiler` depends on
  `tson-schema`, not the reverse** — the opposite of what the names suggest, deliberately so the compiler's resolver
  can hold and consult
  `schema.meta` types directly. `schema.meta` names no `tson-compiler` type; where it needs one structurally it declares a
  local stand-in (`schema.meta.Token` mirrors `ast.TokenValue`/`TokenForm`; `tson-base`'s `SourcePosition` is an interface
  `tson-compiler`'s `Position` implements), converted at the one spot that needs it.
- **`tson-atom`** — `io.ltr8.tson.atom`: the standard list, `StandardLibraries` (the eight documents a processor
  links by default, the kernel first, each with the atoms it declares) and `StandardAtoms`, the vocabulary they make.
  **A list, not a vocabulary**: each library's atoms are its own module's and the kernel's `tson-schema`'s, so what is
  here is which of them make the default. Depends on `tson-schema`, `tson-base`, `ltr8-tson-numeric`,
  `ltr8-tson-binary`, `ltr8-tson-internet`, `ltr8-tson-uuid` and `ltr8-tson-http` (transitively:
  `StandardLibraries.NUMERIC`, `BINARY`, `NET`, `UUID` and `HTTP` are their libraries), and on `ltr8-tson-docs` not
  transitively: `StandardLibraries.DOCS` is a `TsonLibrary`, and the library binds no class a caller would name.
- **`ltr8-tson-temporal`** — `io.ltr8.tson.temporal`: temporal.tn's library whole, `TsonTemporal` (`ID`, `SHA256`,
  `LIBRARY`) and the parsers, package-private, reached through the library's atoms; and `temporal.schema`, the five
  constraint records. **The records are a package of their own**: they are the library's data, bound from a schema
  document and walked by a caller, and the split keeps the parsers unexported without a public class between them.
  **One module per bundled schema's library**: what temporal.tn states — its text, its records, its parsers — changes
  together and needs nothing of the other libraries'. Depends on `tson-schema` (`requires transitive`: the
  library is a `TsonLibrary` and the records are `meta.Atom` bodies), `ltr8-bind`, `ltr8-datetime` and
  `ltr8-unicode-units`, and on nothing of `tson-atom`, which depends on it: what a parser is written with is
  `schema.atom`'s. Its text is temporal.tn, a resource at the module's root, outside every package, because
  `TsonLibrary` reads it from `tson-schema` through the anchor class and a package resource would need an `opens`. So
  `TsonBundledSchemas` holds two documents, and its `fetch` serves none of the documents whose library is a module of
  its own.
  **No standard library, and only `tson-cli` in main code depends on it.** A processor has the built-in names of
  the libraries it is composed with and no others, a schemaless document's included, so whether `!date` reads is
  the processor's composition and not the engine's: `Tson.of` reads it as an unknown type, `Tson.builder()` with
  `TsonTemporal.LIBRARY` reads a date. core.tn does not import temporal.tn, so composing the library is what makes
  its import loadable, and a schema naming `date` imports it beside core.tn. A test naming no libraries of its own
  composes `testShared`'s `BundledLibraries`, the standard libraries and this one; the conformance runners hold the
  kernel alone.
- **`ltr8-tson-numeric`** — `io.ltr8.tson.numeric`: numeric.tn's library whole, `TsonNumeric` (`ID`, `SHA256`,
  `LIBRARY`) and the parsers, package-private; and `numeric.schema`, the six constraint records, on temporal's terms.
  **The number token is the engine's, not the library's**: §7.6's grammar (`DataNumbers`) and the narrowing of an
  exact value to a host class (`NumberNarrowing`) are `tson-schema`'s, in `schema.atom`, because both engines read an
  unannotated number through them with no numeric library composed — `Tson.builder().build()`, the kernel alone,
  binds `42` to a `long` — and this library's parsers read through the same two; above either, one side would lose
  them or a cycle would form. Depends on `tson-schema`, `ltr8-number` (`requires transitive`: `rational` and `complex`
  read to its values, and `RationalType`'s bounds are `Rational`s), `ltr8-bind` and `ltr8-unicode-units`, and on
  nothing of `tson-atom`. Its text is numeric.tn, a resource as temporal's is. **A standard library still**,
  on internet's terms: core.tn imports numeric.tn, so `StandardLibraries.NUMERIC` is `TsonNumeric.LIBRARY` and
  `tson-atom` requires the module transitively.
- **`ltr8-tson-internet`** — `io.ltr8.tson.internet`: net.tn's library whole, `TsonInternet` (`ID`, `SHA256`,
  `LIBRARY`) and the parsers, package-private; and `internet.schema`, the ten constraint records, on temporal's
  terms. **What only the family uses is the family's**: the CIDR `within`/`excluding` emptiness rule
  (`NetworkCoherence`) lives here, so `tson-schema` names no `ltr8-internet` type. `HostDiagnostics` and
  `IriDiagnostics` stay in `tson-base`, because the kernel's `SchemaReference` words its refusals with them. Depends on
  `tson-schema`, `ltr8-internet` (`requires transitive`: its values are host types the library binds, and the records'
  network facets are the `CidrNetwork` pair), `ltr8-bind`, `ltr8-iregex` and `ltr8-unicode-units`, and on nothing of
  `tson-atom`. Its text is net.tn, a resource as temporal's is. **A standard library still**: core.tn imports
  net.tn, so `StandardLibraries.NET` is `TsonInternet.LIBRARY` and `tson-atom` requires the module transitively, and
  `Tson.standard()` serves both documents.
- **`ltr8-tson-uuid`** and **`ltr8-tson-http`** — `io.ltr8.tson.uuid` and `io.ltr8.tson.http`: uuid.tn's and
  http.tn's libraries, `TsonUuid` and `TsonHttp`, each one family, its parser package-private and its record in
  `uuid.schema` or `http.schema`, on temporal's terms. **One document and one module per `ltr8` library a family reads
  through**: a family's text, record and parser change with the library beneath it, so `uuid` is `ltr8-uuid`'s and
  `media_type` `ltr8-http`'s, and neither is net.tn's, which needs neither library. The media type's refusal words
  (`MediaTypeDiagnostics`) are `ltr8-tson-http`'s. `ltr8-tson-uuid` requires `ltr8-uuid` not transitively, the value
  being the JDK's; `ltr8-tson-http` requires `ltr8-http` transitively, for the host type. Neither depends on
  `tson-atom` or the other. **Standard libraries**, on internet's terms: core.tn imports both, so
  `StandardLibraries.UUID` and `HTTP` are their libraries, listed before `CORE`, and `tson-atom` requires both modules
  transitively.
- **`ltr8-tson-docs`** — `io.ltr8.tson.docs`: docs.tn's library, `TsonDocs`, the document alone. **The
  documentation annotations are a library of their own**: `deprecated`, `title`, `comment` and `examples` change
  nothing a type admits and need nothing but the kernel, and a schema importing a data-format library alone may
  declare their names for itself. No atom, no record, no `.schema` package: an annotation is a type read as any type
  is. Depends on `tson-schema` alone, and on nothing of `tson-atom`. **A standard library**: core.tn imports docs.tn,
  so `StandardLibraries.DOCS` is its library, listed before `CORE`, and `Tson.standard()` serves it.
- **`ltr8-tson-binary`** — `io.ltr8.tson.binary`: binary.tn's library, `TsonBinary`, the `bytes` family, its
  parser package-private and its record `BytesType` in `binary.schema`, on temporal's terms. **The kernel reads
  nothing through the family**: no kernel declaration names `bytes` or a `binary.*` entry, so neither the kernel's
  bootstrap nor any engine module needs the library, and a processor composed over the kernel alone has no `!bytes`
  and binds no octets. A `byte[]` component still renders in a diagnostic as hex in `tson-compiler` and `tson-json`;
  that is a value being printed, not read. Depends on `tson-schema`, `ltr8-bind`, `ltr8-bytes` and
  `ltr8-unicode-units`, and on nothing of `tson-atom`. **A standard library**, on internet's terms: core.tn imports
  binary.tn, so `StandardLibraries.BINARY` is its library, listed after `NUMERIC`, and `tson-atom` requires the module
  transitively.
- **`ltr8-tson-policy`** — `io.ltr8.tson.policy`: policy.tn's library and, in `policy.schema`, the records a
  policy document binds to. **The library binds its classes**, `policy.restriction_level` to `ltr8-unicode-identifier`'s
  `RestrictionLevel` by a name it states: the levels are Unicode's, and a second enum restating them would drift. So
  every name policy.tn declares at a path is fixed (`design/front-door-and-config.md`), `policy.limit` among them,
  which binds no class and reads to its `int64`. **Two models of one policy, on purpose**: `tson-base`'s `policy` is
  what a processor applies (`UnicodeScript` sets, `int` limits), and these records are what a document states (a
  script by its UAX #24 alias, a limit as any `int64`), so a report states a policy its reader could not apply. The
  records are the document's and not a CLI's, so any processor stating its policy states it in one shape. **No
  standard library, and only `tson-cli` in main code depends on it**, on temporal's terms: `Tson.of` does not serve
  policy.tn, so a document or schema importing it there names a schema that cannot be obtained.
- **`tson-encoding`** — `io.ltr8.tson.encoding`: `TsonTypeBinding`, the answer to which host class an entry of a
  linked schema binds to, which a compiled schema of either encoding gives (`binding(name)`, `binding(key)`); and
  `io.ltr8.tson.encoding.plan`, exported only to `tson-compiler` and `tson-json`, holding the one implementation
  their compiles share (`BindingTable`), loaded once when a schema compiles for bind mode, strict for a read and
  lenient for the resolution core. No public front: a view loaded beside the compile could disagree with the one the
  readers were built from, so the answers live on the compiled schemas. A qualified export is how two modules share
  an implementation no consumer sees; an unexported package would be unreachable from both. `requires transitive`
  `tson-schema` and `ltr8-bind`, and is required by `tson-compiler` and `tson-json`, which already required both. It
  requires `tson-tree`, not transitively, for one fact: a value entry no class binds is held as a tree, which both
  bind compiles refuse through `plan.UnboundValues`.
  **Its own module because neither stack can hold it for the other**: `tson-json` does not depend on
  `tson-compiler`, so the join in either stack is that stack's alone, which is how the two encodings came to bind
  the same schema differently. It cannot go lower: it names `ltr8-bind`'s descriptors, which `tson-schema` must not.
  Not `tson-atom` either, which is the standard list and would become a miscellany. **Which entry a name is asked
  as stays in `tson-schema`** (`TsonSchema.bindingCandidates`, `entryKey`), being a fact of the linked schema
  that a writer or a tree read needs without binding anything.
- **`tson-tree`** — **only** `io.ltr8.tson.tree` (the data-document *value* model — `TsonValue` and its
  pure immutable node types, structure-preserving and query-ergonomic, the read output of tree mode). It
  depends on `ltr8-jsonpointer` alone, transitively, which reads `TsonValue.at`'s pointer and whose syntax
  exception `at` lets through; not even on `ltr8-bind` — the nodes aren't bind targets, they're assembled by
  hand-written readers. The data-tree counterpart to `tson-schema`'s `schema.meta`: same
  "pure value model in its own module, engine depends on it not the reverse" shape, so JPMS keeps the tree
  from ever coupling to compiler internals. `tson-compiler` depends on it; it names no `tson-compiler` type.
- **`ltr8-iregex`** — not a module of this build: the library `io.ltr8:ltr8-iregex` (JPMS module and package
  `io.ltr8.iregex`), a native RFC 9485 I-Regexp engine developed in its own repository and taken from Maven Central
  at a released version. It depends on nothing. TSON pins its `regex`
  atom to I-Regexp (`unicode.regex_type`'s fixed `spec = rfc9485`), so the library owns I-Regexp semantics rather
  than `java.util.regex` (a laxer superset). `tson-schema`, `ltr8-tson-internet` and `tson-compiler`
  require it. A defect in
  matching or in a refusal is fixed there and arrives here as a version.
- **`ltr8-internet`** — not a module of this build: the library `io.ltr8:ltr8-internet`, of its own
  repository. **Only** `io.ltr8.internet`: native recognizers for network text formats, each to its RFC.
  `Iri.parse` reads an RFC 3986 URI-reference or RFC 3987 IRI-reference into its components as written (or throws
  `IriSyntaxException`), never resolving, normalising or percent-decoding. A library with no `Tson` prefix, as
  `io.ltr8.bind` has none: it knows nothing of TSON and is usable on its own. Beside `Iri`: `InternetAddress` (RFC
  3986's IPv4 and RFC 4291's IPv6 text forms, to the JDK's `Inet4Address`/`Inet6Address` and back, which `Iri`'s IP
  literals read through), the `CidrNetwork` pair (RFC 4632 / RFC 4291 §2.3 prefixes, with containment and the
  host-bits rule), `MacAddress` (RFC 9542's EUI-48 and EUI-64), `HostName` (a domain name in either label form,
  IDNA2008, over `Idna`), `Mailbox` (RFC 5322's `addr-spec` as `dot-atom-text`), the configurable parsers that take
  what narrows a format (`InternetAddressParser`, `CidrNetworkParser`, `HostNameParser`, `IriReferenceParser`),
  `Idna` (RFC 5892's derived
  property, computed by the RFC's rules and checked against IANA's last table; RFC 5893's Bidi rule; RFC 3492's
  Punycode) and `Host` (a `HostName` or a `Host.Address`). Each exists
  because the JDK's answer is another grammar: `java.net.URI` implements RFC 2396 and cannot hold a host beyond
  US-ASCII, `InetAddress` admits leading zeros, short forms and bare integers, and `java.net.IDN` is IDNA2003. Its one
  dependency is `ltr8-unicode-identifier`, read through its public API alone: NFC, the runtime's Unicode version, and the
  properties the IDNA derivation reads that the JDK lacks (Joining_Type, the viramas, Default_Ignorable_Code_Point,
  White_Space, `NFKC_Casefold`). IDNA is a protocol over those properties, not a Unicode standard, so it sits with its
  one consumer, and no public signature here names an `ltr8-unicode-identifier` type, so the dependency is `implementation`.
  `tson-base` requires it transitively (`SchemaReference`), and so does `ltr8-tson-internet`, whose records'
  coherence checks judge facet entries with it and whose parsers wrap each format in an `AtomTypeParser` that maps
  its facets onto the library's options and adds the rest, a text's lengths and pattern.
- **`ltr8-http`** — not a module of this build: the library `io.ltr8:ltr8-http`, of its own
  repository. **Only** `io.ltr8.http`: the values an HTTP field carries, of which it holds one, `MediaType` (RFC
  6838, RFC 9110 parameters), equal by type, subtype and parameter map, and `MediaTypeParser`, which admits only the
  types and RFC 6839 suffixes given and, where told, no parameters. `ltr8-tson-http`'s `MediaTypeType` judges a
  facet entry with its `MediaType.isRestrictedName`, the rule `build()` refuses by, and its parser maps the facets onto
  the parser's options. It depends on nothing. It is a module of its own so that `ltr8-internet` holds only the names
  and addresses of an internet endpoint when it leaves this build; `ltr8-tson-http` requires it transitively, for
  the host type.
- **`ltr8-uuid`** — not a module of this build: the library `io.ltr8:ltr8-uuid`, of its own repository. **Only**
  `io.ltr8.uuid`: RFC 9562's UUIDs. The value is `java.util.UUID`; the library is strict parsing (`Uuids.parse`, the RFC's
  one text form, and `UuidParser`, which admits only the variants and versions given) and functions over that value
  (variant, version, timestamp, octets, octet order), never generation. It depends on nothing. It exists because
  `UUID.fromString` is another grammar (it takes `1-2-3-4-5`), so uuid.tn's `uuid` family judges the text and its
  `version` facet through a `UuidParser`. `ltr8-tson-uuid` requires it, not transitively: the family's value is the
  JDK's, so no public signature names the library.
- **`ltr8-datetime`** — not a module of this build: the library `io.ltr8:ltr8-datetime`, of its own
  repository. **Only** `io.ltr8.datetime`: RFC 3339's `full-date`, `full-time` and `date-time`, and its
  Appendix A `duration` cut as XML Schema cuts it, `dayTimeDuration` and `yearMonthDuration`, which is the line
  `temporal.tn` draws between `duration` and `period`. The values are the JDK's, `LocalDate`, `OffsetTime`,
  `OffsetDateTime`, `Duration` and `Period`; the library is the grammar and the judge, never `java.time`'s parsers,
  which take ISO 8601's wider forms and refuse in their own words: a scanner of its own over a `CharSequence` builds
  the value from fields it has already judged, so a refusal is a reason code and an index any port can give. The
  constraints are its parsers' options (`DateParser`, `TimeParser`, `DateTimeParser`, `DurationParser`,
  `PeriodParser`: the bounds, `fractionDigits`, and a span's `multipleOf`), because each format's order is its own — a
  time's is its time of day in UTC, wrapping at midnight, a period's its months — and an engine that rebuilt it would
  rebuild it differently; `build()` refuses what `tson-schema`'s coherence refuses. What the JDK's types cannot hold (a
  leap second, a fraction finer than a nanosecond) is refused under a reason of its own, never approximated; an offset
  beyond `ZoneOffset`'s ±18:00, which RFC 3339 admits to ±23:59, is read to the same instant at UTC, so the host's
  type never decides a verdict. It depends on nothing. `ltr8-tson-temporal` requires it, not transitively, on
  `ltr8-uuid`'s terms.
- **`ltr8-bytes`** — not a module of this build: the library `io.ltr8:ltr8-bytes`, of its own
  repository. **Only** `io.ltr8.bytes`: RFC 4648's base64, base64url, base32 and base16, read from a
  `CharSequence` or ASCII octets to a `byte[]`, the caller's included, and written back (`BytesEncoding`), and
  `BytesParser`, which takes `length`, `minLength` and `maxLength` over octets, its `build()` refusing what
  `tson-schema`'s coherence refuses. Every host library decides padding, case, whitespace and trailing bits
  differently, and `java.util.Base64` takes text without its padding, so the decision is its own: the length is judged
  before `java.util.Base64`, which decodes a long base64 text many times faster than a scan, sees it, and a refusal is
  a scanner's reason code and index any port can give.
  The octet count is known from the text's length and padding, so a length facet is judged before an octet is
  decoded. It depends on nothing. `ltr8-tson-binary` requires it, not transitively, on `ltr8-uuid`'s terms, and words
  its refusals in the refusal function it hands the library, from the reason and the index; a text the JDK's decoder
  refuses has no index, and is worded as the library words it.
- **`ltr8-number`** — not a module of this build: the library `io.ltr8:ltr8-number`, of its own
  repository. **Only** `io.ltr8.number`: a number's text read in full against a grammar of five switches
  (`NumberGrammar`, hand-written in `NumberScanner`, one method per ABNF rule), decomposed into its components as
  written (`NumberForm`, `RationalForm`, `ComplexForm`), read to an exact `BigInteger` or `BigDecimal`
  (`NumberForms`), or read straight to a `long`, `double`,
  `BigInteger` or `BigDecimal` (`NumberParser`); and the values `Rational` and `Complex`. **Only a
  published standard gets a named grammar**: all switches off is RFC 8259 §6's `number`, the library's `JSON`. All
  on is TSON's §7.6, which the library does not name; `tson-schema` builds it once (`DataNumbers.GRAMMAR`) and every
  TSON reader reads through that instance, so the library names no section and no TSON concept: what a match means —
  that an unmatched unquoted token is a string, which forms a numeric atom admits — stays with `tson-compiler` and
  `ltr8-tson-numeric`. It depends on nothing. `tson-schema` and `ltr8-tson-numeric` require it transitively, a public
  signature of each naming its types; `tson-base` names none of them and does not.
- **`ltr8-jsonpointer`** — not a module of this build: the library `io.ltr8:ltr8-jsonpointer`, of its own
  repository. **Only** `io.ltr8.jsonpointer`: RFC 6901's JSON Pointer as text and tokens, `JsonPointer`,
  read and written in the pointer's own form and as a URI fragment, with §4's array-index rule over a token. It
  evaluates nothing and holds no document, so it names no tree of any encoding, `tson-tree` and `tson-json`'s
  included; a caller evaluating a pointer folds its tokens over its own tree. It depends on nothing. `tson-tree` requires it
  transitively for `TsonValue.at`.
- **`ltr8-unicode-units`** — not a module of this build: the library `io.ltr8:ltr8-unicode-units`, of its own
  repository. **Only** `io.ltr8.unicode.units`, a class per unit counted: `CodePoints`, `Utf8` and `Utf16`, a text's
  length in each, bounds judged without reading what the length in units settles; `Quote`, the one rule by which an
  `ltr8` library quotes text it refused; and in `Utf8` also RFC 3629's UTF-8 judged and decoded, refusing what is not
  UTF-8 with a `Utf8SyntaxException` rather than substituting U+FFFD, as [TSON-DATA] §7.1 requires of a document. It is
  the bottom of the `ltr8` libraries and depends on nothing, not even `ltr8-unicode-identifier`: what every library
  needs of a text before it reads a format in it sits below all of them, so that each can take it and
  `ltr8-unicode-identifier` may itself depend on it. A text-level judgement is here, a Unicode property or algorithm
  there. `tson-base` reads a fetched schema document and a percent-encoded identity through `Utf8`, `tson-schema`'s
  parsers quote a refusal's text through `Quote` and count a length through `CodePoints`, as its coherence counts a
  member's; each requires it, not transitively, no public signature naming its types.
- **`ltr8-unicode-identifier`** — not a module of this build: the library `io.ltr8:ltr8-unicode-identifier` (JPMS
  module and package `io.ltr8.unicode.identifier`), developed in its own repository and taken from Maven Central at
  a released version. It depends on nothing. It holds Unicode's identifier mechanisms, each to its standard:
  `Unicode` (UAX #31's properties, NFC, `NFKC_Casefold`, and UTS #39's identifier status, skeletons and
  Script_Extensions, by the JDK's Unicode version or a forced `UnicodeVersion`), `Normalization`,
  `IdentifierProfile`, `ConfusableScope` and `RestrictionLevel`. The boundary is **mechanism versus choice**: what
  the Unicode standards define lives there, and what a format chooses — its own profile, the policy it applies and
  the words of a refusal — stays with the format (`tson-schema`'s `IdentifierGrammar`, `tson-base`'s `TokenPolicy` and
  `IdentifierPolicy`). `tson-base` takes it as `api` and requires it transitively, so the engines above read
  `Unicode`, `Normalization` and `IdentifierProfile` without naming a second module, and a consumer naming a level
  names `RestrictionLevel`, since the levels are Unicode's: its types are in TSON's public signatures, and a consumer
  of TSON meets the library's version. A defect in a table or an algorithm is fixed there and arrives here as a
  version.
- **`tson-compiler`** — the engine: lexer, both grammars, base type resolution, the token-side atom glue
  (`atom`: `RawTokenParser`, `ValueParser` — the vocabulary itself is `tson-schema`'s and each library's),
  schema resolution, Class 2 compilation, the compiled reader stack, the schema-aware read facades
  (`TsonTreeReader`/`TsonObjectReader`) over their schemaless `reader`-package engines
  (`SchemalessTreeReader`/`DataClassObjectReader`), the `TsonTreeWriter`/`TsonObjectWriter` writers over
  their own `writer`-package engines (`TreeValueWriter`/`DataClassObjectWriter`), and
  config/wiring. Everything here is tightly coupled to the shared lexer/token-stream machinery, so it's
  one module. Root package `io.ltr8.tson.compiler`; exports the packages with real cross-module callers
  and keeps `reader`/`atom`/`base`/`lexer` internal.
- **`tson`** — the front door, and **one class**: `Tson`, over `tson-compiler`, the way Retrofit sits on
  OkHttp. Declares `tson-compiler`/`tson-schema`/`tson-encoding`/`ltr8-bind`/`tson-tree` as `api` so a caller sees
  the real classes underneath. **`ProcessorConfig` is not here** — a configuration is a value stating what a deployment
  chose, so it sits in `tson-base` with the values it holds and is shared by every encoding; what cannot
  follow it is construction, which names the compiler's own registry. Hence `Tson.of(config)`, and
  `Tson.standard()` for the unconfigured case.
- **`tson-json`** — the JSON encoding ([TSON-JSON]): its own lexer, structural layer, tree (aligned with JEP 540's
  value model and nothing else of it), readers, writers and schema-directed reader stack, with no dependency on
  `tson-compiler`. Parity with the TSON stack is guarded by `CrossEncodingParityTest`, and which class an entry binds
  to is shared code (`tson-encoding`). `design/json-encoding.md` has the design.
- **`tson-cli`** — the `tson` command-line application. Depends on nothing depending on it (exports
  nothing), and is the one module whose main code depends on `ltr8-tson-temporal` and `ltr8-tson-policy`, composing
  both into every command's processor; its reports state their policy in `ltr8-tson-policy`'s records.

**JPMS enforcement is real, not just convention.** An unexported package is genuinely unreachable from
other modules (verified by scratch-importing across a boundary and watching it fail). Main code only: tests compile
and run on the class path, so a test reaches an unexported or qualified-exported package (`tson`'s tests drive
`tson-compiler`'s resolver and hand the linker a resolved schema). Internal dispatch
types kept in unexported packages but referenced by a public method signature produce an accepted
`-Xlint:exports` warning (e.g. `ValueReaderFactoryResolver`); this is deliberate, not a defect. No `opens`
directives — binding only ever touches public constructors/methods.

