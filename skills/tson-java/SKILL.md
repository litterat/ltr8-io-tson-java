---
name: tson-java
description: Read, validate, write and bind TSON (`.tn`) documents with the `io.ltr8:tson` Java library, and run its
  `tson` command line. Use this skill whenever Java code imports `io.ltr8.tson`, `io.ltr8.tson.compiler`,
  `io.ltr8.tson.tree`, `io.ltr8.tson.base`, `io.ltr8.tson.json`, `io.ltr8.bind`, `io.ltr8.internet`, `io.ltr8.http`,
  `io.ltr8.datetime`, `io.ltr8.bytes`, `io.ltr8.number`, `io.ltr8.jsonpointer`, `io.ltr8.iregex` or
  `io.ltr8.unicode.identifier`; whenever names
  like `Tson`, `Json`,
  `ProcessorConfig`, `TsonTreeReader`, `TsonObjectReader`, `TsonValue`, `Diagnostic`, `ReadException`, `SchemaSource`,
  `TsonCompiledSchema` or `TsonBundledSchemas` appear; whenever work happens inside the `ltr8-io-tson-java` repository;
  and whenever someone wants to check, compile or hash `.tn` files (or validate `.json` against a TSON schema) from a
  shell, a script, a Gradle task or a CI job — `tson validate`, a pre-commit hook, a lint step — whatever language the
  surrounding project is written in. For authoring TSON *data* documents use the tson-data skill; for *schema* documents
  use tson-schema. This skill is the Java implementation and its CLI, not the notation.
---

# `io.ltr8:tson` — the Java implementation

The **reference implementation** of TSON (Typed Schema Object Notation) — the first implementation of
the spec, and the one the TypeScript port and the shared conformance suite are checked against. **Java
25, two external runtime dependencies** (`io.ltr8:ltr8-iregex` and `io.ltr8:ltr8-unicode-identifier`; JUnit for tests
only). It implements both spec parts — Class 1
(the text data format) and Class 2 (the schema layer) — passes the shared conformance suite, and carries a
JSON encoding of the same data model ([TSON-JSON], Part 3, drafted in the repository).

The JPMS modules, all published together as `io.ltr8:<module>`:

| Module           | Java module name          | What it is                                                     |
| ---------------- | ------------------------- | -------------------------------------------------------------- |
| `tson`           | `io.ltr8.tson`            | the front door: `Tson`                                          |
| `tson-compiler`  | `io.ltr8.tson.compiler`   | the engine: lexer, both grammars, readers, writers, registries  |
| `tson-base`      | `io.ltr8.tson.base`       | what every encoding shares: `Diagnostic`, `ProcessorConfig`, the policies, schema sources |
| `ltr8-tson-numeric` | `io.ltr8.tson.numeric` | numeric.tn's library, `TsonNumeric`: the document and its numeric atoms' parsers; its constraint records (`IntegerType`, `IntegerSize`, `DecimalType`, `FloatType`, `RationalType`, `ComplexType`) in `io.ltr8.tson.numeric.schema` |
| `ltr8-tson-binary` | `io.ltr8.tson.binary` | binary.tn's library, `TsonBinary`: the document and the `bytes` parser; its constraint record `BytesType` in `io.ltr8.tson.binary.schema` |
| `ltr8-tson-temporal` | `io.ltr8.tson.temporal` | temporal.tn's library, `TsonTemporal`: the document and its five atoms' parsers; its constraint records (`DateType`, `DurationType`, …) in `io.ltr8.tson.temporal.schema` |
| `ltr8-tson-internet` | `io.ltr8.tson.internet` | net.tn's library, `TsonInternet`: the document and its network atoms' parsers; its constraint records (`UriType`, `IriType`, `EmailType`, `Cidr4Type`, …) in `io.ltr8.tson.internet.schema` |
| `ltr8-tson-uuid` | `io.ltr8.tson.uuid` | uuid.tn's library, `TsonUuid`: the document and the `uuid` parser; its constraint record `UuidType` in `io.ltr8.tson.uuid.schema` |
| `ltr8-tson-http` | `io.ltr8.tson.http` | http.tn's library, `TsonHttp`: the document and the `media_type` and `media_range` parsers; their constraint records `MediaTypeType` and `MediaRangeType` in `io.ltr8.tson.http.schema` |
| `ltr8-tson-jsonpointer` | `io.ltr8.tson.jsonpointer` | jsonpointer.tn's library, `TsonJsonPointer`: the document and the `json_pointer` parser; its constraint record `JsonPointerType` in `io.ltr8.tson.jsonpointer.schema` |
| `ltr8-tson-docs` | `io.ltr8.tson.docs` | docs.tn's library, `TsonDocs`: the document alone, the documentation annotations `@title`, `@deprecated`, `@comment` and `@examples` |
| `ltr8-tson-policy` | `io.ltr8.tson.policy` | policy.tn's library, `TsonPolicy`: the document, and the records a policy document binds to (`Processor`, `IdentifierPolicy`, `TokenPolicy`, `Limits`) in `io.ltr8.tson.policy.schema` |
| `tson-encoding`  | `io.ltr8.tson.encoding`   | `TsonTypeBinding`: which Java class a schema type binds to, as a compiled schema's `binding(…)` answers it |
| `tson-tree`      | `io.ltr8.tson.tree`       | `TsonValue` and its node types — the read output of tree mode   |
| `tson-schema`    | `io.ltr8.tson.schema`     | the resolved-schema value model, the registry, the atom vocabulary and the kernel's library (`TsonKernel`) |
| `ltr8-bind`      | `io.ltr8.bind`            | the generic `DataValue`↔Java-object binding engine; `io.ltr8.bind.annotation` holds `@Typename`/`@Field`/`@Record`/… and the `Annotations` carrier |
| `ltr8-iregex`    | `io.ltr8.iregex`          | the RFC 9485 I-Regexp engine: a library of its own, `io.ltr8:ltr8-iregex` from Maven Central, not built here |
| `ltr8-internet`  | `io.ltr8.internet`        | network text formats to their RFCs — `Iri` (RFC 3986/3987), IP addresses, CIDR, EUI-48/64, IDNA2008 host names and `Idna` (RFC 5892, RFC 5893, Punycode), `Mailbox` (RFC 5322 `dot-atom-text "@" dot-atom-text`) (no TSON dependency) |
| `ltr8-http`      | `io.ltr8.http`            | the values an HTTP field carries — `MediaType` (RFC 6838, RFC 9110 parameters), and `MediaTypeParser`, which admits only the types and suffixes given and, where told, no parameters (no TSON dependency) |
| `ltr8-uuid`      | `io.ltr8.uuid`            | RFC 9562 UUIDs over `java.util.UUID` — `Uuids`: strict parsing of the RFC's one text form, variant, version, the timestamp (Unix milliseconds, the RFC's field, or an `Instant`), octets, octet order, and `UuidParser`, which admits only the variants and versions given; no generation (no TSON dependency) |
| `ltr8-datetime`  | `io.ltr8.datetime`        | RFC 3339's `full-date`, `full-time` and `date-time` read strictly to `LocalDate`, `OffsetTime`, `OffsetDateTime`, and its `duration` cut into a `Duration` (`dayTimeDuration`) and a `Period` (`yearMonthDuration`) — `Dates`, `Times`, `DateTimes`, `Durations`, `Periods`, and a parser of each, which takes bounds, `fractionDigits` and a span's `multipleOf`; a leap second refused (no TSON dependency) |
| `ltr8-bytes`     | `io.ltr8.bytes`           | RFC 4648's base64, base64url, base32 and base16 read strictly to `byte[]` and written back — `BytesEncoding`, and `BytesParser`, which takes `length`, `minLength`, `maxLength` over octets (no TSON dependency) |
| `ltr8-number`    | `io.ltr8.number`          | a number's text read in full to its form and exact value — `NumberGrammar`, `NumberForm`, `NumberForms`, `NumberParser` — and the values `Rational` and `Complex` (no TSON dependency) |
| `ltr8-jsonpointer` | `io.ltr8.jsonpointer`   | RFC 6901's JSON Pointer read to its reference tokens and written back — `JsonPointer`, as text (§3) and as a URI fragment (§6), and §4's array index over a token; no evaluation (no TSON dependency) |
| `ltr8-unicode-identifier` | `io.ltr8.unicode.identifier` | Unicode identifier mechanisms — XID, normalization, UAX #31 profiles, UTS #39: a library of its own, `io.ltr8:ltr8-unicode-identifier` from Maven Central, not built here |
| `tson-json`      | `io.ltr8.tson.json`       | the JSON encoding: `Json`, its readers and writers, `JsonValue` — no dependency on `tson-compiler` |
| `tson-cli`       | `io.ltr8.tson.cli`        | the `tson` command (`validate`, `compile`, `policy`, `hash`, …) |

Source, issues and releases: **https://github.com/litterat/ltr8-io-tson-java** (Apache-2.0). The
TypeScript port is [ltr8-io-tson-typescript](https://github.com/litterat/ltr8-io-tson-typescript), and
the shared conformance vectors both are tested against are
[ltr8-io-tson-test-suite](https://github.com/litterat/ltr8-io-tson-test-suite).

**Versioning is `0.<spec revision>.<patch>`.** `0.41.x` implements **2027 Revision 41**: its bundled schemas
carry Revision 41 identities (`https://tson.io/2027/41/m/…`). A new revision moves the minor, and the spec is a working draft
with no compatibility guarantee between revisions — so a schema `!!id` pinned at
`https://tson.io/2027/41/m/numeric.tn` is revision-specific and must match the library's own revision.

> **Not on Maven Central**, deliberately — publishing needs signed artifacts and a fuller POM, which is a
> separate decision. To use it from another project on the same machine: clone, `./gradlew
> publishToMavenLocal`, then add `mavenLocal()` and depend on `io.ltr8:tson:0.41.0-SNAPSHOT` (the front
> door pulls the engine in) and on the `ltr8-tson-*` module of each library a processor is built over. The
> jars carry real `module-info.class`es, so class path or module path both work.

## Workflow

1. **Name the libraries the processor reads.** Every reader and writer comes from a `Tson`, and a `Tson` holds the
   kernel and the libraries it is built with, nothing else: `Tson.builder().build()` is the kernel alone, enough to
   read a document with no schema — `Tson.builder().build().treeReader().read(text)`. One that reads uuid.tn's
   `uuid` is built with its library, `Tson.builder().library(TsonUuid.LIBRARY).build()`, schemaless `!uuid` included;
   temporal.tn's `date` and kin take `TsonTemporal.LIBRARY`, numeric.tn's `int32` and kin `TsonNumeric.LIBRARY`, and
   a policy document (`policy.tn`) `TsonPolicy.LIBRARY`. A schema imports the libraries it names, and a `Tson`
   serves the documents of the libraries it holds.
2. **Pick the reader from the matrix below** — the two questions are *what drives the interpretation*
   (the wire alone, your Java class, or a TSON schema) and *what you want out* (a `TsonValue` tree, or
   a bound Java object).
3. **Build one `Tson` at startup and keep it.** A schema compiles once per instance, and concurrent
   *reads* through one instance are safe. Registering schemas concurrently is not. A server loads its schemas,
   then calls `tson.lock()`: every compile failure surfaces there, and nothing more is ever loaded.
4. **Choose fail-fast or collecting.** A reader throws `ReadException` at the first problem;
   `.withDiagnostics(collector)` returns the value *and* every problem, and `tson.validate(...)`
   returns the problems alone. Use a collecting read for anything that reports to a person.
5. **Switch on `Diagnostic.Code`** — a closed enum — rather than matching `message` text.

## Pick the entry point

| You have…                          | You want…                                     | Use                                       |
| ---------------------------------- | ---------------------------------------------- | ----------------------------------------- |
| a data document                    | a queryable tree                              | `tson.treeReader()`                       |
| a data document + your Java class  | it bound                                      | `tson.objectReader()`                     |
| a data document + a schema you hold| it validated as a named type                  | `.withSchema(uri).readAs(…)` on either reader |
| a data document                    | every problem, not the value                  | `tson.validate(…)` → `List<Diagnostic>`   |
| a *schema* document                | every problem with the schema itself          | `tson.validateSchema(…)` → `List<Diagnostic>` |
| a data document                    | the value **and** every problem               | `.withDiagnostics(…)` on either reader    |
| a data document                    | only what it *declares*, before reading it    | `tson.begin(…)` -> `TsonDocumentPeek`     |
| a `TsonValue` tree                 | TSON text                                     | `tson.treeWriter()`                       |
| a Java object                      | TSON text                                     | `tson.objectWriter()`                     |
| a JSON document                    | a tree, a bound object, or validated against a TSON schema | `Json` — see "The JSON encoding" below |
| a data document                    | a grammar-faithful AST                        | `new TsonDataParser(text).parseDocument()` |
| a data document                    | to pull events lazily                         | `TsonDataStream`                          |

**The two facade readers are the whole document-reading surface.** They own the `!!import` decision,
the target-class check, and the framing that rejects trailing content. Everything under them
(`TsonCompiledSchemaRegistry`, `TsonTypeReader`) reads *one value at a cursor* and polices nothing
around it.

**Every reader comes from a `Tson`** and is schema-aware: a document that names its schemas with `!!import` is
resolved and validated as it is read (several imports read as one namespace), and one that imports none is read
schemalessly, Jackson-style, against the wire, or your Java class, alone, with the built-in names of the libraries
the `Tson` holds. `readWithoutSchema(…)` opts a reader out. A *schema* document — root tagged `!schema` — is
reported as unsupported by every read but `readAs`; `tson.validateSchema(text)` is its door.

## The front door

```java
import io.ltr8.tson.Tson;
import io.ltr8.tson.base.*;        // Diagnostic, the receivers, ProcessorConfig, the exceptions
import io.ltr8.tson.base.policy.*; // IdentifierPolicy, TokenPolicy, LimitsPolicy, ProcessorPolicy, FetchPolicy
import io.ltr8.tson.base.source.*; // SchemaAccess, SchemaSource, the two fetching sources
import io.ltr8.tson.compiler.*;    // the readers, writers, registries
import io.ltr8.tson.numeric.TsonNumeric;
import io.ltr8.tson.temporal.TsonTemporal;
import io.ltr8.tson.tree.TsonValue;

// the kernel, meta.tn, and the libraries the schema imports: numeric.tn and temporal.tn
Tson tson = Tson.builder().library(TsonNumeric.LIBRARY).library(TsonTemporal.LIBRARY).build();

String schema = """
        !!id:"https://example.com/2027/41/app/order-1.tn"
        !!import:"https://tson.io/2027/41/m/numeric.tn"
        !!import:"https://tson.io/2027/41/m/temporal.tn"
        !schema {
          order => {
            order_id: int32
            customer: text
            placed:   date
            total:    number
          }
        }""";

tson.resolve(schema);                 // registers it under its own !!id

TsonValue value = tson.treeReader()
        .withSchema("https://example.com/2027/41/app/order-1.tn")
        .readAs("""
                { order_id: 1042  customer: "Ada Lovelace"  placed: !date 2026-07-01  total: 149.95 }""",
                "order");

value.get("customer").asString();     // Optional[Ada Lovelace]
value.get("order_id").asInt();        // OptionalInt[1042]
```

`withSchema(uri)` (or `withImports(List.of(…))` for several) supplies what `!!import` directives would have
said and `readAs(source, type)` what a root type-ref would have. A **self-describing** document needs neither —
`tson.treeReader().read(doc)` resolves the schema the document names and picks the type from its own root `!order`.

**`Tson` methods that matter:**

| Call                          | Does                                                                       |
| ----------------------------- | -------------------------------------------------------------------------- |
| `resolve(schemaText)`         | parse → resolve → link → **register**, by the schema's own `!!id`; fail-fast |
| `validateSchema(schemaText)`  | the same, collecting — and **registers it too, when it is sound**           |
| `lock()`/`lock(receiver)`     | closes the library and compiles every held schema in both modes; a schema not held is then `SCHEMA_NOT_PERMITTED`, never fetched, and `resolve`/`validateSchema` throw |
| `fork()`                      | an unlocked instance holding a copy of every schema this one holds           |
| `validate(String\|InputStream)` | a data document → `List<Diagnostic>`; empty means valid; never throws for bad input |
| `begin(String\|InputStream)`  | a `TsonDocumentPeek`: the header, read before the body (see below)          |
| `treeReader()`/`objectReader()` | schema-aware facades sharing this instance's compiled-schema cache         |
| `treeWriter()`/`objectWriter()` | the write-direction peers                                                  |
| `treeRegistry()`/`bindRegistry()` | the compiled registries — **the read mode is which one you hold**        |
| `schemaRegistry()`/`loader()` | the resolved-schema registry, and the on-demand loader underneath           |
| `processorPolicy()`/`limitsPolicy()` | what this instance judges under — the §8.2 policies and the §9.1 limits |

`resolve` and `validateSchema` **both register**, so calling one after the other on the same text
throws `SchemaValidationException` ("a schema is already registered under …"). Pick one.

`ProcessorConfig` (a value in `tson-base`, handed to `Tson.builder().config(…)`) carries: `withSchemaAccess(…)`,
`withDataBindContext(…)` — one context for data and for a schema's value entries alike — and
`withProcessorPolicy(…)` (or its
`withIdentifierPolicy(…)` / `withTokenPolicy(…)` / `withLimits(…)` components). Every setter returns a
new value, so a configuration may be derived from without the holder losing what they stated.

**Resource limits (§9.1, §11.5)** are `LimitsPolicy`, today two bounds counted: `maxDepth`, how deeply a document
may nest, **64 by default**, and `maxWaitDepth`, how long a chain of waits one schema's resolution may run (also
64). Raise depth with `withLimits(LimitsPolicy.defaults().withMaxDepth(256))` on the config; a reader from a
`Tson` reads under that config's policy and can be given no other.
A document past it is refused with `LIMIT_EXCEEDED` — **not a verdict**: the bytes may be valid
and read in full by a processor configured for more.

Where schemas come from is one value, `SchemaAccess` — the source plus the `FetchPolicy` governing it.
`SchemaAccess.httpSchemas(hosts…)` / `SchemaAccess.fileSchemas(host, dir)` are the one-call forms,
`SchemaAccess.of(source)` wraps one you built, and `SchemaAccess.builder()` is the general form.

## Reading into a tree

`TsonValue` is a sealed interface over seven pure immutable node kinds — `TsonRecord`, `TsonMap`,
`TsonArray`, `TsonTuple`, `TsonAtom`, `TsonVoid`, `TsonMissing` (no `Node` suffix, deliberately). **Every
accessor is total — nothing throws.**

| Call                                                     | Answers                                                         |
| -------------------------------------------------------- | ---------------------------------------------------------------- |
| `get("name")` / `get(0)`                                 | one field/entry by name, or one element by index                |
| `at("/customer/name")`                                   | RFC 6901 JSON Pointer; `""` is the node itself                  |
| `fields()` / `elements()`                                | the children, empty for a leaf                                  |
| `isRecord()`/`isMap()`/`isArray()`/`isAtom()`/…          | which node this is                                              |
| `as(Class)`, `asString()`, `asBoolean()`, `asBigDecimal()` | **cast** — "what host type did the read produce?" `Optional`  |
| `asInt()`, `asLong()`, `asDouble()`                      | **convert** — "what number is this?" `OptionalInt`/…            |

A failed step yields a `TsonMissing` whose `missingPath()` is the pointer *up to and including the step
that failed* — `at("/nope/deeper").missingPath()` is `Optional[/nope]` — and every further `get`/`at`
returns that same node, so the first failure stays the informative one.

**`TsonMissing` (nothing there) is not `TsonVoid` (the document wrote `_`).** There is one no-value
node because there is one no-value spelling: `TsonVoid` carries `_` and a collecting-mode read failure.
The token `null` is not absence — §4 resolves it to the string `null`, so it arrives as a `TsonAtom`.

**A reference in data is a name, one token's text** (`order`, `geo.address`; `"order"` is the same reference, and
`"main.public api.ping"` reaches a field named `public api`). An argument list is schema grammar
and no data form ([TSON-DATA] §7.2.5): `t: set<text>` in a data document, or in a schema value's payload, is a parse
error whether or not the schema closes the application, and the document names the entry the schema declares for it
(`names => set<text>`, then `t: names`). A schemaless read keeps a name as a `TsonAtom` holding its text. Under a
schema, a value at a kind-typed position (`meta.ref<T>`, `meta.type_ref`) arrives in tree mode as an atom holding a
`schema.meta.TypeRef` (`as(TypeRef.class)`), never a `String`: `name()`, `segments()`, `text()`, and `referent()`, the
value of the entry it names in the schema it was read under. A quoted `"set<text>"` there is no
qualified name, refused as outside the reference's grammar (`ATOM_FORM_INVALID`), as the JSON string is. `kind!` is schema
sugar for a dependent field's type and no data form: written in data it is a syntax error. A position typed by a
reference over a type that is no constructor (`meta.ref<order>`) holds a value's qualified name (`o1`, `book.first`),
judged by what it reaches in the schema, and reads to a `schema.meta.ValueRef` (`as(ValueRef.class)`, bound as
`ValueRef<T>` or as a `String` name; a `TypeRef` component there is a bind mismatch): `name()`, and `get()`, that
value.

**A dependent field, `v?: kind!`, is read against the type its sibling names in each instance** (Part 2 §5.2): `{ kind:
point  v: { x: 1  y: 2 } }`. Write a free sibling before its dependent field (a pinned or discriminator sibling may come
anywhere); a sibling naming a parametric record is refused at the sibling. In tree mode the value is whatever the named type
reads to; in bind mode declare the component `Object` and register `Object` as an atom in the `DataBindContext`
(`registerAtom(Object.class)`), and it receives what the named type binds to.

**Casting and converting are different questions.** `as(Class)`/`asString`/`asBigDecimal` only ever
cast (`isInstance`), so a test asserting *which host type a reader produced* must use `as(Class)`.
`asInt`/`asLong`/`asDouble` convert and are exactness-checked, so `asInt()` on a `234.56E2` decimal
succeeds.

## Reading into your own classes

```java
public record Server(String hostname, Inet4Address address, UUID id, String contact) {}

Tson tson = Tson.builder().library(TsonInternet.LIBRARY).library(TsonUuid.LIBRARY).build();   // net.tn, uuid.tn
Server server = tson.objectReader().read("""
        {
            hostname: "web-01"
            address: !ipv4 192.0.2.10
            id: !uuid 9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09
            contact: !email "ops@example.com"
        }""", Server.class);
```

Records, `Map<K, V>`, `List<E>`, tuples, plain enums, sealed-interface unions and the built-in vocabulary of the
libraries the `Tson` is built with (`!ipv4` net.tn's, `!uuid` uuid.tn's, temporal.tn's `LocalDate` and kin) bind with
no custom code —
**the target class must be `public`**, since the library binds it reflectively from another module. Under a
schema, name the class for a schema type with `DataNameBinder.ofMap(Map.of("order", Order.class))` on the bind
context, and read with `tson.objectReader().withSchema(uri).readAs(source, "order", Order.class)`.

**A schemaless bind is closed too**: a field the class does not declare is `UNRECOGNIZED_FIELD`, because a
field added later can change what the others mean (a `currency` beside an `amount`). `ignoringUnknownFields()`
is the opt-out, for a caller content that what they cannot see does not change what they can.

**A schema and its bound class must agree**, checked at bind-mode compile — startup, not first read.
Any non-FIXED field with no component, or a component no field fills, raises
`BindMismatchException`; optional fields are *not* exempt, since those are the ones that work in
development and fail on the first caller who sends them. `@Unbound` marks a component as the class's
own, and a `@Profile` constructor states the shape a class takes for one version of a schema. There is
no wholesale opt-out. The full annotation set and the
atom→Java type table are in `references/bindings.md`.

## Writing

```java
tson.treeWriter().toTson(node);      // a TsonValue tree back to text
tson.objectWriter().toTson(server);  // a Java object to text

tson.objectWriter().write(server, response.getOutputStream());  // or any Appendable
```

Both writers take a sink — `write(value, OutputStream|Appendable)`, UTF-8, **flushed and not closed**
(it is the caller's) — so a document never has to exist as a `String`; `toTson` is that call over a
buffer. `TsonTreeWriter` is closer to lossless than the object writer, because the tree keeps each
node's own type-ref: a `TsonAtom(42, "int32")` writes back as `!int32 42`, where the object writer
holds only a bound `long` and cannot recover the width. `toTson` is mainly a debugging tool —
`CONFORMANCE.md` documents exactly where it is lossy.

**Self-describing output** is off by default. `describing(…)` adds the header the readers already
honour, so the document reads back on its own:

```java
String body = tson.objectWriter().describing(schemaUri, "person").toTson(person);
tson.validate(body);   // [] — schema and type resolved from the bytes alone
```

The **object** writer takes the root type too, a bound object carrying neither fact; a `TsonValue`
already names its own type, so `treeWriter().describing(schemaUri)` takes just the URI.
`identifiedBy(documentId)` adds `!!id`. All three are derivations — the writer you called them on is
unchanged. A schema that types a position by an extern is described by the schema itself,
`tson.objectWriter().describing(tson.loader().resolveLinked(uri), "person")`, which tags a union member at the
boundary as the read binds it; it needs the writer from the `Tson` holding that schema, and one from another `Tson`
refuses it.

## Routing on the header alone

Whether a file is data or schema is a property of its root's tag, not its extension: a root tagged
`!schema` is a schema document. A peek reads the header (`!!id`, then any `!!import`s) and the root's tag,
looking past the root's leading annotations, and never parses the root's value:

```java
TsonDocumentPeek peek = tson.begin(text);                    // or an InputStream
if (peek.isSchemaDocument()) { … }                           // its root is tagged !schema
List<String> imports = peek.header().imports();              // what it names, in header order
```

It is **total**: a header it cannot read yields nothing rather than throwing, and it never answers with
a schema the document does not name. A peek does not rewind its stream; when the source cannot be
reopened — an HTTP body, a socket — the peek keeps the rest of the document, so the reader continues on
the same stream with no rewind:

```java
TsonDocumentPeek peek = tson.begin(request.getInputStream());
TsonValue value = tson.treeReader().withSchema(versionFor(peek.header())).readAs(peek, "order");
```

The reader that continues may be a different one — that is how a receiver serves two schema versions, one
`DataBindContext` each — but it must share the policy the header was read under, and is refused if not.

Only the read-ahead is buffered (one decoder chunk), never the document.

**Test a peek against a stream that cannot rewind.** `ByteArrayInputStream` supports mark/reset, so a peek
that ate the body still looks intact through one — and a real request body then arrives truncated in
production with a green suite behind it. Test with a stream whose `markSupported()` is `false`; a consuming
project shipped exactly that bug.

## Fetching schemas

Out of the box a `Tson` serves only the documents of the libraries it is built with: meta.tn always, and numeric.tn,
temporal.tn, policy.tn and the rest when built with `TsonNumeric.LIBRARY`, `TsonTemporal.LIBRARY`, `TsonPolicy.LIBRARY`
and so on:
`SchemaAccess.registeredOnly()` is the default, so anything else must be registered first or reachable through a
configured source. Two fetching sources ship, plus a non-fetching third:

| Source              | One-call form                                | Configure                                                        |
| ------------------- | -------------------------------------------- | ---------------------------------------------------------------- |
| `HttpSchemaSource`  | `SchemaAccess.httpSchemas("tson.io", …)`     | `allowHost`, `mapHost`, `timeout`, `httpClient`                  |
| `FileSchemaSource`  | `SchemaAccess.fileSchemas(host, dir)`        | `mapHost(host, dir)`                                             |
| `SchemaSource.ofMap`| `SchemaAccess.of(SchemaSource.ofMap(map))`   | nothing — a lookup over schemas you already hold                 |

The caps and the pin requirement are `FetchPolicy`'s, shared by both fetching sources and stated once:
`SchemaAccess.builder().fetchPolicy(FetchPolicy.defaults().withRequireContentHashPin(true))…`. A fetch
`timeout` is `HttpSchemaSource`'s own — a directory has none.

**A schema reference is attacker-controlled** — a data document names its own schema, so on a server
that string came out of a request body. Both fetching sources **deny by default** and match a host
exactly: the HTTP one follows no redirects ever and caps against bytes delivered (SSRF), the file one
checks containment *after* `toRealPath` so `..` and symlink escape fall together. Neither verifies the
`?sha256=` pin or the fetched `!!id` — the loader does both.

`SchemaSource` is a one-method interface (`String fetch(String uri)`) and **names its own failure
exception**: a source says "cannot supply this" with `SchemaFetchException` and nothing else, whose
`Reason` is `NOT_PERMITTED` / `NOT_FOUND` / `TRANSPORT` / `TIMEOUT` / `TOO_LARGE`. Use
`SchemaSource.ofMap(map)` rather than `schemas::get` — a `null` carries no `Reason` and is refused
as a fault.

## Diagnostics and errors

**The read stack holds no error policy.** Readers report to a `DiagnosticsReceiver` — one method,
`void report(Diagnostic)` — and the receiver decides whether that is fatal. Fail-fast and collecting
are the same read with different receivers.

```java
var problems = DiagnosticsReceiver.collecting();

Server server = tson.objectReader()
        .withDiagnostics(problems)
        .read("{ hostname: 1  address: nope }", Server.class);

for (Diagnostic d : problems.diagnostics()) {
    System.out.println(d.code() + " " + d.path().orElse("") + ": " + d.message());
}
```

`withDiagnostics` returns a *new* reader and leaves the original fail-fast. A receiver sees **every**
problem with the document — base syntax included — so a collecting read never throws for a bad
document; only a fault in the library throws past it. A fail-fast read throws `ReadException`,
which carries the `Diagnostic` on `.diagnostic()`.

A `Diagnostic` locates itself at both ends, and **every component is a location** — the one fact that is
not, why a schema could not be obtained, rides the `code` rather than a field beside it:

```java
record Diagnostic(Optional<String> path, Optional<String> schemaPointer, String schemaId,
                  Code code, String message, String expected, String actual,
                  Optional<SourcePosition> dataPosition, Optional<SourcePosition> schemaPosition) {}
```

Two absence conventions, deliberately: the two RFC 6901 pointers are `Optional` because `""` is the
*root*, a location this really emits; `schemaId`/`expected`/`actual` use `""`, and offer
`schemaIdIfKnown()` / `expectedIfStated()` / `actualIfStated()` so a renderer asks rather than
remembering which convention each component uses.

**`expected` is the constraint that failed, never the type's name** — `<= 100`, `one of (A, B, C)`,
`at most 10 characters` — so a consumer building its own message (an LLM repair loop, say) never has to
parse `message`. The type's name leads `message` instead.

The **schema end is the path taken through *your* schema**: an `age: int32` field that violates its
bound reports `/person/age`, not `/int32` in numeric.tn, because a pointer into a library file you did not
write is not where you go to fix it.

`Diagnostic.Code` is a **closed enum** — switch on it exhaustively. Eleven of its members are not verdicts
on the document, and `Code.verdict()` is the one place that says so rather than each consumer keeping its
own copy of the set: `NOT_IMPLEMENTED` (a library gap), `BIND_MISMATCH` (your class and the schema
disagree), the refusals — `CONFUSABLE_NAMES`, `RESTRICTED_CHARACTER`, `RESTRICTED_SCRIPT` (§8.2) and
`LIMIT_EXCEEDED` (§9.1), this deployment declining rather than the document failing — and the five `SCHEMA_*`
fetch codes (nothing was checked — the schema was never obtained). Two of those five are refusals too:
`SCHEMA_NOT_PERMITTED` (a schema this deployment does not hold and will not fetch) and `SCHEMA_TOO_LARGE`;
`Code.isRefusal()` names every refusal.
Those five are `SCHEMA_NOT_PERMITTED`, `SCHEMA_NOT_FOUND`, `SCHEMA_UNREACHABLE`, `SCHEMA_TIMEOUT` and
`SCHEMA_TOO_LARGE`, one per `SchemaFetchException.Reason` and mapped by `Code.of(reason)` — a code
rather than a reason field beside one code, because which one it is is a *routing* question and the code
is what a consumer routes on. Full list, the exception hierarchy and the exit codes:
`references/diagnostics.md`.

## Name hygiene and token policy

§8.2's three name-hygiene rules — names that read alike, a character outside the identifier profile, a
script the restriction level does not admit — **refuse without making a document invalid**. Each reads
Unicode data that is not frozen, so none of them may decide validity, and a refusal must not be
reported in any of §8.1's four error categories. In this implementation a refusal is an ordinary
`Diagnostic` carrying `CONFUSABLE_NAMES`, `RESTRICTED_CHARACTER` or `RESTRICTED_SCRIPT` — **one code per
rule, which is what a consumer routes on** — and nothing else.

**What judged it is stated once, not per refusal**: `ProcessorPolicy` — `identifierPolicy` (a level, a unit
that is the whole name or each segment, any `permitting` relaxations) and `tokenPolicy` (a level and any
`permitting`), under the same names that configured them, plus the §9.1 limits and the Unicode data version —
from `tson.processorPolicy()`, from `processorPolicy()` on the reader that judged, or from `tson policy` on the
command line. Two deployments can legitimately disagree about one name, and this is the only statement of why;
read it *before* generating and the disagreement never costs a round trip.

Two policies, defaulting opposite ways for the same reason in each case:

```java
Tson tson = Tson.builder().config(ProcessorConfig.defaults()
        .withIdentifierPolicy(IdentifierPolicy.defaults().perSegment())  // names
        .withTokenPolicy(TokenPolicy.unrestricted())).build();          // values
```

`identifierPolicy` governs **names** — declared names, field names, type-refs, annotation names, and every
value whose type is a `unicode.identifier_type` family — with all three §8.2 mechanisms on and Highly Restrictive over
the whole name (§8.2's SHOULD). Reach for `perSegment()`, or `permitting(scripts…)`, before
loosening the level: both keep the rule everywhere else. A segment ends at `_`, and at whatever a name's profile
adds that is not a letter or digit (`-` for core names, a `$` or a medial `.` for a family that adds one).
`withSkeletonDistinctness(false)` drops the look-alike rule over a scope, independently of the level, and
`ProcessorPolicy.withUnicode(Unicode.ofVersion(UnicodeVersion.V16_0))` judges both policies by that version's tables
and its rules for a level rather than the JDK's (the reported Unicode data version follows it; nothing else
changes). `tokenPolicy` governs **every token a read pulls** and defaults to `unrestricted()`, a value being data that may
legitimately be anything; raise it when values are more than payload (a service that renders what it
reads into a UI). A token policy is a plain `TokenPolicy` and has **no unit**: `_` and `-` are ordinary
characters in a value rather than word separators, and UTS #39's own `Toys-Я-Us` is the spoof segmenting one
would admit. Note
also that a token policy stricter than the identifier policy **subsumes it** — the token scan runs before
anything knows which tokens are names. A reader from a `Tson` reads under its `Tson`'s policy, the one its schemas
were linked under, and takes no other; a schemaless JSON tree reader takes one at construction
(`JsonTreeReader.standard(policy)`), and `Json.of(config, libraries)` reads under `config`'s. The
six levels and the rest of the surface are in `references/api.md`, and the command-line flags in
`references/cli.md`.

**This is a code path on purpose** — a security policy read from the environment is ambient authority,
invisible at the call site. A CLI flag is not: it is written into the CI file that runs the command.

## CLI

```bash
./gradlew :tson-cli:installDist && export PATH="$PWD/tson-cli/build/install/tson/bin:$PATH"

tson init-example .                     # writes person.tn + person-data.tn to start from
tson validate person.tn data.tn         # also --output json|tson; `-` reads stdin
tson compile person.tn                  # does the schema itself resolve and compile?
tson policy                             # the §8.2 Unicode policy and §9.1 limits this run would apply
tson hash person.tn                     # stamp ?sha256=… onto its own !!id, in place
tson strip person.tn                    # print a token-lean reading form for a prompt (not loadable)
tson strip --keep-docs person.tn        # the same, keeping @doc
tson validate --schema order.tn --type order data.json        # JSON data, bound out of band
```

**A flat file list**. Each `.tn` is auto-classified as schema or data by its root's tag (`!schema`) and never
by filename, and a data document's own `!!import`s plus its root type-ref select what it is checked against. A
`.json` file is JSON data — the one place the tool reads an extension — and, naming neither its schema nor its type, takes
`--schema <file|uri> --type <name>` together; they bind every JSON input in the run. A schema file given to
`--schema` joins the run and binds by the `!!id` it declares, wherever it sits. Nothing is fetched over the
network. Exit codes: `0` accepted · `1` rejected, as invalid or refused (§8.2 name hygiene, a §9.1 limit) ·
`2` usage · `69` a schema not obtained and a rerun will not help · `75` a schema not reached, where a rerun
may · `78` a type with no Java class in this tool · `70` a library gap or fault — a mixed run lifting to
whoever must act first (`70` > `78` > `69` > `1` > `75`, a rerun last). The report envelope's `outcome`
answers the question a sender asks, "will this be accepted": `ACCEPTED`, `REJECTED` (invalid, or refused under
this processor's policy or limits) or `UNDETERMINED` (nothing rejected it, but something could not be judged).

`tson --help` lists the commands; `tson <command> --help` carries that command's own options, including
the policy flags (§8.2's name hygiene, §9.1's `--max-depth` and §11.5's `--max-wait-depth`, and `--policy <file>`,
a deployment's policy document as their base) for the three that judge a document.

**`references/cli.md` has the rest** — every flag, the policy options and the rules that keep one from
meaning nothing, the `--output json`/`tson` shapes field by field, and the CLI's own pitfalls.

## Field names that are not identifiers

A record's field names are identifiers by default. A schema translated from JSON-LD, JSON Schema or OpenAPI
has members such as `@id`, `@type` or `$ref`, and a record can declare them as written by naming a **name
type**: a `unicode.identifier_type` whose profile admits the extra characters. State it once, on a fieldless abstract
base, and compose that base; a composition takes its supertypes' one name type (Part 2 §5.2):

```
json_name   => !unicode.identifier_type { start_add: "@$" }
json_record => !meta.record { name_type: json_name  extension: ABSTRACT  fields: {} }
node        => json_record & { "@id": text  "$ref"?: text  label: text }
```

- **In TSON text a relaxed name is quoted** (`!node { "@id": "urn:x"  label: "y" }`); the writer quotes it for you.
- **In JSON it is an ordinary member** (`{"@id": "urn:x", "label": "y"}`), and `$ref`/`$id` are field names: only
  `$import`, `$type` and `$value` mean anything to the encoding, so a record should not declare those three.
- **Bind it through the component that states it**: `public record Node(@Field("@id") String id,
  @Field("$ref") String ref, String label) {}`.
- **Other name types**: words with a space (`!unicode.identifier_type { continue_add: "-"  medial: " " }`), names compared
  without case (`normalization: NFKC_CASEFOLD`, so `NAME` is the field `name`), HTTP-style header names (`start:
  ASCII  continue: ASCII  medial: "-"  normalization: ASCII_CASEFOLD`). A name type's normalization must imply NFC.
- **Records that inherit share one name type**, the default included: a plain record composed into a `json_record`
  is refused, so declare it over the same base.
- **What still needs a map**: a key that is no name at all -- empty, leading or trailing spaces, invisible
  characters -- and an open set of keys. A name type admits names, not arbitrary strings.

## The JSON encoding

`tson-json` reads and writes JSON as a TSON encoding ([TSON-JSON]): the same data model, the same schemas,
the same `Diagnostic` vocabulary and `ReadException`. It is a stack of its own and does not depend on
`tson-compiler`, so a JSON-only consumer takes `io.ltr8:tson-json`.

```java
import io.ltr8.tson.json.*;
import io.ltr8.tson.json.tree.JsonValue;
import io.ltr8.tson.numeric.TsonNumeric;
import io.ltr8.tson.schema.TsonKernel;

JsonValue v = Json.parse("{\"name\": \"Ada\", \"age\": 36}");   // JEP 540's spelling, default policy
Json plain = Json.of(ProcessorConfig.defaults(), List.of(TsonKernel.LIBRARY, TsonNumeric.LIBRARY));   // no schema
Person p = plain.objectReader().read(body, Person.class);   // schemaless bind, closed like TSON's
String out = plain.objectWriter().toJson(p);

// Validated against a TSON schema: the schema is resolved by Tson, the JSON read by Json under Tson's config.
tson.resolve(schemaText);                       // Json loads nothing: an unloaded schema is SCHEMA_NOT_PERMITTED
Json json = Json.of(tson.schemaRegistry());
JsonValue order = json.treeReader().withSchema(uri).readAs(body, "order");
Order bound = json.objectReader().withSchema(uri).readAs(body, "order", Order.class);   // validated, then bound
List<Diagnostic> problems = json.validate(body, uri, "order");
```

**A JSON document binds out of band**: it names neither its schema nor its root type, so both are
arguments (`withSchema` + `readAs`, or `validate(source, uri, type)`). `JsonValue` is a sealed tree
(`JsonObject`, `JsonArray`, `JsonString`, `JsonNumber`, `JsonBoolean`, `JsonNull`) whose model follows JEP
540. A schema-directed tree read returns a `JsonValue`, never a `TsonValue`; a schema-directed object read
validates in full and builds the classes the binding resolves, all-or-nothing like TSON's. A value at a
`declared` position names its own type, one of the schema's or its imports', in the object: `{"$type": "note",
"body": "hi"}`; a bare value there is refused, and the tree comes back without the tag. `$schema` binds the
document on the root alone, and anywhere else is refused (`SCOPE_NOT_ADMITTED`). Built from the same
`ProcessorConfig`, `Json.of(config, libraries)` and a `Tson` built over those libraries judge under the same policy and
bind the same classes. At a position an extern types, the `$type` leading the object (or its wrapper) is the reading schema's
name for it, and every name inside is the foreign schema's: `{"$type": "order_v2", "payment": {"$type": "card", …}}`.

## Streaming and allocation

Every facade reader takes an `InputStream` as well as a `String` and pulls events through it, so memory
is proportional to **nesting depth**, not document size — nothing materialises a document to read part
of it, and the writers mirror it. Retention across 20,000 reads of one schema is a measured flat **0
bytes per read** (`AllocationHarnessTest`, `./gradlew :tson:allocationReport`), which is what the
"resolve every schema at startup, then read" design claims.

Feed an `InputStream` where you can: the reader decodes UTF-8 itself, and §7.1 requires malformed input
be rejected rather than substituted with U+FFFD, which a `String` round trip has already destroyed.

## Pitfalls

| You wrote                                                       | Problem                                                             | Do this instead                                             |
| --------------------------------------------------------------- | -------------------------------------------------------------------- | ------------------------------------------------------------ |
| `tson.validateSchema(s)` then `tson.resolve(s)`                 | both register; the second throws "already registered"               | pick one — `validateSchema` registers when the schema is sound |
| `!uuid`, `!date` or `!int32` on a schemaless read reported `UNKNOWN_TYPE_REF` | a `Tson` reads the names of the libraries it is built with, and no others | build it with the library: `.library(TsonUuid.LIBRARY)` |
| `tson.objectReader().read(…, Server.class)` with a non-`public` record | binding is reflective across a module boundary            | make the target class `public`                              |
| a `Tson` built per request                                       | it re-bootstraps and recompiles every schema                        | build one at startup and keep it                            |
| registering schemas from several threads                        | only *reads* through one `Tson` are safe                            | resolve every schema at startup, then read                  |
| `resolve` or `validateSchema` after `tson.lock()`               | a locked instance loads nothing: `IllegalStateException`            | load before `lock()`, or in a `tson.fork()`                 |
| a schema with a value entry no class binds, then `lock()`       | `lock()` bind-compiles every schema, which refuses it, even for a tree-only deployment | bind a class for the entry's type             |
| catching `ParseException` around a facade read              | a facade routes base syntax through the receiver                    | catch `ReadException`, or read `.diagnostic()`          |
| expecting a collecting read to throw on a syntax error          | it collects; an empty list is the only "valid"                      | check `problems.diagnostics().isEmpty()`                    |
| matching diagnostic `message` text                              | messages are not API                                                | switch on `Diagnostic.Code`                                 |
| `!type` on a schemaless read                                    | schemaless reads resolve built-ins only, and report the rest        | `.withSchema(uri)`, `withHostTypes()`, or `preserving…()`   |
| treating `TsonMissing` and `TsonVoid` as the same             | `TsonVoid` was written (`_`); `TsonMissing` is a failed lookup    | `isVoid()` / `isMissing()`, or `missingPath()`            |
| `asInt()` to assert which host type a read produced             | it converts; `234.56E2` answers too                                 | `as(Integer.class)`                                         |
| `as(URI.class)` on a `!uri`/`!iri` value                        | the four URI atoms read to `io.ltr8.internet.Iri`; a cast finds nothing  | `as(Iri.class)`; a bound component may still declare `URI`  |
| `SchemaAccess.of(schemas::get)`                                 | a `null` carries no `Reason`; refused as a fault                    | `SchemaSource.ofMap(schemas)`                               |
| `SchemaAccess.httpSchemas()` with no host                       | deny by default means nothing is permitted                          | name the hosts explicitly                                   |
| a `LIMIT_EXCEEDED` read as "invalid document"                   | this deployment's depth bound refused it; the bytes may be fine     | raise `LimitsPolicy.maxDepth` if the depth is legitimate    |
| a schemaless bind failing on `UNRECOGNIZED_FIELD`               | a schemaless bind is closed, as a schema-driven one is              | declare the field, or `ignoringUnknownFields()` deliberately |
| `"@id"` refused in a record, or a map for JSON-LD members       | a record's field names are identifiers unless it names a name type   | compose a base with `name_type` (Field names that are not identifiers) |
| a plain record composed with a `json_record`                    | supertypes must share one name type, the default included           | declare the reused record over the same base                |
| a `FetchPolicy` beside `SchemaAccess.of(…)`                     | that source carries its own, set on its own builder; refused        | state it on the builder that makes the source               |
| a `SCHEMA_*` fetch code read as "invalid document"              | nothing was checked                                                 | route on the code; only `SCHEMA_UNREACHABLE`/`SCHEMA_TIMEOUT` are worth a retry |
| your own copy of the "not a verdict" code set                   | two consumers drift apart over the same diagnostic                  | ask `Diagnostic.Code.verdict()`                             |
| `NOT_IMPLEMENTED` read as "invalid document"                    | it is a verdict on this library                                     | treat it as a bug report; the CLI exits 70                  |
| a refusal code read as "invalid document"                       | §8.2 refusals are a fifth outcome, outside §8.1's four categories   | report it apart; relax `identifierPolicy` in code if intended |
| relaxing identifier policy from an env var                      | ambient authority, invisible at the call site                       | pass `identifierPolicy` explicitly                          |
| a hand-written or truncated `?sha256=`                          | pins are verified on every fetched pinned reference                 | `tson hash`, or `TsonContentHash.sha256`                    |
| `!!id` pinned to a different spec revision than the library     | revisions are not compatible                                        | match the library's `0.<revision>.x`                        |
| `.tn1`                                                          | a stability claim §7.1 reserves for a frozen version 1              | `.tn`                                                       |

## Reference files

- `references/api.md` — the public surface module by module, with signatures.
- `references/bindings.md` — the binding layer: annotations, the atom→Java type table, strictness, profiles.
- `references/diagnostics.md` — every `Diagnostic.Code`, the exception hierarchy, CLI exit codes.
- `references/cli.md` — the `tson` command: every flag, the Unicode policy options, the output shapes.

## Try it without a build tool

Each of the programs in [`examples/`](../../examples) is a runnable single-file Java 25 program that
loads the library over the module system. Build the module path once, then run any of them:

```bash
./gradlew :tson:modules
java --module-path tson/build/modules --add-modules ALL-MODULE-PATH examples/ObjectBinding.java
```

`import module io.ltr8.tson;` at the top pulls in the front door and its transitive modules.

## Working on the implementation itself

`CLAUDE.md` at the repository root is the orientation for changing this code — the hard constraints
(Java 25, 21 for the `ltr8-*` libraries bar one, two external runtime dependencies), the module dependency
direction, the pipeline phase by phase, the exception-classification policy, and the traps that look
like cleanup targets; each module has its own `CLAUDE.md` beside it. The `design/` notes carry the
per-area design detail, `BACKLOG.md` the outstanding work, `SPEC-FEEDBACK.md` the spec issues open
against Parts 1 and 2, and `STATUS.md` the implemented checklist.
`references/` here documents the API as it stands, not how to extend it.

## Specification

- Part 1 — Text Data Format: https://tson.io/raw/2026/40/tson-part1-data.md
- Part 2 — Type System and Schema: https://tson.io/raw/2026/40/tson-part2-schema.md
- Part 3 — JSON Encoding: drafted in the repository, `spec/tson-part3-json.md`

Both are working revisions and change without compatibility guarantees. Re-fetch and check the revision
number at the top rather than trusting a cached copy.

**The spec and this implementation are both in design, and neither has users.** The library is unreleased --
no Maven Central artifact, no remote repository, every version `-SNAPSHOT` -- so nothing in its API is held
stable for a consumer's sake. Where a rule or a name turns out wrong it is changed, not deprecated. Treat any
signature here as current rather than settled.
