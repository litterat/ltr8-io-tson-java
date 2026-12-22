# `ProcessorPolicy` and `LimitsPolicy`

The configuration a report is read against — the two §8.2 Unicode policies, the UCD version and the §9.1 and §11.5
limits — how it is threaded and configured, why it is not a diagnostic component, and where the nesting bound and
the wait depth are counted. Current form only; history lives in git.

**Invariants**

- The policy is threaded as one value; `ProcessorPolicy`'s and `ProcessorConfig`'s `withIdentifierPolicy`/
  `withTokenPolicy`/`withLimits` each change exactly one component, deriving from what is already stated.
- **A reader over a compiled registry reads under its registry's policy and can be given no other**: the config's,
  the one its schemas were linked under, so a document is judged by the rules its schema was. A schemaless reader has
  no registry and states its policy at construction. No reader has a policy derivation, so the override cannot be
  written.
- The two surfaces have two types: an `IdentifierPolicy` (all three §8.2 mechanisms, a unit, a skeleton switch) and a
  `TokenPolicy` (a level over whole text). A per-segment token policy is unwritable, not refused. Each is flat, as
  `policy.tn` states it; neither is built from the other, and the rule they share (`ScriptRule`) is package-private.
- It is not a diagnostic component: constant for a run, needed before a document is written, and a level says more
  than a version.
- It is read off the reader that judged, not rebuilt from a configuration object.
- The UCD version has one source, the `Unicode` both policies hold (`Unicode.runtime()` unless
  `ProcessorPolicy.withUnicode` forces another): the restricted-character rule, every skeleton scope and the
  restriction level of either surface read it off the policy they already hold, and
  `ProcessorPolicy.unicodeDataVersion()` is its version. `ProcessorPolicy` refuses two policies at different versions,
  since one version is stated for both. A version stated beside it could name tables not in force.
- `LimitsPolicy` and `spec/m/policy.tn`'s `policy.limits` carry the whole §9.1 and §11.5 table with the spec's defaults,
  every field optional on the wire and typed `policy.limit` (1 to 2^63-1), and `PolicySchemaTest` holds the two to one
  order and one set of defaults. Two are counted: nesting depth in `TsonDataStream.advance` (and `JsonStream`) — the
  token stream, not the readers — so the refusal lands before any reader descends and reaches schema documents too; and
  wait depth in `WaitOrder`, as a schema's resolution makes its entries ready, the same in any declaration order.
- A limit is a `long` or an `int` component of `LimitsPolicy`, by what it counts. A policy document's limit past
  what its component holds (`Integer.MAX_VALUE`, or a library's ceiling) is capped there by `Limits.toPolicy`, not
  refused: policy.tn's own default numeric literal length is past the ceiling (`SPEC-FEEDBACK.md` #28).
- The bundled schemas resolve under the default limits whatever a deployment configures
  (`TsonCompiledVocabularyRegistry`), as they link under the default identifier policy.
- `LIMIT_EXCEEDED` is not a verdict and has its own classifier (`Diagnostic.ofLimitExceeded`), caught ahead of
  `ofBaseSyntaxError`; the CLI still exits 1. A schema-side limit is a `SchemaRefusalException(LIMIT_EXCEEDED)`,
  reported through `TsonDiagnostics.ofSchemaRefusal` beside §8.2's name refusals.
- A value's fixed range is never a limit: a duration past 2^63 − 1 ns, or a period outside 32 bits of months
  (`SPEC-FEEDBACK.md` #11), is a validation error every processor repeats ([TSON-DATA] §5.4), not a refusal.
  The reverse holds of a bound an `ltr8` library sets and no author moves, though the library calls it a limit or a
  constraint: an atom's default length, decimal128's exponents, a regex's expansion, nesting and count
  (`SPEC-FEEDBACK.md` #19), and an identifier's 2,048 code points, its text's 8,192 and its 30 marks in a row (#20)
  are `LIMIT_EXCEEDED`. Which it is follows from the spec, never from the library's kind.
- Its wire shape is the spec's: `spec/m/policy.tn` (a bundled companion artifact, `ltr8-tson-policy`'s
  `TsonPolicy`) declares `policy.processor` and its parts, every entry a member of its `policy` schema map, bound to
  that library's records, and the CLI's `diagnostics.tn` imports it rather than restating it. `PolicySchemaTest`
  holds `policy.restriction_level` to `RestrictionLevel` and `policy.limits` to `LimitsPolicy`. No document
  selects the policy it is judged under ([TSON-DATA] §8.2). A deployment's own policy document, named where the
  processor is configured, is another thing, which §8.2 allows: a `policy.processor` value reads into the library's
  records, `Processor.toPolicy()` makes the `ProcessorPolicy` it states, and `tson --policy FILE` applies one named
  at the call site, never one a validated document names.

Related: `design/readers-and-diagnostics.md`, `design/reader-naming-and-schema-location.md`, `design/declared-positions.md`,
`design/record-dispatch.md`, `design/name-hygiene-read-path.md`, `design/diagnostic-model.md`,
`design/diagnostic-rules-and-messages.md`, `design/schema-side-diagnostics.md`.

## `ProcessorPolicy` — the configuration, stated once

**And threaded as one value.** Every constructor and derivation that needs an `IdentifierPolicy`, a
`TokenPolicy` and a `LimitsPolicy` takes the policy
instead: both streams, the four reader facades, and the schemaless readers' constructors and factories. Three
parameters that always travel
together is how a caller comes to pass a bound from one policy beside a token surface from another, and a
bare `int` beside a `TokenPolicy` is the same hazard with less to grep for.

**A reader takes it once, at construction.** One over a compiled registry (`new TsonTreeReader(tree)`, `new
TsonObjectReader(bind)`, `Json.of(registry)`'s two) reads its registry's config's; a schemaless one
(`new TsonTreeReader(policy)`, `new TsonObjectReader(context, policy)`, `JsonTreeReader.standard(policy)`,
`JsonObjectReader.using(context, policy)`) is handed it. A per-reader derivation lost: on a schema-directed reader it
reads a document under rules its schema was not linked under, the linker having judged the declared names under the
registry's identifier policy, and a front door would hand out readers whose `processorPolicy()` disagrees with its
own. Keeping the derivation for schemaless readers alone would be a method that throws on half the readers that
carry it.

**The front door states it the same way.** `ProcessorConfig.withProcessorPolicy` takes the whole value and is
the setter to reach for; `withIdentifierPolicy`/`withTokenPolicy`/`withLimits` are its components, each
deriving from whatever is already stated rather than replacing it, so a piecewise configuration and a composed
one reach the same processor and neither clobbers the other. `Tson` holds the one value, so
`Tson.processorPolicy()` is an accessor: the identifier half is handed to the schema registry at construction
because the linker judges declared names, and that is a use of the policy rather than a second home for it. A
policy reassembled on demand from components living in three places is one a caller can state and a report can
contradict. It is also what lets one policy configure both encodings — `Json.of(config)` reads this same value
off the `ProcessorConfig` that `Tson.of(config)` takes, and a deployment stating its constraints twice has two
places to get them wrong.

**The two surfaces have two types, because they have two shapes.** `IdentifierPolicy` is §8.2's identifier
policy: a level and any `permitting` combinations, a unit (whole name or `perSegment()`), and
`withSkeletonDistinctness`, the switch for mechanism 1 that no level reaches — UTS #39 ties `Identifier_Status` to
Unrestricted, and nothing ties a relation over a set to a level that judges one name. `TokenPolicy` is the token
policy: a level and any `permitting` combinations over whole text. `_` and `-` are word separators by convention in a
name and ordinary characters in a value, so segmenting a value would admit UTS #39's own `Toys-Я-Us`; with no unit on
the type, no route can state one. §8.2 names the two side by side, so an identifier policy built from a token policy
would state one surface as a part of the other; what they share — the level, the combinations and the unit check with
its messages — is `ScriptRule`.

**`IdentifierPolicy.judge(name, profile)` is the one place the per-name rules are applied** — the read contexts of
both encodings, the bind reader and the linker all call it, each reporting the violations it returns in its own
shape. It gates the restricted-character rule on the level, exempts the profile's own added characters, and divides
a per-segment unit at the profile's separators (`IdentifierPolicy.separates`: `_` and whatever the profile adds that
is not `XID_Continue`). The scopes ask `appliesSkeletonDistinctness()` before they build one.

**It carries three settings, not two.** The identifier policy, the token policy and the limits, plus the UCD
version the identifier policy's UTS #39 tables answer from. A nesting bound has no business inside a *Unicode* policy,
which is why the container is the processor's and the two Unicode policies are two of its components. A deployment
states one policy; the three components stay independent, and changing one still says nothing about the
others.

The two §8.2 policies (`identifierPolicy` and `tokenPolicy` — `ProcessorConfig`'s own names for them, so a
configuration and the report it produces are one vocabulary; each a level and any `permitting` relaxations, and the
identifier policy its unit and skeleton switch besides) and the UCD version the rules were computed against, as one
value: `Tson.processorPolicy()`, either facade's `processorPolicy()`, and `tson policy` on the command line, which
prints it as text, JSON, or a TSON document. Every `tson-cli` envelope carries one in its `policy` field.

**It is not a diagnostic component, and the three reasons are the shape of the whole design.**

- **Cardinality.** It is constant for the life of a process. Twenty refusals in one document would carry
  twenty copies of a string that cannot differ, and a consumer given twenty copies has to decide what a
  disagreement between them would mean.
- **Time.** A component on a refusal exists only once something has been refused. What a sender needs in
  order *not* to be refused is the same fact before it writes the document — which is why the standalone
  surface matters more than the envelope one, and why `tson policy` exists at all. A generator that reads
  the policy first never writes the name that would be refused.
- **Direction.** A version says what refused you; a level says what would be accepted. `16.0` is not
  something a caller acts on, where `ASCII_ONLY` is. Two processors at one UCD version routinely disagree,
  because the level is a local choice; two at different versions rarely do — so the half §8.2 requires is
  the half that explains less.

**Read off the reader that judged**, not rebuilt from a configuration object: a schemaless reader built under a
policy of its own is where the two can differ, and a response quoting the wrong one is worse than quoting none.
`ProcessorPolicy.unicodeDataVersion()` is the version of the identifier policy's `Unicode`, so a caller holding a policy has
the data version beside it, and no static can state a version a policy does not judge by. §8.2 requires exactly this shape:
the policy and the data version are properties of the *report*, not of the refusal, and a processor MUST make both available
with any report containing one and SHOULD make them available with no document in hand.

**It is what makes a §8.2 divergence explainable**: the same bytes may be refused here and accepted elsewhere, and the
reason is in neither the document nor the schema.

## `LimitsPolicy` — §9.1's bounds, on the same terms

What this processor will *spend* reading a document, where the policy above is what it will *admit as a
name*: `Tson.limitsPolicy()`, either facade's `limitsPolicy()`, `tson policy`,
and a `limits` record inside every `tson-cli` envelope's `policy` field. **Beside the two Unicode policies
inside `ProcessorPolicy`, not inside either of them** — they answer different questions, and a deployment
that changed one has said nothing about the other. The three arguments above transfer whole: a bound is constant for a run, a
sender needs it before it writes, and a number a caller can act on beats a refusal after the fact.

**The whole table is stated; nesting depth and wait depth are counted.** §9.1 states its limits as one table with a
default each — eleven on the document side — and [TSON-SCHEMA] §11.5 adds five on the schema side under the same policy
and the same reporting surfaces.
`LimitsPolicy` has a component per limit, in the table's order, each defaulting to the spec's value and refused below 1,
and `policy.tn`'s `policy.limits` and its record `Limits` carry the same sixteen, so `tson policy` and every
envelope state each threshold. Nesting depth is counted at §9.1's default of 64, the tightest in common use, so a
document that fits travels; wait depth at §11.5's default of 64 (below). The other fourteen are configured and reported
but not counted, so nothing past one of them is refused for it; `BACKLOG.md` carries where each is counted.

**It is a component of `ProcessorPolicy`** — `Tson.limitsPolicy()` is `processorPolicy().limits()` in one call. A
deployment states one policy, and the CLI envelope nests `limits` under `policy`. What the grouping keeps is the
independence, not the separation: the three components answer three questions, and changing one still says nothing about
the others.

**Counted in the token stream, not in the readers.** `TsonDataStream.advance` tracks bracket depth — the
schema parser's error recovery reads the same counter — and that is the one place every token is consumed — so the check is
one comparison per opening bracket and the refusal happens *before* any reader descends. That ordering is the
whole point: the stream is iterative and never overflows, while every reader over it recurses
(`SchemalessTreeReader.readNode` → `readArray` → `readNode`), and `EventSkip` recurses through values no
reader keeps and no context path steps. A limit enforced at the readers would have to be enforced at each of
them; enforced at the counter it also reaches schema documents, which are untrusted input wherever one is
fetched or `!!import`ed, through the same code.

**What the bound prevents.** A document a few thousand containers deep — about 10 KB, an ordinary request
body — would otherwise exhaust the Java stack. A `StackOverflowError` is an `Error`, so it passes through every
`catch (RuntimeException)` in the reader stack and in `TsonCli.run` alike: no report on stdout, a JVM stack
trace on stderr, and exit 1, the code meaning *your document is invalid*. `LimitsPolicyTest` pins that such
a document reports instead.

**The refusal is not a verdict** (`Diagnostic.Code.LIMIT_EXCEEDED`, `verdict()` false): the document may be
well-formed, valid, and read in full by the next processor along. It has its own classifier
(`Diagnostic.ofLimitExceeded`) rather than a case inside `ofBaseSyntaxError`, because a base-syntax failure is
a verdict every processor repeats and this one is a statement about the reader's configuration; both facades
catch it ahead of the `RuntimeException` that reaches the other. It is still a **rejection by this processor**
(`Code.isRefusal()`), as a §8.2 name refusal is: the CLI's envelope says `REJECTED` and it exits 1, the runner
holding the fix (`--max-depth`, or a smaller document).

**Wait depth is counted by the wait order** (`WaitOrder`, `LimitsPolicy.maxWaitDepth`, `--max-wait-depth`). An
entry's depth is none where it waits on nothing of its own document and one more than the deepest entry it waits on
otherwise; an import is ready before resolution starts, so a chain is counted within one document's resolution. The
waits are recorded both from the lookups made while an entry is being made ready and from each declaration a read
of its value reaches (`TsonReadContext.HeldByName.reached`, called from `DefaultTsonReadContext.inRecord` and
`underDeclaration`), so an entry made ready before the read that needs it still counts: the depth is the same in any
declaration order. A chain past the limit refuses its head with `SchemaRefusalException(LIMIT_EXCEEDED)`, reported
per declaration through `TsonDiagnostics.ofSchemaRefusal` and rethrown by a fail-fast resolve. It is also refused as
soon as the stack of entries being made ready exceeds the limit, so making entries ready never recurses deeper than
the limit allows. The kernel's bootstrap and the bundled schemas resolve under the default whatever is
configured: the library's own schemas are not the deployment's to refuse. `WaitOrderTest` pins the count; no corpus
vector states it, `RUNNER.md` having no way to state a processor limit.
