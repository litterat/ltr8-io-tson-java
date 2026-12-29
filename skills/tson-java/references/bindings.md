# Object binding

Reading straight into your own classes goes through **`ltr8-bind`** (`io.ltr8.bind`), a generic
`DataValue`↔Java-object binding engine that depends on nothing and knows nothing about
TSON. A `DataBindContext` holds the descriptors; `TsonObjectReader`/`TsonObjectWriter` drive it.

Binding is **reflective** — descriptors are derived from a class under analysis, never authored by
hand — so **the target class must be `public`**, since the library reaches it across a module boundary.

## What binds with no custom code

| Java                                        | TSON                                                             |
| ------------------------------------------- | ------------------------------------------------------------------ |
| a `record`                                  | a `record` — named fields, bound by component name                |
| a hand-written immutable class with `@Record` on its canonical constructor | the same                          |
| a `record` carrying `@Tuple`                | a `tuple` — positional, by constructor-argument order, named or inline |
| `List<E>`, `Set<E>`, any `Collection<E>`   | an array (`set<T>` included)                                      |
| `Map<K, V>`                                 | a map                                                             |
| `SequencedMap<K, V>`, `AnnotatedMap<K, V>`  | a map, keeping the order the document wrote its entries in        |
| a plain `enum`                              | an enum                                                           |
| a sealed interface, or one with `@Union`    | a choice                                                          |
| the built-in atom vocabulary                | the `java.base` types in the table below                          |

A component declaring an interface is built as a default class for it — `List` and `Collection` as
`ArrayList`, `Set` as `HashSet`, `SortedSet` as `TreeSet`, `SequencedSet` as `LinkedHashSet`, `SortedMap` as
`TreeMap`, `ConcurrentMap` as `ConcurrentHashMap` — and a concrete class through its capacity constructor where
it has one and its no-argument constructor otherwise (`TreeSet`, `LinkedList`, `TreeMap`).

A bare `Map` is built as a `HashMap`, which does not keep entry order. An ordered map
(`!meta.map { … ordered: true }`) under a schema needs a component that does — `SequencedMap` (built as a
`LinkedHashMap`), `AnnotatedMap`, or a concrete class that is a `SequencedMap` but not a `SortedMap`, which sorts
by key instead — or the bind-mode compile refuses it with a `BindMismatchException`, at whatever depth the map
sits. A map that is not ordered binds to either.

**The component's declared class is the bind target at every depth.** Under a schema, each type compiles to its
natural reading (an `int32` to `Integer`, an array to a `List`), and a component that declares something more
specific is met when the reader is built: `List<Long>` under `int32` elements holds `Long`s, and `long[]`,
`List<int[]>` and `Map<String, SequencedMap<String, Long>>` each receive what they declare. A tuple position binds
the same way, so a tuple written inline at a field binds to the component's `@Tuple` record, nested ones included.
So does a record written in place, a record body at a slot (`at: { x: int32 }`, `lines: [{ sku: text }]`) or the
record an application of a parametric record closes to (`p: page<order>`, `ps: [page<order>]`): it has no name a binding
map could hold, so it binds to the record class its component declares, at any depth, and a
component that is no record class is a `BindMismatchException`; a declaration (`order_page => page<order>`,
`point => { x: int32 }`) gives it a name to bind by.
Most atom families also bind to `String` or `CharSequence`, as the spelling they validated.

A cyclic type graph resolves: `getDescriptor` hands a re-entrant call a deferred supplier and each
holder keeps it in a final `Memoized`, so laziness is confined to the cyclic edge and every other
component still resolves eagerly.

## The built-in atom vocabulary → Java

What each atom's parser hands back (`tson-schema`'s `io.ltr8.tson.schema.atom.parser`, and `ltr8-tson-numeric`'s,
`ltr8-tson-binary`'s,
`ltr8-tson-temporal`'s, `ltr8-tson-internet`'s, `ltr8-tson-uuid`'s, `ltr8-tson-http`'s and `ltr8-tson-jsonpointer`'s,
one parser per family) —
the host type a tree read holds (`as(Class)`) and a bound component declares.

| TSON                                            | Java                                            |
| ----------------------------------------------- | ------------------------------------------------- |
| `boolean`                                       | `Boolean`                                       |
| `int8`                                          | `Byte`                                          |
| `uint8`, `int16`                                | `Short`                                         |
| `uint16`, `int32`                               | `Integer`                                       |
| `uint32`, `int64`                               | `Long`                                          |
| `uint64`, `int128`/`uint128`, `int256`/`uint256`| `BigInteger`                                    |
| `integer`, and a declared bound on it (`count => !integer ^ { min: 0 }`) | `BigInteger` |
| `number`                                        | `BigDecimal`                                    |
| `float32` / `float64`                           | `Float` / `Double`                              |
| `rational`                                      | `io.ltr8.number.Rational`                       |
| `complex`                                       | `io.ltr8.number.Complex`                        |
| `text`, `meta.identifier`, `mac`, `eui64`, `email`, `regex`, an enum member | `String`                |
| `uuid`                                          | `UUID`                                          |
| `meta.schema_reference` (an extern's `schema`)  | `io.ltr8.tson.base.SchemaReference`, or `String` (its canonical text) |
| `date` / `time` / `datetime`                    | `LocalDate` / `OffsetTime` / `OffsetDateTime`   |
| `duration` / `period`                           | `java.time.Duration` / `java.time.Period`       |
| `uri` / `uri_reference` / `iri` / `iri_reference` | `io.ltr8.internet.Iri`                          |
| `ipv4` / `ipv6`                                 | `Inet4Address` / `Inet6Address`                 |
| `cidr4` / `cidr6`                               | `io.ltr8.internet.CidrInet4Network` / `CidrInet6Network` |
| `hostname`                                      | `io.ltr8.internet.HostName`, or `String` (lowercase U-labels) |
| `host`                                          | `io.ltr8.internet.Host`, or `String` (the member's canonical text) |
| `host_port`                                     | `io.ltr8.internet.HostPort`, or `String` (the text as written) |
| `uri_template`                                  | `io.ltr8.internet.UriTemplate`, or `String` (the text as written) |
| `media_type`                                    | `io.ltr8.http.MediaType`, or `String` (the text as written) |
| `media_range`                                   | `io.ltr8.http.MediaRange`, or `String` (the text as written) |
| `json_pointer` (and any `!jsonpointer.json_pointer_type { form: … }` instance) | `io.ltr8.jsonpointer.JsonPointer`, or `String` (the text as written) |
| `bytes` (and any `!binary.bytes_type { encoding: … }` instance) | `byte[]`                               |
| an untyped token (§4 base resolution)           | `Boolean`, `BigInteger`, `BigDecimal`, `String` |
| `_` (the only no-value spelling)                | a `TsonVoid` node / `null`                    |

An integer's host type is the **narrowest** that holds its declared range, so `int8` never hands back a
`BigInteger` for a value that fits a `Byte`.

**A text value is its text in the type's form.** A text family with a `normalization` reads to the normalized
string — under `NFKC_CASEFOLD`, `Content-Type` arrives as `content-type` — and that is what a bound `String`
holds.

**The four URI atoms read to `Iri`**, `ltr8-internet`'s RFC 3986/3987 value, so a tree read answers
`as(Iri.class)` and not `as(URI.class)`; `Iri.toJavaUri()` converts one. A component may declare `Iri`,
`java.net.URI` or `String`. `URI` reads by RFC 2396 and cannot hold every reference these atoms admit
(`https://`, `a:`), so a value it cannot hold is refused at a `URI` component; declare `Iri` to take every one. A component typed `Iri` or `URI`
with no schema reads as `iri_reference`, the widest of the four. A `URI` is written as its `toString()` where the
atom's grammar admits it, and is otherwise a `WriteException`: under `!uri` one holding a character beyond US-ASCII
(`new URI("http", "example.com", "/é", null)`), whose percent-encoding reads back to an unequal `URI`, and under any
of the four a zone identifier (`http://[fe80::1%eth0]/`). An `Iri` is written where the atom's grammar admits its
text, and is a `WriteException` otherwise.

**`bytes` is one type with a spelling.** binary.tn's `bytes` (`TsonBinary.LIBRARY`) is base64 (RFC 4648 §4);
another alphabet is another type, declared as its own instance — `hexdigest => !binary.bytes_type { encoding: BASE16 }`,
with `BASE64`, `BASE64URL`, `BASE32` and `BASE16` to choose from — and every one binds to `byte[]`.

**`declared` chooses its type from the data** (§7.8): the value names, by its `!type` (`$type` in JSON), a
type this schema declares or imports, and is read in full as that type; an untagged value there is refused. A
tree read hands back the value as that type reads it, and a bind the bound object of that type's class.

**The host types are registered for you.** `Tson.builder().build()` and `Json.of(config, libraries)` each register
every scalar the libraries they are built over state (`TsonLibrary.scalars()`) that your context does not, and leave a
class you registered yourself, bridge and all, as you registered it; every reader and writer they hand out binds
through that context. A context nothing composes — one handed to a compiler directly — takes them through
`TsonLibrary.registerScalars(builder, libraries)`. `Json.of` given a context lacking one binds through a copy of it,
with a descriptor cache of its own; build each over `TsonLibrary.withScalars(context, libraries)`, or a `Tson`'s
`dataBindContext()`, and they share one.

## Naming the classes for a schema's types

```java
Tson tson = Tson.builder().config(ProcessorConfig.defaults()
        .withDataBindContext(DataBindContext.builder()
                .nameBinder(DataNameBinder.ofMap(Map.of("order", Order.class, "customer", Customer.class)))
                .build())).build();
```

**The vocabulary for building a context is `ltr8-bind`'s**, so the steps are written out — and one is the
step a caller forgets: `DataNameBinder.orElse` where a caller's own names should sit *over* the kernel's rather
than replace them. **A name outside the map is an error naming the map**, not a class-not-found from
whatever was consulted last: `orElse` composes the caller's binder over the kernel's, and the caller's is
the one that authors the failure, because a name neither knows is a missing line of *their* configuration.

`withDataBindContext` is **the one bind context**, for the data a schema describes and for a schema's own **value
entries** alike: a schema declaring an `operation` record and a namespace type of it (`operations => !meta.namespace {
key_type: meta.identifier  value_type: operation }`), and a schema importing it that holds a value, `api => !operations {
search => { … } }`, binds `operation` to the class this context names, exactly as a data document's `!operation { … }`
would. `Tson.builder().build()` composes the libraries' own binder with yours: every entry of meta.tn (`text`, `enum`,
`meta.record`, `unicode.text_type`, …) and each library's members under its map (`numeric.decimal_type`,
`temporal.date_type`, `net.ipv4_type`) always bind to the schema model and
yours cannot shadow them, and every other name is yours, a member your schema contributes to an open map included;
`tson.dataBindContext()` returns that composed context. A value entry whose type your context binds no class for is held as a
`TsonValue`: the schema still resolves, validates and reads in tree mode, and `bindRegistry()` refuses it with
`BIND_MISMATCH` at the entry (`MissingBindingException` where no receiver is given).

A **profile** is fixed when the context is built (`DataBindContext.Builder.profile`), never afterwards, so
one `Tson` is one profile — a server speaking two schema versions builds one instance per version.

**A type is bound by the schema that declares it.** The engine asks a binder `resolve(namespace, name)`, the namespace
being the canonical identity of the schema declaring the entry (`example.test/order-2.tn`), never the one it was
reached through, so a type two schemas share through an import binds once. A binder answering by name alone (a
lambda, `ofMap`) answers every schema alike; where two schemas declare one name, route each to its own binder:

```java
DataNameBinder.byNamespace(Map.of(
        "example.test/order-1.tn", DataNameBinder.ofMap(Map.of("order", OrderV1.class)),
        "example.test/order-2.tn", DataNameBinder.ofMap(Map.of("order", OrderV2.class))),
        DataNameBinder.ofMap(Map.of("customer", Customer.class)))   // every other schema
```

That is how two versions of one schema bind through one context, and how a value read through an extern binds its
foreign classes. A namespace's binder is the last word for it; the fallback answers the rest.

**Writing a binder rather than a map.** `DataNameBinder` is a one-method interface, and the implementation
a consumer usually wants is already there — mangle the schema's `snake_case` name to `PascalCase` and try
`Class.forName` against each package in turn, first match wins:

```java
new DataNameBinder.DefaultDataNameBinder(Set.of("com.example.api"), Map.of())
```

A qualified name's earlier segments are a sub-package each: `geo.route`, a member of the schema map nested as
`geo => !schema { … }`, binds `com.example.api.geo.Route`. The second argument is aliases, applied *before* the
mangling, for the names that do not follow the convention. This is what `DataBindContext.Builder.nameBinder(…)` usually
receives.

**Components bind by exact name — there is no `snake_case` ↔ `camelCase` conversion.** A `request_stream`
field needs a `request_stream` component, or `@Field("request_stream")` on whatever the component is really
called. The mangling above is for **type** names only, which is the trap: a schema's `order_line` finds
`OrderLine` on its own, and that same schema's `order_line` *field* will not find an `orderLine`
component.

**This direction is for reading.** Writing resolves a value's type name from its class's own
`@Typename`, so a class mapped here without one reads but cannot be written.

## Strictness: the schema and the class must agree

Checked at **bind-mode compile** — startup, not first read — raising `BindMismatchException`:

> `'order' and Wrong do not agree: no component for field 'placed'; no component for field 'total'.
> Bind the class the schema describes -- a class that means to read one version of a schema while
> another is current declares a @Profile constructor for it, which says which fields it takes rather
> than dropping whatever it does not name`

Any non-FIXED field with no component, or a component no field fills, is refused. **Optional fields are
not exempt** — those are precisely the ones that work in development and fail on the first caller who
sends them. A FIXED field is exempt, the schema settling its value. The same compile also refuses:

- an atom field whose component binds structurally, or whose atom family cannot produce the component's class;
- a primitive component for a field that can deliver no value — a voidable one, or an optional one with no
  default;
- at any depth below a component: a void element meeting a primitive array, an ordered map meeting a class that
  does not keep insertion order, and a tuple class with the wrong arity or a primitive at a voidable position.

- `@Unbound` on a component marks it as the class's own — a source position kept for diagnostics, a
  cache, anything derived — so binding leaves it alone instead of reporting a mismatch. Without it, a
  component no schema field fills reaches the constructor as `null` however careful the class is.
- A class the binder maps and the context cannot analyse (an interface that is no union, a raw `Map`, a record
  holding a `java.net.URL`) fails the bind compile as `BindMismatchException`, naming the entry, the class and why:
  every read of that type would fail. A parametric record's class is never analysed, only its applications'.
- `MissingBindingException` (a subclass) covers a schema type no class is mapped to, and is deferred to the first
  read of that type, since a schema legitimately declares types a consumer never binds. Beneath it,
  `DataBindContext.getDescriptor(String)` raises `UnboundNameException` for a name the binder maps to no class, and
  a plain `DataBindException` for a class it cannot analyse.
- To know before any read which class each type binds to — a startup check that every request type binds — take
  the bind-mode compiled schema (`tson.bindRegistry().get(uri)`, `json.bindRegistry().get(uri)`): `binding(name)`
  or `binding(entryKey)` is the `TsonTypeBinding` or empty. It is the answer the readers were built from, so it
  cannot disagree with a read. A schema compiled for trees throws `IllegalStateException` rather than answer
  empty.

**A bound class refusing a value is a diagnostic, not an exception.** A constructor's own check, a bridge, or a
collection's `put` throwing for what a read hands it — a compact constructor rejecting a value, a
`ConcurrentHashMap` meeting a void one — is reported through the receiver like any other problem. Under a schema
it is `BIND_MISMATCH`, the binding disagreeing with a schema that admits the value (no verdict on the document);
with no schema the class is the contract, and it is `TYPE_MISMATCH`.

**A bound class guards its own optional lists.** An omitted optional field arrives as `null` and the binder
does not normalise it to an empty list. A *required* one never reaches the constructor at all — the read
reports `FIELD_REQUIRED` and abandons construction first — so a null guard on a required component is
guarding against something that cannot happen, and defaulting one is masking a violation the read already
caught.

A method on the class that returns an optional list component unguarded hands its caller a `null`; return
`list == null ? List.of() : list`.

## Binding profiles

One class binds several schema shapes by offering a constructor per shape, selected by an **opaque
profile name** matched by equality — never by matching the schema's field set:

```java
public record Order(String sku, int quantity, String currency) {
    @Profile(value = "api-3", fields = {"sku", "quantity"})
    public Order(String sku, int quantity) { this(sku, quantity, "AUD"); }
}

Tson v3 = Tson.builder().config(ProcessorConfig.defaults().withDataBindContext(
        DataBindContext.builder().nameBinder(…).profile("api-3").build())).build();
```

A `Tson` is one profile: a server speaking two schema versions with one class per type builds one instance
per version and routes a document to the right one (classes of their own per version need no profile: bind them
by namespace, above). Nothing derives the profile from the schema a document names — that
mapping is the application's, and it is the one thing the application knows better than this library.
Pointing a profile at the wrong version does not bind quietly: the constructor it selects is checked
against that schema's fields, and a disagreement is a `BindMismatchException`.

## The annotations (`io.ltr8.bind.annotation`)

| Annotation      | On                                  | Does                                                                  |
| --------------- | ----------------------------------- | ----------------------------------------------------------------------- |
| `@Typename`     | type                                | the schema type name this class writes itself as                      |
| `@Field("name")`| field, method, parameter            | override or supply the wire field name                                |
| `@Record`       | constructor, type                   | a hand-written class is a record; on a constructor, the one it is built through |
| `@Tuple`        | a genuine `record`                  | bind positionally (array-shaped) instead of by field name             |
| `@Union`        | type, field, method, parameter      | a choice whose variants are not discoverable as a sealed hierarchy    |
| `@Atom`         | constructor, type, method           | one scalar on the wire: a constructor or static method in, an instance method out |
| `@Transparent`  | type                                | a one-component wrapper that is framing, not shape — unwrapped both directions |
| `@Profile`      | constructor                         | which binding profiles this constructor serves                        |
| `@Unbound`      | record component, field, method, parameter | this component is the class's own; no schema field fills it    |
| `@FieldOrder`   | type                                | the wire order, when the constructor's own is not what you want       |

`DataBridge` (the two-way conversion behind a registered atom or a `@Field` bridge) and `ToData` are
interfaces in `io.ltr8.bind.bridge`, not annotations.

**A hand-written class with more than one public constructor needs `@Record` on the one it is built
through**, or the class is refused. A Java `record` needs none: its canonical constructor is the one used,
however many others it declares.

### Receiving wire annotations

Declaring a component of type `Annotations` **is** the whole opt-in — no marker annotation, no
registration:

```java
public record Person(Annotations annotations, String name) {}
```

That component is not bound from an authored field of the same name and takes no part in field
matching. `Annotation` is one `@name` / `@name:value`; an empty `value` is the valueless form.

`Annotations` serves the value a whole record was bound from. **Every other position opts in through its own
type**: `Annotated<T>` (`value()`, `annotations()`) at a scalar field, an array element or a tuple position —
`record Person(Annotated<String> name, List<Annotated<Order>> orders)` — nesting as deep as it is written, and
`AnnotatedMap<K, V>` for a map's keys, an ordinary `Map` whose `getAnnotations(key)` answers beside `get`. An
`Annotated` box equals and hashes as its value, since annotations are metadata. A position typed `String` still
binds to a plain `String`.

`Annotation.value` is `Object` because its Java form depends on how the document was read: where the
name resolves to a type in the governing schema it is that type's own bound object, and where it
resolves to nothing it is a structural node preserving what the reader could not interpret.

**Whether a class has an `Annotations` carrier is no part of whether the document conforms** — a
schema-driven read type-checks annotation *names* against the governing schema wherever they are
written, not only where the reader keeps them.

## Known rough edges

- **A class mapped by a `DataNameBinder` with no `@Typename` reads but cannot be written.**
- **`DataBindException` is checked**, on `DataBindContext`'s own descriptor API. The facade readers do
  not surface it; a hand-written binder call must handle it.
- **A `DataBindContext` is fixed at `build()`** — atoms, the name binder and the profile are all
  `DataBindContext.Builder`'s, and the built context has no mutators, so sharing one across threads is safe.
  Registering schemas concurrently through one `Tson` is still not.
