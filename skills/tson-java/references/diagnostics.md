# Diagnostics, exceptions, exit codes

## `Diagnostic.Code`

A **closed enum** (`io.ltr8.tson.base.Diagnostic.Code`) — a new code is an API change, not a new
string appearing in a message. Switch on it exhaustively; never match on `message` text.

| Code                        | Means                                                                                       |
| --------------------------- | --------------------------------------------------------------------------------------------- |
| `FIELD_REQUIRED`            | a required field was missing from the data                                                  |
| `FIELD_FIXED`               | a field the schema fixes carried a different value                                           |
| `FIELD_GROUP`               | a field group's rule broke: no option chosen, too many, or a chosen option missing a member |
| `TYPE_MISMATCH`             | the value's shape does not match the type in scope                                           |
| `WRONG_ARITY`               | a tuple or parametric record application has the wrong element/argument count                |
| `UNKNOWN_TYPE_REF`          | a `!type` annotation names a type the schema in scope does not declare                       |
| `SCOPE_NOT_ADMITTED`        | a `$schema` in JSON anywhere but the root annotation object (a resolver error)              |
| `ATOM_FORM_INVALID`         | the token is not the atom's grammar — `'thirty'` where an integer goes                      |
| `ATOM_CONSTRAINT_VIOLATION` | the token parsed, then broke a declared constraint — `150` under `max: 100`                  |
| `UNRECOGNIZED_FIELD`        | the data carried a field the type does not declare (§7.2 — records are closed, always)       |
| `DUPLICATE_MAP_KEY`         | two entries of one map share a key (§2.6)                                                    |
| `DUPLICATE_FIELD`           | two fields of one record share a name (§2.5)                                                 |
| `CONFUSABLE_NAMES`          | §8.2 refusal — two names in one scope read alike                                             |
| `RESTRICTED_CHARACTER`      | §8.2 refusal — a character outside the identifier profile                                    |
| `RESTRICTED_SCRIPT`         | §8.2 refusal — a script the restriction level does not admit                                 |
| `SCHEMA_ERROR`              | the governing schema itself is invalid or failed to resolve — it *was* obtained              |
| `UNKNOWN_TYPE`              | a type reference does not resolve within the linked schema                                   |
| `VALIDATION_ERROR`          | anything not covered by a more specific code — including a document that will not lex or parse |
| `NOT_IMPLEMENTED`           | **a library gap, not bad input**                                                             |
| `BIND_MISMATCH`             | a schema type and its bound class disagree — about its fields, or a value the class refuses   |
| `LIMIT_EXCEEDED`            | a §9.1 limit refused the document — too deep, or a value past what it holds (`expected`)    |
| `SCHEMA_NOT_PERMITTED`      | this deployment would not supply it — not held, not an allowed host or legal identity, no pin |
| `SCHEMA_NOT_FOUND`          | a source looking beyond its configuration (an origin, a directory) found nothing there      |
| `SCHEMA_UNREACHABLE`        | the location could not be reached, or answered with something other than a document          |
| `SCHEMA_TIMEOUT`            | the location did not answer in time                                                          |
| `SCHEMA_TOO_LARGE`          | the location answered with more bytes than a schema document may be                          |

In TSON text an `!!import` anywhere but the header is a parse error, reported as `VALIDATION_ERROR` like any
document that will not parse — as are the retired `!!meta` and `!!schema` directives, an unknown directive and an
`!!id` after an `!!import`.

### The eleven that are not verdicts on the document

`Code.verdict()` is the one statement of the set, so a consumer does not keep a private copy that can
drift: it is `false` for `NOT_IMPLEMENTED`, `BIND_MISMATCH`, the three §8.2 refusal codes, `LIMIT_EXCEEDED` and
the five `SCHEMA_*` fetch codes, and `true` for everything else. Each of the eleven says the document was not
judged, and they differ in *who*
could not judge it — which is exactly what a caller picking an HTTP status or an exit code is asking.

- **`NOT_IMPLEMENTED`** is a gap in this library. It rides in the report located at the value it could
  not read, and costs that value a verdict and nothing else's — so a gap and an ordinary error in one
  document both get reported. No construct the bundled schemas declare reaches one; what still can is,
  in a schema, an instance of a constructor of types the schema declares itself (`c => meta.product & { … }`,
  `x => !c { … }`), and a value entry read against a record of the same document whose field is typed by an
  application written inline (`holder => { r: meta.ref<order> }`, `h => !holder { r: o1 }`; name the application
  instead, `order_ref => meta.ref<order>`). A constructor, a type or an annotation type
  declared in the same document is otherwise read in wait order, whichever is written first. A data tag
  naming a schema's value entry (`!orders { … }` over `orders => !api { … }`) is no gap: it is `TYPE_MISMATCH`,
  a value and not a type.
- **`BIND_MISMATCH`** is a misconfiguration in the *reading application*, no more a verdict on the
  document than a gap is. It normally fails the bind-mode compile as an exception instead; it reaches a
  read as a diagnostic for a schema compiled on demand, and where the bound class refuses a value the schema
  admits — its constructor's own check, or a void value meeting a collection that refuses `null`, such as
  `ConcurrentHashMap`. With no schema the class is the contract, and the same refusal is `TYPE_MISMATCH`.
  A field or position that can hold no value (voidable, or optional with no default) bound to a primitive is
  refused at compile. A schema value entry whose type the context binds no class for is held as a tree, so it
  validates; obtained through `bindRegistry()` it is a `BIND_MISMATCH` at the entry (`/entry`).
- **`LIMIT_EXCEEDED`** is this deployment declining: the document nested deeper than `LimitsPolicy.maxDepth` (64 by
  default), or a schema's entries waited on a chain longer than `LimitsPolicy.maxWaitDepth` (64 by default, reported at
  the entry heading the chain). The bytes may be valid and read in full by a processor configured for more, which is why
  the bound is stated once per run (`ProcessorPolicy.limits()`, the `policy` field of every CLI envelope) rather than
  copied into the diagnostic. It and the three refusal codes below are the non-verdicts where the reader holds the fix.
- **The five `SCHEMA_*` fetch codes** are everyone else: no configured `SchemaSource` would supply
  the schema the document names. Nothing is wrong with the document, and nothing may be wrong with the
  schema either — it was never obtained, so it was never read. **`SCHEMA_ERROR` vs the five** is the
  distinction a caller deciding whether to retry needs: `SCHEMA_ERROR` is a verdict, the schema *was*
  obtained and does not resolve. And "everyone else" is several people, which is why there are five.
  `SCHEMA_NOT_PERMITTED` (a schema this deployment does not hold and will not fetch) and `SCHEMA_TOO_LARGE`
  (one past its size cap) are this deployment *would not* — refusals, `Code.isRefusal()`, so the CLI's
  `outcome` is `REJECTED`. `SCHEMA_NOT_FOUND` (an origin or directory had nothing there, most often the
  sender's typo) and `SCHEMA_UNREACHABLE`/`SCHEMA_TIMEOUT` are *could not*: nothing was judged, so
  `UNDETERMINED` — and only those last two are worth a retry.

**The three refusal codes are not verdicts either.** Each rule reads Unicode data the UCD does not
freeze, so a refusal is [TSON-DATA] §8.1's fifth outcome beside `LIMIT_EXCEEDED`: this processor declined
under its own policy, and one configured otherwise may accept the same document. `verdict()` is `false`, yet
the CLI reports the file `REJECTED` — this processor will not accept it — and exits 1, the sender holding the
fix. One code per rule: the three want three different remedies, and the code is what a consumer routes on.

`Code.isNameRefusal()` is the one statement of which three codes those are, and `Code.isRefusal()` of the four
refusals with `LIMIT_EXCEEDED`.

## The `Diagnostic` record

```java
package io.ltr8.tson.base;

public record Diagnostic(
        Optional<String> path,            // RFC 6901 into the DATA; "" is the root, not absence
        Optional<String> schemaPointer,   // RFC 6901 into the SCHEMA; same convention
        String schemaId,                  // canonical id; "" when unknown
        Code code,
        String message,
        String expected,                  // the CONSTRAINT that failed, never a type name
        String actual,
        Optional<SourcePosition> dataPosition,
        Optional<SourcePosition> schemaPosition) {

    Optional<String> schemaIdIfKnown();
    Optional<String> expectedIfStated();
    Optional<String> actualIfStated();
}
```

The four location components match JSON Schema 2020-12 §12's output unit — where in the data, where in
the schema — so one record renders both data-side and schema-side problems; the variation between them
is locational, not categorical.

**Every component is a location.** The one fact that is not — why a schema could not be obtained — is
carried by the `Code` rather than beside it. A fetch failure has five causes, and which one it was is a
*routing* question: a code is what a consumer routes on, so a field beside the code would be a second
carrier for the same fact, free to disagree with it. Consumers partition the five differently (a command
line by whether a rerun could help, an HTTP surface by whose doing it was), so there is one code per
cause and no partition is privileged. `SchemaFetchException.Reason` remains the *throwing* channel's
vocabulary, and `Diagnostic.Code.of(reason)` is the single mapping between the two.

What earns a component at all is one rule: **a fact not recoverable from the document plus the schema,
and about the problem rather than about the processor**. Which is why an atom's failed bound (in the
schema), a duplicate key (in the document) and the rule that fired (the code) get none — and why a §8.2
refusal's Unicode data version and policy get none either: they are constant for the whole run, so they
are stated once beside the diagnostics (`ProcessorPolicy`, `tson policy`, and the `policy` field on
every `tson-cli` envelope) rather than N times inside them.

**Two absence conventions, deliberately.** The two pointers are `Optional` because `""` is the *root*,
a location this really emits. `schemaId`/`expected`/`actual` use `""` and offer the three
`…IfStated()`/`…IfKnown()` accessors, so a renderer asks rather than remembering which applies where.

**`SourcePosition`** is `line` / `column` / `byteOffset` — line and column 1-based and column counted
in code points, the offset counting UTF-8 bytes from 0. Rendered `line:column:byteOffset`.

**The schema end is the path taken through your schema**, accumulated as the read descends, never the
leaf it resolves to: `/person/age`, not `/int32` in numeric.tn. The leaf names a file the author did not
write and never mentions the field they can edit. A record re-anchors id + position on itself.

## Receivers

The read stack holds no error policy of its own; it reports and keeps going, and the receiver decides
whether that is fatal. A fail-fast reader and a collecting one are the same read with different
receivers.

```java
public interface DiagnosticsReceiver {
    void report(Diagnostic diagnostic);

    static DiagnosticsReceiver throwing();     // first problem becomes a ReadException
    static DiagnosticsCollector collecting();  // .diagnostics(), .isEmpty()
}
```

One method, so a caller wanting neither built-in implements it directly — capping, streaming to a log,
routing by code. It is called **as problems are found**, not at the end.

Attach one with `.withDiagnostics(receiver)` on either facade reader; it returns a *new* reader and
leaves the original fail-fast.

**A collecting read keeps reading and returns no value:** once anything has been reported, both facades
return `null` — a partial tree could not say which of its parts to trust, and a partially-filled object is worse
than none. The value is there only when `diagnostics()` is empty. Beneath the facades,
`read(TsonReadContext)` in tree mode leaves a `TsonVoid` where a value failed.

## Exceptions

Every exception this library raises at read time is unchecked. There is no common `TsonException` root
— classification is by type, and the policy below is what picks it.

```
RuntimeException
├── ReadException              io.ltr8.tson.base — .diagnostic(); what a fail-fast read throws
├── ParseException             io.ltr8.tson.base — well-formed tokens, invalid document (§7.4)
├── WriteException             io.ltr8.tson.base — the write-side peer of ReadException
├── LimitExceededException     io.ltr8.tson.base — .limit(), .position(); a §9.1 bound refused the document
├── TsonUnsupportedDocumentException  io.ltr8.tson.compiler — a well-formed document of a kind this parser does not implement
├── BindMismatchException      io.ltr8.tson.base — a schema type and its bound class disagree
│   └── MissingBindingException   a schema type no class is mapped to (deferred to its first read)
├── SchemaValidationException  io.ltr8.tson.base — the author's schema is wrong and the spec says so
│   └── SchemaRefusalException    the schema-side §8.2 refusal; .code() is which of the three rules fired
├── SchemaFetchException       io.ltr8.tson.base — .uri(), .reason(); the ONLY exception a SchemaSource may throw
├── ContentHashMismatchException  io.ltr8.tson.base — a ?sha256= pin did not match the fetched content
├── AtomTypeException              io.ltr8.tson.atom (sealed) — .expected()
│   ├── AtomParseException         the token is not this atom's grammar (ATOM_FORM_INVALID)
│   ├── AtomValidationException    it parsed, then failed the atom's constraint (ATOM_CONSTRAINT_VIOLATION)
│   └── AtomLimitException         a value this processor cannot hold, e.g. a period past an int of months (LIMIT_EXCEEDED)
├── LexException                   (unexported lexer package) malformed UTF-8, non-NFC unquoted token, …
├── IRegexSyntaxException         io.ltr8.iregex
├── InternetAddressSyntaxException, CidrSyntaxException, MacAddressSyntaxException, HostSyntaxException,
│   IriSyntaxException, MailboxSyntaxException
│                                  io.ltr8.internet (IllegalArgumentException) — .reason() code, .index(); the host's and
│                                  the reference's also .text() and .detail(), the sentence for people
├── InternetAddressConstraintException, CidrConstraintException, HostNameConstraintException, IriConstraintException
│                                  io.ltr8.internet — .constraint(), the value refused
├── JavaUriConversionException     io.ltr8.internet (IllegalArgumentException) — a valid Iri java.net.URI cannot hold;
│                                  .iri(), .reason() (the JDK's words), .getCause() its URISyntaxException
├── IriConversionException         io.ltr8.internet (IllegalArgumentException) — a java.net.URI the grammar does not admit
│                                  (Iri.fromJavaUri); .javaUri(), .grammar(), .getCause() its IriSyntaxException
├── UuidSyntaxException, UuidConstraintException
│                                  io.ltr8.uuid (IllegalArgumentException) — .reason() and .index(); .constraint(), .uuid()
├── DateTimeSyntaxException, DateConstraintException, TimeConstraintException, DateTimeConstraintException
│                                  io.ltr8.datetime — .reason(), .index(), .detail(); .constraint(), the value refused
├── DateTimeTextException          io.ltr8.datetime — a value text cannot spell; .reason() (YEAR, OFFSET_SECONDS), .value()
├── BytesSyntaxException, BytesConstraintException
│                                  io.ltr8.bytes (IllegalArgumentException) — .reason() (LENGTH, CHARACTER, PADDING,
│                                  TRAILING, DECODER: java.util.Base64 judged a long text, index -1), .index();
│                                  .constraint(), .count()
├── SpanSyntaxException, DurationConstraintException, PeriodConstraintException
│                                  io.ltr8.datetime — .reason(), .index(), .detail(); .constraint(), the value refused
├── SpanTextException              io.ltr8.datetime — a duration or period text cannot spell; .reason() (MAGNITUDE,
│                                  DAYS, MONTHS_RANGE), .value()
├── MediaTypeSyntaxException, MediaTypeConstraintException
│                                  io.ltr8.http (IllegalArgumentException) — .reason(), .index(), .text(), .detail();
│                                  .constraint(), .mediaType()
├── UnsupportedOperationException  a gap: this library has not implemented that yet
└── IllegalStateException          an internal invariant broke — a bug here, not bad input
```

`DataBindException` (`io.ltr8.bind`) is the one **checked** exception, on the binding engine's own
descriptor API; the facade readers do not surface it.

### Exception classification is a policy, not a style choice

Across the schema pipeline:

- **`SchemaValidationException`** — the author's schema is wrong and the spec says so.
- **`UnsupportedOperationException`** — this library has not implemented that yet.
- **`IllegalStateException`** — an internal invariant broke.

The test: **a schema error's verdict does not change when this library improves; a gap's does.** The
CLI's exit 1 vs. exit 70 rides on that distinction — carried by `Diagnostic.Code.NOT_IMPLEMENTED`, not
by the channel, so a gap thrown out of a phase that reports per declaration does not take every other
declaration's verdict with it.

`LexException` lives in an unexported package and cannot be named in a `catch` from another module.
`TsonDiagnostics.ofBaseSyntaxError(e)` (`io.ltr8.tson.compiler`) is public for exactly that reason: it
classifies a base-syntax failure and **rethrows anything else**, which is what a caller driving a `TsonDataStream`
or `TsonDataParser` directly cannot do for themselves. The facade readers call it for you.

### Which exception comes out of where

| Call                                                    | Throws                                                                   |
| ------------------------------------------------------- | -------------------------------------------------------------------------- |
| `new TsonDataParser(…).parseDocument()`                 | `ParseException`, `TsonUnsupportedDocumentException`, `LexException`  |
| a fail-fast facade read                                 | `ReadException` for everything, base syntax included                 |
| a collecting facade read                                | nothing, for any bad document — a library fault still throws             |
| `Tson.validate` / `validateSchema`                      | nothing, for any bad document — a library fault still throws             |
| `Tson.resolve` on an already-registered `!!id`          | `SchemaValidationException`                                          |
| `Tson.resolve` naming an unavailable `!!import`         | `SchemaFetchException`                                               |
| a bind-mode compile whose class disagrees or cannot be analysed | `BindMismatchException` — at compile, not at first read      |
| the first read of a type with no bound class            | `MissingBindingException`, thrown unwrapped from its `ErrorReader`   |
| a `SchemaSource`                                    | `SchemaFetchException` and nothing else — another type means a fault |

**A root tagged `!schema` in a document handed to the data parser** throws `TsonUnsupportedDocumentException`,
not `ParseException`: a schema document is unsupported there, not malformed. `parseResolvedForm()` reads one
without the refusal, the caller saying it holds a resolved form.

## CLI exit codes

| Code | Meaning                                                                                          |
| ---- | -------------------------------------------------------------------------------------------------- |
| `0`  | everything was checked and nothing was reported (or an explicit `--help`)                        |
| `1`  | **rejected** — the validity codes, and the refusals (§8.2's three, `LIMIT_EXCEEDED`); outcome `REJECTED`  |
| `2`  | usage error — bad arguments, an unreadable file                                                  |
| `69` | `EX_UNAVAILABLE` — a schema was not obtained and a rerun will not obtain it: `SCHEMA_NOT_PERMITTED`, `SCHEMA_NOT_FOUND`, `SCHEMA_TOO_LARGE` |
| `75` | `EX_TEMPFAIL` — a schema was not obtained and a rerun may help: `SCHEMA_UNREACHABLE`, `SCHEMA_TIMEOUT` |
| `78` | `EX_CONFIG` — a type the schema needs has no Java class in this tool: `BIND_MISMATCH`             |
| `70` | `EX_SOFTWARE` — a library gap (`NOT_IMPLEMENTED`) or an uncaught fault; **no verdict reached**    |

`1` is what the runner can act on — a verdict on the input, or a refusal: a policy they can relax, a limit
they can raise, a document they can change; everything above `2` is the absence of a verdict, naming who
could not give it. A refusal is no verdict on validity, but it is a rejection by this processor, so its
`outcome` is `REJECTED` and it exits `1`.

`TsonCli.exitCodeFor` lifts a mixed run to one code, ranked by **who must act first**: **70 > 78 > 69 > 1 >
75**. 70 and 78 name nobody present (a release of this library; an application wired to bind that type), 69
the runner editing the reference or supplying the schema, 1 the runner editing the document, and 75 the runner
simply rerunning — last, because every other fix ends in a rerun, and a bare rerun of a rejected document is
rejected again. Every non-verdict also rides in the report as its own code, with a note on stderr; the report
on stdout is unchanged: its `outcome` is `REJECTED` for a refusal (`SCHEMA_NOT_PERMITTED` and
`SCHEMA_TOO_LARGE` included) and `UNDETERMINED` for the rest above `2`.

70's two halves print differently: a gap prints `not implemented yet: <message>`, whose text usually
names the workaround; a fault gets the please-report-it banner and its stack trace.
