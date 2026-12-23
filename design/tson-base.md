# `tson-base`: the shared vocabulary

What every encoding shares and no encoding owns — diagnostics, policies, schema sources, byte I/O and the Unicode
tables — package by package, with why each thing is here. Current form only; history lives in git.

**Invariants**

- The root package names none of its subpackages except in `ProcessorConfig`, the value that composes them; every
  other dependency runs inward.
- Nothing here knows what a TSON document or a JSON one looks like.
- The exceptions stay at the root rather than following their subject — that is what keeps the inward rule true.
- The `Tson` prefix is dropped here and only here: the competing name is another *encoding's* type, not a consumer's.
- Each encoding owns the classifier over its own exceptions (`TsonDiagnostics`, `JsonDiagnostics`); only
  `Diagnostic.ofLimitExceeded` stays on the record.
- `ByteSource`/`ByteSink` carry bytes, never characters; closing releases what was acquired and nothing handed in,
  and closing is not flushing.

Related: `design/modules.md`, `design/readers-and-diagnostics.md`, `design/json-encoding.md`.

## The packages

**`tson-base`** — six packages (the root, `io`, `diagnostics`, `policy`, `source`, `bind`), and
**the root names none of the other five** apart from `ProcessorConfig`, which composes them: every other
dependency runs inward, so a subpackage reads on its own and the vocabulary at the centre stays free of the machinery
around it. `io.ltr8.tson.base` is how a problem is stated — `Diagnostic` (the record and its closed `Code`
enum), the three diagnostics receivers, `SourcePosition`, `SchemaReference` (§2.2.1's value, how a
schema is named), and the exceptions whose fact is the **processor's** rather than
any one encoding's — `ReadException`, `ParseException`, `WriteException`, `LimitExceededException`,
`SchemaValidationException`,
`BindMismatchException` and its
`MissingBindingException` subclass, `SchemaFetchException` (whose `Reason` is what `Diagnostic.Code.of`
maps), `ContentHashMismatchException`. **The exceptions stay at the root rather than following their
subject**, which is what keeps the inward rule true — `Diagnostic.ofLimitExceeded` and
`Code.of(SchemaFetchException.Reason)` are same-package calls, where filing each exception with the package
it is thrown by would have the centre depend on two of its own subpackages. Sorting the nine by "is a
`Throwable`" would be sorting by Java mechanism in any case; this library files by subject, which is why
`LexException` sits in `lexer`. **The prefix is dropped here and only here**: `Tson` earns its keep
disambiguating a consumer's own `Schema` from `TsonSchema`, and in this module the competing name is
another *encoding's* type in this same library — `ReadException` beside `JsonValueException` reads right
where `TsonReadException` beside it implies the first belongs to the text encoding, which is exactly what
nothing here does. `ParseException` is shared rather than one encoding's, which is the same conclusion reached
from the other end. A **true pure leaf** — depends on
nothing, and nothing in it knows what a TSON document or a JSON one looks like. It is a module rather
than a package because [TSON-JSON] §9.4 makes the JSON encoding report in [TSON-DATA] §8.1's four
categories and add none of its own: the vocabulary is one vocabulary across both encodings *by
specification*, so leaving it in `tson-compiler` would make every other encoding depend on the TSON text
engine to say "this field is required", or mint a second vocabulary for one fact. **The classifying half is
not here**: the `of*` factories that classify an exception all switch on an exception type an encoding
declares, so each encoding owns its own (`TsonDiagnostics` in `tson-compiler`, `JsonDiagnostics` in the JSON
stack), and no one switch is responsible for exceptions it cannot name. `SourcePosition` is here so the base
need not require `tson-schema`, and any encoding's own position type can implement it and reach a `Diagnostic` with no
conversion — `JsonPosition` does. **`LimitsPolicy` and `LimitExceededException` are here on the
same argument**: [TSON-JSON] §10.1 makes the bound §9.1's policy "in JSON clothing, and the same policy
applies with the same defaults", so one record and one refusal serve both encodings and a deployment that
raises the bound raises it once. `Diagnostic.ofLimitExceeded` follows them, and is the one factory on the
record — its classifying siblings switch on an encoding's own exception type where it classifies
nothing at all.
**`io.ltr8.tson.base.policy`** is what this processor will admit and spend — `ProcessorPolicy` and what it
composes, `IdentifierPolicy` and `TokenPolicy` (§8.2's identifier and token policies) and `LimitsPolicy` (§9.1's
bounds), plus `FetchPolicy`, the
same statement about *obtaining a schema* (document cap, cache cap, whether a `?sha256=` pin is required)
— one package because a deployment states one set of constraints, and §8.2 requires a relaxation be code
rather than ambient: this is where that code points. **`FetchPolicy` is `ProcessorPolicy`'s sibling, not
its component**: a `ProcessorPolicy` is threaded into every reader and every stream, none of which fetch,
so a fetch bound riding the read path would be carried everywhere and used nowhere. A fetch *timeout*
stays `HttpSchemaSource`'s own — a directory has none, and a component one implementation silently ignores
is what makes a shared policy value untrustworthy.
**`io.ltr8.tson.base.source`** is where a schema comes from — `SchemaSource` and the two
implementations that ship, a directory and an HTTPS host allow-list, both denying by default, with
`SchemaReference` (§2.2.1's rules on what an identity may be) package-private among them, and
`SchemaAccess` collecting a source with the `FetchPolicy` governing it. [TSON-JSON]
§10.4 names that as the restriction an application processing untrusted input sets, which makes it
configuration like the policies rather than machinery like an encoding's reader.
**`ProcessorConfig` sits at the root**, beside the values it holds: one immutable value naming what a
deployment states -- the policy, the schema access, the bind context, and the one seam into the meta
vocabulary -- with every setting returning a new instance, so a configuration may be handed out and
derived from without the holder losing what they stated. Construction is not here and cannot be: it names
the compiler's registry, which is why `Tson.of(config)` lives with the engine.
**`SchemaReference` reads an IRI reference, then constrains it** — `ltr8-internet`'s `Iri` for the syntax, its `Host`
for the host, so a host or path beyond US-ASCII is an identity and every spelling of one identity is one string. It
is a value of its own rather than an `Iri` because nearly all of an IRI's freedom is refused here (another scheme, a
network-path or relative reference, userinfo, a port, a fragment, any query but the pin), and an `Iri` would carry
spellings that name nothing. The scheme is no part of the value and the pin is no part of the identity, so
`sameDocument` and `equals` are two questions. `!!id`, `!!import` and an extern's `schema` are all read by
`parse`: a document's own name has no stricter rule than a reference to it, so any spelling of it is read to the
one identity. The query is judged by `parse`, never on first use, so a reference no source would accept never
reaches a source. An identity with no host — path-only or `file:`-style — is its path, which must be absolute
([TSON-DATA] §2.2.1), so it can never equal a host-and-path identity: a relative `tson.io/…` would be
`https://tson.io/…`'s. `source.SourceReferences`, the fetching sources' check, still requires a host: a library
entry is never fetched.

The host values the built-in atoms read to are libraries' and the JDK's: `Rational` and `Complex` are
`ltr8-number`'s, the network values (`Iri`, the `CidrNetwork` pair) `ltr8-internet`'s, which this module requires
transitively. `ProcessorConfig` carries the `DataBindContext` a deployment binds with, bare by default: which
host classes bind as scalars is the libraries' to state ([TSON-JSON] §5.1), and this module sees none of them. **That
is why this module requires `ltr8-bind`, and why doing so costs it nothing**: `ltr8-bind` is a general engine that
binds a `DataValue` to a Java object and has never heard of a schema — system-library standing, like the
`java.net.http` this module already rests on. The property that matters holds: nothing here knows what a TSON
document or a JSON one looks like.
**`io.ltr8.tson.base.diagnostics`** is what a **rule** says when a document breaks one — `Refusal`, the four
`Diagnostic` components a rule determines (code, message, `expected`, `actual`), and a class per family
stating them once for every encoding. §9.4 makes that an obligation rather than a tidiness: one vocabulary
across both encodings, so a document wrong in one is wrong in the other for the same stated reason, and the
`code` and `expected` a consumer routes on cannot be left to two readers agreeing by having been copied.
**The prose is the schema's vernacular** — a record has *fields* in both encodings, absence is *absent*
rather than `_` or `null` — because it is the schema that refused the document; the encoding's own spelling
rides in `actual`, which is data. That split is what the parity test compares: code, path, `expected` and
`message`, never `actual`. `RecordDiagnostics` is the family that proves the shape; the rest follow —
`SubsumptionDiagnostics` sits beside it rather than inside it because §7.2's rule governs every atom and
product position and not records alone. What
stays with each reader is any rule the other encoding has no counterpart for.
**`io.ltr8.tson.base.io`** is where a document's bytes come from and go — `ByteSource` and `ByteSink`,
one pair for both encodings because [TSON-JSON] §3.1 makes the JSON lexer decode UTF-8 from bytes exactly
as [TSON-DATA] §9.1 makes the TSON one. **Bytes, never characters**: §7.1 forbids substituting on
malformed UTF-8 and §8.1 requires a byte offset in every diagnostic, so a `Reader` could satisfy neither
— the substitution would already have happened under someone else's rules — while a `String` is admitted
because it re-encodes as a value and the offset stays exact. **`resident()` is the zero-copy path**: a
source already in memory hands back the whole input as a `MemorySegment` (a `byte[]`, a heap or direct
`ByteBuffer`, a mapped file) and a lexer indexes it, allocating no block at all — asked once, at
construction, off a final field; a streaming source keeps the block, and **the block is the source's to
size** (`block()`, defaulting to 512), which is where a pool would go and the knob a throughput
measurement turns. **Closing releases what a source acquired and nothing it was handed**, so
`of(InputStream)` closes nothing and `of(Path)` closes the stream it opened — and whoever *creates* a
source closes it, which is why a reader given one through `read(ByteSource)` does not.
**`ByteSink` is the write-side counterpart and carries the same two rules**: the block is the sink's to
size (`block()`), and closing releases what it acquired and nothing it was handed — `of(OutputStream)`
closes nothing, `of(Path)` closes the stream it opened. **Closing is not flushing**, and for output that
distinction is load-bearing: bytes sit in a block until pushed, so a document never flushed is a document
never written, and a sink cannot tell a caller who finished from one who abandoned the write. Every writer
flushes explicitly. What stays smaller is the *target* set, not the contract: `Appendable` is a genuinely
different target rather than one spelled twice, so `toTson`'s char path is untouched.
**The Unicode mechanisms the policies configure are `ltr8-unicode-identifier`'s** — the restriction levels, skeleton
distinctness, the identifier profiles and normalization forms — and what `policy` holds is the choice a deployment
makes with them; the line is mechanism versus choice (`design/modules.md`). A consumer names `policy` to configure a
processor, with `RestrictionLevel` for its level. The series' own name grammar is `tson-schema`'s `IdentifierGrammar`
(`design/base-types-and-atom-vocabulary.md`).
