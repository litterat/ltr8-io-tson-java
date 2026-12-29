# tson-java

A Java implementation of [TSON](https://tson.io) (Typed Schema Object Notation) — a schema system with immutable, hash-pinned
schemas whose definitions are themselves data. A document names its schema, the schema names the schemas it imports;
one hash verifies the whole chain. The finishing touch, TSON's data format is a Unicode-first notation you'll
actually enjoy writing — JSON-like in shape, and not a superset of it.

> **Status: pure design, no users.** This is the first implementation of TSON, built against a working-draft
> spec (Revision 40 of the 2026 series), and it is the first real test of whether that spec resolves to one
> behaviour — which is the point of it existing. Nothing is released: there is no Maven Central artifact, no
> remote repository is configured, and every version carries `-SNAPSHOT`.
>
> **So nothing here is frozen, and correctness wins over stability every time.** A rule that turns out wrong
> gets fixed rather than kept; a name that turns out wrong gets changed rather than deprecated; a method that
> turned out to be the wrong shape gets deleted rather than wrapped. Where the *spec* turns out wrong, that
> gets fixed too — see [SPEC-FEEDBACK.md](SPEC-FEEDBACK.md). Expect the API and the format to move, and do
> not build on either without expecting to follow. See [STATUS.md](STATUS.md) for the full checklist.

**Reads from a stream, not a string.** Every facade reader takes an `InputStream` and pulls events through
it (`TsonDataStream`), so memory is proportional to nesting depth rather than document size — worth naming
now that JSON is arriving in the JDK itself, where JEP 540 states the opposite as a deliberate choice: "We
assume that input JSON documents can fit in memory … if we were to allow JSON sources such as files or
network connections, issues such as insufficient memory would be possible with large documents." Streaming
is one of four things here that JEP 540 names as non-goals; schemas, binding and collected diagnostics are
the others.

**Requires Java 25.** Two runtime dependencies, the I-Regexp engine
[`io.ltr8:ltr8-iregex`](https://github.com/ltr8-io/ltr8-iregex-java) and the Unicode identifier mechanisms
[`io.ltr8:ltr8-unicode-identifier`](https://github.com/ltr8-io/ltr8-unicode-identifier-java). **Not yet published to Maven Central** — to use it
from another project on the same machine, see [Use it from another project](#use-it-from-another-project).
Need Java 25? Quick install via [SDKMAN!](https://sdkman.io) (`sdk install java 25-tem`) or an
[Adoptium](https://adoptium.net/temurin/releases/?version=25) build.

## Getting started

The quickest way to get a feel for the *schema layer* is the `tson` command-line tool.
Clone the repo, build and install the command:

```
git clone https://github.com/litterat/ltr8-io-tson-java.git
cd ltr8-io-tson-java
./gradlew :tson-cli:installDist
export PATH="$PWD/tson-cli/build/install/tson/bin:$PATH"
```
The `tson` command-line tool can be used to provide a working example, just run the
init-example command:

```
$ tson init-example
Wrote ./person.tn and ./person-data.tn.

Try it (the data names its own schema and type, so no --type is needed):
  tson validate ./person.tn ./person-data.tn
  …
```

Here's the `person.tn` schema created. It shows a few of the basic schema features,
including records, record groups, enums and some in-built types. The `2027/41` in the
URIs is the draft year/revision marker from the spec's release scheme.

```tson
!!id:"https://example.com/2027/41/getting-started/person.tn?sha256=fd9d274defa0b9b443ede727c79e18889df526178fe3ec634f94e3a390e88560"
!!import:"https://tson.io/2027/41/m/numeric.tn?sha256=cdbb3b6dc40275dd91b617e3d3f0db1aba15fca41beefe864e140319def1a438"
!!import:"https://tson.io/2027/41/m/temporal.tn?sha256=5e147103ce35a7debd0fc724fc09253e8f06634e94a306313c45444adeeb8b21"
!!import:"https://tson.io/2027/41/m/uuid.tn?sha256=55f8f337a5591b5bbebe1b2a2111e6f5023742895fbb4214f57c7455b4880f2b"
@doc:"An example schema from `tson init-example` -- a short tour of TSON. Edit this file or person-data.tn, then re-run tson validate to see what changes."
!schema {
  role => !enum [admin member guest]

  address => {
    street: text
    city: text
    country: text
  }

  person => {
    id: uuid
    name: text
    age: int32
    role: role
    joined: date
    email?: text
    address: address
    skills: [text]
    ( phone: text | mobile: text )?
  }
}
```

The root's `!schema` tag is what makes this a schema document; the `!!import`s bring in the bundled libraries
it names types from: `numeric.tn` for `int32`, `temporal.tn` for `date` and `uuid.tn` for `uuid`, each importing the
kernel, `meta.tn`, for `text` and `enum`.

Every reference is *hash-pinned*. The `?sha256=…` on `!!id` is the schema's own content digest — its
identity is the URL, but its integrity is the hash, so this file *is* content-addressed. The digest
on each `!!import` pins the exact version of the library this schema was written against;
if a fetched `numeric.tn` doesn't hash to it, `validate`/`compile` refuse it rather than
resolve against something subtly different. Run `tson hash person.tn` any time to (re)compute the
content digest and stamp it onto `!!id` — the id line itself is excluded from the hash, so re-stamping
is stable. (Pinning is optional: drop the `?sha256=…` and a reference resolves by identity alone.)

And here's a corresponding `person-data.tn` *data* document. It's *self-describing*: the
`!!import` header names the schema it conforms to, and the leading `!person` says which type:

```tson
!!import:"https://example.com/2027/41/getting-started/person.tn"
!person {
  id: !uuid 9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09
  name: "Ada Lovelace"
  age: 30
  role: member
  joined: !date 1843-12-10
  address: {
    street: "12 Analytical Ave"
    city: "London"
    country: "UK"
  }
  skills: [ mathematics analysis "computing" ]
  mobile: "+44 20 7946 0958"
}
```

**`tson validate`** takes the files and validates the data. You pass both files; the data's `!!import`
selects `person.tn` (by its `!!id`) and its root `!person` selects the type.

```
$ tson validate person.tn person-data.tn
OK
```

Now break something — open `person-data.tn`, change `age: 30` to `age: "thirty"`, delete the `name`
line, use a `role` that isn't one of the three, or add `phone: "…"` alongside `mobile` (the group
allows at most one) — and run it again. Every problem is reported at once, with a path and a reason:

```
$ tson validate person.tn person-data.tn
[ATOM_CONSTRAINT_VIOLATION] /age: "thirty" is not a valid integer …
[FIELD_REQUIRED] /name: missing required field 'name' for 'person'
```

Then edit the *schema* `person.tn` — add a field, make one optional with `?`, change a type — and
**`tson compile`** checks it still resolves:

```
$ tson compile person.tn
OK
```

If the schema is wrong, you get **every** problem in one pass — each naming the declaration it came from
and where that declaration is in the file, the same treatment `tson validate` gives a data document:

```
$ tson compile broken.tn
[SCHEMA_ERROR] /a (5:3:132): 'a' field 'x' has an unresolved reference 'no_such_type'
[SCHEMA_ERROR] /b (6:3:159): 'b' field 'y' has an unresolved reference 'also_missing'
```

That's the whole loop, all from the shell: scaffold → edit → validate. See
[Command-line interface](#command-line-interface) below for the full command reference, and
[Reading TSON](#reading-and-writing-tson-choosing-an-entry-point) for reading TSON *from Java*.

---

## Reading and writing TSON: choosing an entry point

Two questions pick your reader: **what drives the interpretation** — the wire alone (schemaless), your
Java class, or a TSON schema — and **what you want out** — a generic tree/stream, or a bound Java object.
The write side is the mirror: a value in hand, TSON text out. The matrix:

| You have… | You want… | Use | You get |
|---|---|---|---|
| a data document + your Java class | it bound (validated if it self-describes) | **`tson.objectReader()`** | your object |
| a data document | a queryable tree (validated if it self-describes) | **`tson.treeReader()`** | a `TsonValue` tree |
| a data document + a schema you hold | it validated as a named type | **`.withSchema(uri).readAs(…)`** (or `.withImports(uris)`) on either reader | a tree / your object |
| a Java object | it as TSON text | **`tson.objectWriter()`** | a `String`, or written to a sink |
| a `TsonValue` tree | it as TSON text | **`tson.treeWriter()`** | a `String`, or written to a sink |
| either of those | it self-describing (`!!import` + root type) | **`.describing(…)`** on either writer | a document that reads back on its own |
| a data document | every problem, not the value | **`tson.validate()`** | a `List<Diagnostic>` |
| a *schema* document | every problem with the schema itself | **`tson.validateSchema()`** | a `List<Diagnostic>` |
| a data document | the value **and** every problem | **`.withDiagnostics(…)`** on either facade reader | the value + a `List<Diagnostic>` |
| a data document | only what it *declares* — before reading it | **`tson.begin(…)`** | a `TsonDocumentPeek`: its header, and the rest of the document |
| a data document | a grammar-faithful AST | **`TsonDataParser`** | a `Document` AST |
| a data document | to pull events lazily | **`TsonDataStream`** | a `TsonEvent` stream |
| nothing yet | to emit TSON without building a tree or object first | **`TsonDataEmitter`** | pushed to any `Appendable` or `ByteSink` |

`tson.treeReader()` / `tson.objectReader()` and their writer peers `tson.objectWriter()` /
`tson.treeWriter()` are the facade doors on a built `Tson`: the readers take a *self-describing* document
and validate it against the schemas its `!!import`s name as they read (several read as one namespace),
falling back to a schemaless read when it imports none — the object form also checking your target class
against the schema's root type up front. `readWithoutSchema(…)` opts a reader back out to a pure schemaless
read. When your *data* isn't self-describing but you hold the schema out of band,
`withSchema(uri).readAs(source, type)` (or `withImports(uris)` for several) supplies what the document didn't
say. A *schema* document — one whose root is tagged `!schema` — is reported as unsupported by every read but
`readAs`; `tson.validateSchema()` is its door. All of these stream their input — a large document is never
fully buffered before reading begins — and take a `String`, an `InputStream` or any `ByteSource` (a `byte[]`,
a `ByteBuffer`, a `Path`, a mapped file), where bytes already in memory are read without a copy. The writers mirror that:
`write(value, out)` takes an `OutputStream`, any `ByteSink` (a `ByteBuffer`, a channel, a file) or any
`Appendable`, and emits as it goes, with `toTson(…)` the same call over a buffer. The byte targets encode
UTF-8 here rather than through an `OutputStreamWriter`, so an unpaired surrogate is refused rather than
silently written as `?`.

A schemaless read still holds a `!type-ref` to account, since it is the only contract on offer: a built-in
name (`!uuid`, `!int32`, `!ipv4`) must sit on a scalar and satisfy that type, and any other name is
reported, exactly as `tson validate` reports it. A name is built in when a library the processor is composed with
declares it: `!date` is temporal.tn's, read by a `Tson` built with `TsonTemporal.LIBRARY` and by the `tson` command, and
an unknown type to a `Tson` built without it — so a typo like `!Uuid` doesn't quietly disable the check
you asked for. Add `withHostTypes()` to an object reader to make the classes you bind into the schema for
tags: `!order` then links to an `Order`, and `!circle` chooses that member of a sealed `Shape`, which a
schemaless bind into a sealed hierarchy needs. Add `preservingUnknownTypeRefs()` when you *want* names carried
through uninterpreted: reading the raw wire of a document whose schema you're deliberately ignoring, or
round-tripping a tree back out through `tson.treeWriter()`.

**These two readers are the whole document-reading surface.** They own the `!!import` decision, the
target-class check, and the framing that rejects trailing content. `tson.treeRegistry()`/`bindRegistry()`
and the `TsonTypeReader` they hand back for a named type are the layer underneath — useful for compiling a
schema once and inspecting it, but `TsonTypeReader` is a strict single-method interface (`T
read(TsonReadContext ctx)`) that reads *one value at a cursor* and polices nothing around it.

**Every reader and writer comes from a `Tson`**, built over the libraries whose names it reads:
`Tson.builder().build()` holds the kernel alone, and `.library(TsonUuid.LIBRARY)` adds uuid.tn and its `!uuid`. A
document importing nothing is read schemalessly (Class 1), against the wire, or your Java class, alone
(Jackson-style). That's what the examples below do. `TsonDataParser` and `TsonDataStream` are always standalone and
schemaless.

> **Try any of these without a project or build tool.** Each of the five numbered examples below is a
> runnable single-file Java 25 program in [`examples/`](examples/) that loads the library over the
> module system. Build the module path once — `./gradlew :tson:modules` — then run any of them with
> `java --module-path tson/build/modules --add-modules ALL-MODULE-PATH examples/<File>.java`.

### 1. Bind to a Java class — `TsonObjectReader`

Schemaless (Class 1). Records, `Map<K, V>`, `List<E>`, tuples, plain enums, sealed-interface unions (tagged,
under `withHostTypes()`), and the built-in vocabulary of the libraries the `Tson` is built over (`!ipv4`/`!email`
net.tn's, `!uuid` uuid.tn's, `!uint8` numeric.tn's, …) all bind with no custom code — your Java class is the shape the
data is checked against, no schema document involved:

```java
import io.ltr8.tson.Tson;
import io.ltr8.tson.internet.TsonInternet;
import io.ltr8.tson.uuid.TsonUuid;

import java.net.Inet4Address;
import java.util.UUID;

record Server(String hostname, Inet4Address address, UUID id, String contact) {}

Tson tson = Tson.builder().library(TsonInternet.LIBRARY).library(TsonUuid.LIBRARY).build();
Server server = tson.objectReader().read("""
        {
            hostname: "web-01"
            address: !ipv4 192.0.2.10
            id: !uuid 9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09
            contact: !email "ops@example.com"
        }""", Server.class);
// Server[hostname=web-01, address=/192.0.2.10, id=9f1c8e2a-…, contact=ops@example.com]
```

▶ Runnable: [`examples/ObjectBinding.java`](examples/ObjectBinding.java) —
`java --module-path tson/build/modules --add-modules ALL-MODULE-PATH examples/ObjectBinding.java`

`read` also takes an `InputStream`, streaming the file rather than buffering it whole:

```java
try (var in = Files.newInputStream(Path.of("server.tn"))) {
    Server server = tson.objectReader().read(in, Server.class);
}
```

On a mismatch it throws `ReadException` (fail-fast). To collect *every* problem in one pass instead
of stopping at the first, derive a reader with a collecting `DiagnosticsReceiver`. The read runs to the
end and hands every problem to the receiver; a document that had any comes back as `null`, in tree and
bind mode alike, because a partial value cannot say which of its parts to trust. The diagnostics, each with
a path into the document you already hold, are the answer:

```java
var problems = DiagnosticsReceiver.collecting();

Server server = tson.objectReader()
        .withDiagnostics(problems)
        .read("{ hostname: 1  address: nope }", Server.class);   // null

for (Diagnostic d : problems.diagnostics()) {
    System.out.println(d.path().orElse("") + ": " + d.message());   // /address: …
}
```

A receiver sees **every** problem with the document — a value the schema rejects, an unresolvable
`!!import`, and a document that will not lex or parse — so a collecting read never throws for a bad
document. Only a fault in the library throws past it. (Fail-fast reads still throw at the first problem;
for a base-syntax failure that is a `ReadException` carrying the diagnostic, position included.)

`withDiagnostics` returns a *new* reader and leaves the original fail-fast; it works the same on
`tson.treeReader()`, and on a read against a schema.

The two built-ins are not the interesting part. `DiagnosticsReceiver` is a plain `void
report(Diagnostic)` sink — one method — so a caller wanting neither behaviour implements it directly. It is
called as problems are found, not at the end, which is what makes streaming and capping possible at all:

```java
// Report as they arrive, and stop keeping them after twenty.
final class Capped implements DiagnosticsReceiver {
    private final List<Diagnostic> kept = new ArrayList<>();

    @Override
    public void report(Diagnostic d) {
        if (kept.size() < 20) {
            kept.add(d);
            System.err.printf("%s %s: %s%n", d.code(), d.path().orElse("/"), d.message());
        }
    }

    List<Diagnostic> diagnostics() {
        return List.copyOf(kept);
    }
}
```

A `Diagnostic` locates itself at both ends — `path()` into the document, `schemaId()` with
`schemaPointer()` into the schema that rejected it, and a position for each — so a receiver has what it
needs to render, group or route without holding on to the document.

It composes with `withSchema(…)` too, so an out-of-band read (§4 below) collects the same way:

```java
var problems = DiagnosticsReceiver.collecting();
var value = tson.treeReader().withSchema(SERVER_ID).withDiagnostics(problems).readAs(source, "server");
```

### 2. Walk a generic tree — `TsonDataParser`

No schema, no target class: parse the document into an AST you can navigate. Good for tooling,
transformation, or when you don't know the shape ahead of time.

```java
import io.ltr8.tson.compiler.TsonDataParser;
import io.ltr8.tson.compiler.ast.*;

Document doc = new TsonDataParser("{ name: \"Ada\"  tags: [a b c] }").parseDocument();
CoreValue root = doc.root().coreValue();   // RecordValue | MapValue | ArrayValue | TokenValue | …
```

▶ Runnable: [`examples/TreeWalk.java`](examples/TreeWalk.java) —
`java --module-path tson/build/modules --add-modules ALL-MODULE-PATH examples/TreeWalk.java`

### 3. Pull events lazily — `TsonDataStream`

The tier below the AST: a pull-based event stream (`RecordStart`, `FieldName`, `TokenEvent`,
`ArrayStart`, …), never materializing a tree. Memory held is proportional to nesting depth, not
document size — the right tool for very large documents or a custom consumer.

```java
import io.ltr8.tson.compiler.TsonDataStream;
import io.ltr8.tson.compiler.stream.TsonEvent;

var stream = new TsonDataStream("{ name: \"Ada\" }");
while (stream.hasNext()) {
    TsonEvent event = stream.next();   // DocumentStart, RecordStart, FieldName, TokenEvent, …
}
```

▶ Runnable: [`examples/EventStream.java`](examples/EventStream.java) —
`java --module-path tson/build/modules --add-modules ALL-MODULE-PATH examples/EventStream.java`

### 4. Validate against a schema you hold out of band — `withSchema`/`readAs`

This is where the *schema layer* comes in: a schema document declares types, and a data document is
validated against one of them. Section 5 covers the usual case, where the *document* names its own schema.
This one is for when it doesn't — you hold the schema yourself and say which type applies. `resolve`
registers the schema by its `!!id`; `withSchema` points a reader at it; `readAs` names the type:

```java
import io.ltr8.tson.Tson;
import io.ltr8.tson.numeric.TsonNumeric;
import io.ltr8.tson.tree.TsonValue;
Tson tson = Tson.builder().library(TsonNumeric.LIBRARY).build();   // the kernel, and numeric.tn for int32

String schema = """
        !!id:"https://example.com/2027/41/app/server-1.tn"
        !!import:"https://tson.io/2027/41/m/numeric.tn"
        !schema {
            server => { hostname: text  port: int32 }
        }""";

tson.resolve(schema);

TsonValue value = tson.treeReader()
        .withSchema("https://example.com/2027/41/app/server-1.tn")
        .readAs("{ hostname: \"web-01\"  port: 8080 }", "server");

value.get("hostname").asString();          // Optional[web-01] — validated against the schema
value.get("port").asInt();                 // OptionalInt[8080] — a bad port would surface as a diagnostic
```

You supply exactly what an `!!import` directive and a root type-ref would have said, and the validation is
identical either way; `withImports(List.of(…))` reads under several schemas at once, as a document importing
each would be read. `tson.objectReader().withSchema(…).readAs(source, "server", Server.class)` is the
object-binding twin, and both compose with `withDiagnostics(…)` to collect instead of throwing.

▶ Runnable: [`examples/SchemaValidation.java`](examples/SchemaValidation.java) —
`java --module-path tson/build/modules --add-modules ALL-MODULE-PATH examples/SchemaValidation.java`
(also shows collecting a diagnostic)

**Bind mode** (`TsonSchemaCompiler.bind(dataBindContext)`) produces bound Java objects the same way
`TsonObjectReader` does, but with the TSON schema — not your Java class — as the source of truth. The
full multi-stage pipeline behind this (parse → resolve → link → register → compile → read), and how a
schema importing a library is assembled, is described under [Schema pipeline](#schema-pipeline)
below.

### 5. Read a self-describing document — `tson.treeReader()`

Sections 1–4 make *you* choose the reader; this one lets the **document** choose. The
`TsonTreeReader` (or `TsonObjectReader`) a configured `Tson` hands out reads a document that names its schema
with `!!import`, resolves that schema through
your `SchemaAccess`, and validates against it — falling back to a schemaless read when the document
imports none. Several `!!import`s are read as one namespace over their closures, so the root's type may
come from any of them. It's the value-returning peer of `tson.validate`:

```java
Tson tson = Tson.builder().library(TsonNumeric.LIBRARY).config(ProcessorConfig.defaults()
        // Schemas you already hold, keyed by identity. Not `schemas::get` -- a source says "I cannot
        // supply that" by throwing, where a map returns null, for whichever identity the document names.
        .withSchemaAccess(SchemaAccess.of(SchemaSource.ofMap(   // the `server` schema from §4
                Map.of("https://example.com/2027/41/app/server-1.tn", schema))))).build();

// Self-describing: it names its own schema and root type — no other arguments needed.
TsonValue server = tson.treeReader().read("""
        !!import:"https://example.com/2027/41/app/server-1.tn"
        !server { hostname: "web-01"  port: 8080 }""");        // validated as it builds the tree

// No !!import? The same reader reads schemalessly, straight off the wire.
TsonValue raw = tson.treeReader().read("{ hostname: \"db-01\"  port: 5432 }");
```

`tson.objectReader().read(doc, Server.class)` is the object-binding twin — it additionally checks your
target class against the schema's root type up front, before reading. `readWithoutSchema(…)` opts either
one back out to a pure schemaless read.

A server loads the schemas it serves at startup (`resolve`, or a first read through its source) and then calls
`tson.lock()`, which compiles every schema it holds in both read modes, so a schema that does not compile, or a
class that does not match its type, fails at startup rather than on the first request. From then on nothing more is
loaded: a document naming any other schema is refused with `SCHEMA_NOT_PERMITTED` without a fetch, and `resolve`
and `validateSchema` throw. `lock(receiver)` reports every compile failure instead of throwing the first, and
`tson.fork()` is an unlocked instance holding the same schemas, for a schema that must not reach the shared one.

▶ Runnable: [`examples/SchemaAwareRead.java`](examples/SchemaAwareRead.java) —
`java --module-path tson/build/modules --add-modules ALL-MODULE-PATH examples/SchemaAwareRead.java`

### 6. Read the header first, then the body — `tson.begin`

Sometimes the routing decision comes *before* the read: which schema version governs this body, is this
upload a schema document or a data one, which handler gets it. [TSON-DATA] §7.1 lets streams, previews
and content sniffers classify a document from its opening bytes — `begin` is that door. It reads the
header (`!!id`, then any `!!import`s) and the root's tag — a root tagged `!schema` is a *schema* document —
and stops before the root's value:

```java
TsonDocumentPeek peek = tson.begin(text);                     // or an InputStream
if (peek.isSchemaDocument()) { … }                            // its root is tagged !schema
List<String> imports = peek.header().imports();               // route on what it names
```

To reach the tag it reads past the root's leading annotations, so a schema's document-level `@doc` is the
one value a classification parses; the root's value itself never is.

It is **total**: a header it cannot read yields nothing rather than throwing, and what it never does is
answer with a schema the document does not name — an `!!import` anywhere but the header is a parse error,
which the read that follows reports along with whatever else is wrong with the document.

**The peek keeps the rest of the document**, so nothing is rewound and nothing is re-read — which is what
makes this work on a source that can only be read once, an HTTP request body or a socket. Hand the peek to
whichever reader the header selected:

```java
TsonDocumentPeek peek = v1.begin(request.getInputStream());
Tson version = isV2(peek.header()) ? v2 : v1;      // a schema version is a bind context, so a reader
Order order = version.objectReader().read(peek, Order.class);
```

That is the shape a receiver serving two API versions wants: one schema version per `DataBindContext`, and
the choice made after the header and before the body. The continuing reader must share the policy the header
was read under — §8.2's token policy and §9.1's limits already governed those tokens — and is refused if it
does not. Only the header is buffered, never the document; a 500 KB body still streams.

▶ Runnable: [`examples/DocumentRouting.java`](examples/DocumentRouting.java) —
`java --module-path tson/build/modules --add-modules ALL-MODULE-PATH examples/DocumentRouting.java`

### Writing TSON back out — `TsonObjectWriter` / `TsonTreeWriter`

`TsonObjectWriter` is the inverse of `TsonObjectReader`: a Java object to TSON text. Mainly a debugging
aid, not a guaranteed-lossless serializer (see [CONFORMANCE.md](CONFORMANCE.md) for exactly where it's
lossy). It throws unchecked `WriteException` on failure, symmetric to the reader's
`ReadException` — no checked exceptions on either side of the object-binding pair, and one type across
both encodings, since a value an encoding cannot take is the processor's fact rather than one format's:

```java
String text = tson.objectWriter().toTson(server);
// { hostname: "web-01" address: !ipv4 "192.0.2.10" id: !uuid "9f1c8e2a-…" contact: "ops@example.com" }
```

`TsonTreeWriter` is the inverse of `TsonTreeReader`: a `TsonValue` tree back to TSON text. Because the
tree keeps each node's own type-ref, it's closer to lossless than the object writer — an
`TsonAtom(42, "int32")` writes back as `!int32 42`, so an integer width survives a read/edit/write round
trip (the object writer, holding only a bound `long`, has no way to recover it):

```java
String text = tson.treeWriter().toTson(node);
```

Both writers also take a sink, so a document never has to exist as a `String` — the write-direction mirror
of every reader taking an `InputStream`. The stream is written as UTF-8, flushed, and **not closed**: it is
the caller's, which is what makes an HTTP response body the natural case.

```java
tson.objectWriter().write(server, response.getOutputStream());   // or any OutputStream
tson.treeWriter().write(node, ByteSink.of(buffer));              // or a ByteBuffer, channel, file
tson.treeWriter().write(node, appendable);                       // or any Appendable
```

`toTson` is that method over a `StringBuilder`, for when you do want the whole document in hand.

**Self-describing output.** By default a writer emits a bare value. `describing(...)` adds the header the
readers already honour, so the document says what governs it and a receiver needs nothing out of band —
which is what makes a TSON response body self-describing in both directions:

```java
String body = tson.objectWriter().describing(schemaUri, "person").toTson(person);
// !!import:"https://example.com/person.tn"
// !person { name: "Ada" age: 36 }

tson.validate(body);            // [] — resolves the schema and the type from the bytes alone
```

A bound object carries neither fact, so the object writer takes both: `!!import` alone would produce a
document whose reader answers *"data imports a schema but has no root type-ref … to select a type"*. A
`TsonValue` already knows its own type, so `treeWriter().describing(schemaUri)` takes just the URI.
`identifiedBy(documentId)` adds `!!id`. All three are derivations — the writer you called them on is
unchanged, and a writer that was not asked for a header still writes a bare value.

A schema that types a position by an extern is described by the linked schema rather than its URI —
`tson.objectWriter().describing(tson.loader().resolveLinked(schemaUri), "person")` — so a union member at the
boundary is tagged with the name the read binds it by. That form needs the writer from the `Tson` holding the
schema, whose bind registry it reads the bindings from; a writer from another `Tson` refuses it.

---

## Status

This is the **first implementation** of TSON, built against a working-draft spec (Part 1 data format
and Part 2 schema layer, Revision 40 of the 2026 series). Part 1 and most of Part 2 — schema grammar,
resolution, linking/registration, and a compiled schema-validating reader — are implemented; some Part 2
constructs are still out of scope.

**Both the spec and this implementation are in design, and neither has users.** That is deliberate and it is
the working method: the implementation is how the spec gets tested, and where the two disagree the answer may
be a change to either. Nothing is held stable for the sake of a consumer who does not exist. Details live in
dedicated docs rather than crowding this page:

- **[STATUS.md](STATUS.md)** — the full implemented / not-yet-implemented checklist
- **[CONFORMANCE.md](CONFORMANCE.md)** — edge-case behavior where a JDK parser and the RFC/ISO standard the spec cites disagree
- **[BACKLOG.md](BACKLOG.md)** — the actively-tracked engineering backlog
- **[STRUCTURED-OUTPUT.md](STRUCTURED-OUTPUT.md)** — the target-use-case plan (LLM structured-output validation, JSON compatibility)
- **[SPEC-FEEDBACK.md](SPEC-FEEDBACK.md)** — ambiguities and errors found in the spec while implementing
- **[CLAUDE.md](CLAUDE.md)** — orientation and conventions, with the detailed per-area design notes in [design/](design/)

## Schema pipeline

The [reader table](#reading-and-writing-tson-choosing-an-entry-point) above binds data against a plain Java class
with no schema involved — that's Class 1 (§1.5), TSON's schemaless mode. Part 2 layers a schema
*system* on top: a schema document — root tagged `!schema` — declares types, which a data document importing it
can then be validated against. Turning schema source text into something a data reader can actually use goes through a
handful of well-defined stages, each with its own class, deliberately named after standard compiler
vocabulary — parse → resolve → link → register → compile → read:

1. **Parse** (`TsonSchemaParser`) — schema document text into a faithful AST (`SchemaDocument`):
   records, compositions (`&`), refinements (`!I ^`), type references, and so on. No interpretation yet —
   a name is still just a name.
2. **Desugar** (`SchemaDesugarer`) — an AST→AST rewrite turning every sugar form (`[T]`, `[T; 1..5]`,
   `[T, U]`, `{K => V}`, `(A | B)`) into the constructor application it denotes, off a fixed table. At a
   declaration's own position the form simply *is* that application; at any other type slot it is that construction
   written in place, `{ of: !meta.array { … } }`, with no entry of its own, and equal forms are one type.
3. **Resolve** (`SchemaResolver`) — one declaration at a time, the AST becomes a concrete
   value (`Top`): composition induces supertypes, flattens fields and tightens a restated
   inherited field along its three orders (Part 2 §5.8), a constructor application (`!C value`) builds an
   instance tagged with its constructor and IS-A nothing, and so on. A reference to another declaration is
   still a bare, unverified name at this point.
4. **Link** (`TsonSchemaLinker`) — the whole-schema pass: merges `!!import`s, populates `subtypes`, derives
   choice disjointness, and validates that every reference in the schema actually resolves to something.
   Produces a `TsonSchema` — proof, in the type system, that this pass has run, not a runtime flag to
   remember to check.
5. **Register** (`TsonSchemaRegistry`) — stores a linked schema under its own canonical `!!id` (only
   ever accepts a `TsonSchema` — there's no way to register something that skipped linking), so a
   later schema can find it via its own `!!import`. Once registered, a schema is locked: never
   mutated or removed.
6. **Compile** (`TsonSchemaCompiler`) — turns a registered schema's `Map<String, Top>` into
   a `TsonCompiledSchema`: real Java object references between per-type parsers rather than further
   name lookups, built once, reused for every document read against it.
7. **Read** (`TsonTypeReader`) — the compiled schema validates and binds actual TSON *data* documents
   against one of its own types — the schema-validating reader (Class 2) that a schemaless read and
   `TsonDataParser` don't attempt on their own.

`Tson.builder()` wires all of this together over the libraries you name and hands you a `Tson` whose `resolve`/`compile`
run the pipeline for you (as shown in the [reader table](#reading-and-writing-tson-choosing-an-entry-point)'s schema
example) — so you rarely touch the individual stages directly. Under the hood, resolving a schema reads each constructor
it applies (`!enum`, `!numeric.integer_type`) through the compiled form of the schema in its import closure that
declares it, or, for one the schema declares itself, through readers compiled from its entries ready so far: every
declaration is made ready in wait order, whatever order it is written in, so a constructor and its instances, or a type
and a value of it, may share a document either way round. Every name a schema writes resolves in that one namespace —
its own entries and its imports, transitively. A bundled document's root holds only what an author writes, bare
(`text`, `integer`, `boolean`, `enum`, `set`, `@doc`, `uuid`, `int32`, …); its machinery sits under a prefix and is
written by its path (`meta.record`, `meta.identifier`, `meta.type_ref`, `meta.ref<meta.record>`, `@atom.ordering`,
`net.ipv4_type`). The kernel, meta.tn, holds the structural vocabulary; the data-format libraries numeric.tn,
binary.tn, temporal.tn, net.tn, uuid.tn, http.tn and jsonpointer.tn each import it alone, with their instances at their
root (`int32`, `bytes`, `date`, `ipv4`, `uuid`, `media_type`, `json_pointer`) and their constructors under a map of
their own (`numeric.decimal_type`, `binary.bytes_type`, `temporal.date_type`, `net.ipv4_type`, `http.media_type_type`,
`jsonpointer.json_pointer_type`), uuid.tn's `uuid_type` at its root beside `uuid`; docs.tn, importing it alone too,
holds the documentation annotations at its root (`@title`, `@deprecated`, `@comment`, `@examples`).
A schema imports the libraries whose names it writes: one importing temporal.tn alone sees `date` and no `int32`. A
processor serves a library's document when it is built with that library (`Tson.builder().library(TsonTemporal.LIBRARY)`;
the `tson` command composes every one); so does policy.tn, the processor policy's vocabulary (`TsonPolicy.LIBRARY`),
whose library binds a policy document to its records. A schema reserves the prefixes and root names of every document
in its import closure (`meta`, `atom` and `unicode` with the kernel, `numeric` with numeric.tn, and so on), leaving
`record`, `identifier`, `type_ref` and `kind` free. The kernel imports nothing and applies only its own constructors, a cycle
closed by pre-loading a hand-written bootstrap (`KernelBootstrapResolver`) rather than resolving it from a document. See
[design/resolver-vocabulary-and-bootstrap.md](design/resolver-vocabulary-and-bootstrap.md) for the invariants the
bootstrap keeps.

Vocabulary of your own — a schema declaring record types or namespace types
(`api => !meta.namespace { key_type: meta.identifier  value_type: method }`) whose values other schemas hold as entries
(`orders => !api { … }`) — is a schema like any other, reached by `!!import` through the configured `SchemaAccess`.
Those values bind through the same `ProcessorConfig.withDataBindContext` as data does; where no class binds a value's
type it is held as a tree, so the schema still loads and validates, and only a schema obtained to bind refuses it.

A schema may group declarations under an entry of its own, `geo => !schema { address => { … } }`. Each member is a
declaration of the document named by its path from the root, `geo.address`, at any type position, as a data tag
(`!geo.address { … }`, `"$type": "geo.address"` in JSON) and in resolved output, which writes the map nested. Every
name resolves from the root, so inside `geo` a sibling is written `geo.address`. The default name binder looks for a
member's class in a sub-package, `geo.Address`.

## Command-line interface

The `tson-cli` module is a small, zero-dependency CLI (ajv-cli-style) for checking TSON from the shell —
no Java to write. Four commands: **`init-example`** scaffolds an example schema + data file to start
from, **`validate`** checks data files (each against the schemas its own `!!import`s name, or
schemalessly), **`compile`** checks that a
schema document itself resolves and compiles cleanly, and **`policy`** prints what this build would judge a
document by — the Unicode name/value policy and the resource limits, the two things that can make the same
document pass here and fail elsewhere.

Build and install it — the installed command is `tson`:

```
./gradlew :tson-cli:installDist
tson-cli/build/install/tson/bin/tson --help        # or -h, or `tson help`
```

(or, without installing, `./gradlew :tson-cli:run --args="compile schema.tn"`.) The examples below
write `tson` for that launcher path.

```
tson init-example [<dir>]
tson validate     [--output text|json|tson] [<policy options>] <file>...
tson compile      [--output text|json|tson] [<policy options>] <schema>
tson policy       [--output text|json|tson] [<policy options>]
tson hash         <file>
tson strip        [--keep-docs] <schema>

policy options (validate, compile, policy):
  --policy <file>               a deployment's policy document as the base; a flag beside it replaces one setting
  --identifier-policy <level>   level for identifiers (default: highly-restrictive)
  --identifier-per-segment      apply it per _/- segment rather than the whole identifier
  --identifier-scripts <A+B>    admit one script combination over the level (repeatable)
  --identifier-allow-look-alikes  drop skeleton distinctness: names in one scope may read alike
  --token-policy <level>        level for values (default: unrestricted, which scans nothing)
  --token-scripts <A+B>         the same for values (repeatable)
  --max-depth <n>               how deeply a document may nest before this refuses it (default: 64)
  --max-wait-depth <n>          the longest chain of waits resolving a schema may run (default: 64)
```

**`tson policy`** prints what this build applies — the [TSON-DATA] §8.2 restriction level for names and for
values, whether it applies per `_`/`-` segment, any script combinations specially admitted, the Unicode data
version behind them, and the resource limits of [TSON-DATA] §9.1 and [TSON-SCHEMA] §11.5 — every one stated,
nesting depth, numeric literal length and wait depth the three this build counts so far:

```
$ tson policy
identifier policy:          HIGHLY_RESTRICTIVE
token policy:               UNRESTRICTED
unicode data:               16.0
max depth:                  64
max token length:           1048576
max text length:            1048576
max numeric literal length: 128
max binary size:            16777216
max document size:          16777216
max elements:               1048576
max entries:                1048576
max fields:                 65536
max annotations:            64
max values:                 16777216
max import closure:         64
max schema entries:         65536
max alias chain:            64
max supertype chain:        64
max wait depth:             64
```

**A limit refusal is not a verdict on your document's validity.** A document nested deeper than
`--max-depth` is reported as `LIMIT_EXCEEDED` with the run's outcome `REJECTED`: this processor will not accept
it, though one configured for more would read it in full. `tson validate` exits 1, because you hold the fix —
raise the bound, or send something shallower. A schema whose entries wait on a chain of more than
`--max-wait-depth` others (each declaration read against, composing or refining the next, in one document) is
refused the same way, at the entry heading the chain.

Every `validate`/`compile` report carries the same record in its `policy` field, so a refusal is always
readable beside what produced it. The useful direction is the other one: read the policy *before* you
generate, and you never write the name that would be refused.

**The policy options change it.** A `<level>` is one of UTS #39 §5.2's six — `ascii-only`, `single-script`,
`highly-restrictive`, `moderately-restrictive`, `minimally-restrictive`, `unrestricted` — and the spelling
`tson policy` prints (`HIGHLY_RESTRICTIVE`) is accepted too, so its output is usable as its input. §8.2
requires that relaxing a rule not be *silent*, which a flag in a CI file satisfies and an environment variable
would not; `--output text` accordingly prints the policy on any run that configured one, not only on a refusal.

```
$ tson compile names.tn                                        # `id_адрес => text` refused: mixes scripts
$ tson compile --identifier-per-segment names.tn               # OK: each _-delimited segment is one script
$ tson compile --identifier-scripts Latin+Cyrillic names.tn    # OK: the combination is named
```

Reach for the *unit* or a named combination before dropping a level — both keep the rule everywhere else.
`--token-scripts` on its own raises the token level from `unrestricted` to `single-script`, since a list of
combinations is no configuration at all under a level that scans nothing; naming a level that scans nothing
*and* a relaxation is a usage error rather than a silent no-op. There is no `--token-per-segment`: `_` and `-`
are ordinary characters in a value, so a token policy has no unit at all. The flags apply to one
`Tson` per run, so a schema's declared names and your data's names are judged alike.

**A deployment that writes its policy down passes the file.** `--policy <file>` reads a data document of type
`policy.processor` (it imports `https://tson.io/2027/41/m/policy.tn`) and applies the policy it states; each
flag given beside it replaces the one setting it names (`--max-depth 9` the depth, `--identifier-policy` the
level, keeping the file's unit and scripts). A limit past what this processor holds is held at the most it
does, and `tson policy --policy <file>` prints what is applied: a file leaving `max_numeric_literal_length` at
policy.tn's 4,096 prints 1,024. `--identifier-scripts` and `--token-scripts` are not taken beside a file. A file
that is missing, not a valid `policy.processor`, or stating what this processor cannot apply (an unknown
script, a Unicode version it carries no tables for) is a usage error, exit 2. The file is named on the command
line and nothing a validated document says reaches it, so no document selects the policy it is judged under.

**`tson hash`** computes a document's content hash ([TSON-DATA] §2.2.1 — SHA-256 of every byte after
the `!!id` line) and stamps it onto the `!!id` as `?sha256=<hex>`, in place. Requires an `!!id`; the id
line is excluded from the hash, so a document can carry its own. A pinned reference is then verified on
use: if an `!!import` (a data file's or a schema's) carries `?sha256=…`, `validate`
hashes the referenced content and errors on a mismatch (the pin is matched by canonical identity, so a
pinned reference and a plain one still resolve to the same schema).

**`tson strip`** prints a schema's reading form to standard output — the same declarations in as few tokens
as the syntax allows, for a language model to read in a prompt. It drops the `!!id`, every header pin and the
documentary annotation `@doc`, shortens the spec's own library to its revision and name (`!!import:"41/numeric"`), and
puts each directive and each declaration on one line with its whitespace collapsed; other annotations and other
references stay. `--keep-docs` keeps `@doc`, for a model that should read the documentation too.
The output is valid syntax but not loadable, so the file is never rewritten.

**`validate` takes a flat list of files** and auto-classifies each as a schema (its root is tagged
`!schema`) or a data document. A data file's own `!!import` directives select which schemas it's
validated against and its root type-ref (`!person`) selects the type — the schema files are just made
available, so order doesn't matter and you can pass several of each. A data file with **no `!!import`**
is checked *schemalessly*: base syntax plus any built-in type (`!uuid`/`!int32`/`!date`/…), with a
non-built-in type-ref reported as unknown.

**`-` reads one data document from standard input**, so a generator can pipe a candidate straight in
rather than writing a temp file per attempt:

```
$ printf '!!import:"…/person-1.tn"\n!person { name: "Ada" age: 30 }\n' | tson validate person.tn -
OK
```

It reports under the name `-`, and only the bare argument `-` means stdin — a file really called `-` is
reachable as `./-`. Schemas must be files: classification opens a document a second time and a stream has
nothing to reopen, so piped input is always treated as data.

For a hand-written schema `person.tn` and a self-describing data file `ada.tn`:

```tson
!!id:"https://example.com/2027/41/app/person-1.tn"
!!import:"https://tson.io/2027/41/m/numeric.tn"
!schema {
    person => { name: text  age: int32 }
}
```

```
$ tson validate person.tn ada.tn      # ada.tn = !!import:"…/person-1.tn" !person { name: "Ada" age: 30 }
OK

$ tson validate --output json person.tn bad.tn   # bad.tn = !!import:"…/person-1.tn" !person { age: 30 }
{"outcome":"REJECTED","policy":{"identifier_policy":{"level":"HIGHLY_RESTRICTIVE","per_segment":false,
  "skeleton_distinctness":true,"permitting":[]},"token_policy":{"level":"UNRESTRICTED","permitting":[]},
  "unicode_data_version":"16.0"},
  "files":[{"file":"bad.tn","outcome":"REJECTED","errors":[{"path":"/name",
  "schema_pointer":"/person/name","schema_id":"example.com/2027/41/app/person-1.tn",
  "code":"FIELD_REQUIRED","message":"missing required field 'name' for 'person'",
  "expected":"a value for 'name'","actual":"(missing)","data_position":"2:9:63",
  "schema_position":"4:17:125"}]}],"errors":[]}

$ tson compile person.tn
OK
```

- **`--output json`/`tson` is one document per invocation**, one file or twenty: a `files` array with each
  data file's own `file`/`outcome`/`errors`, wrapped in the run's own outcome. Nothing to reassemble, and
  no branch on file count. The top-level `errors` carries only what stopped the run before any document
  was read (exit 2); a document that read but didn't validate reports inside its own entry (exit 1).
  `--output text` keeps the human-facing `# <file>` headers instead.
- **`outcome` answers "will this be accepted": `ACCEPTED`, `REJECTED` or `UNDETERMINED`**, not a `valid`
  boolean. `REJECTED` is an invalidity, or a refusal under this processor's configuration — §8.2 policy, §9.1
  limits, or a schema it will not supply — either way it will not be accepted here, and one rejection settles it
  whatever else went unjudged; each diagnostic's code says which kind it was. `UNDETERMINED` is a document
  nothing rejected but something could not judge — a schema that could not be obtained, a type with no Java
  class in this tool, a construct not implemented — and reporting it `valid: false` would assert a rejection the
  run cannot make, which is exactly what an agent acts on when it reads `if (!valid)`. A run is `REJECTED` if
  any file is, else `UNDETERMINED` if any file is.
- **Both machine formats spell one report one way** — `snake_case` keys, and a field with nothing to say
  left out rather than written `null`. That is what `tson-cli`'s own `diagnostics.tn` declares, what
  `--output tson` always emitted, and what the TypeScript CLI emits in both of its formats.
- **A diagnostic locates a problem at up to two ends** — the value in the data (`path`, `data_position`) and the
  rule in the schema (`schema_id`, `schema_pointer`, `schema_position`) — and either end may be absent. The
  schema end is the path taken through *your* schema — an `age: int32` field that violates its bound reports
  `/person/age`, not `/int32` in numeric.tn, because a pointer into a library file you didn't write and can't edit
  is not where you go to fix it (the constraint is still in `message` and `expected`). A field with nothing to
  say is omitted, never `""`, the two RFC 6901 pointers included: for a pointer `""` is the *root*, a real
  location a document-level problem genuinely carries, so a present `""` and an absent key stay apart there. A
  position is `line:column:byteOffset`, the first two 1-based and the offset counting UTF-8 bytes from 0.
  **Every field is a location, and the one fact that is not — why no schema was obtained — rides the `code`
  rather than a field beside it**: `SCHEMA_NOT_PERMITTED` and `SCHEMA_TOO_LARGE` are this deployment declining —
  a schema it does not hold and will not fetch, or one past its size cap — and so a rejection here, where
  `SCHEMA_NOT_FOUND`, `SCHEMA_UNREACHABLE` and `SCHEMA_TIMEOUT` are what could not be obtained, and only
  the last two are worth retrying. Five codes rather than one plus a reason field because which one it is is a
  *routing* question, and a code is what a consumer routes on; consumers partition the five differently (this
  CLI by whether a rerun could help, an HTTP surface by whose doing it was), so one code per reason privileges
  no partition. A §8.2 name-hygiene refusal is an ordinary diagnostic told apart by its code —
  `CONFUSABLE_NAMES`, `RESTRICTED_CHARACTER` or `RESTRICTED_SCRIPT`, one per rule — and carries nothing extra;
  what judged it rides on the envelope (below). The whole shape is declared as a real schema in `tson-cli`'s own
  `diagnostics.tn`, which `--output tson` is validated against.
- **Every report states the policy it was judged under**, once, in `policy`: the Unicode level applied to
  names and to values, whether it applies per `_`/`-` segment, any script combinations specially admitted,
  and the Unicode data version behind all three. §8.2's name rules read data the Unicode Consortium does not
  freeze, at a level *this* deployment chose, so the same document can be refused here and accepted
  elsewhere — and that is the only place the reason lives, being in neither your document nor your schema.
  `tson policy` prints the same record with no document in hand, which is the useful direction: read it
  first and you never write the name that would be refused. From the library it is
  `Tson.processorPolicy()`, or `processorPolicy()` on the reader that did the judging.
- **`expected` is the constraint that failed, not a type name** — `<= 100`, `one of (PENDING, SHIPPED,
  DELIVERED)`, `at most 10 characters`, `an RFC 3339 date-time` — so a consumer building its own message
  (an LLM repair loop, say) never has to parse `message` to recover a bound or a member list.
- **Schema selection** is entirely the data's own doing: its `!!import`s name the schemas and its root
  type-ref (`!person`) names the type. The CLI itself does no URL *fetching* — schemas come from the files
  you list, and one it can't match is `SCHEMA_NOT_PERMITTED` (exit 69): this run will not supply it, so the
  document is rejected here, though nothing says it is invalid. The
  library has fetching sources (`HttpSchemaSource`, `FileSchemaSource`); wiring one into the CLI is
  separate.
- **`--output`**: `text` (default, human-readable), `json` (for scripts/agents — the shape aligns with
  Pydantic's own `errors()`), or `tson` (the diagnostics rendered as a real, schema-validated TSON
  document — the CLI dogfooding the library).
- **Exit codes** are Unix-conventional: `0` accepted, `1` **rejected** — invalid, or refused under this run's
  policy or limits — `2` a usage error (bad arguments, an unreadable file), `69` (`EX_UNAVAILABLE`) a schema not
  obtained and a rerun will not obtain it (you didn't pass the schema file, or the reference is one this
  deployment refuses), `75` (`EX_TEMPFAIL`) a schema not obtained because a host didn't answer or timed out —
  the one worth running again, and only when nothing else needs fixing, `78` (`EX_CONFIG`) a type the schema
  needs has no Java class in this tool, and `70` (`EX_SOFTWARE`) `tson` failing to reach a verdict at all —
  either a gap (`not implemented yet: …`, whose message usually names the way to write the thing today) or a
  bug, which prints its stack trace and asks for a report. Everything above `2` is deliberately kept distinct
  from `1` so a script never reads a crash, a missing binding, or a schema it never fetched, as "your document
  is invalid" — so a script gets a clean pass/fail without parsing prose. A mixed run is lifted to whoever must
  act first — **`70` > `78` > `69` > `1` > `75`** — a gap and a missing binding before anything the runner can
  do, and a rerun last, since every other fix ends in one and a bare rerun of a rejected document is rejected
  again. `validate` collects *every* problem in a file in one pass, not just the first.

## Use it from another project

Not on Maven Central (see [Status](#status)), but the build publishes locally, which is all a project on
the same machine needs:

```
./gradlew publishToMavenLocal
```

That installs every module into `~/.m2/repository` under `io.ltr8`, with sources and javadoc jars beside
each one. A consuming Gradle build then takes an ordinary dependency:

```kotlin
repositories {
    mavenLocal()
    mavenCentral()
}

dependencies {
    implementation("io.ltr8:tson:0.41.0-SNAPSHOT")
    implementation("io.ltr8:ltr8-tson-numeric:0.41.0-SNAPSHOT")   // each library your processor is built over
}
```

`io.ltr8:tson` is the front door and pulls in the engine; each bundled library is a module of its own
(`ltr8-tson-numeric`, `ltr8-tson-temporal`, …), taken beside it for the processors built over it. Depend on a single
module directly (`io.ltr8:ltr8-internet`, say) if that is all you want. **The jars carry real `module-info.class`es**, so a
consumer works either way — plain classpath, or a `module-info.java` of its own:

```java
module my.app {
    requires io.ltr8.tson;            // Tson
    requires io.ltr8.tson.numeric;    // TsonNumeric.LIBRARY, a library a processor is built over
    requires io.ltr8.tson.compiler;   // ProcessorConfig, Diagnostic, the readers and writers
    requires io.ltr8.tson.tree;       // TsonValue
}
```

Nothing is published to a remote repository, deliberately: releasing needs signed artifacts and a fuller
POM, and that is a separate decision. For the command-line tool, `./gradlew :tson-cli:installDist` (see
[Command-line interface](#command-line-interface)).

## Requirements

- Java 25
- The external runtime dependencies are the `io.ltr8` libraries, each of its own repository and none depending on
  TSON: `ltr8-iregex`, `ltr8-unicode-identifier`, `ltr8-unicode-units`, `ltr8-internet`, `ltr8-http`, `ltr8-uuid`,
  `ltr8-datetime`, `ltr8-bytes`, `ltr8-number` and `ltr8-jsonpointer`. JUnit (Jupiter) is used for tests only.

## Build and test

```
./gradlew build     # compiles, tests, and builds the javadoc/sources jars, so doclint runs here too
./gradlew test
```

For the command-line tool, see [Command-line interface](#command-line-interface) above.

## Related

- [ltr8-io-tson-test-suite](https://github.com/litterat/ltr8-io-tson-test-suite) — language-agnostic
  conformance test vectors for any TSON implementation, including this one. If checked out as a sibling
  directory (`../ltr8-io-tson-test-suite`), `ConformanceSuiteTest` runs every vector against this
  implementation's real lexer and parser; it's skipped, not failed, if the sibling isn't present (CI
  doesn't check it out).

## License

Apache License 2.0 — see [LICENSE](LICENSE).
