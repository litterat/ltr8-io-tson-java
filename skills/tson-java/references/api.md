# Public API inventory

Module by module. Javadoc on the source is the authority where this and the code disagree; **`./gradlew
build` runs javadoc**, so a dangling `{@link}` fails the build.

Only the packages listed here are exported. JPMS enforcement is real, not convention — `tson-compiler`'s
`lexer`, `atom`, `base`, `reader`, `resolver` and `writer`, and `tson-schema`'s `schema.atom.parser`, are genuinely
unreachable from another module.

---

## `io.ltr8.tson` (module `tson`) — the front door

### `Tson`

```java
public final class Tson {
    public static Builder builder();                   // the kernel's library alone, ProcessorConfig.defaults()
    public Tson fork();             // a fork of this registry: same config and bind context, compiles afresh

    public TsonDocumentPeek begin(String|InputStream source);   // the header, before the body
    public TsonObjectReader objectReader();      // schema-aware, over this instance's bindRegistry
    public TsonTreeReader   treeReader();        // schema-aware, over this instance's treeRegistry
    public TsonObjectWriter objectWriter();      // over this instance's bindRegistry
    public TsonTreeWriter   treeWriter();
    public DataBindContext  dataBindContext();
    public ProcessorPolicy  processorPolicy();   // the §8.2 policies, the limits, the Unicode data version
    public LimitsPolicy     limitsPolicy();

    public TsonSchema resolve(String schemaText);          // parse→resolve→link→REGISTER; fail-fast
    public List<Diagnostic> validateSchema(String schemaText);   // the same, collecting — and registers when sound
    public void lock();                              // close the library, compile every held schema in both modes
    public void lock(DiagnosticsReceiver receiver);  // the same, reporting every compile failure
    public List<Diagnostic> validate(String data);
    public List<Diagnostic> validate(InputStream data);

    public TsonCompiledSchemaRegistry treeRegistry();
    public TsonCompiledSchemaRegistry bindRegistry();
    public TsonSchemaRegistry schemaRegistry();
    public TsonCompiledSchemaLoader loader();

    public static final class Builder {
        public Builder library(TsonLibrary library);         // appended: a library follows every one it imports
        public Builder libraries(List<TsonLibrary> libraries);
        public Builder config(ProcessorConfig config);
        public Tson build();   // IllegalArgumentException: one identity twice, two libraries binding one name, or
                               // one binding a kernel name; SchemaFetchException: an import no library before it
                               // holds; IllegalStateException: text not hashing to its digest
    }
}
```

`Tson.builder().build()` returns an immutable instance over a fork of a root holding its libraries' documents: a locked
registry holding meta.tn (the kernel) and each library it was given, linked once and shared by every `Tson` over the
same libraries in the same order, every registry holding a copy of each that shares its linked form. `tson.fork()` is the
per-request instance: it starts with a copy of every schema `tson` holds, and what it resolves afterwards stays its
own, so two requests may send different documents under one `!!id`.
`Tson.builder()` serves the libraries it is given and no others: `Tson.builder().library(TsonNumeric.LIBRARY)
.build()` holds meta.tn and numeric.tn, and refuses a schema importing temporal.tn as `SCHEMA_NOT_PERMITTED`; a `Tson`
reads temporal.tn's types, a schemaless `!date` included, only when built with `TsonTemporal.LIBRARY`, and one built
with no library has the kernel's names alone, so a schemaless `!uuid` is `UNKNOWN_TYPE_REF` there. A library of
one's own is `TsonLibrary.of(id, sha256, () -> text).build()` (or `of(id, sha256, anchor, resource)`, a classpath
resource; the builder also states the document's atoms as
`AtomLibrary.Builder` does), and a schema importing it loads under the default source. A library states the classes its
entries bind to, in any package: every `family` body and `binds(Class)` under the name its `@Typename` declares, and
`binds("geo.waypoint", Waypoint.class)` under the stated entry of its own document, for a class you do not own. A name
binds one class and a class one name; a class stated under a name other than its own `@Typename` is refused. Such a
library fixes those names and every name its document declares at a path:
they bind there, and one no class binds is refused. A consumer's binder answering another class for a name the library
binds fails `build()` with `IllegalArgumentException`, naming both classes: drop that binding, or build without the
library; answering the library's own class is fine. A host class it reads from string content, or states with
`scalar(Class)`, binds as one value in the `Tson`'s context. Builds over one list of libraries share one root, whatever their
config, while that list is among those built over most recently; any other links its own at `build()`.
`tson.lock()` closes the library ([TSON-SCHEMA] §10.1): it compiles every schema the instance holds in tree and bind
mode, throwing the first failure (`lock(receiver)` reports each, at its schema's root), and from then on loads
nothing. A document naming a schema it does not hold is `SCHEMA_NOT_PERMITTED`, with nothing fetched, the message
for the sender and the deployer's hint in `expected`; `resolve` and `validateSchema` throw `IllegalStateException`.
A read of a held schema is unchanged, a fork of a locked instance is unlocked, and locking twice is harmless. The
bind compile refuses a value entry no class binds, so a schema holding one fails `lock()` even where only trees are
read.
Resolution is **always bind-anchored** (meta instances bind to `schema.meta.Top`), so `resolve` takes no
mode; only the final compile picks one, which is why **the read mode is which registry you hold**.

`validate` *is* `treeReader()` with a collecting receiver — there is no second implementation to drift
from it. `validateSchema` stops at the first phase that reports anything (parse, then resolve, then
link), javac-style, so consequences of an earlier error are not reported as independent problems; and a
schema that reported anything is never registered.

---

## `io.ltr8.tson.base` (module `tson-base`) — the shared vocabulary

How a problem is stated, what this processor will admit and spend, and where it may obtain a schema.
**Every encoding reads the same values here** — [TSON-JSON] §9.4 makes JSON report in [TSON-DATA]
§8.1's four categories and add none of its own, and §10.1 gives it §9.1's bounds with the same
defaults. It is also the one module where the `Tson` prefix is dropped, since the name it would
disambiguate from here is another encoding's type in this same library.

### `ProcessorConfig`

```java
public final class ProcessorConfig {                 // io.ltr8.tson.base
    public static ProcessorConfig defaults();

    public ProcessorConfig withSchemaAccess(SchemaAccess access);      // where a schema may come from
    public ProcessorConfig withDataBindContext(DataBindContext ctx);   // which classes the types bind to,
                                                                       // data and value entries alike; bare by
                                                                       // default, the scalars added where bound

    public ProcessorConfig withProcessorPolicy(ProcessorPolicy policy);   // the whole value
    public ProcessorConfig withIdentifierPolicy(IdentifierPolicy policy); // every name, and its scopes
    public ProcessorConfig withTokenPolicy(TokenPolicy policy);          // every token a read pulls
    public ProcessorConfig withLimits(LimitsPolicy limits);               // §9.1's resource bounds

    public SchemaAccess schemaAccess();
    public DataBindContext dataBindContext();
    public ProcessorPolicy processorPolicy();
}
```

**It is a value, not a builder** — every setter returns a new instance and there is no `build()`.
Construction belongs to whichever encoding is being built: `Tson.builder().config(config)` for TSON text,
`Json.of(config, libraries)` for JSON, from the same value. The three policy components each derive from what is
already stated rather than replacing it, so a piecewise configuration and a composed one agree.

Where schemas come from is one value: `withSchemaAccess(SchemaAccess.httpSchemas(hosts…))`,
`SchemaAccess.fileSchemas(host, dir)`, or `SchemaAccess.of(source)` for one you built. The
mutual-exclusion rules among those live on `SchemaAccess.Builder`, not here.

### Schema sources

```java
public interface SchemaSource {                     // io.ltr8.tson.base.source
    String fetch(String uri);                       // throws SchemaFetchException and nothing else
    static SchemaSource registeredOnly();           // the default: refuses everything, NOT_PERMITTED
    static SchemaSource ofMap(Map<String, String> schemas);   // matched by canonical identity
}

public final class SchemaAccess {                   // a source plus the FetchPolicy governing it
    public static SchemaAccess registeredOnly();    // ProcessorConfig's default
    public static SchemaAccess of(SchemaSource source);           // the general seam
    public static SchemaAccess httpSchemas(String... hosts);      // one-call forms
    public static SchemaAccess fileSchemas(String host, Path directory);
    public static Builder builder();                // httpSchemas, fileSchemas, source, fetchPolicy

    public SchemaSource source();
    public FetchPolicy fetchPolicy();
}

public record FetchPolicy(int maxDocumentBytes, int maxCachedSchemas,
                          boolean requireContentHashPin) {
    public static FetchPolicy defaults();
    public FetchPolicy withMaxDocumentBytes(int n);      // and withMaxCachedSchemas,
                                                         // withRequireContentHashPin
    public static final int DEFAULT_MAX_DOCUMENT_BYTES = 1 << 20;
    public static final int DEFAULT_MAX_CACHED_SCHEMAS = 128;
}

public final class HttpSchemaSource implements SchemaSource, AutoCloseable {
    public static Builder builder();                // allowHost, mapHost, fetchPolicy, timeout,
                                                    // httpClient (and the three FetchPolicy
                                                    // components as short forms)
    public void preload(String... references);
    public boolean isCached(String reference);
    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(5);
}

public final class FileSchemaSource implements SchemaSource {
    public static Builder builder();                // mapHost(host, dir), fetchPolicy
    public void preload(String... references);
    public boolean isCached(String reference);
}
```

**`SchemaAccess` is the pair, and it is what `ProcessorConfig` takes** — a source with no policy has
unstated bounds and a policy with no source governs nothing, so handing them separately makes every
caller reassemble the pair. The mutual-exclusion rules among `httpSchemas`/`fileSchemas`/`source` live
on `SchemaAccess.Builder`, stated once where the access is built.

A `timeout` is deliberately not a `FetchPolicy` component: a directory has none, and a component one
implementation silently ignores is what makes a shared policy value untrustworthy. It stays
`HttpSchemaSource.Builder`'s own.

`SchemaReference` (§2.2.1's rules on what an identity may be) is **package-private** among these — shared
by both sources, nameable by neither a consumer nor another module. Neither source verifies the
`?sha256=` pin or the fetched `!!id`; the loader does both, and `requireContentHashPin` adds the one
thing it cannot — that a pin be *present*.

### Diagnostics

```java
public record Diagnostic(…) { public enum Code { … } }        // see references/diagnostics.md
public interface DiagnosticsReceiver { void report(Diagnostic d);
    static DiagnosticsReceiver throwing();
    static DiagnosticsCollector collecting(); }
public final class DiagnosticsCollector implements DiagnosticsReceiver {
    public List<Diagnostic> diagnostics();  public boolean isEmpty(); }
// The root package holds Diagnostic, the receivers, SourcePosition, SchemaReference, ProcessorConfig,
// and the exceptions whose fact is the processor's rather than one encoding's: ReadException,
// ParseException, WriteException, LimitExceededException, SchemaValidationException (and its
// SchemaRefusalException, the schema-side §8.2 refusal, whose code() is which rule fired),
// BindMismatchException, MissingBindingException, SchemaFetchException, ContentHashMismatchException.
// The classifying half stays with each encoding (TsonDiagnostics, JsonDiagnostics); the two factories on
// the record are Diagnostic.ofLimitExceeded and Diagnostic.ofRestrictedToken (a token-policy refusal).

public record Position(int line, int column, int byteOffset)   // io.ltr8.tson.compiler --
        implements SourcePosition {}                           // any encoding's own position type
                                                               // may implement SourcePosition instead
public record SchemaLocation(…)   // io.ltr8.tson.compiler -- id + pointer + position, accumulated
                                  // as a read descends
```

```java
public record ProcessorPolicy(IdentifierPolicy identifierPolicy,    // io.ltr8.tson.base.policy
                              TokenPolicy tokenPolicy,
                              LimitsPolicy limits) {   // two policies at different Unicode versions: refused
    public static ProcessorPolicy defaults();
    public String unicodeDataVersion();                // the Unicode version both policies judge by, e.g. "16.0"
    public static ProcessorPolicy of(IdentifierPolicy identifier, TokenPolicy token, LimitsPolicy limits);
    public ProcessorPolicy withIdentifierPolicy(IdentifierPolicy policy);
    public ProcessorPolicy withTokenPolicy(TokenPolicy policy);
    public ProcessorPolicy withLimits(LimitsPolicy limits);
    public ProcessorPolicy withUnicode(Unicode unicode);   // force a version, for both policies at once
}

public record LimitsPolicy(int maxDepth, /* … §9.1's other ten, then §11.5's … */
                           int maxWaitDepth) {   // io.ltr8.tson.base.policy
    public static final int DEFAULT_MAX_DEPTH = 64;
    public static final int DEFAULT_MAX_WAIT_DEPTH = 64;
    public static LimitsPolicy defaults();
    public LimitsPolicy withMaxDepth(int depth);
    public LimitsPolicy withMaxWaitDepth(int depth);   // and a with… per component
}
```

`LimitsPolicy` is §9.1's and §11.5's bounds, sixteen components; two are enforced. Nesting depth is counted by the
event stream, and a document past it is reported as `LIMIT_EXCEEDED` — not a verdict, the document perhaps being
valid and readable by a processor configured for more. Wait depth is counted as a schema resolves, and a schema past
it is refused with `LIMIT_EXCEEDED` (a `SchemaRefusalException` on a fail-fast resolve).

**What a report is read against, stated once.** [TSON-DATA] §8.2's rules read Unicode data the Consortium
does not freeze, at a level this deployment chose, so the same document can be refused here and accepted
elsewhere — and that reason is in neither the document nor the schema. `Tson.processorPolicy()` gives it, and
so does `processorPolicy()` on either read facade: a reader over a registry reads under the registry's policy, and
a schemaless reader under the one it was constructed with. A refusal carries **no** copy of its own: it is
constant for a run, and what a sender needs in order not to be refused is this record *before* it writes.
`tson policy` prints it from the shell.

### Identifier and Unicode policies

```java
public final class IdentifierPolicy {                       // io.ltr8.tson.base.policy -- §8.2's identifier policy
    public record Violation(Diagnostic.Code code, String reason) {}

    public static IdentifierPolicy of(RestrictionLevel level);    // whole name, skeleton distinctness on
    public static IdentifierPolicy defaults();                    // of(HIGHLY_RESTRICTIVE)
    public static IdentifierPolicy none();                        // judges nothing -- a synthetic source

    public IdentifierPolicy permitting(UnicodeScript... scripts);  // one more script combination admitted
    public IdentifierPolicy perSegment();                  // the level per segment, split at the profile's separators
    public IdentifierPolicy withSkeletonDistinctness(boolean on);  // mechanism 1, the look-alike rule over a scope
    public IdentifierPolicy withUnicode(Unicode unicode);  // a forced version; ProcessorPolicy.withUnicode sets both

    public RestrictionLevel level();
    public List<Set<UnicodeScript>> permittedScripts();
    public boolean isPerSegment();
    public boolean appliesSkeletonDistinctness();
    public boolean appliesIdentifierProfile();
    public Unicode unicode();
    public List<Violation> judge(String name, IdentifierProfile profile);   // the per-name rules; empty if none
    // equals/hashCode are by value: two policies configured alike are equal
}

public final class TokenPolicy {                           // §8.2's token policy: a level over whole text, no unit
    public static TokenPolicy of(RestrictionLevel level);
    public static TokenPolicy asciiOnly();
    public static TokenPolicy singleScript();
    public static TokenPolicy highlyRestrictive();
    public static TokenPolicy moderatelyRestrictive();
    public static TokenPolicy scriptsUnchecked();
    public static TokenPolicy unrestricted();             // the token default

    public TokenPolicy permitting(UnicodeScript... scripts);
    public TokenPolicy withUnicode(Unicode unicode);           // a forced version; default runtime()

    public RestrictionLevel level();                   // with permittedScripts and unicode, the whole of a policy
    public List<Set<UnicodeScript>> permittedScripts();
    public Unicode unicode();
    public boolean checksScripts();
    public Optional<String> violation(String text);
    // equals/hashCode are by value: two policies configured alike are equal
}
```

### The other `tson-base` packages

- `io.ltr8.tson.base.io` — `ByteSource`/`ByteSink`: bytes, never characters; closing releases only what was
  acquired, and closing is not flushing.
- `io.ltr8.unicode.identifier` (library `io.ltr8:ltr8-unicode-identifier`) — the Unicode mechanisms beneath it,
  TSON-free: `RestrictionLevel` (`ASCII_ONLY` … `UNRESTRICTED`, the levels both §8.2 policies state), `Normalization`
  (`NONE`, `NFC`, `NFD`, `NFKC`, `NFKD`, `NFKC_CASEFOLD`, `ASCII_CASEFOLD`; `apply(text)`, `isNormalized(text)`),
  `IdentifierProfile` (`violation(text)`), the `Violation` a check returns (`rule`, `index`, `codePoint`; `message` is
  for a person, not the contract), and `Unicode`: static `nfc(text)`, `nfkcCasefold(text)`, `isXidStart(cp)`,
  `isXidContinue(cp)`, `isIdStart(cp)`, `isIdContinue(cp)`, `isDefaultIgnorable(cp)`, `isWhitespace(cp)`,
  `isPatternWhitespace(cp)`, `joiningType(cp)`, `isVirama(cp)`, `joinerPermitted(text, index)`, `identifierProfile()`,
  a builder whose `build()` refuses an incoherent profile (`incoherence()` says why); and `runtime()` or
  `ofVersion(UnicodeVersion)` for `isIdentifierAllowed(cp)`, `skeleton(text)`, `firstCollision(names)`,
  `confusableScope()`, `restrictedCharacter(text, profile)`, `scriptExtensions(cp)` (an immutable
  `Set<UnicodeScript>`), `admits(level, text)` and `admits(level, text, from, to, alsoAdmitted)` (UTS #39 §5.2 over
  §5.1's resolved script set), `admits(level, text, profile)` and `restrictionLevel(text, profile)` (the level entire,
  characters included) and `scripts(text, from, to)` (what a refusal mixed), the version UTS #39's two tables and
  Script_Extensions answer from; the rule a level applies is that version's, as the tables are. Data never throws: an
  `int` outside 0..10FFFF has no property, and where a rule cannot hold on empty text the answer is a `Violation`;
  `null` and an index out of bounds throw.
- `io.ltr8.tson.base.diagnostics` — the rule classes whose prose and `expected` both encodings report.

---

## `io.ltr8.tson.schema.atom` (module `tson-schema`) — the built-in atom vocabulary

Which tokens each atom family accepts and what host value results, over a `String`, shared by both
encodings. The contract, `RuntimeAtom`, `AtomTypeConstructor` and their exceptions, the `AtomVocabulary` a list of
libraries' atoms make, and `CompiledAtoms` (a resolved body to its atom) are here; the kernel's constructors are in
`io.ltr8.tson.schema.atom.constructor`, and every other library's in its own module.
`!rational` and `!complex` read to `ltr8-number`'s `Rational` and `Complex` (below), the network atoms to
`ltr8-internet`'s values and the JDK's `Inet4Address`/`Inet6Address`.

```java
public final class AtomVocabulary {                 // the atoms of a list of libraries, each key stated once
    public Optional<RuntimeAtom<?, ?>> instance(String name);  // the atom a built-in name denotes
    public Optional<HostAtom> atomReading(Class<?> host);      // also atomWriting: the atom a class is read as
    … }
public sealed abstract class AtomTypeException extends RuntimeException
        permits AtomParseException, AtomValidationException { public String expected(); }
```

`IdentifierGrammar` is §7.7's name grammar: `PROFILE` (the kernel `meta.identifier`'s `IdentifierProfile`),
`validate(text)` and §8.2's `hygiene(text)`, each the violation or empty. In `tson-schema`'s `io.ltr8.tson.schema.atom`,
below every numeric parser and both engines: `DataNumbers.GRAMMAR` is §7.6's number grammar, `ltr8-number`'s
`NumberGrammar` with every switch on, the one instance every TSON reader reads through, and `NumberNarrowing` narrows an
exact `BigInteger`, `BigDecimal` or `double` to the host class a binding asks for (`narrowIntegral`,
`narrowDecimal(value, target, allowIntegralDecimals)`, `narrowApproximate`).

`AtomParseException` is a token outside the atom's grammar (`ATOM_FORM_INVALID`); `AtomValidationException`
a token that parsed and broke a declared constraint or the atom's range, a period outside 32 bits of months among them
(`ATOM_CONSTRAINT_VIOLATION`). `expected()` is the constraint that failed, never the type's name.

---

## `io.ltr8.tson.encoding` (module `tson-encoding`) — which class each schema entry binds to

Which class each schema type binds to, as both encodings' bind readers bind it, so a caller can ask ahead of any
read and get the read's answer. Asked of a compiled schema; the module exports nothing else.

```java
public record TsonTypeBinding(EntryKey key, Top definition, DataClass dataClass, EntryKey boundAs);
// boundAs: the candidate the binder bound -- the entry, an alias of a positionless one, or the constructor it is
// composed over

// on TsonCompiledSchema (tson.bindRegistry().get(uri)) and JsonCompiledSchema (json.bindRegistry().get(uri)):
public Optional<TsonTypeBinding> binding(String writtenName); // an alias or extern answers for the entry it reaches
public Optional<TsonTypeBinding> binding(EntryKey key);       // empty where nothing binds it
// IllegalStateException for a schema compiled for trees (or, TSON, by the resolution core): not "unbound"
```

`TsonSchema.entryKey(writtenName)` (in `tson-schema`) is the entry a name denotes past its alias hops and its
extern, in the schema declaring it.

A class the binder names and the context cannot describe fails the bind compile -- startup, not a read; an entry
nothing binds is absent, and reading it raises `MissingBindingException`. A parametric record is never asked of the
binder: its applications are entries of their own. Resolving a schema and reading it as a tree never describe a
class.

---

## `io.ltr8.tson.compiler` (module `tson-compiler`) — the engine

### Readers

```java
public final class TsonTreeReader {
    public TsonTreeReader(TsonCompiledSchemaRegistry tree);   // under the registry's policy, and no other; what
                                                              // tson.treeReader() builds

    public TsonTreeReader withSchema(String schemaUri);
    public TsonTreeReader withImports(List<String> imports);  // several, read as one namespace
    public TsonTreeReader withDiagnostics(DiagnosticsReceiver receiver);
    public TsonTreeReader preservingUnknownTypeRefs();
    public ProcessorPolicy processorPolicy();                 // what THIS reader judges under
    public LimitsPolicy    limitsPolicy();

    // source is String, InputStream, ByteSource (tson-base's io) or a TsonDocumentPeek
    public TsonValue    read(source);                        // honours the document's own !!imports
    public TsonDocument readDocument(source);                // + its !!id and !!imports
    public TsonValue    readWithoutSchema(source);           // String, InputStream or peek
    public TsonValue    readAs(source, String typeName);     // the one read that accepts a !schema root
    // every read but readAs reports a schema document (root tagged !schema) as unsupported
    public TsonValue    read(TsonReadContext ctx);
}

public final class TsonObjectReader {
    public TsonObjectReader(TsonCompiledSchemaRegistry bind);  // the context and policy bind's schemas link under
    // the same derivations and policy accessors, plus:
    public TsonObjectReader ignoringUnknownFields();          // schemaless only: drop, don't report
    public TsonObjectReader withHostTypes();                  // schemaless only: tags name the bound classes
    public <T> T                    read(source, Class<T> targetClass);
    public <T> TsonObjectDocument<T> readDocument(source, Class<T> targetClass);
    public <T> T                    readWithoutSchema(source, Class<T> targetClass);
    public <T> T                    readAs(source, String typeName, Class<T> targetClass);
    public <T> T                    read(TsonReadContext ctx, Class<T> targetClass);
}
```

Every derivation returns a **new** reader and leaves the original alone; derived readers share the
original's compiled-schema registry, so a schema compiles once per `Tson`, not once per reader. No reader derives
a policy: every reader is over a registry and reads under the registry's, the policy its schemas were linked under.
A document importing nothing is read schemalessly, with the built-in names of the libraries the registry holds.

`readDocument` returns what the read *established* about the document, not just its value:

```java
public record TsonDocument(Optional<String> id, List<String> imports, TsonValue root) {}   // tson-tree

public record TsonObjectDocument<T>(Optional<String> id, List<String> imports,
                                    Optional<String> rootType, T value) {}                  // tson-compiler
```

Two types rather than one: the object side needs a fourth component, `rootType`, a name a
`DataNameBinder` cannot invert, where a `TsonValue` already names its own type. Which is also why
`TsonObjectWriter.describing` takes two arguments and the tree writer's takes one.

**`requireDocumentEnd`: the pull is the point, not the assertion after it.** Nothing fails if you simply
stop reading a lazy `TsonDataStream`; pulling past the root value is what makes trailing content get
rejected. The facades do it; a caller driving the stream directly must.

### Writers

```java
public final class TsonTreeWriter {
    public TsonTreeWriter(TsonCompiledSchemaRegistry registry);   // writes the atoms its libraries declare
    public TsonTreeWriter describing(String schemaUri);      // adds !!import
    public TsonTreeWriter identifiedBy(String documentId);   // adds !!id
    public String toTson(TsonValue|TsonDocument value);
    public void   write(TsonValue|TsonDocument value, OutputStream|Appendable out);
    public void   write(TsonValue value, ByteSink sink);       // tson-base's io
}

public final class TsonObjectWriter {
    public TsonObjectWriter(TsonCompiledSchemaRegistry bind);  // bind mode; its context, never a second
    public TsonObjectWriter describing(String schemaUri, String rootTypeName);   // both, always
    public TsonObjectWriter describing(TsonSchema schema, String rootTypeName); // + tags at an extern
    public TsonObjectWriter identifiedBy(String documentId);
    public String toTson(Object|TsonObjectDocument<?> value);
    public void   write(Object|TsonObjectDocument<?> value, OutputStream|Appendable out);
    public void   write(Object value, ByteSink sink);
}
```

`describing(TsonSchema, root)` needs a writer over a bind registry (`tson.objectWriter()`) and a schema that
registry holds (`tson.loader().resolveLinked(uri)`); a schemaless writer refuses it (`IllegalStateException`), and
so does any other schema (`IllegalArgumentException`). The tags at an extern boundary are read off the registry's
compiled schemas, the bindings a read under it binds by.

The sink is written as UTF-8, **flushed and not closed** — it is the caller's, which is what makes an
HTTP response body the natural case. A document's own directives beat the writer's where it has them.
`TsonDataEmitter.typeRef` refuses a second type-ref on one value, which keeps a declared root type from
writing an unparseable document.

### Document header

```java
public final class TsonDocumentPeek {
    public static TsonDocumentPeek of(String|InputStream source);                   // total: never throws
    public static TsonDocumentPeek of(String|InputStream source, ProcessorPolicy policy);
    public TsonDocumentHeader header();
    public boolean isSchemaDocument();                                  // its root is tagged !schema
}                                   // then reader.read(peek) / readAs(peek, …) continues the same stream

public record TsonDocumentHeader(Optional<String> id, List<String> imports) {
    public static final TsonDocumentHeader NONE;
}
```

`tson.begin(source)` is `TsonDocumentPeek.of(source, tson.processorPolicy())`. The reader that continues
from a peek must judge under the same policy the header was read under, and refuses the peek if not.

§7.1's classification from the opening bytes: the header (`!!id`, then any `!!import`s), then the root's
leading annotations and its tag, never the root's value. A gigabyte document costs the same as a two-line
one (bar a large root annotation), and a document whose root value will not parse still classifies.

### Content hashing

```java
public final class TsonContentHash {
    public static String sha256(byte[] document);              // every byte past the !!id line
    public static Optional<String> sha256IfAddressable(byte[] document);  // empty: not content-addressable
    public static int contentStart(byte[] document);
    public static void verify(byte[] content, String referenceUri);
}
```

Pins are **verification metadata, not identity** — checked against the schema a reference resolves to, which
carries its document's content hash (`TsonSchema.contentHash()`, `TsonSchema.verifyPin(reference)`), on every
reference, cached or not, in both encodings; a pin on a schema with no content hash is refused. Reading the pin
back out is `SchemaReference.parse(reference).pin()`. Never invent or truncate a hash; `tson hash` stamps
one idempotently (the `!!id` line is excluded, so a document can carry its own). `parse` refuses a malformed pin
(anything but 64 lowercase hex digits) rather than reading it as absent — a truncated pin is a mistake, not an
absent one.

### Compiled schemas

```java
public sealed class TsonCompiledSchema permits TsonCompiledVocabulary {
    public TsonTypeReader<?>           get(String typeName);   // throws if there is no such entry
    public Optional<TsonTypeReader<?>> find(String typeName);
    public TsonSchema            schema();               // what it was compiled from
}

public final class TsonCompiledSchemaRegistry {
    public static TsonCompiledSchemaRegistry tree(TsonCompiledVocabularyRegistry core);
    public static TsonCompiledSchemaRegistry bind(TsonCompiledVocabularyRegistry core); // under core's config
    public TsonCompiledSchema get(String uri);
    public TsonCompiledSchema get(String uri, DiagnosticsReceiver receiver);
    public TsonCompiledSchema get(List<String> imports, DiagnosticsReceiver receiver); // one namespace, once per set
    public TsonCompiledSchema compile(TsonSchema linked);
    public TsonCompiledVocabularyRegistry core();
}

public interface TsonTypeReader<T> { T read(TsonReadContext ctx); }
```

`TsonTypeReader` is **strictly one method** — it reads one value at a cursor and polices nothing around
it. Framing and error policy live in the facades. Compilation is **eager**, so a broken entry surfaces
at compile time; an entry that cannot be built becomes an `ErrorReader` reporting `NOT_IMPLEMENTED` at
read, with two exceptions: a `BindMismatchException` fails the compile, and a
`MissingBindingException` is thrown unwrapped from its reader.

`TsonCompiledVocabularyRegistry` is the shared resolution core: it resolves/links/registers every schema, compiles
(in object-binding mode, cached per identity) only a schema whose constructors or annotation types another
schema's resolution reads through, and owns the bootstrap and §2.2.3's import-cycle guard. It verifies a fetched
document's content hash before using it; the hash then travels on the schema.

### Pipeline stages, if you need one directly

`TsonSchemaParser`, `TsonSchemaLinker`, `TsonSchemaCompiler`, `TsonDataParser`,
`TsonDataStream`, `TsonDiagnostics` (the classifiers over this engine's exceptions). Resolution is reached through
`TsonCompiledVocabularyRegistry.resolveAndLink(document, positions)`, which resolves and links a parsed document
and registers nothing.
`TsonSchemaParser`, `resolveAndLink` and `TsonSchemaLinker` each have a reporting overload that collects
every independent problem in one pass; namespace-level failures (an unloadable `!!import`, an import cycle, the
`!!id` cross-check) still throw even with a receiver. Compilation, and the lexer under
everything, are fail-fast by design.

### Exported sub-packages

- `io.ltr8.tson.compiler.ast` — the parse-preserving AST: `Document`, `DataValue`, `CoreValue` and its
  branches (`RecordValue`, `MapValue`, `ArrayValue`, `TokenValue`, `VoidValue`, `EmptyBrace`),
  `Annotation`,
  `TokenForm`.
- `io.ltr8.tson.compiler.ast.schema` — `SchemaDocument` and the schema-grammar nodes.
- `io.ltr8.tson.compiler.stream` — the Tier 2 event vocabulary: `TsonEvent` (sealed) with
  `DocumentStart`/`End`, `RecordStart`/`End`, `MapStart`/`MapArrow`/`MapEnd`, `ArrayStart`/`End`,
  `FieldName`, `TokenEvent`, `VoidEvent`,
  `EmptyBraceEvent`, `TypeRef`,
  `AnnotationStart`/`End`; `TsonEventSource`, `ListEventSource`.
- `io.ltr8.tson.compiler.config` — `ResolverBindContext` (`registerDefaults(builder, libraries)`,
  `registerAbsent(builder, libraries)`: the schema pipeline's own bind context, the libraries' scalars among it),
  `SchemaModelNameBinder` (`of(libraries)`, `extendedWith(binder, libraries)`, `over(context, libraries)`: every entry
  of meta.tn bound to the schema model by its path (`unicode.text_type` to `io.ltr8.tson.schema.unicode.TextType`),
  each name a library binding classes fixes bound to its class (`numeric.integer_type` to `IntegerType`), every
  other name to the consumer's — `over` is what `Tson.Builder.build()` builds its one context with), and
  `SourcePositionStringBridge`.

---

## `io.ltr8.tson.tree` (module `tson-tree`)

A true leaf — depends on **nothing**, not even `ltr8-bind`.

```java
public sealed interface TsonValue
        permits TsonRecord, TsonMap, TsonArray, TsonTuple, TsonAtom, TsonVoid, TsonMissing {

    default boolean isRecord() / isMap() / isArray() / isTuple() / isAtom() / isVoid() / isMissing();
    default boolean isContainer();
    default Optional<String> missingPath();          // the pointer up to the step that FAILED

    default TsonValue get(String name);              // never throws
    default TsonValue get(int index);
    default TsonValue at(String pointer);            // RFC 6901; "" is this node; malformed: JsonPointerSyntaxException
    default Map<String, TsonValue> fields();
    default List<TsonValue> elements();

    default <T> Optional<T> as(Class<T> type);       // CAST
    default Optional<String>     asString();
    default Optional<Boolean>    asBoolean();
    default Optional<Number>     asNumber();
    default Optional<BigInteger> asBigInteger();
    default Optional<BigDecimal> asBigDecimal();

    default OptionalInt    asInt();                  // CONVERT, exactness-checked
    default OptionalLong   asLong();
    default OptionalDouble asDouble();

    default TsonValue withAnnotations(List<TsonAnnotation> leading);
}

public record TsonAtom(Object value, Optional<String> typeRef, List<TsonAnnotation> annotations)
        implements TsonValue { public static TsonAtom of(Object value[, String typeRef]); }

// A name read with no schema is a TsonAtom holding its text: nothing resolves without a schema.

public record TsonDocument(Optional<String> id, List<String> imports, TsonValue root) {}
```

A `TsonDocument` is always a *data* document: a schema document (root tagged `!schema`) has the resolved-schema
model (`io.ltr8.tson.schema.meta` and its sibling packages) as its model, and a data read refuses one. Read-side
only; no builders or transforms yet.

---

## `io.ltr8.tson.schema` (module `tson-schema`)

```java
public final class TsonSchema {                      // compared by identity
    public TsonSchema(String id, List<String> imports, Namespace<Top> entries, boolean bootstrap,
                      Map<String, EntryFacts> facts, Map<String, List<Restatement>> restatements,
                      Map<String, String> entryOrigins, Map<String, Normalization> enumForms,
                      Map<String, Top> nameTypes,
                      TsonSchemaRegistry registry,           // registry: the one holding it
                      Optional<String> contentHash);         // its document's; empty: no reference may pin it
    public TsonSchema(String id, List<String> imports, Map<String, Top> entries,
                      TsonSchemaRegistry registry);          // by hand: nothing to merge, no content hash
    // An accessor per constructor argument, by its name: id(), imports(), entries(), ... registry(), contentHash()
    public void verifyPin(SchemaReference reference); // ContentHashMismatchException: a pin this schema fails
    public EntryFacts factsOf(String name);              // NONE for a name with no facts
    public Optional<SourcePosition> positionOf(String name); // absent where no source was read
    public Optional<String> constructorOf(String name);  // the constructor tag the entry's value applies
    public Optional<ApplyBody> applicationOf(String name); // the @meta.application on its key (§8.2)
    public Optional<Completion> completionOf(String name); // the @meta.completion on its key (§8.1)
    public String originOf(String entryName);       // which document declared it, transitively
    public String declaringIdentity(String entryName); // originOf, canonical: what a binder is asked within
    public List<String> dependencies();             // every schema depended on directly: imports, then externs
    public Optional<ExternTarget> externTarget(String name); // an extern's foreign schema, found in registry
    public Optional<ExternTarget.Landing> landing(String name); // the foreign entry an extern lands on, past hops
    public Normalization enumForm(String entryName); // the form an enum matches its members in; NONE if unlisted
    public Optional<Top> nameType(String entryName); // a record's name_type, where it states one
    public boolean isKernel(String entryName);      // declared by meta.tn, judged by origin
    public boolean isConstructor(String name, Top value); // IS-A the kernel's meta.top
    public Optional<NamespaceBody> namespace(String entryName); // the namespace type it is, if it is one
}

public record EntryFacts(Optional<SourcePosition> position, Annotations annotations, Optional<String> constructor) {
    public static String constructorOf(Top value);  // the constructor a value's class is the body of
}

public final class TsonSchemaRegistry implements TsonSchemaLoader {
    public TsonSchemaRegistry(ProcessorConfig config, List<TsonLibrary> libraries); // an empty root; one identity
                                                            // twice is an IllegalArgumentException
    public ProcessorConfig config();                        // what the schemas linked in it are linked under
    public List<TsonLibrary> libraries();                   // in the order given; a fork's, its root's
    public Optional<TsonLibrary> library(String uri);       // by any spelling of the identity
    public AtomVocabulary atoms();                          // the libraries' atoms; a fork's, its root's
    public TsonSchemaRegistry fork();                       // a copy of each schema, held by the fork; then apart
    public TsonSchemaRegistry fork(ProcessorConfig config); // a root's only: IllegalStateException on a fork
    public void lock();                                     // registers nothing more; still forks
    public boolean isLocked();
    public List<TsonSchema> schemas();                      // the schemas held, by canonical identity
    public TsonSchema register(TsonSchema schema);          // duplicate identity is an error; linked elsewhere,
                                                            // IllegalArgumentException; locked, IllegalStateException
    public TsonSchema registerIfAbsent(TsonSchema schema);  // the held schema if present, locked or not
    public Optional<TsonSchema> get(String uri);
    public Optional<TsonSchema> getByCanonicalIdentity(String id);
    public Optional<TsonSchema> load(String canonicalIdentity);
}

public final class TsonBundledSchemas {
    public static final String META_ID;                 // the kernel
    public static final String META_SHA256;
    public static boolean isKernel(String identity);    // meta.tn, the one kernel document, pre-loaded
    public static String fetch(String uri);             // meta.tn's text; the other bundled documents are their
                                                        // libraries' (TsonNumeric, TsonTemporal, TsonInternet,
                                                        // TsonUuid, TsonHttp, TsonPolicy)
}

public final class TsonKernel {
    public static final TsonLibrary LIBRARY;            // meta.tn's and its atoms; every list of libraries starts with it
}

public final class TsonLibrary {                        // one pre-loaded document; no equals
    public static Builder of(String id, String sha256, Supplier<String> text);
    public static Builder of(String id, String sha256, Class<?> anchor, String resource);
    public String id();                                 // as given: a reference
    public String sha256();
    public String text();
    public AtomLibrary atoms();
    public Map<String, Class<?>> bound();               // entry name -> class, family bodies and binds(...), in order
    public List<Class<?>> scalars();                    // read from STRING content, or scalar(...), in order
    public static DataBindContext.Builder registerScalars(DataBindContext.Builder builder, List<TsonLibrary> libs);
                                                        // each scalar builder registers no atom for
    public static DataBindContext withScalars(DataBindContext context, List<TsonLibrary> libs);
                                                        // context itself where it lacks none, so its cache is shared
    // Builder: family/name/reads/writes/identity/atom as AtomLibrary.Builder's, binds(Class),
    // binds(String name, Class), scalar(Class); build() refuses, naming them, binds(Class) of a class declaring no
    // @Typename, two classes under one name, one class under two, and a stated name other than the class's own
}
```

`TsonKernel.LIBRARY` (`tson-schema`, `io.ltr8.tson.schema`) is meta.tn's, the kernel's, which every list starts with.
Every other bundled document is a library of its own module, which a processor holds only when built with it and the
`tson` command composes. `TsonNumeric.LIBRARY`, of the module `ltr8-tson-numeric` (`io.ltr8.tson.numeric`), holds
numeric.tn whole (`ID`, `SHA256`, `LIBRARY`, as `TsonTemporal` below); `TsonInternet.LIBRARY`, of the module
`ltr8-tson-internet` (`io.ltr8.tson.internet`), holds net.tn whole on the same terms; `TsonBinary.LIBRARY`
(`ltr8-tson-binary`, `io.ltr8.tson.binary`, binary.tn), `TsonUuid.LIBRARY` (`ltr8-tson-uuid`, `io.ltr8.tson.uuid`,
uuid.tn), `TsonHttp.LIBRARY` (`ltr8-tson-http`, `io.ltr8.tson.http`, http.tn) and `TsonJsonPointer.LIBRARY`
(`ltr8-tson-jsonpointer`, `io.ltr8.tson.jsonpointer`, jsonpointer.tn) are on the same terms, and
`TsonDocs.LIBRARY` (`ltr8-tson-docs`, `io.ltr8.tson.docs`, docs.tn) holds the documentation annotations and no atom or
record. temporal.tn's `TsonLibrary` is `TsonTemporal.LIBRARY`, of the module `ltr8-tson-temporal`
(`io.ltr8.tson.temporal`), which holds temporal.tn whole:

```java
public final class TsonTemporal {
    public static final String ID;                      // https://tson.io/2027/41/m/temporal.tn
    public static final String SHA256;                  // its content-hash digest
    public static final TsonLibrary LIBRARY;            // the text, the five families and their atoms
}
```

`policy.tn` is the processor policy's vocabulary, every entry a member of its `policy` map — `policy.restriction_level`,
`policy.token_policy`, `policy.identifier_policy` (`level`, `per_segment`, `skeleton_distinctness`, `permitting`),
`policy.limit` (a positive `int64`), `policy.limits` and `policy.processor` — so a policy is stated in one shape; the
CLI's `diagnostics.tn` imports it for its report's `policy` field. No document selects the policy it is judged under.
Its `TsonLibrary` is `TsonPolicy.LIBRARY`, of the module `ltr8-tson-policy`
(`io.ltr8.tson.policy`), which the `tson` command composes, and it binds each entry to a class, so a `Tson` built with
it reads a policy document into them with no binding of yours, and refuses at `build()` a binder of yours answering
another class for one:

```java
public final class TsonPolicy {
    public static final String ID;                      // https://tson.io/2027/41/m/policy.tn
    public static final String SHA256;                  // its content-hash digest
    public static final TsonLibrary LIBRARY;            // the text; binds the records below, and
                                                        // policy.restriction_level to RestrictionLevel
}

// io.ltr8.tson.policy.schema -- each a policy as a document states it, built from tson-base's by from(...) and
// converted to it by toPolicy(): a limit past what LimitsPolicy holds is capped (an int count at Integer.MAX_VALUE,
// the numeric literal length at 1,024, the binary size at MOST_BINARY_SIZE), a stated unicodeDataVersion forced
// (withUnicode); an unknown script, an uncarried version or a limit below 1 is an IllegalArgumentException
public record Processor(IdentifierPolicy identifierPolicy, TokenPolicy tokenPolicy,
                        String unicodeDataVersion /* null where the document leaves it out */, Limits limits) {
    public static Processor from(ProcessorPolicy policy);
    public ProcessorPolicy toPolicy();
}
public record IdentifierPolicy(RestrictionLevel level, boolean perSegment, boolean skeletonDistinctness,
                               List<List<String>> permitting /* each script by its UAX #24 alias, Latin */);
public record TokenPolicy(RestrictionLevel level, List<List<String>> permitting);
public record Limits(long maxDepth, /* … the other fifteen, policy.limits' order … */ long maxWaitDepth);
```

`policy.limit` binds no class: a limit reads to its `int64`, a `Long`, in both modes.

A linked schema is what linking produces and every later phase reads; it holds its own namespace, the import
closure merged in, and wraps nothing. The resolver's output for one document, `TsonResolvedSchema`, is in
`io.ltr8.tson.schema.resolved`, exported to `tson-compiler` alone: no consumer holds one. `enumForms` and `nameTypes`
are what linking alone knows about the closure's names: the form each enum matches its members in, and the identifier
type each record with a `name_type` of its own judges its field names by.

`register` rejecting a duplicate identity, plus an unmodifiable `entries()`, **is** the "locked"
guarantee. A schema reference (§2.2.1) is a value, `io.ltr8.tson.base.SchemaReference`, read by
`SchemaReference.parse(text)` wherever a reference is written -- `!!id`, `!!import`, an extern's `schema` -- in any
spelling of its identity: the host a `Host` value (so `Example.COM`, `xn--bcher-kva.example` and `bücher.example`
spellings meet), the path read back from its URI spelling and NFC, the scheme no part of the value. It is an IRI
reference constrained: `http`/`https` with a host, or an absolute path bare or after `file:`; no userinfo, port,
fragment or dot-segment; no query but one `sha256=` pin of 64 lowercase hex digits. A refusal is a
`SchemaValidationException` naming the text and the rule; a reference longer than 8,192 code points is a
`LimitExceededException`. On the value: `identity()` (host plus path, the registry key), `host()`, `path()`,
`pin()`, `sameDocument(other)` (identities equal), `equals` (pins equal too), `verify(contentHash)`, `uri()` (the
US-ASCII spelling for a fetch) and `toString()` (the canonical text, which `parse` reads back as an equal value).
An identity with no host has an absolute path, so `/local/orders.tn`, `file:/local/orders.tn` and
`file:///local/orders.tn` are one identity.

The module exports `io.ltr8.tson.schema` (the above) and the resolved-schema value model — pure records, sealed
interfaces and enums, §8's `Top` and its bodies — one package per namespace its entries are declared in:
`io.ltr8.tson.schema.meta` (`Top`, `Type`, `Atom`, the constructor bodies, `Namespace`, `ValueEntry`, `TypeRef`, …),
`unicode` (`TextType`, `IdentifierType`, `RegexType`, `TextFamily`); numeric.tn's (`IntegerType`, `IntegerSize`,
`DecimalType`, `FloatType`, `RationalType`, `ComplexType`) are in `ltr8-tson-numeric`'s `io.ltr8.tson.numeric.schema`,
binary.tn's `BytesType` in `ltr8-tson-binary`'s `io.ltr8.tson.binary.schema`, temporal.tn's (`DateType`,
`DateTimeType`, `TimeType`, `DurationType`, `PeriodType`) are in `ltr8-tson-temporal`'s
`io.ltr8.tson.temporal.schema`, net.tn's (`IriType`, `UriType`, `EmailType`, `Cidr4Type`, …) in
`ltr8-tson-internet`'s `io.ltr8.tson.internet.schema`, uuid.tn's `UuidType` in `io.ltr8.tson.uuid.schema` and
http.tn's `MediaTypeType` and `MediaRangeType` in `io.ltr8.tson.http.schema`, jsonpointer.tn's `JsonPointerType` in
`io.ltr8.tson.jsonpointer.schema`. A schema
map's entry is its value: a `Type` carries its own chain (`Type.chain()`, a `TypeChain` of `parents`, `supertypes` and
`subtypes`, with accessors for each on `Type`, and `TypeChain.supertypesOf(top)` and its siblings for any value); the
application an entry is the instantiation of is the derived `@meta.application` on its key
(`TsonSchema.applicationOf`), a `meta.apply` stated as written, each argument a name (`@meta.application:{ head: pair
arguments: [box_text int32] }`); and what is not part of the value — where it was declared, its value annotations, its
constructor tag — is in `TsonSchema.facts`. The host values the atoms read to are not
here (see `tson-base`'s `atom` package and `ltr8-internet`). `Top` is sealed all the way down: `Type`, `Alias`,
`Extern`, `ValueEntry` and `IncompleteEntry`. A schema's own vocabulary is a record it declares and, where it wants a
map of them, a namespace type (`operations => !meta.namespace { key_type: meta.identifier  value_type: operation }`, a
`NamespaceBody`). An entry whose tag names such a type rather than a constructor, `api => !operations { search => { …
} }` or `create => !operation { … }`, is a **`ValueEntry`** (`type()`, `value()`) — a value, never a type, a member of
no kind — whose value is a `Namespace` for a namespace type, the consumer's own class where the bind context binds one
(by name, or by `@Typename`), or a `TsonValue` where none does. The class declares none of its references. A slot
typed by a reference (`RefBody`, spelled `meta.ref<T>`) holds what its `T` decides: over a constructor
(`request: meta.ref<meta.record>`) it binds a `TypeRef` holding a type's name (its path from the root, `geo.address`
for a member of a nested `!schema` map; an argument list, `set<text>`, is no data form and does not parse there, and a
document names the entry the schema declares for it), whose `referent()` is the value of the entry it names — a tree
read delivers the same `TypeRef`, and a `String` host receives its canonical text; over any other type (`method:
meta.ref<method>`) it binds a `ValueRef<T>` holding the qualified name as written (`orders.place_order`, an entry and
then a key of its namespace value, or a field of a record value) and the value it names (`method().get()`), or a
`String` the name -- a tree read delivers the same `ValueRef`, and a `TypeRef` host there is a bind mismatch, a value
being no type. In a schema the resolver records each with its slot as it
reads the value, and the linker judges it and delivers the value; in a data document the read judges the name in the
governing schema (`ATOM_CONSTRAINT_VIOLATION` where it reaches nothing, a type, or a value of another type) and
delivers at once. The value is the schema's own value entry's, bound or a tree as the schema holds it.

---

## `io.ltr8.bind` (module `ltr8-bind`)

```java
public class DataBindContext {
    public static Builder builder();                // lookup(Lookup), nameBinder, nameBinderAliases,
                                                    // nameBinderPackages, profile,
                                                    // registerAtom(Class[, DataBridge]), registerAtoms(List)
    public Optional<String> profile();
    public DataClass getDescriptor(Class<?> targetClass) throws DataBindException;
    public DataClass getDescriptor(Class<?> targetClass, Type parameterizedType) throws DataBindException;
    public DataClass getDescriptor(String schemaTypeName) throws DataBindException;   // the name alone
    public DataClass getDescriptor(String namespace, String schemaTypeName) throws DataBindException;
    public Supplier<DataClass> componentSource(Class<?> targetClass, Type parameterizedType);
}
```

`DataNameBinder` has one abstract method, `resolve(String name)`; `resolve(String namespace, String name)` defaults to
it, and the engine always asks that one, with the canonical identity of the schema declaring the type. `ofMap`,
`orElse`, `byNamespace(Map<String, DataNameBinder>, DataNameBinder fallback)` and `DefaultDataNameBinder` build one.

**Everything is fixed at `build()`** — atoms, the name binder and the profile are the builder's, and the
built context has no mutators.

Also exports `io.ltr8.bind.bridge` and `io.ltr8.bind.annotation` (below). See
`references/bindings.md`.

---

## `io.ltr8.bind.annotation` (module `ltr8-bind`)

`@Typename`, `@Field`, `@Record`, `@Tuple`, `@Union`, `@Atom`, `@Transparent`, `@Profile`, `@Unbound`,
`@FieldOrder`, plus `Annotations` / `Annotation` (the wire-annotation carrier) and
`Annotated` / `AnnotatedMap`. The `DataBridge` / `ToData` conversion interfaces are in `io.ltr8.bind.bridge`. See
`references/bindings.md`.

---

## `io.ltr8.iregex` (library `io.ltr8:ltr8-iregex`)

A native RFC 9485 I-Regexp engine: a library of its own, taken from Maven Central, with no dependencies.

```java
public final class IRegex {                        // immutable, thread-safe; equal by pattern and category source
    public static IRegex parse(String pattern);    // or IRegexSyntaxException; \p{..} by Character.getType
    public static IRegex parse(String pattern, IntUnaryOperator generalCategory);  // code point -> getType constant
    public boolean matches(CharSequence input);    // whole string; linear time, ReDoS-safe; a lone surrogate: false
    public String  pattern();                      // toString() returns it too
}

public final class IRegexSyntaxException extends RuntimeException {   // only from parse, never from matches
    public String description();  public String pattern();
    public int position();        // code-point index of the first code point of the construct refused
}
```

A pattern whose automaton would pass 200,000 instructions (`a{0,1000000}`) is refused at `parse`. The syntax tree
is not exported.

TSON pins its `regex` atom to I-Regexp, so this owns those semantics rather than delegating to
`java.util.regex`, a laxer superset.

---

## `io.ltr8.internet` (module `ltr8-internet`)

Network text formats, each recognised natively to its RFC — no TSON dependency, usable on its own. `tson-base`
requires it transitively, so every TSON consumer can name these. Text is a `CharSequence`, which must not change
during a call and is not retained. Every format reads it in place, copying nothing short of the value or a refusal,
and every entry point but `Host`'s and `Iri`'s statics has a ranged form `(CharSequence text, int from, int to)` over
`[from, to)`: an `IndexOutOfBoundsException` for a range outside the text, and a refusal's `index()` into `text`, not
the range. The function forms also read a range of a `byte[]` as UTF-8, every index then counting octets.

```java
public record Iri(String text, Optional<String> scheme, Optional<Authority> authority, String path,
                  Optional<String> query, Optional<String> fragment) {
    public enum Grammar { URI, IRI }                 // RFC 3986 URI-reference, or RFC 3987 IRI-reference
    public static Iri parse(CharSequence text, Grammar grammar);   // or IriSyntaxException
    public static Optional<Iri> tryParse(CharSequence text, Grammar grammar);
    public static boolean isValid(CharSequence text, Grammar grammar);
    public static IriReferenceParser.Builder uriParser();     // iriParser() alike: the grammar is the entry point
    public static Iri of(CharSequence text, int from, int to, int schemeEnd, int userinfoEnd, int hostFrom,
            int hostTo, Host.Kind hostKind, int portAt, int pathFrom, int queryAt, int fragmentAt);  // an IriValue
    public boolean isRelative();                     // no scheme
    public URI toJavaUri();                          // or JavaUriConversionException where RFC 2396 cannot hold it
    public Optional<URI> tryToJavaUri();             // either grammar; space-like ucschars percent-encoded
    public static Iri fromJavaUri(URI uri, Grammar grammar);  // the URI's toString(), or IriConversionException
    public static Optional<Iri> tryFromJavaUri(URI uri, Grammar grammar);  // toJavaUri() gives back an equal URI
}                                                    // equal exactly when the texts are

public sealed interface CidrNetwork permits CidrInet4Network, CidrInet6Network {
    byte[] prefix();  int prefixLength();  int familyBits();  boolean hostBitsAreZero();  String text();
    boolean contains(byte[] address);  boolean contains(CidrNetwork other);  boolean overlaps(CidrNetwork other);
}
public record CidrInet4Network(byte[] prefix, int prefixLength) implements CidrNetwork {  // CidrInet6Network alike
    public static CidrInet4Network parse(CharSequence text);    // or CidrSyntaxException; host bits not judged
    public static Optional<CidrInet4Network> tryParse(CharSequence text);
    public static boolean isWellFormed(CharSequence text);      // each also ranged: (text, from, to)
    public static CidrInet4Network of(int address, int prefixLength);  // CidrInet6Network.of(long high, long low, int)
    public static int writeText(int address, int prefixLength, byte[] out, int at);  // the end; IPv4's also into a
                                                     // StringBuilder: (address, prefixLength, StringBuilder)
    public static CidrNetworkParser.Builder<CidrInet4Network> parser();
    public boolean contains(Inet4Address address);
}

public final class InternetAddress {                 // functions, not a value
    public static Inet4Address parseIpv4(CharSequence text);   // or InternetAddressSyntaxException
    public static Optional<Inet4Address> tryParseIpv4(CharSequence text);  public static boolean isIpv4(CharSequence text);
    public static Inet6Address parseIpv6(CharSequence text);   // always Inet6Address, an IPv4-mapped one included
    public static Optional<Inet6Address> tryParseIpv6(CharSequence text);  public static boolean isIpv6(CharSequence text);
    // each of the six also ranged: parseIpv4(CharSequence text, int from, int to), ...
    public static String text(Inet4Address address);    // dotted-quad
    public static String text(Inet6Address address);    // RFC 5952
    public static Inet4Address inet4Address(int address);           // from the bits a value function receives
    public static Inet6Address inet6Address(long high, long low);   // an IPv4-mapped one an Inet6Address too
    public static int writeIpv4(int address, byte[] out, int at);   // the end; IndexOutOfBounds before writing
    public static int writeIpv6(long high, long low, byte[] out, int at);  // RFC 5952
    public static void writeIpv4(int address, StringBuilder out);   // IPv6 has none: append text(), as fast
    public static InternetAddressParser.Builder<Inet4Address, CidrInet4Network> ipv4Parser();  // ipv6Parser() alike
}

// The caller's functions: the value from the numbers, and a refusal answered as arguments, never an exception.
@FunctionalInterface public interface Inet4AddressValue<T> { T of(int address); }   // network order
@FunctionalInterface public interface Inet6AddressValue<T> { T of(long high, long low); }
@FunctionalInterface public interface Inet4AddressRefusal<T> {     // Inet6AddressRefusal alike, (long high, long low)
    T syntax(CharSequence text, int from, int to, InternetAddressSyntaxException.Reason reason, int index);
    default T constraint(CharSequence text, int from, int to, InternetAddressConstraintException.Constraint c,
            int address);                            // throws as throwing() does unless overridden
    static <T> Inet4AddressRefusal<T> throwing();    // the library's own exceptions, as parse throws them
}
// CidrInet4NetworkValue<T> { T of(int address, int prefixLength); }, CidrInet6NetworkValue (long, long, int), and
// CidrInet4NetworkRefusal / CidrInet6NetworkRefusal with CidrSyntaxException.Reason and the prefix length, alike.
@FunctionalInterface public interface MacAddressValue<T> { T of(long address); }   // the low 48 or 64 bits
@FunctionalInterface public interface MacAddressRefusal<T> {
    T syntax(CharSequence text, int from, int to, int bits, MacAddressSyntaxException.Reason reason, int index);
    static <T> MacAddressRefusal<T> throwing();
}
// The names': the value from the boundaries in the text (-1 where absent), never a built object.
@FunctionalInterface public interface HostNameValue<T> { T of(CharSequence text, int from, int to, boolean idn); }
public interface HostValue<T> {                      // a host's three: name as HostNameValue, ipv4(int), ipv6(long, long)
    static <T> HostValue<T> of(HostNameValue<? extends T> name, Inet4AddressValue<? extends T> ipv4,
            Inet6AddressValue<? extends T> ipv6);
}
@FunctionalInterface public interface IriValue<T> {  // an IP literal's host without its brackets; kind null, no authority
    T of(CharSequence text, int from, int to, int schemeEnd, int userinfoEnd, int hostFrom, int hostTo,
            Iri.Host.Kind hostKind, int portAt, int pathFrom, int queryAt, int fragmentAt);
}
@FunctionalInterface public interface MailboxValue<T> { T of(CharSequence text, int from, int to, int at); }
@FunctionalInterface public interface HostRefusal<T> {   // HostNameRefusal adds constraint(text, from, to, Constraint)
    T syntax(CharSequence text, int from, int to, HostSyntaxException.Reason reason, int index);
    static <T> HostRefusal<T> throwing();
}
@FunctionalInterface public interface IriRefusal<T> {
    T syntax(CharSequence text, int from, int to, IriSyntaxException.Reason reason, int index);
    default T constraint(CharSequence text, int from, int to, IriConstraintException.Constraint c, int schemeEnd);
    static <T> IriRefusal<T> throwing(Iri.Grammar grammar);   // the grammar words the refusal
}
@FunctionalInterface public interface MailboxRefusal<T> {     // options only widen: no constraint
    T syntax(CharSequence text, int from, int to, MailboxSyntaxException.Reason reason, int index);  // index -1: none
    static <T> MailboxRefusal<T> throwing();
}
// HostSyntaxException.detail(text, from, to, reason, index) and IriSyntaxException.detail(text, from, to, grammar,
// reason, index) word a refusal a function was handed as the exception's detail() would.
// HostName.value() and Mailbox.value() build the library's value; a parse given one does not judge twice.

// Bound once, immutable: T read(CharSequence text); also (text, from, to) and (byte[] text, int from, int to).
public final class InternetAddressReader<T> { … InternetAddressParser<?, ?> parser(); }
public final class CidrNetworkReader<T> { … CidrNetworkParser<?> parser(); }
public final class MacAddressReader<T> { … }
public final class HostNameReader<T> { … HostNameParser parser(); }   // IriReader, MailboxReader alike; HostReader
                                                     // (from Host.reader(HostValue, HostRefusal)) has no parser()

// The configurable parsers: immutable, thread-safe; parse throws the syntax exception, or the constraint one
// when the text is of the format and an option refuses it. tryParse/isValid answer either refusal without one.
public final class IriReferenceParser {
    public static final IriReferenceParser URI_REFERENCE;      // no option set; IRI_REFERENCE alike
    Iri parse(CharSequence text);  Optional<Iri> tryParse(CharSequence text);  boolean isValid(CharSequence text);
    // each also ranged; and <T> T parse(text, IriValue<T>, IriRefusal<T>), ranged, of a byte[]; reader(value, refusal)
    Optional<IriConstraintException.Constraint> violation(Iri value);
    // ALLOW_RELATIVE, SCHEMES, ALLOW_FRAGMENT, in that order
    Iri.Grammar grammar();  List<String> schemes();  boolean allowRelative();  boolean allowFragment();
    // Builder: schemes(Collection<String>) -- unset admits every scheme, empty none (build() refuses it), compared
    // without ASCII case, and a reference with no scheme is outside a list -- allowRelative(boolean),
    // allowFragment(boolean), build()
}
public final class HostNameParser {
    public static final HostNameParser ANY;                     // no option set
    HostName parse(CharSequence text);  Optional<HostName> tryParse(CharSequence text);
    boolean isValid(CharSequence text);
    // each also ranged; <T> T parse(text, HostNameValue<T>, HostNameRefusal<T>), ranged, of a byte[]; reader(…)
    Optional<HostNameConstraintException.Constraint> violation(HostName name);   // ALLOW_IDN
    boolean allowIdn();
    // Builder: allowIdn(boolean), true by default, build()
}
public final class InternetAddressParser<A extends InetAddress, N extends CidrNetwork> {
    public static final InternetAddressParser<Inet4Address, CidrInet4Network> IPV4;   // no option set; IPV6 alike
    A parse(CharSequence text);  Optional<A> tryParse(CharSequence text);  boolean isValid(CharSequence text);
    // each also ranged: A parse(CharSequence text, int from, int to), ...
    Optional<InternetAddressConstraintException.Constraint> violation(A address);   // WITHIN, EXCLUDING
    <T> T parse(CharSequence text, Inet4AddressValue<T> value, Inet4AddressRefusal<T> refusal);  // Inet6… alike
    // also (text, from, to, value, refusal) and (byte[] text, from, to, value, refusal), read in place; a function of
    // the other family is an IllegalArgumentException
    <T> InternetAddressReader<T> reader(Inet4AddressValue<T> value, Inet4AddressRefusal<T> refusal);  // Inet6… alike
    List<N> within();  List<N> excluding();
    // Builder: within(List<N>), excluding(List<N>), build() -- an empty within admits nothing and is refused,
    // an empty excluding excludes nothing
}
public final class CidrNetworkParser<N extends CidrNetwork> {   // host bits are always judged
    public static final CidrNetworkParser<CidrInet4Network> IPV4;                      // no option set; IPV6 alike
    N parse(CharSequence text);  Optional<N> tryParse(CharSequence text);  boolean isValid(CharSequence text);
    // each also ranged: N parse(CharSequence text, int from, int to), ...
    Optional<CidrConstraintException.Constraint> violation(N network);
    // ZERO_HOST_BITS, MIN_PREFIX, MAX_PREFIX, WITHIN (subnet of one), EXCLUDING (overlaps one), judged in that order
    <T> T parse(CharSequence text, CidrInet4NetworkValue<T> value, CidrInet4NetworkRefusal<T> refusal);  // as above
    <T> CidrNetworkReader<T> reader(CidrInet4NetworkValue<T> value, CidrInet4NetworkRefusal<T> refusal);
    OptionalInt minPrefix();  OptionalInt maxPrefix();  List<N> within();  List<N> excluding();
    // Builder: minPrefix(int), maxPrefix(int), within(List<N>), excluding(List<N>), build() -- IllegalArgumentException
    // naming the option for a bound outside 0 to the family's width, minPrefix above maxPrefix, or an empty within
}

// Each an IllegalArgumentException; reason()/index() and constraint() are the same in every port, the message is not.
public final class InternetAddressSyntaxException { Reason reason(); int index(); }
// UNEXPECTED_CHARACTER, UNEXPECTED_END, LEADING_ZERO, OCTET_ABOVE_255, OCTET_COUNT, GROUP_TOO_LONG, GROUP_COUNT,
// SECOND_COMPRESSION
public final class CidrSyntaxException { Reason reason(); int index(); }
// SLASH, PREFIX_LENGTH, PREFIX_ABOVE_WIDTH, ADDRESS (getCause() is the InternetAddressSyntaxException)
public final class MacAddressSyntaxException { Reason reason(); int index(); }   // DIGIT, SEPARATOR, LENGTH
public final class HostSyntaxException { Reason reason(); int index(); String text(); String detail();
    Optional<Idna.Violation> idnaViolation(); }      // for CHARACTER_NOT_PERMITTED and BIDI_RULE
// EMPTY, PERCENT_ENCODED, TRAILING_DOT, EMPTY_LABEL, NOT_AN_A_LABEL, LABEL_CHARACTER, LABEL_HYPHEN, RESERVED_HYPHENS,
// NOT_NFC, LEADING_COMBINING_MARK, CHARACTER_NOT_PERMITTED, LABEL_TOO_LONG, LAST_LABEL_DIGIT, BIDI_RULE,
// NAME_TOO_LONG, ZONE_IDENTIFIER, NOT_IPV6, NOT_IPV4
public final class IriSyntaxException { Reason reason(); int index(); String text(); String detail(); }
// NON_ASCII (said first under the URI grammar), CHARACTER, PERCENT_ENCODING, PRIVATE_USE, NOT_UCSCHAR,
// UNCLOSED_IP_LITERAL, AFTER_IP_LITERAL, IPV6_ADDRESS, IP_FUTURE, PORT, COLON_IN_FIRST_SEGMENT
// detail() is the sentence naming what is wrong and the fix, for people: it is not the contract
public final class InternetAddressConstraintException { Constraint constraint(); InetAddress address(); }
public final class CidrConstraintException { Constraint constraint(); CidrNetwork network(); }
public final class HostNameConstraintException { Constraint constraint(); HostName hostName(); }
public final class IriConstraintException { Constraint constraint(); Iri iri(); }
public final class IriConversionException { URI javaUri(); Iri.Grammar grammar(); IriSyntaxException getCause(); }

public final class MacAddress {                      // functions, not a value; mac and eui64 compare by octets
    public static byte[] parseEui48(CharSequence text);    // six octets, or MacAddressSyntaxException
    public static Optional<byte[]> tryParseEui48(CharSequence text);  public static boolean isEui48(CharSequence text);
    public static byte[] parseEui64(CharSequence text);    // eight octets; tryParseEui64, isEui64 alike
    // each also ranged: parseEui48(CharSequence text, int from, int to), ...; one width never reads the other
    public static <T> T parseEui48(CharSequence text, MacAddressValue<T> value, MacAddressRefusal<T> refusal);
    // also (text, from, to, value, refusal) and (byte[] text, from, to, value, refusal); parseEui64 alike
    public static <T> MacAddressReader<T> eui48Reader(MacAddressValue<T> value, MacAddressRefusal<T> refusal);
    public static int writeEui48(long address, byte[] out, int at);  // RFC 9542 §1.1: 00-00-5E-00-53-01, the end
    // writeEui64 alike; no StringBuilder form: HexFormat's is faster
}

public final class Mailbox {                         // RFC 5321: dot-atom-text local part of <= 64 octets, "@",
    public static Mailbox parse(CharSequence text);  // a HostName domain in ASCII; or MailboxSyntaxException
    public static Optional<Mailbox> tryParse(CharSequence text);  public static boolean isValid(CharSequence text);
    // each also ranged: parse(CharSequence text, int from, int to), ...; isValid allocates nothing
    public static MailboxParser.Builder parser();  public static MailboxValue<Mailbox> value();
    public String localPart();  public String domain();   // as written; equal exactly when the texts are
}
public final class MailboxParser {                   // the forms of HostNameParser; email reads with the first option
    public static final MailboxParser SMTP;           // no option set: Mailbox's own
    boolean allowDotAtomDomain();                    // the domain any dot-atom-text, no length limit (RFC 5322)
    boolean allowInternationalized();                // atext also UTF8-non-ascii, U-labels in a host-name domain
}
public final class MailboxSyntaxException { Reason reason(); int index(); }
// MISSING_AT, SECOND_AT, EMPTY_LOCAL_PART, EMPTY_DOMAIN, EMPTY_ATOM, CHARACTER, LOCAL_PART_TOO_LONG (index -1),
// DOMAIN (where HostName refuses it), DOMAIN_TOO_LONG (index -1); quoted parts, literals, comments always refused

public sealed interface Host permits HostName, Host.Address {   // what !host reads to
    String text();                                   // canonical: U-labels, dotted-quad, RFC 5952 unbracketed
    static Host parse(CharSequence text);            // a name, IPv4, or IPv6 bare or in brackets; or HostSyntaxException
    static Optional<Host> tryParse(CharSequence text);  static boolean isValid(CharSequence text);
    static <T> T parse(CharSequence text, HostValue<T> value, HostRefusal<T> refusal);  // ranged, byte[]; reader(…)
    record Address(InetAddress address) implements Host { }   // equal by family and octets
}
public final class HostName implements Host {        // what !hostname reads to; IDNA2008, nothing mapped
    public static HostName parse(CharSequence text); // either label form, ASCII case folded; or HostSyntaxException
    public static Optional<HostName> tryParse(CharSequence text);  public static boolean isValid(CharSequence text);
    public static HostNameParser.Builder parser();  public static HostNameValue<HostName> value();
    // parse, tryParse, isValid each also ranged
    public String unicode();  public String ascii();  public boolean isIdn();   // equal by name
}
public final class Idna {                            // IDNA2008's mechanisms over one label, the JDK's Unicode version
    public enum Property { PVALID, CONTEXTJ, CONTEXTO, DISALLOWED, UNASSIGNED }
    public record Violation(Rule rule, int index, int codePoint, String message) {   // index, codePoint -1 if none
        public enum Rule { DISALLOWED_CHARACTER, UNASSIGNED_CHARACTER, CHARACTER_OUT_OF_CONTEXT,
                           BIDI_RULE_1, BIDI_RULE_2, BIDI_RULE_3, BIDI_RULE_4, BIDI_RULE_5, BIDI_RULE_6 } }
    public static Property property(int codePoint);                     // RFC 5892's derived property
    public static boolean permitted(String label, int index);           // the property, and Appendix A's rule
    public static Optional<Violation> characterViolation(String label); // the first character not permitted
    public static boolean hasRightToLeft(String label);                 // makes the name a bidi one (RFC 5893)
    public static Optional<Violation> bidiViolation(String label);      // RFC 5893's six conditions
    public static Optional<String> encodePunycode(String text);         // RFC 3492, without the xn-- prefix
    public static Optional<String> decodePunycode(String encoded);      // empty where it is not Punycode
}
```

`Iri` is the value the four URI atoms read to. `InternetAddress` is strict where `java.net.InetAddress` is not (no
`0177.0.0.1`, no BSD short forms) and builds the JDK's value from the octets it read; `!ipv4`/`!ipv6` read through it,
their `within`/`excluding` facets the options of an `InternetAddressParser`, and `!cidr4`/`!cidr6`'s facets those of a
`CidrNetworkParser`, each through a reader bound to the refusal of `ltr8-tson-internet`'s own exceptions, as `!mac`
and `!eui64` read through an `EuiFormat` of their width, `!hostname`'s `refuse_idn` that of a `HostNameParser`, and
the URI and IRI atoms' `schemes`, `refuse_relative` and `refuse_fragment` those of an `IriReferenceParser`, each read
through a bound reader too, `!host` through a `HostReader`, and `!host_port` and `!uri_template` through a
`HostPortFormat` and a `UriTemplateFormat`: `!host_port`'s facets are its format's options, and of `!uri_template`'s
only `max_level` is, its `text_type` facets judged beside the format as the IRI atoms' are. `!email` keeps [TSON-DATA]
§5.5's `dot-atom "@" dot-atom` through a `MailboxParser` with `allowDotAtomDomain`, so its domain is not judged as a
host name. `Idna` is the mechanisms `HostName` applies, not the protocol: the `xn--` prefix, hyphens and lengths are
`HostName`'s, and its checks take a label already in NFC.
---

## `io.ltr8.http` (module `ltr8-http`)

```java
public final class MediaType {                       // what !media_type reads to; RFC 6838, RFC 9110 parameters
    public static MediaType parse(CharSequence text); // or MediaTypeSyntaxException; a media range is refused
    public static Optional<MediaType> tryParse(CharSequence text);  public static boolean isValid(CharSequence text);
    public static MediaTypeParser.Builder parser();
    public static boolean isRestrictedName(CharSequence name);   // RFC 6838 §4.2: 1-127, first a letter or digit
    public static MediaType of(CharSequence text, int from, int to, int slash, int subtypeEnd);  // a MediaTypeValue
    public String type();  public String subtype();  public Optional<String> suffix();
    public Map<String, String> parameters();         // names lowercase and sorted; charset's value folded
}                                                    // equal by value; toString() is the canonical text
public final class MediaTypeParser {                 // immutable; names compared without case
    public static final MediaTypeParser ANY;         // no option set: parameters allowed, any type, any suffix
    public MediaType parse(CharSequence text);       // or MediaTypeSyntaxException, MediaTypeConstraintException
    public Optional<MediaType> tryParse(CharSequence text);  public boolean isValid(CharSequence text);
    public Optional<MediaTypeConstraintException.Constraint> violation(MediaType mediaType);
    public <T> T parse(CharSequence text, MediaTypeValue<T> value, MediaTypeRefusal<T> refusal);  // the caller builds
    public <T> MediaTypeReader<T> reader(MediaTypeValue<T> value, MediaTypeRefusal<T> refusal);  // the two bound once
    // ALLOW_PARAMETERS, TYPES, SUFFIXES, judged in that order; a suffix admits ...+suffix and the subtype that is
    // the suffix
    public boolean allowParameters();  public List<String> types();  public List<String> suffixes();
    // Builder: allowParameters(boolean), types(...), suffixes(...), build() -- IllegalArgumentException naming the
    // option for an empty types or suffixes, a suffix holding '+', or a name that is not an RFC 6838 restricted-name
}
public interface MediaTypeValue<T> {                 // type [from, slash), subtype [slash + 1, subtypeEnd)
    T of(CharSequence text, int from, int to, int slash, int subtypeEnd);   // MediaType::of is one
}
public interface MediaTypeRefusal<T> {               // functional on syntax; returns the result or throws
    T syntax(CharSequence text, int from, int to, MediaTypeSyntaxException.Reason reason, int index);
    default T constraint(CharSequence text, int from, int to, Constraint c, int slash, int subtypeEnd);  // throws
    static <T> MediaTypeRefusal<T> throwing();       // the library's exceptions, as parse throws them
}
public final class MediaTypeReader<T> { T read(CharSequence text); MediaTypeParser parser(); }  // immutable
public final class HeldMediaTypes implements MediaTypeValue<MediaType> {  // returns the instance held on a match
    public static final HeldMediaTypes COMMON;       // IANA-registered types APIs and servers exchange most
    public static HeldMediaTypes holding(Collection<MediaType> mediaTypes);  // and (MediaType...); the first of equals
    public MediaType parse(CharSequence text);       // MediaType.parse, the held instance where the value equals one
    public MediaType parse(CharSequence text, int from, int to);
    public Set<MediaType> mediaTypes();              // a match is equality: case, spacing, quoting, order ignored
}

// Each an IllegalArgumentException; reason()/index() and constraint() are the same in every port, the message is not.
public final class MediaTypeSyntaxException { Reason reason(); int index(); String text(); String detail(); }
// static String detail(text, from, to, reason, index): the sentence, from what MediaTypeRefusal.syntax receives
// NO_SLASH, MEDIA_RANGE, TYPE_LENGTH, TYPE_CHARACTER, SUBTYPE_LENGTH, SUBTYPE_CHARACTER, TRAILING_WHITESPACE,
// SEPARATOR, PARAMETER_NAME, UNCLOSED_QUOTE, QUOTED_PAIR, QUOTED_CHARACTER, NO_VALUE, DUPLICATE_PARAMETER
public final class MediaTypeConstraintException { Constraint constraint(); MediaType mediaType(); }

public final class MediaRange {                      // what !media_range reads to: one element of Accept
    public String type();  public String subtype();  // lowercase, or "*"
    public Map<String, String> parameters();         // as a media type's, without the weight
    public int weight();                             // q in thousandths, 0 to 1000; 1000 where absent
    public boolean matches(MediaType mediaType);     // the weight plays no part
}                                                    // equal by value, weight included; toString() is canonical
public final class AcceptFormat {                    // immutable; from builder(), STANDARD
    public MediaRange readMediaRange(CharSequence text, int from, int to);  // one element, no ',' outside quotes
    public Accept readAccept(CharSequence text, int from, int to);          // a whole field's value
    public void write(StringBuilder sink, MediaRange range);                // the canonical text
    // Builder: minLength, maxLength (1,024 by default, 8,192 at most), readRefusal, writeRefusal
}
public final class AcceptSyntaxException { Reason reason(); int index(); String detail(); }
// a media type's reasons but MEDIA_RANGE, and WEIGHT: a q value that is no RFC 9110 §12.4.2 qvalue
```

`!media_type` reads through a `MediaTypeReader` bound to `HeldMediaTypes.COMMON` and the refusal of
`ltr8-tson-http`'s own exceptions, its `refuse_parameters`, `types` and `suffixes` facets the options of a
`MediaTypeParser`; a schema's facet entries are judged at load by the rules `build()` refuses by. With functions that
capture nothing and return values they hold, `HeldMediaTypes` among them, a parse allocates nothing on success or
refusal, short of a second parameter.

`!media_range` reads through an `AcceptFormat`'s `readMediaRange` and has no facet: a range always admits parameters
and a weight, and is held to the format's default 1,024 code points. A `String` component holds the range's text as
written, judged by the same read; the format's own `readString` judges a whole field and is not used.

## `io.ltr8.uuid` (module `ltr8-uuid`)

```java
public final class Uuids {                           // functions over java.util.UUID; no generation
    public static UUID parse(CharSequence text);     // RFC 9562's 36-character form only, or UuidSyntaxException
    public static Optional<UUID> tryParse(CharSequence text);  public static boolean isValid(CharSequence text);
    public static UuidParser.Builder<UUID> parser(); // variants(...), versions(...), reading(...), build()
    public static UuidVariant variant(UUID uuid);    // NCS_COMPATIBLE, IETF, MICROSOFT_COMPATIBLE, RESERVED_FUTURE
    public static OptionalInt version(UUID uuid);    // only in the IETF variant
    public static OptionalLong unixMillis(UUID uuid);       // versions 1, 6 and 7: exact for 7, floored for 1 and 6
    public static OptionalLong timestampField(UUID uuid);   // the RFC's field: 100 ns since 1582 (1, 6), ms (7)
    public static Optional<Instant> timestampInstant(UUID uuid);  // exact
    public static UUID parse(byte[] text, int from, int to);    // ASCII/UTF-8 octets in place; index counts octets
    // also tryParse and isValid over byte[], ranged only
    public static int writeText(long most, long least, byte[] destination, int offset);  // 36 octets; offset + 36
    public static void writeText(long most, long least, StringBuilder destination);       // lower case, as toString
    public static int toBytes(UUID uuid, byte[] destination, int offset);  // network order; offset + 16
    public static UUID ofBytes(byte[] octets, int offset);      // no Microsoft GUID order; IndexOutOfBounds if short
    // also toBytes/ofBytes whole, OCTET_ORDER, NIL, MAX; each text form has a ranged (text, from, to) twin
}
public final class UuidParser<T> {                   // immutable; versions set admits the IETF variant alone
    public static final UuidParser<UUID> ANY;        // no option set
    public T parse(CharSequence text);               // the value function's, or what the refusal answers
    public Optional<T> tryParse(CharSequence text);  public boolean isValid(CharSequence text);
    public Optional<UuidConstraintException.Constraint> violation(UUID uuid);  // VARIANTS, then VERSIONS
    // parse, tryParse and isValid also ranged, and over (byte[] text, int from, int to)
}
public interface UuidValue<T> { T of(long most, long least); }   // UUID::new is one
public interface UuidRefusal<T> {                    // returns the result or throws; not judged again
    T syntax(CharSequence text, int from, int to, UuidSyntaxException.Reason reason, int index);  // LENGTH: 37th or end
    T constraint(CharSequence text, int from, int to, UuidConstraintException.Constraint c, long most, long least);
    static <T> UuidRefusal<T> of(SyntaxFunction<T> syntax, ConstraintFunction<T> constraint);  // two lambdas
    static <T> UuidRefusal<T> throwing();            // the library's exceptions, as parse throws them
}
public static final class UuidParser.Builder<T> {
    Builder<T> variants(UuidVariant... variants);  Builder<T> versions(long... versions);  // and Collection forms
    <U> Builder<U> reading(UuidValue<U> value, UuidRefusal<U> refusal);  // a new builder; this one is unchanged
    void validate(UuidOptionRefusal refusal);        // once per violation, every one; builds nothing
    UuidParser<T> build();                           // validate, throwing IllegalArgumentException at the first
}
public interface UuidOptionRefusal {        // Option VARIANTS, VERSIONS; Violation EMPTY, OUT_OF_RANGE, CONFLICT
    void refuse(Option option, Violation violation, Option other, long value);  // other: CONFLICT; value: the version
}
```

A parser built with `reading(value, refusal)` holds the two functions; with functions that capture nothing and return
values they hold, a parse allocates nothing on success or refusal; `tryParse`, `isValid` and `violation` call neither.
`!uuid` reads through a `UuidParser` built once, its `variants` and `versions` facets options and its refusal one that
throws `ltr8-tson-uuid`'s own exceptions.

## `io.ltr8.datetime` (module `ltr8-datetime`)

```java
public final class Dates {                           // also Times (OffsetTime), DateTimes (OffsetDateTime)
    public static LocalDate parse(CharSequence text); // RFC 3339 full-date only, or DateTimeSyntaxException
    public static Optional<LocalDate> tryParse(CharSequence text);  public static boolean isValid(CharSequence text);
    public static DateParser.Builder parser();       // min/exclusiveMin, max/exclusiveMax (+ fractionDigits on
                                                     // Times and DateTimes), build()
    // each text form has a ranged (text, from, to) twin
    public static <T> T parse(CharSequence text, DateValue<T> value, DateRefusal<T> refusal);  // the caller builds
    public static LocalDate parse(byte[] text, int from, int to);  // ASCII/UTF-8 octets read in place; also the
                                                     // functions form and isValid(byte[], from, to)
    public static String text(LocalDate date);       // RFC 3339 text parse reads back to an equal value, or
                                                     // DateTimeTextException (YEAR, OFFSET_SECONDS)
    public static int writeText(int year, int month, int day, byte[] destination, int offset);  // returns the end;
                                                     // IAE for fields no read gives, IOOBE before writing if short
}
public interface DateValue<T> { T of(int year, int month, int day); }
    // TimeValue: (int hour, int minute, int second, int nano, int offsetSeconds, boolean unknownOffset), the offset
    // as written to ±23:59, unknownOffset for -00:00; DateTimeValue: the date's then the time's;
    // DurationValue: (long seconds, int nano) as Duration holds them; PeriodValue: (int months)
    // Times.of, DateTimes.of and Periods.of are the functions parse uses; LocalDate::of and Duration::ofSeconds
public interface DateRefusal<T> {                    // also TimeRefusal ... PeriodRefusal; a lambda of syntax
    T syntax(CharSequence text, int from, int to, DateTimeSyntaxException.Reason reason, int index);
    default T constraint(CharSequence text, int from, int to, DateParser parser,
            DateConstraintException.Constraint constraint, int year, int month, int day);  // throws as parse does
    static <T> DateRefusal<T> throwing();            // what parse uses
    static String detail(CharSequence text, int from, int to, DateTimeSyntaxException.Reason reason, int index);
}
public final class TimeParser {                      // also DateParser, DateTimeParser; immutable
    public static final TimeParser ANY;              // no option set
    public OffsetTime parse(CharSequence text);      // or DateTimeSyntaxException, TimeConstraintException
    public <T> TimeReader<T> reader(TimeValue<T> value, TimeRefusal<T> refusal);  // read(text), read(text, from,
                                                     // to), read(byte[], from, to); the parse forms as on Times
    public Optional<TimeConstraintException.Constraint> violation(OffsetTime time);  // FRACTION_DIGITS, then bounds
}
public final class Durations {                       // also Periods (Period); the same parse/tryParse/isValid,
                                                     // functions, byte[] and writeText forms as Dates
    public static Duration parse(CharSequence text); // dayTimeDuration's cut of RFC 3339's duration, or
                                                     // SpanSyntaxException
    public static DurationParser.Builder parser();   // bounds, fractionDigits (Durations only), multipleOf
    public static String text(Duration duration);    // PTnHnMnS, or SpanTextException (MAGNITUDE; a period's DAYS,
                                                     // MONTHS_RANGE)
}
public final class DurationParser {                  // also PeriodParser; immutable
    public static final DurationParser ANY;
    public Duration parse(CharSequence text);        // or SpanSyntaxException, DurationConstraintException
    public Optional<DurationConstraintException.Constraint> violation(Duration duration);
                                                     // FRACTION_DIGITS, then bounds, then MULTIPLE_OF
}
```

A time's bounds compare its time of day in UTC (`23:30:00-02:00` is `01:30:00Z`), a date-time's the instant. Refused
with a reason of their own: a leap second, a fraction of more than nine digits. An offset is RFC 3339's, to ±23:59, and
is kept as written where `ZoneOffset` holds it (±18:00); beyond that the value is returned at UTC, the same instant
(`21:30:00+20:00` is `01:30:00Z`). `text` writes the seconds always, a fraction in its fewest digits (`12:00:00.5`)
and none for a whole second, and an offset of zero as `Z`; it refuses a year outside 0000 to 9999 and an offset with
seconds. A duration is a number of seconds, its magnitude at most 2^63 - 1 nanoseconds; a period a number of months
within an `int`, its bounds and step compared on the months. With a caller's functions that capture nothing, a parse,
a refusal and `writeText` allocate nothing; `isValid` builds no value. `!date`, `!time`, `!datetime`, `!duration` and
`!period` read through readers bound to the refusal of `ltr8-tson-temporal`'s own exceptions, their facets the
options, and write through `text`, its refusal a `WriteException`.

## `io.ltr8.bytes` (module `ltr8-bytes`)

```java
public enum BytesEncoding {                          // BASE64, BASE64URL, BASE32, BASE16 (RFC 4648 §4, §5, §6, §8)
    public byte[] parse(CharSequence text);          // a new array, or BytesSyntaxException
    public Optional<byte[]> tryParse(CharSequence text);  public boolean isValid(CharSequence text);
    public String text(byte[] octets);               // padded; base32 upper case, base16 lower case
    public BytesParser.Builder parser();             // length, minLength, maxLength (octets, long), build()
    // each text form has a ranged (text, from, to) twin, and text a ranged (octets, from, to) twin
    public int count(CharSequence text, int from, int to);  // octets a valid text holds, or -1; also over byte[]
    public int parse(CharSequence text, int from, int to, byte[] destination, int offset, BytesRefusal refusal);
                                                     // offset + count, or the refusal's answer; also over byte[]
    public byte[] parse(byte[] text, int from, int to);  // ASCII octets in place; also tryParse, isValid
    public long textLength(int count);               // the characters count octets are written in
    public int writeText(byte[] octets, int from, int to, byte[] destination, int offset);  // offset + textLength
}
public final class BytesParser {                     // immutable
    public static final BytesParser BASE64, BASE64URL, BASE32, BASE16;   // no option set
    public byte[] parse(CharSequence text);          // or BytesSyntaxException, BytesConstraintException
    public Optional<BytesConstraintException.Constraint> violation(byte[] octets);  // MIN_LENGTH, MAX_LENGTH, LENGTH
    // the encoding's reads, the options judged: parse into an array with a refusal, and over byte[]
}
@FunctionalInterface
public interface BytesRefusal {                      // returns the parse's result or throws; not judged again
    int syntax(CharSequence text, int from, int to, BytesEncoding encoding, BytesSyntaxException.Reason reason,
            int index);
    default int decoder(CharSequence text, int from, int to, BytesEncoding encoding,
            IllegalArgumentException refused);       // java.util.Base64's refusal; syntax(DECODER, -1) by default
    default int constraint(CharSequence text, int from, int to, BytesConstraintException.Constraint constraint,
            int count, long limit);                  // throws BytesConstraintException unless overridden
    static BytesRefusal throwing();                  // the library's exceptions, as parse throws them
}
```

Padding is required, nothing follows it, and no character outside the alphabet is read: no whitespace, no line break.
Base32 is upper case only; base16 is either case. Non-canonical trailing bits (RFC 4648 §3.5) are accepted. The octet
count is known from the text's length and padding, so a length option refuses before an octet is decoded. A parse
into the caller's array judges the length, then the options, then the room, before it writes an octet; with a refusal
that captures nothing, a refusal of text it scans allocates nothing (over octets, the 16-byte view it is handed).
There is no value function: the octets are the caller's array. `!bytes` and every `binary.bytes_type` read through a
parse into an array with the refusal of `ltr8-tson-binary`'s own exceptions, and write through `text`, the facets the
options.

## `io.ltr8.number` (module `ltr8-number`)

```java
public final class NumberGrammar {                   // immutable; the whole text or nothing but scan; README: grammar
    public static final NumberGrammar JSON;            // RFC 8259 §6's number: every switch off
    public static Builder builder();                   // every switch off until given
    // each over a CharSequence, whole or [begin, end), read in place
    public NumberForm parse(CharSequence text[, int begin, int end]);   // NumberSyntaxException if not
    public Optional<NumberForm> tryParse(...);  public boolean isValid(...);   // special value, based, float, integer
    public RationalForm parseRational(...);  tryParseRational(...);  isRational(...);   // [sign] numerator "/" den.
    public ComplexForm parseComplex(...);  tryParseComplex(...);  isComplex(...);
    public boolean isHexFloat(CharSequence text[, int begin, int end]);   // C99's hex floating constant, p required
    public double parseHexFloat(CharSequence text[, int begin, int end[, NumberRefusal<Double>]]);  // tryParseHexFloat
    public float parseBinary32(CharSequence text[, int begin, int end[, NumberRefusal<Float>]]);   // number / hex-float
    // each rounded once from the exact value; past the range an infinity, below it a zero; CHARACTER or END only
    public int scan(CharSequence text, int begin, int end);   // a tokenizer's: where the number opening the range
                                                       // ends, or ~index of the character refusing it
    public static final class Builder {                // allowPlusSign, allowLeadingPoint, allowSeparators,
        public Builder allowPlusSign(boolean allow); … // allowRadixPrefixes, allowSpecialValues; build()
    }
}
public final class NumberParser {                    // reads a number straight to a value, building no form
    public static Builder builder(NumberGrammar grammar);   // .allowIntegralDecimals(boolean): 1.0, 1e3 as integers
    // Builder: min, exclusiveMin, max, exclusiveMax, multipleOf, each a BigDecimal; build() throws
    // IllegalArgumentException where they cannot hold together; the parser reads each back as Optional<BigDecimal>
    public long parseLong(CharSequence text);               // and parseDouble, parseBigInteger, parseBigDecimal:
    public long parseLong(CharSequence text, int begin, int end, NumberRefusal<Long> refusal);   // each, both forms
}
public interface NumberRefusal<T> {                  // answers a refusal in place of throwing
    T syntax(CharSequence text, int begin, int end, NumberSyntaxException.Reason reason, int index);
    T constraint(CharSequence text, int begin, int end, NumberConstraintException.Constraint constraint);
    static <T> NumberRefusal<T> of(SyntaxFunction<T> syntax, ConstraintFunction<T> constraint);  // two lambdas
    static <T> NumberRefusal<T> throwing();                // the library's exceptions
}
public final class NumberSyntaxException extends IllegalArgumentException {   // reason(), index() into the sequence
    public enum Reason { CHARACTER, END, DECIMAL, SPECIAL_VALUE, RANGE }
}
public final class NumberConstraintException extends IllegalArgumentException {   // constraint()
    public enum Constraint { MIN_LENGTH, MAX_LENGTH, EXPONENT, MIN, EXCLUSIVE_MIN, MAX, EXCLUSIVE_MAX, MULTIPLE_OF }
    // EXPONENT: a BigDecimal read's leading digit at a power of ten outside decimal128's, -6,176 to 6,144
}
public final class NumberForms {                     // a form's exact value; floatToken writes .nan, .inf, -.inf
    public static BigInteger toBigInteger(NumberForm form);  public static BigDecimal toBigDecimal(NumberForm.FloatForm f);
    public static String floatToken(Number value);
}
public record Rational(BigInteger numerator, BigInteger denominator) implements Comparable<Rational> {}
public record Complex(BigDecimal real, BigDecimal imaginary) {}
```

A switch reaches every entry point holding its construct: a leading `+` (never an exponent's sign or a complex
number's middle one), `.5` (in `number` and a complex magnitude), `_` between digits (every digit run), `0x`/`0o`/`0b`
integers and `.nan`/`.inf`/`.infinity` (both `number` only). A switch only adds texts; a text two grammars read is
one form. A form holds the text's components as written, underscores included; `NumberForms` combines them, so
`255` and `0xFF` are one value. A typed read refuses what its target does not hold rather than lose it: a value past
a `long` (`RANGE`), a `double` that rounds to an infinity (`RANGE`), a special value where the target has none
(`SPECIAL_VALUE`), a decimal as an integer (`DECIMAL`) unless `allowIntegralDecimals` and its value is integral.
`CHARACTER` and `END` refuse the text's form, at the first character no number continues with or at its end. A
value the read holds is then judged against the bounds and `multipleOf` on the exact value the text writes, whatever
the target: `0.1` read as a `double` is admitted under `max` `0.1` and is a multiple of `0.1`. A bound on the value's
side refuses a hostile exponent (`1e100000000`) before a `BigInteger` read builds it.
`Rational` keeps 2/4 as written and compares by value (2/4 equals 1/2); its denominator is positive. `Complex`
compares by its fields. `!rational` and `!complex` read to these two.

## `io.ltr8.jsonpointer` (module `ltr8-jsonpointer`)

```java
public final class JsonPointer {                     // immutable, equal by its tokens; README: what it refuses
    public static final JsonPointer EMPTY;           // no tokens: the whole document
    public static JsonPointer of(String... tokens);  // also of(List<String>); a lone surrogate refused
    public static boolean isArrayIndex(CharSequence token);  // §4: "0", or digits not led by "0"; also ranged
    public static long arrayIndex(CharSequence token);       // 0 to 2^53 - 1, else -1; also ranged
    public static boolean isAfterLast(CharSequence token);   // "-"; also ranged
    public int size();  public String token(int index);  public List<String> tokens();
    public JsonPointer parent();  public JsonPointer child(String token);
    public String text();  public String fragment();          // the fragment with the fewest %-encodings, upper case
    public int textOctets();  public int fragmentOctets();
}
public final class JsonPointerFormat {               // immutable; from builder(), STANDARD (TEXT), FRAGMENT
    public enum Form { TEXT, FRAGMENT }              // §3's text, §6's URI fragment without the '#'
    public JsonPointer readJsonPointer(CharSequence text, int from, int to);   // also whole, and (byte[], from, to)
    public String readString(CharSequence text, int from, int to);             // the text as given, once judged
    public <T> T readValue(CharSequence text, int from, int to, JsonPointerValue<T> value);  // a fold over tokens
    // each has tryRead… twins, and isValid
    public void write(StringBuilder sink, JsonPointer pointer);  // the form's canonical text
    public void write(StringBuilder sink, String text);          // as given, where a read of it succeeds
    public int write(byte[] destination, int offset, JsonPointer pointer);
    public long minLength();  public long maxLength();   // in code points of the text as written
    // Builder: form, minLength, maxLength (1,024 text / 8,192 fragment by default, eight times that at most),
    // readRefusal, writeRefusal
}
public interface JsonPointerValue<T> {               // JsonPointerValue.of(start, token), pointer()
    T start();  T token(T value, CharSequence token, int from, int to);
}
public final class JsonPointerSyntaxException extends JsonPointerParserException {   // reason(), index()
    public enum Reason { CHARACTER, PERCENT, ENCODING, START, ESCAPE }   // the fragment's, UTF-8's, the pointer's
}
public final class JsonPointerConstraintException extends JsonPointerParserException {  // constraint(), bound(), count()
    public enum Constraint { MIN_LENGTH, MAX_LENGTH }
}
```

A pointer is text and tokens: nothing evaluates one against a document. Escapes are read left to right, so `~01` is
`~1`. The fragment percent-decodes to UTF-8 first, so `%2F` separates tokens and `%7E30` is `~0`. A refusal is the
first in text order of the lowest layer that refuses, its index a `char` over a `CharSequence` and an octet over a
`byte[]`, counted from the buffer's start. Relative JSON Pointer and JSON Patch are not implemented. `tson-tree` reads
`TsonValue.at`'s pointer through it, and jsonpointer.tn's `json_pointer` (`ltr8-tson-jsonpointer`) reads through a
`JsonPointerFormat` of the type's `form` and length facets.

## `io.ltr8.tson.json` (module `tson-json`) — the JSON encoding

A stack of its own — lexer, event stream, tree, readers, writers, schema-directed readers — with **no
dependency on `tson-compiler`**. Exports `io.ltr8.tson.json`, `io.ltr8.tson.json.tree` and
`io.ltr8.tson.json.stream`.

```java
public final class Json {
    public static Json of(ProcessorConfig config, List<TsonLibrary> libraries);   // the value Tson.builder() takes,
                                                        // and the atoms of the libraries named; schemaless
    public static Json of(TsonSchemaRegistry schemas);  // tson.schemaRegistry(): its schemas, under its config

    public JsonTreeReader   treeReader();
    public JsonObjectReader objectReader();
    public JsonTreeWriter   treeWriter();
    public JsonObjectWriter objectWriter();
    public List<Diagnostic> validate(String|InputStream source, String schemaUri, String rootType);
    public ProcessorPolicy processorPolicy();  public LimitsPolicy limitsPolicy();
    public DataBindContext dataBindContext();
    public JsonCompiledSchemaRegistry bindRegistry();   // what objectReader() reads through; ISE without a registry

    public static JsonValue parse(String|InputStream source[, ProcessorPolicy policy]);  // JEP 540's spelling
    public static String toDisplayString(JsonValue value[, String indent]);
}

public final class JsonTreeReader {         // standard(), standard(policy); withDiagnostics, withSchema(uri)
    public JsonValue read(String|InputStream|ByteSource source);
    public JsonValue readAs(String|InputStream|ByteSource source, String rootType);   // schema-directed
}
public final class JsonObjectReader {       // json.objectReader(); withDiagnostics, ignoringUnknownFields,
                                            // withSchema(uri) -- from Json.of(schemaRegistry).objectReader()
    public <T> T read(String|InputStream|ByteSource source, Class<T> type);                  // the class is the schema
    public <T> T readAs(String|InputStream|ByteSource source, String typeName, Class<T> type);  // schema-directed
}
public final class JsonTreeWriter {          // indented(), indented(indent)
    public String toJson(JsonValue v);  public void write(JsonValue v, OutputStream|Appendable|ByteSink out); }
public final class JsonObjectWriter {        // json.objectWriter(); indented(…), strippingAnnotations()
    public String toJson(Object v);     public void write(Object v, OutputStream|Appendable|ByteSink out); }

public sealed interface JsonValue           // io.ltr8.tson.json.tree
        permits JsonObject, JsonArray, JsonString, JsonNumber, JsonBoolean, JsonNull { … }
```

**A JSON document binds out of band** — it names neither its schema nor its root type, so both are
arguments. Obtaining the schema is the TSON engine's job: resolve through `Tson` and build `Json.of(tson.schemaRegistry())`,
which reads under the config those schemas were linked under (policy and bind context, kernel names bound to the
schema model as in TSON) and loads nothing: a schema the registry lacks is `SCHEMA_NOT_PERMITTED`, and a `?sha256=` pin
is verified against the schema's recorded hash. A schema-directed tree read returns a `JsonValue`, never a `TsonValue`;
`JsonObjectReader.readAs` validates in full and binds, all-or-nothing, the peer of `TsonObjectReader.readAs`. Both
report in the same `Diagnostic` vocabulary through `ReadException` — there is no `JsonParseException`.

---

## `io.ltr8.tson.cli` (module `tson-cli`)

Exports nothing. `TsonCli.main` is the entry point; the wire shapes (`ValidationRun`, `FileReport`,
`ValidationReport`, `CliDiagnostic`) are package-private and declared as a real TSON schema in the
module's own `diagnostics.tn`, which `--output tson` is validated against.

---

## Resource limits

§9.1 asks (SHOULD) for configurable limits on **nesting depth, token length and document size** as DoS
hardening. **Nesting depth is enforced**: `LimitsPolicy.maxDepth`, 64 by default, checked by the event
stream as a container opens, so a document a few thousand containers deep is refused before it can overflow
the stack. Configure it on `ProcessorConfig.withLimits`, on either reader's `withLimits`, or with
`tson validate --max-depth`. The refusal is `LIMIT_EXCEEDED` (a `LimitExceededException` on a fail-fast
read) and is **not a verdict**. [TSON-SCHEMA] §11.5's **wait depth** is enforced too: `LimitsPolicy.maxWaitDepth`,
64 by default, `tson validate --max-wait-depth`, the longest chain of entries in one schema each waiting on the
next being ready. Token length and document size are not bounded yet; a deployment reading
untrusted documents caps bytes before handing them to a reader. `LimitsPolicy`'s Javadoc and `BACKLOG.md`
carry what is left.
