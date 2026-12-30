# Spec feedback

Issues, ambiguities and inconsistencies found in the TSON spec while building this implementation. See `CLAUDE.md`
for why this file exists and when to add to it. Spec quotes are from 2026 Revision 40, Part 1 and Part 2, the
working copies in `spec/`, unless noted otherwise.

Format per entry: spec section, the problem, the interpretation this implementation chose, and a suggested
resolution where there is one.

**This register holds what is open against the current revision, and it renumbers from #1 each time a revision
closes.** It is an input to the next revision's adjudication, so its numbering is the numbering that revision's
change log will answer against: a stable index of the open set, not an archive of everything ever raised.

**Revision 40 closed every entry open against Revision 39; what is open against it is below.** The closed entries are
gone. The register as it stood is published with Revision 40 as its close-out record, and the change log in `spec/`
keeps each entry under its number: its §2 gives each verdict, its §3 each section's rule before and after, and its
§5 the readings the spec author ruled on. What the implementation still has to build for them is in `BACKLOG.md`.

**This file is the as-built record**, not a pointer to one: where an entry proposes a design this implementation
has built, the entry states the design, what is running and what is not, so that a reviewer editing the spec needs
nothing beside it. Where the evidence is a consumer of this library and not this library, the entry says so and
states what is running there on the same terms.

**Part 3 is edited, not registered.** [TSON-JSON] is drafted alongside the implementation, and
`spec/tson-part3-json.md` is edited directly as findings arise, with git history as its record. An entry spanning
Part 2 and Part 3 stays here and says which half is which.

**Numbers are not reused and gaps are left** while a revision is open, so a citation written against the open set
stays valid until the register renumbers.

**Entries are grouped by the document that would answer them.** Each library's schema is to have a specification of
its own, so a rule about one library's types (a facet, how it narrows, a value's form) is filed under that schema,
whichever Part's section states it today. Parts 1 and 2 keep the notation, the type system and the kernel: an entry
whose rule is the type system's is theirs, even where a library's type is what showed it. A rule several libraries
share is filed once, under every library. A number says nothing of the group, and a new entry takes the next free
number under the group it belongs to.

| Group | Entries |
|---|---|
| Parts 1 and 2: the notation, the type system and the kernel | #1, #2, #3, #16, #19, #21, #22, #25, #26, #27, #37, #38, #41 |
| The series: what the kernel holds and which libraries there are | #23, #24, #29, #30, #31, #32, #33, #34, #39, #40 |
| Every library: rules its atoms share | #13, #14, #17, #18, #20, #35 |
| `numeric.tn` | #36, #43 |
| `binary.tn` | #42 |
| `temporal.tn` | #8, #10, #11 |
| `net.tn` | #9, #12, #15, #45, #46 |
| `uuid.tn` | #4, #5, #6, #44 |
| `http.tn` | #7, #47, #49 |
| `jsonpointer.tn` | #48 |
| `policy.tn` | #28 |

**Cite the spec, not the argument that got it there:** `design/` and the Javadoc name the section that requires a
behaviour, and a `SPEC-FEEDBACK.md #N` citation is for an entry below, where there is no section to point at yet.
When an entry closes, its citations become spec citations and the entry is deleted.

---

## Parts 1 and 2: the notation, the type system and the kernel

### 1. §11.2: is "no recursive fetching" required, and of which sources?

**The problem.** [TSON-SCHEMA] §11.2 introduces its list with "when enabled SHOULD enforce", and the list holds
items worded as requirements: "**No recursive fetching.** A fetched schema's own `!!import` directives and externs
MUST NOT trigger further fetches; transitive dependencies must be pre-registered or pre-fetched." A MUST NOT under a
SHOULD has no single reading, and the transport-security item mixes the levels the same way. The item also does not
say what a fetch is: the section opens on network access, and a processor may obtain schemas from a directory or an
in-memory map by the same route.

**What is running.** This implementation obtains every schema it does not hold through one configured source, and a
schema obtained that way has its own `!!import`s and its externs' schemas obtained through the same source,
recursively, so each is subject to that source's allow-list and size limit and to the pin rules as the first was.
Both shipped sources, HTTP and file, deny by default. A locked library fetches nothing (§10.1), which is the
section's closing recommendation for production.

**The interpretation chosen.** The list is read at the level its lead-in gives, SHOULD, and recursion is kept: a
schema whose imports are not fetched cannot be resolved at all, and a deployment that wants no fetch on a request
loads its schemas at startup and locks.

**Suggested resolution.** Give each item of the list one level. If recursion is to be forbidden, say whether that
reaches a non-network source, and what a processor reports for a fetched schema whose import it holds no copy of.
The alternative that matches what is running: every fetch, a transitive one included, is subject to the same
allow-list, pin and size rules, and a closed library (§10.1) is how a deployment rules fetching out.

### 2. §8.1: in what order is `chain.subtypes` written?

**The problem.** §8.1 writes `supertypes` "sorted" and `subtypes` as "the inverse over the namespace of the schema
being resolved", with no order. `subtypes` is a `meta.set_type`, and §7.5 writes a set's elements "in source
declaration order" so that resolved documents are "compared as §8 writes them, with no table of unordered positions
to consult and no canonicalisation step". A family's members are declared across the documents of a closure (§3.3.4),
so they have no one source order: the order they are met in is the order of the `!!import` lines, which §2.2.3 says
carries nothing. A schema importing two schemas that each grow one family lists it one way, the same schema with its
imports written the other way round lists it the other, and two processors resolving one document can differ in
that list alone.

**What is running.** `subtypes` is sorted and without repeats, as `supertypes` is, in every chain this
implementation builds, so a family is one list for one set of members, whichever order the imports reaching it are
written or merged in. This implementation's conformance runner compares both lists sorted (`ResolvedForm`), so no
vector it runs depends on the order either way.

**The interpretation chosen.** Sorted, by the reasoning §8.1 already gives `supertypes`: one chain has one
spelling, and a derived cache that every reader discards and recomputes (§8.1) has no order of its own to keep.

**Suggested resolution.** Write `subtypes` sorted, as `supertypes` is.

### 3. §7.1, [TSON-DATA] §2.2: a data document's several imports are a namespace with no identity

**The problem.** §7.1 reads a data document's several `!!import`s "under one namespace over their closures", "linked
as a schema with no entries of its own importing each". That schema is one no document states, and it has no `!!id`:

- **It cannot be pinned.** Each member can be ([TSON-DATA] §2.2.1), but the namespace the values are read in has no
  hash, so "a consumer holding a single identifier can verify a document together with its entire contract chain"
  holds of a document with one import and of no other.
- **Its verdicts have no author.** §2.2.3's collision, §8.2's confusable pair at the merge ("only the importing site
  knows it") and two members of one family meeting (§3.3.4, "the importing schema's resolver error") are each a
  schema author's to meet when the schema is written. Here the importer is a data document, and the first to learn
  of them is whoever reads it.
- **A closed library cannot hold it.** A deployment registers its schemas at startup (§10.1), but the namespaces
  its documents are read under are chosen by whoever sends them, among the subsets of what it holds. A merge that
  fails is met on the first document naming the set, and "MAY be compiled once per set" is a cache whose keys the
  sender chooses.
- **It is a schema §2.1 does not admit.** A schema map "MUST contain at least one entry", so the schema §7.1 links
  a combination as cannot be written, and an author cannot publish its equivalent to give the namespace a name.

**What is running.** §7.1 as written. One import is that schema's own compilation. Several are linked, from the
registry and never registered, as an entry-less schema importing each, under a derived name no reference can spell,
and compiled once per set of canonical identities in a memo that is bounded and evicts, since the sender chooses the
set. A locked registry links one from what it holds, and a merge that fails is reported at the read.

**The interpretation chosen.** None was open: §7.1 says what to do. This entry proposes a change to it.

**Suggested resolution (a proposal, not running).** A data document carries at most one `!!import`. The namespace a
value is read in is then always a schema with an identity: pinned, registered, compiled when the deployment loads
it, its merge judged where an author wrote the imports. Two libraries used together are a published schema importing
both, which needs §2.1 to admit a schema map of no entries in a document that imports. What follows: [TSON-DATA]
§2.2 keeps `!!import` repeatable for a schema document alone, the count judged once the root's tag has said which
kind the document is; §7.1's paragraph goes; [TSON-JSON] §3.4's `$import` and §3.5's `TSON-Schema` name one schema,
and their agreement is of one identity rather than of sets. What is lost is a document naming two libraries
together where nobody has published their union.

### 16. [TSON-DATA] §4.3: a number whose exact value a processor cannot hold has no stated verdict

§4.3 makes numeric values arbitrary precision and leaves their host mapping to the implementation, and §9.1 bounds a
literal's length. A literal well inside that length can name a value no host's exact decimal holds:
`1e9007199254740993` is 18 characters, and its scale is past the 32-bit scale of `java.math.BigDecimal` and of most
hosts' decimals. Nothing says whether such a document is read, refused, or refused as what.

**What is running.** The ruling below makes a decimal whose scale lies outside `BigDecimal`'s, -2147483648 to
2147483647, a verdict, `ATOM_CONSTRAINT_VIOLATION`. #17's limit refuses an exact decimal whose exponent, the power of
ten of its leading digit, lies outside decimal128's, -6,176 to 6,144: `LIMIT_EXCEEDED` at its position. decimal128's
range lies inside `BigDecimal`'s, so every value past the scale is past the exponent, and the limit, judged on the text
before a value is made, wins: `1e9007199254740993`, `1e2147483649` and `1.5e-2147483648` are `LIMIT_EXCEEDED`, and no
read reaches the verdict. That holds where nothing types the number (a schemaless tree read), where a class does (a
bind read), under an exact atom (`!number`, `!complex`) and in both encodings. An approximate position (`float32`,
`float64`) reads it as its rounding, an infinity or a zero, and an integral one refuses its form first.

**The interpretation chosen.** Ruled by the spec's author: the refusal is a verdict on a value this processor cannot
represent, as an out-of-range value at a bound host class is, and not a limit, which a policy could raise.

**Suggested resolution.** §4.3 says that a processor rejects a number whose value it cannot hold exactly, as a
verdict on the value and not as a limit, and §9.1 says that a literal within its length bound may still be one.

### 19. [TSON-DATA] §8.1, §9.1: the number of errors a report holds has no limit

**The problem.** §8.1 says a processor SHOULD continue after an error to report several in one pass, and §9.1 bounds
everything a document can make a processor spend except the errors themselves. Every error is a diagnostic the report
keeps, so the report grows with the document's faults: a document of 16,777,216 bytes, within every limit, written as
`[!uuid x, !uuid x, …]` is about 1,600,000 errors, each a retained diagnostic and each the work of a refusal. The cost
is in the errors and not in the values, so no limit of §9.1 reaches it: a processor built to the letter of §8.1 and
§9.1 can be made to spend memory in proportion to the faults it is sent.

**What is running.** Nothing bounds it. `LimitsPolicy` carries §9.1's limits, none counting diagnostics, and a reader
collects every error it continues past. A refusal is an exception, so each error also costs a stack trace.

**The interpretation chosen.** None yet: the gap is recorded and the counter is `BACKLOG.md`'s.

**Suggested resolution.** Add a limit to §9.1's table: **diagnostics**, the errors one report holds, default 1,000
(compilers stop near there: `javac` at 100 errors, `gcc` by `-fmax-errors`). Past it the processor stops and reports
the limit as a refusal, as every other limit is: the document is rejected by the errors already reported, so stopping
loses no verdict. §8.1's "SHOULD continue processing" then reads "up to the diagnostics limit".

### 21. [TSON-DATA] §9.1, §9: a regular expression has a cost the dialect does not bound

**The problem.** §9.1 says "**Regular expressions** are not a limit": I-Regexp's matching is linear-time by
construction, so "the pattern-complexity vector every other format warns about is closed here by the choice of dialect
rather than by a bound". Matching is linear in the text matched, but building the matcher is not bounded by the
pattern's length. A bounded quantifier repeats its atom, so `a{2147483647}` is seventeen characters of I-Regexp and
expands to an automaton of two billion instructions, and groups nested a million deep are as deep a recursion in a
parser that descends them. No processor builds the one or descends the other, and the spec gives a processor that
refuses one no category to report it under. Read literally, §9.1 leaves one report for the refusal, that the pattern
is no I-Regexp, which is false.

**What is running.** `ltr8-iregex` reads a pattern within three limits, which no option moves: an automaton of at most
200,000 instructions, at most 1,000 groups open at once, and a quantifier's count of at most 2^31 - 1. A pattern past
one, as a `regex` value or a `pattern` facet, is `LIMIT_EXCEEDED`, naming the limit and its figure, and is never a
verdict: it may be an I-Regexp another processor reads. A pattern longer than the library's 1,024 code points is the
same refusal, as #17 has every type's length beyond its default.

**The interpretation chosen.** §9.1's own terms: the refusal is this processor declining to spend, and a sender must not
receive it as a finding that the pattern is wrong. The sentence that a regular expression is not a limit is read as
saying that no limit is needed on the text matched, which holds.

**Suggested resolution.** §9.1 replaces the sentence with one that says the dialect bounds matching and not compilation,
and that a processor bounds what a pattern expands to, how deeply it nests and how large a count it takes, each refused
as §9.1's refusal. It states the three figures above as recommended defaults, so that a schema with a pattern loads at
every processor or at none, and §11.5 lists them with the schema-side limits, since a `pattern` facet is read when a
schema loads.

### 22. [TSON-DATA] §9.1, §5.5: a name's text before its form has no bound, and no limit permits refusing a run of marks

**The problem.** §5.5 has an `identifier_type` value put into its `normalization` form and then judged, its facets
counting the value. The work of making the form is bounded only by §9.1's token length, 1,048,576 code points, and it
is not linear: the JDK's forms take time that grows with the square of the text's length, and with the square of a run
of combining marks, which they put in order. No length facet bounds it, since a facet counts the value the form makes,
and under `NFKC_CASEFOLD` a value of 2,048 code points may be written in any number. #17 has the spec's author rule
that more than 30 marks in a row are refused before the form, as §9.1's refusal; §9.1 states no such limit, and none on
the length of a text put in a form.

**What is running.** A value read at an `identifier_type` position goes through `ltr8-unicode-identifier`'s parser,
which refuses, before any form, a text of more than 8,192 code points and one with more than 30 marks in a row as
written, a mark, U+FF9E and U+FF9F each counting one, a default ignorable that is no mark neither counting nor ending a
run. No option moves either. Each is `LIMIT_EXCEEDED`, naming the limit and its figure, and never a verdict: it may be a
name another processor reads. A value longer than the library's greatest `maxLength`, 2,048 code points once in its
form, is `LIMIT_EXCEEDED` too, as #17 has every library's length. The names the grammar reads, a field name, a type
name, an enum member and the lexer's tokens, are judged by the profile with neither limit, so a field name of a million
marks is still quadratic (#17).

**The interpretation chosen.** Both refusals are this processor declining to spend, so §9.1's terms: a refusal naming
the limit and its figure, and not a finding that the name is wrong.

**Suggested resolution.** §9.1 lists two limits with recommended defaults: the marks in a row, 30, counted as #17
has it, on every text put in a form; and the length of a text put in a form, 8,192 code points, four times a name's
upper bound in #17. §5.5 says a value past either is refused as §9.1's refusal, before its form and its facets.

### 25. §2.1, §4.1, §12.1: a schema that is only its imports cannot be written

**The problem.** A root schema map MUST hold at least one entry, so a document whose whole content is its header
cannot be a schema document. A schema that bundles other schemas for its importers (one import standing for several,
or a stated list of libraries a processor is built over) has to invent a declaration to satisfy the grammar, and that
declaration then occupies a name in every importer's namespace. Nothing else about such a document is unusual: its
namespace is its import closure, its imports are pinned like any others, and its root tag already names the kernel's
`schema` whatever it imports or declares (§2.1).

**What is running.** The behaviour below, which the text of Part 2 does not state; Part 2 is not changed.
- A root schema map may be empty: `!schema {}`, after any header and root annotations, is a schema document declaring
  nothing. It resolves, links, registers and compiles; its namespace is its import closure, and with no imports it is
  empty. Its resolved output is `!schema {}`, [TSON-DATA] §2.8's `empty-brace`, which a reader of `meta.schema` reads
  as an empty namespace by its type.
- A data document importing it reads its root's tag in that closure: over an empty schema importing a schema that
  declares `money`, `!money { … }` reads as a `money`.
- A schema map nested as an entry still holds at least one member. `geo => !schema {}` is a parse error, as before.
- The `tson` command states the libraries it is built over in such a document, `cli.tn`, its own and unregistered.
  No bundled document is one (#34).

**The statements it diverges from.**
- §2.1: "the map MUST contain at least one entry (§12.1)".
- §12.1: "A `schema-map` copies the shape of [TSON-DATA]'s `map` production but requires at least one entry — `{}`
  at schema-body position is a parse error", and the production
  `schema-map = "{" ws schema-map-entry *( separator schema-map-entry ) [ ws "," ] ws "}"`.
- §4.1: "The rules for a schema document's root map apply to every value of `meta.schema`", where one of them, that
  the map may be empty, is now the root's alone.

**Suggested resolution.** §12.1's `schema-document` takes a root production admitting `{}` (the data grammar's
`empty-brace`, or `schema-map` with its entries optional) while `nested-map` keeps `schema-map` as it is, and the
prose says so: §2.1, "the root map may be empty, the schema then declaring nothing and its namespace its import
closure; a map nested as an entry declares at least one member". §8.1 says the resolved output of such a schema is
`!schema {}`.

**Open with it.** Whether a nested map follows. Nothing found here forces it either way: an empty nested map would
declare a namespace with no member, which nothing can be reached through, and §4.1's "It declares at least one
member" states the nested rule on its own.

### 26. [TSON-DATA] §2.2.1, §3.3: a schema reference is wider than any rule reads, and `!!id` alone has a spelling rule

**The problem.** Three things the text states about a reference do not fit together.
- **The syntax is wider than the value.** A directive argument is "an IRI-reference" (§3.3), and §2.2.1 then refuses
  forms of one piecemeal (userinfo, a port, a fragment, a relative path with no host) and says nothing of the rest:
  any scheme, a network-path reference, `file://host/…`, an empty path. Each of those reads, under the stated
  reductions, to an identity it plainly does not name (`ftp://example.com/x.tn` is `https://example.com/x.tn`'s;
  `file://example.com/x.tn` a hosted identity; `https://example.com` the identity `example.com`).
- **The query is judged nowhere in particular.** §2.2.1 makes a query that is not a hash parameter an error, and a
  truncated hash one, but not when: a processor that strips the query to form the identity and reads the pin only on
  a resolution never refuses `?v=1` on a reference it does not follow, nor `?sha256=a&sha256=b` (which one is it?).
- **A document's own name has a rule a reference to it does not.** `!!id` "is written in canonical form, and only
  so", while a reference "MAY use any spelling of the same identity". The two are read differently for no rule that
  needs it: identity is compared as canonical text either way, and the strict form refuses a document whose name is
  spelled in A-labels that every reference to it may spell so.

**What is running.** The behaviour below, which the text of Parts 1 to 3 does not state; none of them is changed.
- One reading for every reference: `!!id`, `!!import`, an extern's `schema` and a schema library's key. An `!!id`
  is read as an `!!import` is, any spelling of its identity admitted and read to its canonical form: `!!id:"https://Example.COM/x.tn"` and `!!id:"https://xn--bcher-kva.example/x.tn"` name
  `example.com/x.tn` and `bücher.example/x.tn`.
- The reference is an IRI reference (RFC 3987) constrained: `http` or `https` (any ASCII case) with a host, or an
  absolute path written bare or after `file:` with an empty authority or none. Refused, each a resolver error: any
  other scheme, `file://host/…`, a network-path reference `//host/…`, a hosted scheme with no host, a relative path,
  an empty path, userinfo, a port, a fragment, a dot-segment, and the forms §2.2.1 already refuses in a host or path.
- The query, when present, is exactly one `sha256=` of 64 lowercase hex digits. Any other parameter, a second one (a
  repeated `sha256` included), an empty query (`x.tn?`), a trailing `&`, and uppercase or truncated hex are refused
  when the reference is read, whether or not it is ever resolved.
- The scheme is no part of the value: a hosted reference's canonical text is `https://` plus its identity, and a
  local one's its path, each with `?sha256=` and the pin where it has one.
- The parser checks only that a directive's argument is a single-line quoted token. `!!id:"not a uri"` parses; that
  it is no schema reference is a resolver error, as every other refusal of a reference already was. A schema
  document's header is judged by its resolver; a data document's, `!!id` and `!!import`s alike, on every read of it,
  schemaless included, each refusal reported at its own directive.
- A reference longer than 8,192 code points is refused under §9.1, the document not judged (#17).

**The statements it diverges from.**
- [TSON-DATA] §2.2.1: "**`!!id` is written in canonical form, and only so.** An identifying URI MUST already be
  canonical apart from scheme and hash query … `!!id:"https://Example.COM/x.tn"` and
  `!!id:"https://xn--bcher-kva.example/x.tn"` are errors … An identifier that is not in this form is an error, not a
  candidate for normalization". Both examples are read, and so is every other spelling of an identity.
- [TSON-DATA] §2.2.1: "it does so for a document's own name and for a reference to it differently", introducing the
  two bullets; the two are read alike.
- [TSON-DATA] §2.2.1: "The scheme is a *transport hint* … a consumer MAY fetch by whichever scheme its policy allows",
  with the reductions "(1) remove the scheme and its `://` delimiter, and (2) remove the query component", which
  admit every scheme; only `http`, `https` and `file` are read.
- [TSON-DATA] §2.2.1: "A reference with no authority component (a local `file:`-style or path-only reference) has an
  empty host", silent on `file://host/…` and on an authority with no scheme, both refused.
- [TSON-DATA] §2.2.1: "a query component, when present, MUST consist solely of hash parameters, and a query parameter
  whose name is not a recognized hash algorithm is an error"; the one parameter is `sha256`, once, and the error is
  raised where the reference is read.
- [TSON-DATA] §3.3: "in every directive of this series the argument is an **IRI-reference** (RFC 3987 §2.2): a URI,
  a relative or file reference …", and the table's "IRI-reference" for `id` and `import`: a relative reference is
  refused, and the parser does not judge the argument's syntax at all.
- [TSON-SCHEMA] §2.2: "Every directive value is an IRI-reference ([TSON-DATA] §3.3)"; §2.2.3 and §7.1: "The
  directive value is an IRI-reference identifying a published schema document", "Each directive value is an
  IRI-reference identifying a published schema document".
- [TSON-SCHEMA] §5.13: `schema` is "a reference to a published schema document on an `!!import` value's terms",
  typed `iri_reference`, which admits what the terms refuse; it is typed `meta.schema_reference`, whose grammar is
  this one (#23).
- [TSON-SCHEMA] §10.3: "The identity profile holds a document's own `!!id` to one spelling — the canonical form".
- [TSON-JSON] §1.6, item 18: "`!!id` is written only in canonical form, while a reference may use any spelling of
  the same identity".

**Why each.** Both lenient, because nothing compares a spelling: an identity is compared as canonical text, a
registry is keyed by it, and §2.2.1's serving rule ("serving it at its identity path") is met by the canonical text a
processor derives, not by the spelling a document carries. The constraints, because each refused form either names
no document (`?v=1`, a fragment) or names one the reductions would misread (another scheme, `file://host`, an
empty path), and a total grammar is easier to implement than a list of refusals over RFC 3987's. Eager, because a
reference that will be refused when followed is wrong when written, and a processor that never follows it otherwise
reports nothing. The parser's check goes because the reference's grammar is the resolver's question everywhere else,
and because the parse layer's check named the `iri_reference` atom, a type #23 moves out of the kernel.

**Suggested resolution.** §2.2.1 states the grammar of a schema reference as the constrained IRI reference above
(schemes, authority, path, the one-pin query), replaces its two bullets with one ("every reference, a document's own
`!!id` among them, may use any spelling of its identity and is read to its canonical form"), and says the query is
judged when the reference is read. §3.3 says a directive's argument is a single-line quoted token whose value is a
schema reference (§2.2.1), refused as a resolver error. [TSON-SCHEMA] §2.2, §2.2.3, §7.1 and §10.3 and [TSON-JSON]
§1.6 follow. #23's kernel type then states the grammar as a type.

### 27. §5.13, §8.1: an extern is "written as written" in resolver output, and its schema is a value with a spelling

**The problem.** Resolver output "writes an extern as written" (§5.13), "`!meta.extern { schema: S  type: N }` as
written" (§8.1's table), and an extern "is stated as written" (§4.1, §8.3). The phrase is there to say an extern is
not followed to its target, as an alias is not. Read literally it also fixes the spelling of `schema`, and `schema`
is a value of a type whose spellings are one value (#23): `"http://Example.COM/order.tn"` and
`"https://example.com/order.tn"` name one document and resolve to one value.

**What is running.** An extern in resolved output is `!meta.extern { schema: S'  type: N }`, `S'` the canonical text
of `S` with its pin, and `N` as written; no chain, each use naming the extern. Two schemas whose externs differ only
in the spelling of a reference resolve to equal output.

**The statements it diverges from.** §5.13: "Resolver output writes an extern as written, and each use by the
extern's name (§8.1)"; §8.1's table row for an extern; §4.1's and §8.3's "stated as written", where the reading is
the spelling of `schema`.

**Suggested resolution.** Say "as an entry, never followed to its target", and that `schema` is written as the value
it reads to (§8.1 writes every atom value so), so the phrase carries the one rule it is there for.

### 37. §5.7, §5.11: a refinement cannot move a bound from one option of its group to the other

**The problem.** §5.7 lets an ordered bound move only inward, "exclusive bounds, and kin" among them, and does not
say what a refinement does that names the other bound of a pair its source set: `a => !integer ^ { min: 0 }` then
`t => !a ^ { exclusive_min: 1 }`. Every numeric constructor declares the pair as a field group of two options
(`( min: number | exclusive_min: number )?`, §5.11), of which conforming data chooses at most one. The move is
inward, so §5.7 reads as allowing it; the refinement's constraints are its source's with its own laid over them, so
the body holds both members, which §5.11 refuses. The text settles neither whether the refinement's member replaces
its source's other option nor that the pair is an error.

**What is running.** The suggested resolution below, ruled a narrowing to allow. Where a refinement names one option
of a field group and its source chose another, the refinement's option replaces the source's in the merged body, and
the family's tightening check judges the move: `min: 0` then `exclusive_min: 1` or `exclusive_min: 0` resolves to
the exclusive bound alone, `exclusive_min: -1` is refused as below the source's floor, and `exclusive_min: 0` then
`min: 0` as widening. Every field group a bundled constructor declares is such a pair, `min`/`exclusive_min` and
`max`/`exclusive_max` on numeric.tn's four constructors and temporal.tn's five, and each family's check compares the
pair as one bound across its kinds. A single body stating both options is still refused as holding two. An integer
compares bounds by value alone, so `exclusive_min: -1` over `min: 0` is refused though it admits the same integers.

**Suggested resolution.** §5.7 says only how the two bodies merge: where a refinement names one option of a field
group whose other option its source chose, the refinement's option replaces the source's, so the resolved body holds
one option and §5.11 is kept. Whether the result narrows its source is the family's to judge and no rule of Part 2
(#41). numeric.tn's and temporal.tn's documents state theirs: a bound moves only inward, whichever option states it.

### 38. §7.5, §7.7, [TSON-DATA] §2.6: a set element's annotations and tag have no stated place in its identity

**The problem.** §7.5 makes two elements duplicates "if the element type's equality contract considers them equal",
an atom's being its value space, and every other element type's, a choice's among them, the processor's host
representation. It says nothing of an element's annotations or type annotation. [TSON-DATA] §2.6 says both for a
key, "at any layer": `!text a` and `a` are one key. So `[@a 1 @b 1]` under `set<int32>` has no stated verdict, nor
does `[!int32 1 1]`, and under `set<(cm | inch)>` the text does not say whether `[!cm 5 !inch 5]` holds one element
or two: §7.5 hands a choice to host equality, which sees two values of one number, and §2.6's rule for a key, read
over to the set, drops the tags that are the only difference. A key typed by that choice meets §2.6 head on: by its
letter `!cm 5 => a` and `!inch 5 => b` are one key, though the tags chose two types.

**What is running.** The owner's ruling: an annotation never takes part in the interpretation of data, and a type
annotation counts only where it selected a variant. So annotations are no part of any identity — a set's elements, a
map's keys, a FIXED field's pin, a sealed family's selector — in tree and bound output and in both encodings. A tag is
part of an identity only where it chose the type that read the value: a choice's variant, a record family's member
under §7.2's subsumption. There the identity is the type selected, not the spelling, so an alias of `cm` is `cm`,
beside the value as that type compares it. A tag restating the position's own type selects nothing: `[!int32 1 1]` is
one element twice. A subtype's value at a supertype's position compares as the subtype's atom compares it, which
lands where the supertype's would because every width of an atom family is one value space (§5.5): `[!int8 1 !int16 1
1]` under `set<integer>` is one element. With no schema a key's tag and annotations stay outside it, as §2.6 says,
and `!int32 1` and `1` are one key. A key under a choice keeps its variant, against §2.6's letter.

**Suggested resolution.** §7.5 gains, after its first sentence of the equality contract: "An element's annotations
are no part of its identity. Its type annotation is part of it only where it selected the type that read the value —
a choice's variant, or a member of a record family at the family's position — and then as the type it selected,
not as written; one that names the position's own type, or a type the value would have been read by untagged,
selects nothing. The value is then compared as the selected type compares it." [TSON-DATA] §2.6's last sentence
becomes "A key's annotations do not participate in identity at any layer, and its type annotation participates only
where a declared key type lets it select the type that reads the key ([TSON-SCHEMA] §7.5): with no schema `!text a`
and `a` are the same key." §7.7's key rule then cites §7.5 for both.

### 41. §5.5, §5.7: Part 2 states for every family what coheres and what narrows, which is each family's own

**The problem.** §5.7 declares a tightening rule per facet kind "once here for every family" (an ordered bound moves
inward, and so on), and §5.5 states which bodies of each family are coherent. The families now sit in libraries, each
with a document of its own, and any schema may declare a constructor (§8.3). Which facets a family has, which bodies
of them it holds coherent and what it means for one body to narrow another are the family's implementation to choose:
a catalogue in Part 2 either binds a family it has never seen or is silent on it. #13, #14, #35, #36 and #37 are each
a facet the catalogue did not cover.

**What is running.** A processor asks a family two questions and judges nothing of a facet itself: whether a body is
coherent, and whether a refined body narrows its source (`Atom.coherenceCheck`, `Atom.constraintsCheck`). The bundled
families answer as §5.5 and §5.7 state today.

**The owner's ruling.** Part 2 is as hands-off as it can be: coherence and the meaning of refinement are decided by
the atom's implementation, and each library's document states its own.

**Suggested resolution.** Part 2 keeps what holds of every family: a refinement never changes the field set, how its
body merges with its source's (#37), that the result IS-A the source, and that a processor refuses a body its family
holds incoherent and a refinement its family does not hold a narrowing. §5.7's rules per facet kind and §5.5's
per-family coherence leave Part 2 for each library's document; the kernel's own families keep theirs in Part 2.

**An alternative under consideration, not decided.** That an atom is not refined at all: each named atom is a
construction of its constructor, stating its own facets (`age => !numeric.integer_type { min: 0  max: 150 }`), and one
atom is never a subtype of another. Narrowing then has no meaning to state anywhere, and #37 has no case. What goes
with it is IS-A between atoms, which a subtype record narrowing an atom-typed field (§5.8), a bound on a parameter
(§5.10) and a tag naming a subtype of a variant (§5.4) each rest on, and the inheritance of a source's facets, which
an author restates. The kernel's own `enum` and `identifier_ref`, written as refinements of an incomplete instance,
need another spelling.

## The series: what the kernel holds and which libraries there are

**The owner's direction (2026-12-29), for after the libraries land.** A map's key type is one whose uniqueness is
calculated: at first an atom alone, and possibly then a tuple or a record holding atoms only, one level deep. §7.7's
"Typed key equality" changes with it: a key's identity is its type's, as an element's is by §7.5, and "the processor's
host equality over what it built" goes.

### 23. §9, §5.13, [TSON-DATA] §2.2.1: the kernel types a schema reference as `iri_reference`, and so holds part of `net`

**The problem.** §9 puts "the network and identifier families" in a library outside the kernel, and `net.tn` declares
them. The IRI family is the exception: `meta.tn` declares `net.iri_type`, `net.scheme_name` and `net.scheme_set` under
`net`, and the root names `iri` and `iri_reference`, because two of the kernel's own declarations name them:

```
extern             => meta.top & { schema: iri_reference  type: text }
atom.specification => { spec: iri }
```

A third use is outside the schema: [TSON-DATA] §2.2.1 makes an `!!id` or `!!import` value an IRI-reference. Two
things follow.

- **The type is wider than the value.** §5.13 says `schema` is "a reference to a published schema document on an
  `!!import` value's terms", and [TSON-DATA] §2.2.1 says what that is: a spelling of a document's identity that reads
  to its canonical form (a path-only reference among them), with an optional `?sha256=` pin. `iri_reference` admits
  more: any scheme, userinfo, a port, a fragment. So `!meta.extern { schema: "mailto:a@example.com"  type: t }`
  conforms to the type the kernel declares and is refused by a rule the type does not state.
- **`net` has two declaring documents.** `net.tn`'s `uri_type` is declared "with `net.iri_type`'s facets" and types
  `schemes` with the kernel's `net.scheme_set`. A processor that loads a library as a unit (its document, its atom
  parsers, the host classes its values bind to) cannot hold the network families in one: the IRI's constructor, and
  the host classes an IRI or a URI reads to, are the kernel's, and the URI's constructor is the library's.

`numeric` was shared the same way, and is no longer: the kernel's own facets (`min_items`, `max_length`) count with
`meta.count`, a type of the kernel's own and no integer, and the integer family is `numeric.tn`'s (#30), so the type
system describes itself without `numeric`, and it has no need of RFC 3987 either.

**What is running.** The design below, on this branch's `meta.tn`, `net.tn` and the engine; the text of Parts 1 and 2
is not changed, and the statements it diverges from are listed after it.
- **The kernel declares `meta.schema_reference`**, the instance of its constructor `meta.schema_reference_type`, an
  atom family composing `meta.atom` directly with **no facets**, under `meta` and with no root name. Its grammar is
  #26's reference (the one an `!!import` value is read by): any other text, an IRI-reference included, is outside it,
  a resolver error where the value is read. Its classifying annotations are `@atom.ordering:NONE` and
  `@atom.bounded:false`. `extern`'s `schema` is typed with it:
  `extern => meta.top & { schema: meta.schema_reference  type: text }`.
- **Its value is the identity and the pin**, held in a value type of its own and never in the host's IRI or URI type:
  `"http://Example.COM/order.tn"` and `"https://example.com/order.tn"` are one value, whose canonical text is the
  second, and a pinned reference is another value with the same identity. The host stays §2.2.1's internationalised
  `host`, so the kernel's reader needs a host reader and not `net.tn`.
- **An extern holds that value in the resolved model and in resolved output**, which writes its canonical text
  (#27). An extern whose `schema` is no schema reference is refused through the extern when the externs load with the
  imports, before any name resolves, as a schema error and not a gap.
- **`net.tn` declares all of `net`**: `net.iri_type`, `net.scheme_name` and `net.scheme_set` beside `net.uri_type`,
  with the root names `iri` and `iri_reference`. The kernel declares nothing under `net`, `numeric` (#30) or
  `binary` (#31), so its root holds eight names (`void`, `boolean`, `text`, `regex`, `doc`, `enum`, `set`, `schema`)
  and its machinery three maps (`meta`, `atom`, `unicode`). A schema importing the kernel alone may declare `iri`,
  `iri_reference` and a map `net` of its own; one importing `net.tn` has the IRI names.
- **`atom.specification`'s `spec` is `text`**: an address a reader follows and no rule reads, so it needs no IRI type
  the kernel could not name.
- **Not built:** an `!!id` and an `!!import` are read by the same grammar (#26), but the header is not stated as
  typed by `meta.schema_reference`, which §2.2.1 would have to say.

**The statements it diverges from.**
- §9's table, the kernel's row: roots "`void`, `boolean`, `integer`, `int64`, `text`, `bytes`, `iri`,
  `iri_reference`, `regex`, `doc`, `enum`, `set`, `schema`" and "`net`: `net.iri_type`, `net.scheme_set` and
  `net.scheme_name`"; `iri` and `iri_reference` are net.tn's roots and the three `net` members its own. The `net.tn`
  row's "`net`, beside the kernel's members" is `net`, which this document alone declares.
- §2.2.3: "the kernel's own maps are open on the same terms: … `net.tn` [adds its members] to the kernel's `net`"; the
  kernel has no `net`. "a schema importing `core.tn` reserves the kernel's thirteen root names"; the kernel has eight
  (#30, #31).
- §1.4 (the naming paragraph): "The kernel's root entries — `void`, `boolean`, `integer`, `int64`, `text`, `bytes`,
  `iri`, `iri_reference`, `regex`, `doc`, `enum`, `set` and `schema`", the same list, which loses `integer` and
  `int64` too (#30), and `bytes` (#31).
- §9: "the canonical instance lives in the same document — `void`, `integer`, `int64`, `text`, `meta.identifier`,
  `iri_reference`, `iri`, `regex` and `bytes` in the kernel"; the two IRI instances are net.tn's, `bytes` is
  binary.tn's (#31), and `meta.schema_reference` is the kernel's. "What the kernel holds … every name the cycle's
  declarations reference (`integer`, `text`, `regex`, `iri`, `boolean`, the references)" loses `iri`.
- §7.4: "The kernel's second instance is `net.scheme_name`"; the kernel has one `unicode.identifier_type` instance,
  `meta.identifier`, and `net.scheme_name` is net.tn's.
- §4.1 (the kernel's declarations) and §5.13: `extern => meta.top & { schema: iri_reference  type: text }`; `schema`
  is `meta.schema_reference`.
- §5.8's facet block: `atom.specification => { spec: iri }`; `spec` is `text`.
- [TSON-DATA] §5.5's table: `!iri` and `!iri_reference` in the library column as "kernel"; both are `net`'s.
- §13.2's digests move with the documents, as they do whenever one changes; [TSON-JSON] item 22 counts the kernel's
  maps as they are, three (#30, #31).

**What it costs.** `iri` and `iri_reference` are names every schema wrote with no import. A schema using either
imports `net.tn`, which is the price §9 already sets on every other network family. The kernel's content
and identity change, so this is a revision's change and not an erratum.

**Suggested resolution.** §9's table and paragraphs, §2.2.3, §1.4, §4.1, §5.8, §5.13 and §7.4 state the layout above,
and [TSON-DATA] §5.5's two rows name `net`. §9 adds `meta.schema_reference` to the kernel's vocabulary, its value and
grammar stated once in [TSON-DATA] §2.2.1 (#26), and §2.2.1 names it as the type every header value is read as, so the
grammar a processor applies to a reference is the one the kernel states.

### 24. §9, [TSON-DATA] §1.5, §3.2, §5.1: `core.tn` imports every library, and the vocabulary is one unit

**The problem.** Two rules make the three libraries one unit a processor cannot divide.
- **`core.tn` imports all three** (§9), and it is the import nearly every schema writes, so a processor that loads
  `core.tn` loads `numeric.tn`, `temporal.tn` and `net.tn` whichever of them the schema uses.
- **The built-in vocabulary is implemented as a unit** ([TSON-DATA] §1.5), "a property of the revision and not of
  the deployment" (§3.2), so a data-format processor reads every row of §5 or does not conform.

A library is otherwise a separable thing: it imports the kernel alone, declares its names under a map of its own,
and its atoms need a parser and a host value an implementation gets from somewhere. An implementation that holds
each library as a module of its own (its document, its constraint records, its parsers, the host classes its values
bind to) cannot offer a processor without the temporal one, and a consumer that reads no date carries the library
that parses them.

**What is running.** The behaviour below, which the text of Parts 1 and 2 does not state: `temporal.tn` is changed,
`core.tn` is gone (#34), and the two parts are not.
- A schema writing `date`, `time`, `datetime`, `duration` or `period` imports `temporal.tn`, and in a schema whose
  closure does not hold it those names and `temporal` are free.
- A processor is built over the kernel and the libraries it is given. The vocabulary a document with no import has
  is the kernel's rows and those libraries' rows, each library whole. `!date` under a processor not given the
  temporal library is the resolver error any name outside the vocabulary is.
- A schema importing `temporal.tn` under a processor not given the library is refused as a schema that cannot be
  obtained, the library's identity named.
- `policy.tn` is held the same way, though it declares no built-in name: a processor not given its library refuses a
  document or schema importing it as one that cannot be obtained, the identity named, and a deployment's policy
  document reads only under a processor given it. The processor built with no libraries named holds the kernel alone
  (#34): it has no integer type, which is `numeric.tn`'s (#30), so `!integer` and `!int64` are outside its vocabulary,
  and a number token with no type annotation still resolves by base type resolution ([TSON-DATA] §4). It has no
  `!bytes` either, which is `binary.tn`'s (#31).
- The `tson` command is built over the eight libraries `cli.tn` imports; both conformance runners are built over the
  kernel alone, so a vector reaching a library fails rather than passing on one the corpus does not name.

**The statements it diverges from.**
- §9: "Implementations MUST pre-load the kernel (§3.4, §10.1) and SHOULD pre-load the libraries", over "Six bundled
  documents". A processor here pre-loads the kernel and the documents of the libraries it is given, and nothing
  else (#34).
- §1.5's artifact table: `core.tn` is "The bundle: imports the three libraries".
- §1.6: the first example imports `core.tn` alone and writes `due?: date`. It is refused, `date` unresolved, until
  it imports `temporal.tn` too.
- §2.2.3: a schema importing `core.tn` reserves "the map names `meta`, `atom`, `numeric`, `unicode`, `net`, `binary`
  and `temporal`", and the libraries' roots, the five temporal ones among them.
- §3.1: "`core.tn` imports the three libraries so that one import brings every bundled type".
- §7.1: a schema wanting a library's names imports the library "or `core.tn` for all".
- §9's table gives `core.tn` the imports `numeric.tn`, `temporal.tn`, `net.tn`, and the paragraph under it says
  "`core.tn` is the bundle" and "`core.tn` imports the three, so a schema wanting every bundled type imports
  `core.tn` and reserves those, `temporal` and every root above".
- §10.2: "`core.tn` pins the libraries", where it pins two.
- [TSON-DATA] §1.5: a processor "MUST recognise every type-annotation name in the built-in vocabulary … the
  vocabulary is implemented as a unit, so two conforming processors never disagree on whether a built-in name is
  meaningful". Two processors given different libraries disagree on `!date`.
- [TSON-DATA] §3.2: "The vocabulary is a property of the revision and not of the deployment (§1.5), so the
  rejection is a portable finding about the document — a category error, never a refusal".
- [TSON-DATA] §5 and §5.4: the vocabulary is "a fixed set", the temporal rows unconditionally in it.
- [TSON-DATA] §5.1 and §5.5: "`core.tn`, which imports the three libraries and so has every one".

§13.2's digest for `temporal.tn` is the changed document's.

**What it costs.** A verdict on a schemaless document is no longer a property of its bytes alone: `!date 2027-01-01`
is read by a processor given the temporal library and rejected by one that is not, and the rejection is worded as
it is for `!uiid`, which no processor reads. The alternative that keeps the two apart, not built: a name in a row
of §5 whose library the processor was not given is a refusal naming the library (§9.1's category, the document not
judged), which needs every processor to know the rows of the libraries it does not carry.

**Suggested resolution.** §9 and the passages above lose `core.tn` (#34), and §1.6's example imports
`temporal.tn`. [TSON-DATA] §5.1 says the vocabulary a processor reads is the kernel's rows
and the rows of each library it carries, a library carried whole or not at all; §1.5 requires a processor to
recognise those names and to state which libraries it carries; §3.2 says a name in no row is rejected by every
processor, and a name of a library not carried by that processor alone. §9's pre-loading sentence says a processor
pre-loads the kernel and each bundled document whose library it carries, and that one which does not carry a
document's library treats an import of it as a schema it cannot obtain.

### 29. §9, §1.5, [TSON-DATA] §5.5: `uuid` and `media_type` are libraries of their own, and uuid.tn's constructor has no map

**The problem.** §9 puts "the network and identifier families" in `net.tn`, which declares `uuid` and `media_type`
beside the address, host and URI families. Neither is read by the standards the rest of `net.tn` is: a UUID is RFC
9562's and a media type RFC 6838's and RFC 9110's. An implementation that holds each library as a module of its own
(its document, its constraint records, its parsers, the host classes its values bind to, and the library those are
read through) cannot hold `net.tn` as one unit: it carries a UUID reader and a media type reader for every schema
that writes an address, and the network library depends on two libraries it has no other use for.

Taking them out meets a second problem. §9's placement convention puts "a library's [machinery] under one map of its
own name", and a UUID library's own name is `uuid`, the root an author writes. §2.2.3 has "a map's name [collide] with
any entry of that name that is no schema map", and in one document the two would be one key twice ([TSON-DATA] §2.6),
so the convention cannot be met.

**What is running.** The layout below, on this branch's bundled schemas and the engine; the text of Parts 1 and 2 is not
changed, and the statements it diverges from are listed after it.
- **`uuid.tn`** (`https://tson.io/2027/41/m/uuid.tn`) imports the kernel alone and declares two entries, both at its
  root and no map: the constructor `uuid_type`, with `spec` pinned to RFC 9562 and `version` a `meta.count`, and
  `uuid => !uuid_type {}`.
- **`http.tn`** (`https://tson.io/2027/41/m/http.tn`) imports the kernel alone and declares the map `http`, holding
  `http.media_type_type`, and `media_type => !http.media_type_type {}` at its root.
- **`net.tn` declares neither family**: its root holds `email`, `ipv4`, `ipv6`, `cidr4`, `cidr6`, `mac`, `hostname`,
  `host`, `uri_reference`, `uri`, `iri_reference` and `iri`, and `net` its ten constructors, `net.scheme_set` and
  `net.scheme_name`.
- **A schema imports the family's document.** One importing `net.tn` alone names neither and may declare `uuid`,
  `media_type` and a map `http` of its own; one importing `uuid.tn` or `http.tn` has that family and the kernel's
  vocabulary, and reserves `uuid_type` at the root or `http` as a map name. No document imports the three (#34).
- **A processor holds them as it holds `net.tn`** (#24): one given the library reads a schemaless `!uuid` or
  `!media_type` as before, and one not given it reads neither (#34). The families' facets, grammars and value spaces are
  unchanged.

**The choice it rests on, not ruled.** Where `uuid_type` sits, the convention being unmeetable:
- **At the root, no map** (running). The constructor is named by what it is, as every other constructor is, and the
  path is one word. It is the one bundled constructor outside a map, and it reserves a root name, `uuid_type`, in
  every schema importing `uuid.tn`: such a schema cannot declare its own `uuid_type`.
- **A map named for the family's concept.** Keeps the convention, at the cost of a second word for one concept: the
  word for what a UUID is, an identifier, is the kernel's `meta.identifier`'s and `unicode.identifier_type`'s, a name's
  grammar, so the map is either that word in a second meaning or a new one.
- **A member of `binary.tn`'s open `binary`** (`binary.uuid_type`). Reserves no new name, but files a UUID's
  constructor with `bytes`', whose text forms are RFC 4648's and not a UUID's, in a map two unrelated documents then
  declare.

**The statements it diverges from.**
- §9: "Six bundled documents carry the series' vocabulary"; there are eight, nine with `binary.tn` (#31). Its
  placement convention, "a library's under one map of its own name", which `uuid.tn` does not meet, and its examples
  of what an author writes by path, "`!net.uuid_type {}`", which is `!uuid_type {}`.
- §9's table: the `net.tn` row's roots list `media_type` and `uuid`, and its maps `net.media_type_type` and
  `net.uuid_type`; there is no row for `uuid.tn` or `http.tn`; the `core.tn` row names a document there is not
  (#34).
- §9: "the canonical instance lives in the same document — … `media_type`, `uri_reference`, `uri` and `uuid` in
  `net.tn`"; the two are `http.tn`'s and `uuid.tn`'s.
- §1.5's artifact table: `net.tn` is "the address, network, host-name, host, media-type, URI, UUID and email
  families"; `uuid.tn` and `http.tn` have no row.
- §3.1's chain: "library (numeric.tn, temporal.tn, net.tn)"; §3.3.4: "`uuid` from `net.tn`".
- The constructor's path, `net.uuid_type`, in §3.3.1 ("`!net.uuid_type {}`"), §4.1 ("`net.uuid_type => meta.atom &
  atom.specification & { … }`"), §5.5 ("`net.uuid_type.version`"), §5.7's table ("`user_id => !net.uuid_type {}`")
  and §7.4 ("`meta.ref<net.uuid_type>`"); it is `uuid_type`. §13.1's RFC 6838 and RFC 6839 rows name
  `net.media_type_type`, which is `http.media_type_type`.
- §13.2 has no row for `uuid.tn` or `http.tn`; its `net.tn` row carries the changed document's digest.
- [TSON-DATA] §5.5's table: `!uuid` and `!media_type` in the library column as `net`, with the column's paragraph
  naming `net` "the network and identifier library `net.tn`"; [TSON-DATA] §5.1: a schema imports "`numeric.tn`,
  `temporal.tn` or `net.tn` for each family's rows, or `core.tn`, which imports the three libraries" (#34).

[TSON-JSON] item 17 and item 22, and §5's kinds row, are edited to the layout above.

**What it costs.** A schema importing `net.tn` alone and writing `uuid` or `media_type` imports `uuid.tn` or `http.tn`
beside it. `uuid_type` and `http` are reserved names in a closure holding `uuid.tn` or `http.tn`.

**Suggested resolution.** §9 lists eight documents, with rows for `uuid.tn` and `http.tn`, `net.tn`'s row without the
two families; its convention is stated for the choice ruled above, and the passages
listed name the constructors by their paths there. §1.5, §3.1, §3.3.4 and §13.1 follow, §13.2 gains the two rows, and
[TSON-DATA] §5.5's library column names `uuid` and `http`.

### 30. §9, §5.3, §7.4, [TSON-DATA] §7.6, §9.1: a count is an integer, so the kernel cannot describe itself without `numeric`

**The problem.** Every count facet in the series, a length, an item count, a digit count, a prefix, a UUID version and
a width's `bits`, is typed by `numeric.count`, `!int64 ^ { min: 0 }`, and `int64` refines the arbitrary-precision
`integer`. So the kernel declares the integer family, `numeric.integer_type`, `numeric.integer_size` and
`numeric.integer_member_set` with it, only so that a type can say how many items an array holds; the integer family
sits on the kernel's one wait cycle (§3.4) for the same reason; and a count takes every spelling an integer has, so
`[text; 0x2..]` is refused by §5.3's `decimal-natural` while `!meta.array { min_items: 0x2 }`, the same construction,
loads, and `max_length: +5`, `max_length: 1_000` and `max_length: -0` are counts. A processor holding the kernel alone
needs arbitrary-precision arithmetic to read its own facets.

**What is running.** The design below, on this branch's `meta.tn`, `numeric.tn` and the engine; the text of Parts 1
and 2 is not changed, and the statements it diverges from are listed after it.
- **The kernel declares `meta.count`**, the instance of its constructor `meta.count_type`, under `meta` with no root
  name: an atom family of its own, composing `meta.atom` directly, never a refinement of `integer`.
  ```
  count_type => meta.atom & { min?: meta.count  max?: meta.count }
  @atom.ordering:TOTAL @atom.bounded:true @atom.exact:true @atom.numeric
  count => !meta.count_type {}
  ```
- **Its values are 0 to 2^63-1**, and its grammar is `"0" / ( %x31-39 *DIGIT )`: decimal digits, no sign, no leading
  zero, no base prefix, no digit separator, no fraction or exponent, so one value has one spelling. A text outside it
  is a resolver error; a well-formed count past 2^63-1 a validation error; at schema load both are schema errors.
- **`min` and `max` are inclusive and its only facets**, each a `meta.count`. A refinement raises `min` and lowers
  `max` (§5.7), and `min` above `max` admits nothing (§7.4). An author writes and refines it like any atom:
  `!meta.count ^ { min: 1 }`.
- **Every count facet is a `meta.count`**: in `meta.tn` (the length, item and size facets), `numeric.tn`
  (`total_digits`, `fraction_digits`), `temporal.tn` (`fraction_digits`), `net.tn` (the prefix bounds) and `uuid.tn`
  (`version`). `policy.tn`'s `limit` is `!meta.count ^ { min: 1 }`. `numeric.count` is no name.
- **The integer family is `numeric.tn`'s.** `numeric.integer_type`, `numeric.integer_size` and
  `numeric.integer_member_set` are members of its `numeric`, and `integer` and `int64` roots beside `int8` to
  `uint256`, each with the `@doc` it had. `numeric.tn` imports the kernel alone, and the kernel declares nothing under
  `numeric` and no number but `meta.count`: its root holds eight names (`void`, `boolean`, `text`, `regex`, `doc`,
  `enum`, `set`, `schema`), `bytes` being `binary.tn`'s (#31), and its machinery three maps (`meta`, `atom`,
  `unicode`).
- **A schema importing the kernel alone has no integer.** `integer`, `int64` and `!numeric.integer_type` are
  unresolved references in it, and it may declare `integer`, `int64` and a map `numeric` of its own. One importing
  `numeric.tn` has the family as before.
- **`bits` is `numeric.tn`'s `integer`**, a constructor's facet typed by an instance of its own family, which
  resolves under §3.4.1's order. A width takes every spelling an integer has (`0x40`, `+8`, `1_0`) and any
  magnitude, 2^63 and past it included; a width below 1, `0` or `-8`, is refused by §7.4's coherence rule.
- **The kernel's wait cycle holds no integer.** Measured on `meta-resolved.tn`, it holds 28 entries: `boolean`,
  `text`, `void`, `unicode.text_type`, `meta.count`, `meta.count_type` and the `meta` records, references, sets and
  slots around `meta.record`. A count reaches the cycle through `min_items`, which `meta.record`'s `parameters` and
  `meta.enum_set` write through `[T; 1..]`.
- **A processor over the kernel alone reads no integer type** (#24). A number token with no type annotation resolves
  by base type resolution ([TSON-DATA] §4) as before, and `!integer` and `!int64` are names `numeric.tn`'s library
  gives, as `!int32` is; the processor built with no libraries named carries it.
- **A count is number-class (§5.4)**, so `( meta.count | integer )` is not disjoint and `( meta.count | text )` is.
- **In JSON a count is a number** written as the same digits ([TSON-JSON] §5.3): `-1`, `-0`, `1.0` and `1e2` are
  numbers outside the count's grammar, a contract rejection.

**The statements it diverges from.**
- §1.4: "`meta.record`, `unicode.text_type`, `numeric.count`" as examples of a kernel path; there is no
  `numeric.count`. "The kernel's root entries — `void`, `boolean`, `integer`, `int64`, …"; `integer` and `int64` are
  `numeric.tn`'s (#23 has the IRI names).
- §1.6: "`priority` and `title_text` refine the kernel's `integer` and `text` instances"; `integer` is `numeric.tn`'s,
  reached through `core.tn`'s closure, which goes (#34).
- §2.2.3: "the kernel's thirteen root names and the map names `meta`, `atom`, `numeric`, `unicode`, `net` and
  `binary`"; eight root names (#31), and `numeric` is `numeric.tn`'s map, `binary` `binary.tn`'s.
- §3.4: the cycle is "the entries around `meta.record`, `meta.map`, `meta.field_map`, `meta.record_field`,
  `meta.enum_type`, `boolean`, `integer`, `text`, `numeric.count` and …"; it holds `meta.count` and
  `meta.count_type`, not `integer` or `numeric.count`. §9's statement of the cycle, which also lists
  `numeric.integer_type` and `numeric.integer_size`, the same. §3.4.1's table marks
  `integer_type.multiple_of?: integer` "sound: the kernel"; it is sound in `numeric.tn`, the kernel's cycle not
  involved.
- §5.3: "A count facet admits any value of `numeric.count` — 0 to 2⁶³−1 (§9)": of `meta.count`, the range unchanged.
  The size bound is `decimal-natural` ([TSON-DATA] §7.6), which admits `_` between digits; a size bound is a
  `meta.count`, so `[text; 1_000]` is refused.
- §7.4: "a count — a length, an item count, a digit count, a prefix, a UUID version — is a `numeric.count`"; it is a
  `meta.count`. `bits` is no count: it is `integer`.
- §8's table: the value refinement row's example `numeric.count`; `meta.count` is a construction,
  `!meta.count_type {}`, and `policy.limit` is the kernel-adjacent refinement.
- §9's table, the kernel's row: its roots list `integer` and `int64`, its `numeric` map `numeric.integer_type`,
  `numeric.integer_size`, `numeric.integer_member_set` and `numeric.count`, and the `meta` map neither
  `meta.count_type` nor `meta.count`; the kernel has no `numeric`, and the three integer members and the two roots are
  in `numeric.tn`'s row, whose "`numeric`, beside the kernel's members" is `numeric`, which this document alone
  declares. §9: "every count by `numeric.count` (§9's `numeric` map), the non-negative half of `int64`"; by
  `meta.count`, a family of its own. The kernel's instance list, "`void`, `integer`, `int64`, `text`, …", loses
  `integer` and `int64` to `numeric.tn`'s and gains `meta.count`.
- §9: "one importing `temporal.tn` alone … may declare `int32` as an entry of its own, though not `numeric`, which the
  kernel declares"; it may declare `numeric`, `integer` and `int64` too. "reserves the kernel's thirteen root names
  and the map names `meta`, `atom`, `numeric`, …"; eight (#31), and no `numeric`. "the maps two of them declare, `numeric`
  and `net`, are open"; no bundled map has two declaring documents. "What the kernel holds … every name the cycle's
  declarations reference (`integer`, …)" and "the numeric tiers beyond `integer` and `int64`"; the cycle names no
  integer, and every numeric tier is a library's.
- §7.1, on a document with no import, "the kernel's for `!text`, `!integer`, `!bytes`": `!integer` is
  `numeric.tn`'s, and `!bytes` `binary.tn`'s (#31).
- [TSON-DATA] §5.1: "the kernel `meta.tn` for `!text`, `!integer` and the rest of its root"; `!integer` is
  `numeric.tn`'s. [TSON-DATA] §5.6: "`!integer` and `!int64` denote the kernel's `integer` and `int64`" and "matching
  the kernel's `integer`"; both are `numeric.tn`'s, as every other row of the table is.
- [TSON-DATA] §9.1: "A limit is a positive `int64` — 1 to 2⁶³−1, the `policy.limit` type"; a positive `meta.count`,
  the range unchanged and the spelling the count's.
- §13.2's digests move with the documents.

**What it costs.** A count facet written with a sign, a radix, a separator or a leading zero no longer loads, and a
policy limit written so no longer reads. None is in the bundled documents or the corpus. A schema importing the kernel
alone and writing `integer` or `int64` imports `numeric.tn` beside it. The
kernel's content and identity change, so this is a revision's change and not an erratum.

**Suggested resolution.** §9 declares `meta.count_type` and `meta.count` in the kernel's `meta` map, and states the
grammar once, as [TSON-DATA] §7.6's `decimal-natural` without the separator, which §5.3's size bound then names. §1.4,
§3.4, §5.3, §7.4, §8 and §9 name `meta.count` where they name `numeric.count`; [TSON-DATA] §9.1 names a positive
`meta.count`. §9's table moves the integer family and `integer` and `int64` to `numeric.tn`'s row, and §1.4, §1.6,
§2.2.3, §3.4.1, §7.1 and §9's paragraphs, with [TSON-DATA] §5.1 and §5.6, name `numeric.tn` where they name the
kernel's integer.

### 31. §9, §2.2.3, §5.5, [TSON-DATA] §5.3: `bytes` is in the kernel, which reads nothing through it

**The problem.** §9 keeps in the kernel what the type system needs to describe itself and "the concepts that belong
with them", `bytes` among them, and puts "a data-format family most schemas never use" in a library. Since the kernel's
counts are `meta.count` (#30), no declaration of the kernel's names `bytes`, `binary.bytes_type` or
`binary.bytes_encoding`: they are outside its wait cycle and its closure, and nothing the kernel reads, a schema
reference, a count or a name, is an octet sequence. The family is a data format read by RFC 4648, as the others are by
their RFCs. An implementation that holds each library as a module of its own (its document, its constraint records,
its parsers, the host classes its values bind to, and the library those are read through) carries an RFC 4648 codec in
its kernel for a family the kernel never uses.

**What is running.** The layout below, on this branch's bundled schemas and the engine; the text of Parts 1 and 2 is not
changed, and the statements it diverges from are listed after it.
- **`binary.tn`** (`https://tson.io/2027/41/m/binary.tn`) imports the kernel alone and declares the map `binary`,
  holding `binary.bytes_encoding` and `binary.bytes_type`, and `bytes => !binary.bytes_type {}` at its root, each as
  the kernel declared it: the same paths, facets, annotations and `@doc`. Its length facets are `meta.count`.
- **The kernel declares neither**: its root holds eight names (`void`, `boolean`, `text`, `regex`, `doc`, `enum`,
  `set`, `schema`) and its machinery three maps (`meta`, `atom`, `unicode`). Its wait cycle, 28 entries, and the
  cycle's closure, 57, are unchanged.
- **A schema importing the kernel alone has no `bytes`.** `bytes` and `!binary.bytes_type` are unresolved references
  in it, and it may declare `bytes` and a map `binary` of its own. One importing `binary.tn` has the family, and may
  declare neither name.
- **A processor holds it as it holds `numeric.tn`** (#24): the processor built with no libraries named holds it, so a
  schemaless `!bytes "AQID"` reads as it did. One built over the kernel alone has no `!bytes`, the resolver error any
  name outside its vocabulary is, and reads no octet sequence anywhere, a host class bound to octets included. The
  family's facets, grammar and value space are unchanged, and so is [TSON-DATA] §9.1's decoded binary size, a limit
  on values only the library reads.

**The statements it diverges from.**
- §1.4: "The kernel's root entries — `void`, `boolean`, `integer`, `int64`, `text`, `bytes`, …"; `bytes` is
  `binary.tn`'s (#23 and #30 have the other names).
- §1.5's artifact table and "eleven companion artifacts": no row for `binary.tn`.
- §2.2.3: "the kernel's thirteen root names and the map names `meta`, `atom`, `numeric`, `unicode`, `net`, `binary`";
  the kernel's are eight and three, and a closure holding `binary.tn` reserves `binary` and `bytes`.
- §5.5's `bytes` paragraph: "The kernel declares one `bytes` and no spelled siblings"; `binary.tn` declares it.
- §7.1: "the kernel's for `!text`, `!integer`, `!bytes` and the rest of its root"; `!bytes` is `binary.tn`'s.
- §9: "Six bundled documents"; there are nine with #29's two. Its placement convention, "the kernel's under six":
  three. Its table: the kernel's row lists `bytes` among its roots and "`binary`: `binary.bytes_type` and
  `binary.bytes_encoding`" among its maps, and there is no row for `binary.tn`.
- §9: "the canonical instance lives in the same document — … `bytes` in the kernel"; it is `binary.tn`'s. "What the
  kernel holds … the concepts that belong with them (`meta.tuple`, `meta.choice`, `meta.param`, `bytes`, `doc`,
  `set`)"; `bytes` is a data-format family, in a library outside the kernel.
- §13.2 has no row for `binary.tn`, and its other rows carry the changed documents' digests.
- [TSON-DATA] §5.3's table: `!bytes` in the library column as `kernel`; and "Under a schema the same type, the
  kernel's `bytes`"; both are `binary.tn`'s. [TSON-DATA] §5.5's paragraph on the library column names no `binary`.
- [TSON-DATA] §5.1: "the kernel `meta.tn` for `!text`, `!integer` and the rest of its root"; its root holds no
  `bytes`, which a schema reaches through `binary.tn`.

[TSON-JSON] item 22 and §5.6's `bytes` paragraph are edited to the layout above.

**What it costs.** A schema importing the kernel alone and writing `bytes` imports `binary.tn` beside it. `binary.tn` is
one more bundled document, and its library one more a processor may be given. The kernel's content and identity change,
so this is a revision's change and not an erratum.

**Suggested resolution.** §9 lists `binary.tn` with a row of its own, the kernel's row without `bytes` and `binary`,
and no `core.tn` (#34); its paragraphs on what the kernel holds, and §1.4, §1.5, §2.2.3, §5.5 and §7.1, follow, and
§13.2 gains the row. [TSON-DATA] §5.3's library column names `binary`, and §5.1 and §5.5 name `binary.tn`.

### 32. §1.5, §13.2: a library's resolver-output fixture restates what the kernel's already holds a resolver to

**The problem.** §1.5 lists a non-normative resolver-output fixture for the kernel, for each of the numeric, temporal
and network libraries, and for core, and §13.2 names the five as published beside the document. A fixture is there to
check a resolver, and the kernel's does: `meta-resolved.tn` holds records, choices, enums, sets, constructors and
their instances, completions, and key and value annotations. A library's fixture holds the constructors it declares
and their instances, forms the kernel's already writes, so it checks the library's text against a second copy of
itself, and each library that becomes a document of its own (#29, #31) would add one more artifact to publish and keep
in step.

**What is running.** This implementation carries `meta-resolved.tn` alone and compares its resolver's output with it. No
other bundled document has a fixture, and there is no `core.tn` to have one (#34). Nothing outside this implementation
states a library's resolved output.

**Suggested resolution.** §1.5 and §13.2 list the kernel's fixture alone; the three library rows and core's go (#34). This
entry is a proposal: the published text is unchanged.

### 33. §6, §9, §1.5, §3.3.3, §13.2: the author annotations are a library of their own, and `core.tn` declares nothing

**The problem.** §6 and §9 give `core.tn` two jobs: it is the bundle, one import standing for the libraries, and it
declares the six author annotations, `deprecated`, `title`, `comment`, `examples`, `read_only` and `write_only`. The
two do not belong together. Four of the annotations are documentation: they state the human-readable side of a schema
and change nothing a type admits, need nothing but the kernel, and are the place a documentation vocabulary grows (a
language tag for a text, a text format beside `doc`'s). A schema importing a data-format library alone has none of
them, and can have them only by importing every library `core.tn` bundles. The other two, `read_only` and
`write_only`, are no documentation: they state which way an API's consumer may move a field's value, which is an API
description's vocabulary and not a schema's, and §6 says nothing of what a processor or a consumer does with either.

**What is running.** The layout below, on this branch's bundled schemas and the engine; the text of Parts 1 and 2 is not
changed, and the statements it diverges from are listed after it.
- **`docs.tn`** (`https://tson.io/2027/41/m/docs.tn`) imports the kernel alone and declares four entries at its root
  and no map, each as `core.tn` declared it, the same body, `@meta.annotation` and `@doc`: `deprecated` (`void`),
  `title` and `comment` (`text`), and `examples` (`[text]`). A schema importing it alone writes `@title:"Order"`,
  `@deprecated`, `@comment:"…"` and `@examples:["…"]`, and reserves the four names.
- **No bundled document stands for `docs.tn`**: `core.tn` is gone (#34), so a schema writes the four by importing
  `docs.tn`.
- **`read_only` and `write_only` are declared by no bundled document.** In a schema whose closure declares neither,
  `@read_only` and `@write_only` are the resolver error any annotation naming no type is (§3.3.3), and a schema may
  declare either name for itself.
- **A schema importing the kernel alone has none of the four**: `@title` there names no type, and the schema may
  declare `title` and the rest itself, as it could before.
- **A processor holds `docs.tn` as it holds `numeric.tn`** (#24): one given its library holds it. It declares no atom,
  so a schemaless document's vocabulary is unchanged.

**The statements it diverges from.**
- §1.5's artifact table: `core.tn` is "The bundle: imports the three libraries, and declares the author annotations
  (§6, §9)"; `docs.tn` has no row, and "eleven companion artifacts" does not count it.
- §2.2.3: a schema importing `core.tn` reserves "the libraries' and `core.tn`'s roots"; `core.tn` has none, and the
  four names are `docs.tn`'s.
- §3.3.3: "`@title` core's root entry"; it is `docs.tn`'s. And "`core.tn` declares the author annotations
  `deprecated`, `title`, `comment`, `examples`, `read_only` and `write_only`"; `docs.tn` declares the first four, and
  no bundled document the last two.
- §6's list of advisory annotations: "**Core's author annotations**", with "the void presence markers `@deprecated`,
  `@read_only` and `@write_only`", and "A schema importing the libraries without `core.tn` may declare annotations of
  those names itself"; the markers are `@deprecated` alone, the four are `docs.tn`'s, and a schema whose closure does
  not hold `docs.tn` may declare them.
- §9: "Six bundled documents" (#29, #31: there are ten with `docs.tn`). Its table: the `core.tn` row's roots are "the
  author annotations `deprecated`, `title`, `comment`, `examples`, `read_only`, `write_only`", where it has none, and
  there is no row for `docs.tn`. And "`core.tn` holds the author annotations and nothing else, so that a schema
  importing a library alone may declare `title` or `deprecated` for itself"; `core.tn` holds nothing, and `docs.tn` the
  four.
- §13.2 has no row for `docs.tn`.

[TSON-DATA] names none of the six as a bundled document's, and [TSON-JSON] names none of them, so neither is edited.

**What it costs.** A schema writing `@title` imports `docs.tn`. A schema writing `@read_only` or `@write_only` is
refused until it declares the mark itself, so the two lose their one shared spelling. `docs.tn` is one more bundled
document, and its library one more a processor may be given. This is a revision's change and not an erratum.

**Suggested resolution.** §9 lists `docs.tn` with a row of its own, roots `deprecated`, `title`, `comment` and
`examples` and no map, and no `core.tn` (#34). §6's list names "`docs.tn`'s documentation annotations" with
`@deprecated` the one presence marker, and drops `@read_only` and `@write_only`; §3.3.3, §2.2.3 and §1.5 follow, and
§13.2 gains the row.

### 34. §9, §1.5, §13.2, [TSON-DATA] §2.1, §5.1, §5.5: `core.tn` goes, and no list of libraries is standard

**The problem.** After #29, #31 and #33, `core.tn` declares nothing and imports six documents: a list of libraries
written as a schema. #24 makes a processor's vocabulary the libraries it is given, so two lists then decide what a
document may name, the processor's and `core.tn`'s, and nothing makes them agree. A schema importing `core.tn`
depends on every library in it whichever it uses, and a processor carrying that list by default carries every
library whether or not its consumer reads one of their formats. A schemaless document needs no list either: it is read
in whatever vocabulary its processor holds, as a JSON document is read against whatever schema its reader chooses.

**What is running.** The behaviour below; the text of Parts 1 and 2 is not changed, but for §13.2's table losing its
`core.tn` row.
- **There is no `core.tn`.** No processor holds a document of its identity, so a schema importing it is refused as a
  schema that cannot be obtained (`SCHEMA_NOT_PERMITTED`, the identity named). A schema imports each library whose
  names it writes.
- **No list of libraries is standard.** A processor is built over the kernel and the libraries its caller names, in
  dependency order, and nothing else. One naming none holds the kernel alone: a schemaless `!uuid` is the resolver
  error any name outside its vocabulary is, and a schema importing `numeric.tn` is refused as one that cannot be
  obtained. The kernel bootstraps with no library present.
- **A schemaless read is read in the vocabulary of every library the processor holds** (#24), which is the only
  pairing a document with no import has.
- The `tson` command states its list in `cli.tn`, its own unregistered schema declaring nothing (#25), which imports
  the eight libraries; both conformance runners are built over the kernel alone.

**The statements it diverges from.**
- §1.5's artifact table: the `core.tn` row ("The bundle: imports the three libraries, and declares the author
  annotations") and the `core-resolved.tn` row (#32); "eleven companion artifacts" counts both.
- §1.6 and §5.13: the examples import `core.tn`; [TSON-DATA] §2.1's says `order.tn` "imports `core.tn`, whose closure
  supplies `doc` and `deprecated`".
- §2.2.3: "a schema importing `core.tn` reserves the kernel's thirteen root names, the libraries' and `core.tn`'s
  roots, and the map names"; the reservation is the closure's, whichever libraries it imports.
- §3.1: "`core.tn` imports the three libraries so that one import brings every bundled type".
- §7.1: a schema wanting a library's names imports the library "or `core.tn` for all".
- §9: the `core.tn` row of the table, "`core.tn` is the bundle", and the pre-loading sentence's "SHOULD pre-load the
  libraries", where a processor pre-loads the kernel and the libraries it is given (#24).
- §10.2: "`core.tn` pins the libraries (§13.2)".
- §13.3's fixtures row: `core-resolved.tn` (#32).
- [TSON-DATA] §5.1: "or `core.tn`, which imports the three libraries and so has every one"; §5.5: "`core.tn`,
  which imports the three libraries, has every name".

§13.2's `core.tn` row is deleted; its other rows carry the changed documents' digests (each library's `@doc` named
`core.tn` as the alternative import).

**What it costs.** One import standing for every library is gone: a schema writing `integer`, `uuid` and `ipv4`
imports three documents where it imported one, and a deployment names its libraries in code. A schemaless verdict
depends on the libraries a processor was given, as #24 already has it, and there is no default whose verdicts two
deployments share without stating it. `core.tn`'s identity names no document; nothing in the corpus imports it.

**Suggested resolution.** §9 drops the `core.tn` row and says a schema imports the libraries whose names it writes,
and a processor pre-loads the kernel and the libraries it carries; §1.5, §1.6, §2.2.3, §3.1, §7.1, §10.2 and §13.3
follow, §13.2 drops the row, §1.6's and §5.13's examples import the libraries they name, and [TSON-DATA] §2.1, §5.1
and §5.5 name the libraries alone.

**Open with it.** Whether the series should publish a recommended list, as a non-normative note, for deployments that
want one; this implementation publishes none.

### 39. §5.13, §3.3.3, §8.3, [TSON-DATA] §10.3: the kernel's classifying markers say what nothing asks

**The problem.** §5.13 has "the kernel's classifying markers, under `atom`": `@atom.ordering`, `@atom.bounded`,
`@atom.exact` and `@atom.numeric`, ISO/IEC 11404's properties, written on each named instance of an atom family. As
annotations of an instance they fail three ways.

- **A refinement does not carry them, or carries them wrong.** `integer` is `@atom.bounded:false`; `t => !integer ^ {
  min: 0  max: 9 }` is bounded and says nothing, and an author who copies the instance's annotations states what no
  processor checks. Whether a type is bounded is a function of its facets.
- **Ordering varies with the facets too.** A float admitting NaN is partially ordered and one refusing it totally, and
  `float64` is annotated once.
- **No rule of the series reads them.** No verdict in Parts 1 to 3 rests on any of the four: a bound's comparison is
  its family's own, an array's `ordered` is about the order of its elements as read and not an order over their
  values, and a map's key needs equality, which every atom has. `exact` and `numeric` are constants of a constructor,
  and restate which constructor it is.

`atom.specification`, the fifth entry under `atom`, is another kind of thing: a mixin a constructor composes to say
where its family is published.

**What is running.** The annotations as the bundled documents write them, 123 uses over the libraries' documents, and
`atom.specification` under `atom`. No part of this implementation reads any of the four, and its atoms answer none of
them. This entry proposes and changes nothing.

**The owner's ruling.** The four go with no replacement, and `atom.specification` returns to `meta`, when the
libraries' documents next change.

**Suggested resolution.** The four annotations are removed from the kernel and from every library's document, and with
them §5.13's list of markers, §3.3.3's and §8.3's mentions of them and the ISO/IEC 11404 rows of the reference tables
(§13.3, [TSON-DATA] §10.3). `atom.specification` becomes `meta.atom_specification`, and the `atom` map leaves the
kernel. Where a consumer comes to need such a property, a tool sorting or range-filtering values of a family it does
not know, it is asked of the processor's atom for the definition, which derives it from the facets, and is not written
by an author.

**What it costs.** Every bundled document's text changes, so it lands with a revision that moves their identities.
Three vectors of the corpus name the mixin or a marker: `a-kernel-extension-composes-the-kernel-by-path`,
`a-specification-address-is-any-text`, and the description of `a-bare-annotation-whose-type-is-not-void`.

### 40. §5.4, [TSON-JSON] §5: an atom's class and its JSON carriage are lists of family names, stated twice

**The problem.** §5.4 gives each atom a discrimination class by naming families: "every numeric family" is
number-class, "every text-form family — `text`, the identifier families, `uuid`, …" string-class, and `rational`,
`complex` and a float admitting NaN or an infinity have none. [TSON-JSON] §5 says which JSON value carries each family
by a second list of the same names. Three things follow.

- **A constructor no list names has neither.** Any schema may declare a constructor (§8.3), and the families the lists
  name now sit in libraries, each with a document of its own. Nothing a constructor's declaration states gives its
  class or its carriage, so a processor reading a library's document cannot derive the `disjoint` a choice over its
  atoms records (§8.1), and the two lists must be amended for every library.
- **The two lists are one fact.** §5.4 calls the class *class-stable*: a type has a class where every one of its
  values is carried the same way in every encoding. The class is therefore a function of the carriage (a number
  everywhere, a string everywhere, or neither), and stating both lets them disagree.
- **The exception is not consistent with the rule.** `rational` and `complex` have no class because `3` is a number
  token and `2/3` a string one. `ports => !text ^ { members: ["80" "443"] }` is string-class by the same section,
  though `80` is a number token: its value is written quoted where a choice must tell it from an integer. A rational
  written `"3"` or `3/1` would be told from an integer the same way, and [TSON-JSON] §5.5 already carries both
  families as strings.

**What is running.** Each atom's implementation states one fact, its carriage (a number, a string, a number or a
string, any), and the class is derived from it: a number gives the number class, a string the string class, the other
two none. By the owner's ruling a float is carried as a number or a string whatever its facets, a hex-float being a
number token in text and a string in JSON, so no float has a class and §5.4's "narrowing both to false restores the
number class" does not hold here: `( float | text )` carries its tag however the float is narrowed. No carriage
depends on a facet. By the owner's ruling `rational` and `complex` are string-class, which §5.4's text denies: `(
rational | int32 )` is disjoint here, and an untagged string token at it is a rational. A schema's own constructor
still has no means to state its carriage.

**Suggested resolution (a proposal).** A constructor's declaration states one fact, how a value of it is carried: as a
number, as a string, or as either by its value; and each library's document states it for its families. §5.4 derives
the class from it (a number or a string everywhere gives that class, anything else none), and [TSON-JSON] §5 reads the
same fact. `rational` and `complex` leave §5.4's list of types with no class.

**An alternative under consideration, not decided.** That disjointness is not derived between atoms at all: a record
against an atom, or a brace against a bracket, is told apart in every encoding, and two atoms are not judged, so a
choice over two atoms carries its tag. The class of an atom then has no use, and §5.4's list goes without a
replacement. What an encoding with distinct value kinds needs of an atom, which kind to write, is that encoding's own
question and no part of the type system.

## Every library: rules its atoms share

### 13. §5.7: an exact `length` has no facet kind, and two families read it two ways

§5.7 gives every facet a kind that says how a refinement may move it, and names `min_length` among the ordered
bounds. `length`, which `unicode.text_type` and `binary.bytes_type` both carry, is named by no kind. An exact length
is a floor and a ceiling at once, so it is either an ordered bound on both sides, judged over the effective range
(the array vectors' "each written facet moving by its kind over effective values"), or a settable-once facet. The two
agree on re-setting it, `!d ^ { length: 16 }` over `length: 32`, which either refuses. They disagree on a range bound
written over it: `!pair ^ { max_length: 5 }` over `pair => … { length: 2 }` moves the effective ceiling outward under
the first reading, and under the second leaves `length` alone and writes a ceiling no value reaches.

**What is running.** Both readings, by family. `text`'s `length` folds into the effective range, so a refined
`length` must lie inside it and a refined `max_length` above an inherited `length` is refused ("max_length 5 is above
the source's own 2"). `bytes`' `length` is settable once ("an exact length is not re-settable"), and a refined
`max_length: 5` over `length: 2` is admitted. A `length` inside an inherited range, `!r ^ { length: 3 }` over
`min_length: 2  max_length: 4`, is admitted by both.

**The interpretation chosen.** None for the kind; the families were built apart, and the corpus pins only what both
readings agree on.

**Suggested resolution.** §5.7 names `length` an ordered bound on both sides, judged over the effective range: a
refined `length` lies inside the source's range, and a refined `min_length` or `max_length` moves inward of an
inherited `length`. That is `text`'s reading; `bytes` then refuses `max_length: 5` over `length: 2`, which changes
what is running.

### 14. §5.5: an empty `within`, `types` or `suffixes` list is not said to admit nothing

`net.ipv4_type`, `ipv6_type`, `cidr4_type` and `cidr6_type` declare `within?: [cidr4]` (or `[cidr6]`), and the
`@doc` admits an address that "lies inside at least one `within` network, where any is given".
`http.media_type_type` declares `types?: [text]` and `suffixes?: [text]`. None says what an empty list is: read
literally, `within: []` gives no network, so "where any is given" makes it no restriction at all, while "inside at
least one" makes it admit nothing. `uri`'s `schemes` has no such gap: `net.scheme_set` is `min_items: 1`.

**What is running.** An empty `within`, `types` or `suffixes` is a resolver error at schema load
(`!ipv4 ^ { within: [] }`, `!http.media_type_type { types: [] }`), as an empty `schemes` already is. An empty
`excluding` excludes nothing, and a list never written leaves its option unrestricted. The `ltr8-*` libraries
behind these atoms refuse an empty admitting list when a parser is built. Tests: `NetCoherenceTest`
(`anEmptyWithinAdmitsNothingAndAnEmptyExcludingExcludesNothing`) and `MediaTypeCoherenceTest`
(`anEmptyListAdmitsNothing`).

**The interpretation chosen.** Ruled by the spec's author: a list that admits is the set it holds, so an empty one
admits no value, and a type that admits none is no type an author means to write.

**Suggested resolution.** `net.tn` declares the three as `[cidr4; 1..]`, `[cidr6; 1..]` and `[text; 1..]`, as
`scheme_set` does, and the `@doc`'s "where any is given" becomes "where the list is given".

### 17. §5.5, §9, [TSON-DATA] §5, §9.1: no atom has a default maximum length, and no upper bound on one

**The problem.** `unicode.text_type` and `binary.bytes_type` declare `max_length` with no default, the constructors that
compose `text_type` inherit it as it is, and the numeric constructors, `duration_type`, `period_type` and
`media_type_type` have no length facet at all. So `!uri`, `!email`, `!integer` and the rest admit a text of any length
unless an author thought to bound it, and the only bound left is §9.1's policy, one number for every type: 1,048,576
code points for a `duration` and a novel alike. The type is what knows which length is a mistake or an attack.

The evidence is the `ltr8-*` libraries this implementation reads its atoms through. Each is to hold every type of
variable length to a default maximum, which a caller raises by an explicit option, and to an upper bound of eight times
that, past which the option itself is refused: there is no "no limit". From there §9.1's policy and §5.5's facets
promise lengths a processor built on them cannot read.

| Constructor | Default | Upper bound | Counts |
|---|---|---|---|
| the numeric constructors | 128 | 1,024 | UTF-8 bytes of the text |
| `net.uri_type`, `net.iri_type` | 8,192 | 65,536 | UTF-8 bytes of the text |
| `http.media_type_type` | 1,024 | 8,192 | UTF-8 bytes of the text |
| `temporal.duration_type`, `temporal.period_type` | 64 | 512 | UTF-8 bytes of the text |
| `net.email_type` | 1,024 | 8,192 | UTF-8 bytes of the text |
| `binary.bytes_type` | 16,777,216 | 134,217,728 | octets decoded |
| `unicode.regex_type` | 1,024 | 8,192 | UTF-8 bytes of the text; in the library's next major version |
| `unicode.identifier_type` | 256 | 2,048 | UTF-8 bytes of the text; in the library's next major version |

A host name has the standard's 253 octets and 63 a label, which are faults of the text and no option. Dates, times,
addresses, networks, EUIs and UUIDs are bounded by their form, and an enum by its members. `unicode.text_type` is no
library's: §9.1's 1,048,576 is proposed as its default, with no upper bound but the policy.

**The choice, which is the spec's author's.**

1. **The spec takes the defaults and the upper bounds, both normative (recommended).** A schema then loads, and a
   document is valid, at every processor or at none.
2. It takes the defaults, and leaves the upper bound to each processor, reported. A schema stating a `max_length` of
   40,000 for a `uri` loads on one processor and not on the next.
3. It takes neither, and the types stay unbounded. A `uri` of 100,000 characters is valid by the spec, within the
   default policy, and read by no processor built on these libraries.

Under the first two a processor MAY hold a type to less only as a §9.1 limit, a refusal and not a verdict.

**Every length is counted in UTF-8 bytes.** Ruled by the spec's author, for the libraries and for TSON: it is the one
count every platform makes alike, where a host's own length differs from one to the next. It replaces §5.5's code points
for `min_length`, `max_length` and `length` at `text` and at every type composed from it, so a processor hands a type's
figures to its library as they are, and the table is the spec's as it stands. §9.1's token and decoded text lengths,
stated in code points, change with it. Two things go with the code point:

- **A length no longer counts characters.** `!text ^ { length: 1 }` admits `a` and refuses `é`. An author who means
  characters writes a `pattern`, `.{1,80}`, which counts code points. §5.5 should say so where it gives the unit, and a
  message about a length has to name bytes.
- **A JSON Schema's `maxLength` has no facet of the same meaning**, counting characters as it does. It converts to a
  `pattern`, or to four times the figure, which admits every text it admits and some it does not.

**A default is overridden through composition, as §5.8 stands, and an upper bound is a field's type.** "A restatement may
change a **default**" holds in a constructor's body as in any, in either direction. The upper bound needs no new rule:
the facet is typed by a refinement of `meta.count`, and since a restated type narrows by IS-A, no composition widens
it.

```
uri_length => !meta.count ^ { max: 65536 }
uri_type   => unicode.text_type & atom.specification & { max_length?: net.uri_length ~ 8192 … }
```

Checked on this implementation: the defaults in user schemas and in a scratch copy of the kernel and `net.tn`, the upper
bound in user schemas.

| Written | Verdict |
|---|---|
| a composed constructor's default raised, lowered, or added where none was | accepted; values are held to the nearest |
| the same, the default removed (`max_length?: meta.count`) | refused, §5.8: a default is not removable |
| `data_uri => !net.uri_type { max_length: 40000 }`, a construction over the default | accepted |
| a `max_length` over the upper bound, constructed or as a composed default | refused, §5.2: no value of the field's type |
| the facet restated as a plain `meta.count` | refused, §5.8: not IS-A the inherited type |
| `!uri ^ { max_length: 50 }` | accepted |
| `!uri ^ { max_length: 40000 }` | refused, §5.7: an upper bound moves inward of the source's effective one |
| `!net.uri_type { min_length: 9000 }` | refused, §7.4: no value satisfies both |
| `!net.uri_type { length: 9000 }` | refused the same way, where it should be accepted: see `length` below |

**What the spec has to say of the types.**

- **Raising a default is a construction and not a refinement**, so a longer `uri` is a peer of `uri` and not IS-A it.
  That is right, since a value tagged with the longer type would otherwise stand at every `uri` position, but the
  defaults make it the first thing an author meets: `!text ^ { max_length: 2000000 }`, legal today, becomes an error.
  §5.7 should state the case and the spelling that works.
- **`min_length` lies at or below `max_length`, the default included**, so a `min_length` above the default is written
  with a `max_length`. Ruled by the spec's author, and the libraries' rule too.
- **`length` stands by itself.** Ruled by the spec's author: an exact length is written with neither `min_length` nor
  `max_length` beside it, and replaces the default maximum, so `!net.uri_type { length: 9000 }` is a type. The upper
  bound holds it too. A refinement still narrows: over a source with a maximum, its default included, a `length` lies
  within it. The rule has to be prose in §7.4, since a field group admits no default on a member (§5.11) and so cannot
  hold `max_length`. It bears on #13: a `max_length` refined over an inherited `length` is the pair this rule refuses.
  The libraries offer no exact length of a text, `ltr8-bytes`' of octets aside; a processor hands its library the one
  figure as both the minimum and the maximum.
- **A number's length is of its text, in a text encoding.** Ruled by the spec's author: in TSON text and in JSON it
  counts the text as written, and a binary encoding has a test and a figure of its own. So do the lengths of a media
  type, a duration and a period. §5.5 has every facet judge the value and never the spelling, so it must state the
  exception: `1_000` and `1000` are one value of two lengths. A `uint256` written with `0b` is 258 characters, and a
  4,096-bit integer 1,234 digits, past the upper bound: a type wider than about 3,400 bits has values no text spells.
- **A length is judged before the form.** [TSON-DATA] §5 has the parse first, so an over-long text that is also
  malformed is a resolver error. The libraries judge the length before reading a character, which is what the limit is
  for, and refuse such a text for its length: a validation error. §5 should say that of every length facet.
- **A name has a maximum: 256 bytes by default, and the library's 2,048 at most.** The default is ruled by the spec's
  author. `meta.identifier` is the type of type names, parameter names, enum members and the field names of a record
  stating no name type, so it holds all of them, each segment of a qualified name by itself, and a schemaless
  document's names through [TSON-DATA] §7.7. A record wanting longer ones states a name type constructed with a
  `max_length`.
- **At a type with a `normalization`, the length is of the text as written, before the form is made.** Ruled by the
  spec's author. §5.5 has every facet judge the value, after the form. Counted there a length cannot bound the work of
  making the form, and no maximum a library puts on the text agrees with it: 512 bytes of NFC may be written in more,
  and under `NFKC_CASEFOLD` in any number, the form removing some characters. Counted on the text, once its escapes
  are read, the rule is the one a number has, and the figure is the library's own. Two things follow for §5.5 to say:
  a name at the limit is admitted composed and refused decomposed, and a form that lengthens a text, as NFC does
  U+0958, may write a value its type would not read back.
- **More than 30 combining marks in a row are refused before the text is normalized.** Ruled by the spec's author.
  Putting a run in order is quadratic in the JDK: a quoted field name of 1,048,576 characters, all marks but the
  first, holds this implementation for seven and a half minutes. A name's maximum ends that for names, and not for
  what is normalized without being one: an unquoted token, asked whether it is in NFC, and a map key or a set's
  element, compared in it. Length is not the cost there, 1,048,576 characters in runs of 30 taking 21 ms, so §9.1
  bounds the run and not the text, at the 30 of UAX #15's Stream-Safe Text Format, as a refusal. §9.1 has to say what
  is counted, and the library's proposal is recommended: each code point of `General_Category=Mark`, and U+FF9E and
  U+FF9F, which are letters that NFKC makes marks; a default ignorable code point that is no mark neither counts nor
  ends a run, `NFKC_CASEFOLD` removing it and joining what stood on either side; anything else ends one. That needs no
  decomposition, where UAX #15 counts non-starters in the text's NFKD.
- **[TSON-DATA] §5 needs the same figures.** With the edited kernel a schema's `uri` refuses 8,193 characters, and the
  built-in `!uri` with no schema still reads 9,019, its contract being Part 1's prose.
- **An exact decimal is held to decimal128's exponents: the exponent of its leading digit lies from -6,176 to
  6,144.** Ruled by the spec's author, for `numeric.decimal_type` and a `complex`'s parts as for `ltr8-number`. A
  number's text and its value are two bounds. The length of the text bounds the coefficient's digits and nothing
  else: `1e80000000` is ten characters, `number` admits it at once, and against `multiple_of: 0.01` this
  implementation had not judged it after a minute. The exponent is what costs, and decimal128 (IEEE 754) is the
  interchange standard for an exact decimal, its range from Etiny to Emax. So every decimal128 value reads, BSON's and
  a database's `DECIMAL128` among them, and the worst arithmetic on two values read takes microseconds. Every host
  with an arbitrary-precision decimal (Java's `BigDecimal`, Python's `Decimal`, Go's `apd`, Rust's `bigdecimal`,
  `decimal.js`) holds `1e6144` as a coefficient and an exponent, cheaply. A zero reads at any exponent, its scale
  clamped at 6,176. Past the range a value is §9.1's refusal and not a verdict, and no option raises it.
- **An integer is held to its digits written out, at most the literal's length.** Writing out is what an integer
  costs: `1e129` is 130 digits, and by default refused. The float types keep the text's length, each value being one
  on their grid; binary64's exponents, -324 to 308, lie inside decimal128's.
- **A facet that bounds a number takes the same limits: a literal of at most 1,024 code points and decimal128's
  exponents.** Ruled by the spec's author. `min`, `max` and `multiple_of` are typed `number`, so
  `!float64 ^ { max: 1e308 }` loads, and so does a bound at the edge of BINARY128 (4,932) or DECIMAL128 (6,144). No
  limit is not the answer: `!number ^ { multiple_of: 1e-80000000 }` is refused when the schema loads, where judging
  `5` by it took over a minute.

**What the spec has to say of the policy.**

- **`max_numeric_literal_length` becomes 1,024, counting bytes of the literal as written.** Ruled by the spec's
  author. It is 4,096 digits, which no number can be given, and with separators 8,191 characters. 1,024 is the most
  any type may state, so a schema's own figure decides for a typed number, and an untyped one, which no author
  bounded, is held to the policy's. An untyped one with a fraction or an exponent is held to decimal128's exponents,
  as an exact decimal is: every binary64 in its shortest text fits.
- **`max_token_length` and `max_text_length` keep their figures, in bytes.** They bound `text` and everything
  together, and a type's figure is met first wherever it is lower. §9.1 should say that raising them widens no type.
- **A policy raised past what a processor supports is capped, and reported as capped.** §9.1 already has a processor
  "holding a limit in a narrower type" cap a larger value "at the widest it holds", and the sentence extends to what its
  libraries read: 1,024 for a number, 134,217,728 octets for `bytes`.
- **`max_binary_size` is never reached under the other defaults.** A token of 1,048,576 characters holds 786,432 octets
  of base64 and 524,288 of hex, and 16,777,216 octets are 22,369,624 characters of base64, over the default document
  size. §9.1 should say the smallest governs, and that a deployment wanting large `bytes` raises all three.
- **A facet is a verdict and §9.1's limit is a refusal.** A text over its type's maximum is invalid at every processor;
  one over the policy is refused by this one.
- **An untyped number keeps its type at any length.** [TSON-DATA] §4 resolves a token by its grammar, so one past a
  limit is a number refused and never a string.

**What is running.** The libraries' defaults and ceilings in the table above are this processor's: a library's refusal
for length is §9.1's `LIMIT_EXCEEDED`, judged before the form. This processor's `max_numeric_literal_length` is 128,
`ltr8-number`'s default, a lower figure than §9.1's that it documents, and is counted at the token in both encodings;
`policy.tn` keeps §9.1's 4,096. A figure configured above a ceiling (1,024 for `max_numeric_literal_length`,
134,217,728 for `max_binary_size`) is refused where it is configured directly; a policy document's is capped (#28).
Where the policy has no figure for an atom (a URI, a media type, a
duration, a JSON Pointer), the library's default holds. So at any setting this processor reads no number over 1,024
code points and no URI over 65,536, a `data:` URI included. An exact decimal is held to decimal128's exponents, -6,176
to 6,144, counted at its leading digit, as the bullet above has it: `1e1024` and `1e6144` are read, and `1e6145` is
`LIMIT_EXCEEDED`, a limit no option raises (#16 has the verdict it overtakes). An integer is held to its digits
written out.
§9.1's text and token limits are configured and reported but not yet counted (`BACKLOG.md`). Lengths count code
points. A `bytes` type's length facets are judged before its form, as its library judges, and every other type's
after it; `length` beside `min_length` or `max_length` is accepted wherever one value satisfies both. The corpus has
one fixture the defaults break, `validate-count-ceiling.tn`, whose `min_length` of 2^63-1 would need a `max_length`
beside it; two vectors use it. An upper bound written as above meets a defect here: a
default or a pin at a constructor's field typed by a schema's own refinement of `meta.count` fails to bind, so
`!c {}` is refused where `!c { max_length: 9 }` loads.

The figures against the schemas and data this implementation is tried on, counting distinct values: of 7,669 URIs and
5,351 numbers none is over its default, the longest 497 and 61 bytes; of 46,510 names and JSON keys one is over
256, at 293; of 1,119 patterns 8 are over 1,024, 3 over 2,048 and one, at 46,819, over 8,192.

### 18. §5.5, [TSON-DATA] §9.1: a length should count code points in a value and bytes in the input

**The problem.** A length does two jobs, and #17 counts both in UTF-8 bytes. A **limit** protects the reader from
input that costs more than it should; a **facet** says what a value is. Counting a facet in bytes buys no protection
the limits do not already give, and costs the meaning every neighbouring system gives a text's length: JSON Schema's
`maxLength` counts RFC 8259's characters, which are code points, as do PostgreSQL's and MySQL's `VARCHAR(n)`,
Oracle's `VARCHAR2(n CHAR)` and Python's `len`. Under bytes a JSON Schema's `maxLength` has no facet of the same
meaning, which #17 has to convert to a `pattern` or to four times the figure.

§9.1 also contradicts itself on what `max_token_length` counts: its table says "one token's decoded text, in code
points", and the prose below it that "a token-length limit bounds the input, and the decoded … text may be larger or
smaller than it".

A family emoji, U+1F468 U+200D U+1F469 U+200D U+1F467 U+200D U+1F466, is 7 code points, 25 bytes of UTF-8, 11 UTF-16
units and one grapheme cluster. Only the first two are the same on every platform: UTF-16 units are a host's storage
(Java's and JavaScript's `length`, SQL Server's `NVARCHAR(n)`), and grapheme clusters change with the Unicode
version, so a verdict counted in them would change with the processor's runtime.

**The proposal: bytes where the reader is protected, code points where a value is described.** It replaces #17's
rule that every length counts UTF-8 bytes, and its rule that a length at a type with a `normalization` is judged
before the form.

1. **A limit counts the input as written, in bytes, as it arrives.** Each encoding counts its own: escapes as
   written, before decoding. A limit exceeded is §9.1's refusal and never a verdict. `max_token_length` counts the
   token's bytes as written.
2. **`max_text_length` goes.** No escape decodes to more bytes than it is written in, in TSON text or in JSON:
   `\u{41}` is 6 bytes for 1, `é` 6 for 2, `\u{10FFFF}` 10 for 4, JSON's `😀` 12 for 4, `\n` 2 for 1.
   A limit on a token's written bytes therefore bounds its decoded text, and a second limit on the decoded text
   bounds nothing the first does not.
3. **A type's `min_length`, `max_length` and `length` count the value's code points**, after escapes are read and
   after the type's `normalization`: the value the facet describes. A value written back is then judged as it was
   read, which #17's rule of judging before the form cannot promise (U+0958 under NFC is one code point written and
   two read). Messages name the unit: "is 9 code points, more than the maximum 8", never "characters".
4. **Only a text has a length.** `text` and the types composed from it (`identifier`, `uri`, `iri`, `email`,
   `regex`, `media_type`) state lengths in code points. A number, a duration, a period, a date, a time, a UUID and an
   address are bounded by their value, and their text only by the limits (`max_numeric_literal_length`, in bytes as
   written, as #17 has it). Their grammars are ASCII, where bytes, code points and UTF-16 units coincide, so the
   choice of unit matters only for text that admits more.
5. **Binary has limits of its own, in octets**, decoded (`max_binary_size`), and facets named apart from a text's, so
   that no facet name counts two units. Their names are for the spec's author.
6. **The `ltr8-*` libraries count as the facet does.** A library's length option counts the code points of the text
   it is handed, judged before any other reading, with the early exit `ltr8-unicode-units` gives
   (`CodePoints.isLongerThan` reads no character where the text's UTF-16 length alone decides). A library never sees a
   TSON or JSON escape; what its own grammar spells is its value and counted as written, a URI's `%C3%A9` among it.
   Its defaults are #17's figures, in code points. A host name's 253 octets and 63 a label stay octets: RFC 1035 states
   them of the name the DNS carries.

**What a figure in code points costs in bytes.** A name of 256 code points is at most 1,024 bytes of UTF-8 and 512
UTF-16 units; written as escapes, at most 2,560 bytes of TSON (`\u{10FFFF}` each) and 3,072 of JSON (a surrogate
pair's two `\u` escapes each), with its quotes besides.

**What the form costs, and why the limits bound it.** The form is the one step that lengthens a text. Measured on
Java 25 over every assigned code point, the most one code point becomes:

| Form | UTF-8 bytes | Code points |
|---|---|---|
| NFC | 3× (U+1D160) | 3 (U+FB2C) |
| NFD | 3× (U+0390) | 4 (U+1F82) |
| NFKC, NFKD, `NFKC_CASEFOLD` | 11× (U+FDFA) | 18 (U+FDFA) |

Composition only shortens, so no text grows by more than its longest character does. A token of 1,048,576 bytes of
U+FDFA becomes 11,534,325 bytes under NFKC, in 25 ms. So a processor allocates at most eleven times its token limit
for a value, and §9.1's sentence on a processor capping a limit at the widest it holds has to extend to that: a
configured `max_token_length` whose elevenfold result the host cannot hold (Java's 2^31-1 UTF-16 units) is capped
and reported, or a raised limit turns into the out-of-memory fault §9.1 forbids.

**The marks in a row (#17) cannot be evaded by the encoding or the form.** They are counted on the decoded text, so
escapes change nothing. Over every assigned code point, the only characters outside `General_Category=Mark` whose
NFKD or `NFKC_CASEFOLD` begins with a mark are U+FF9E and U+FF9F, which #17 counts, and U+0E33 and U+0EB3, which
decompose to U+0E4D and U+0ECD: these are starters, and do not reorder (NFD leaves U+0301 U+0E4D as written). One
mark becomes at most three (U+0F77, U+0CCB), so a run of 30 is at most 90 marks after the form, within a constant
factor of UAX #15's Stream-Safe count of 30 non-starters. The cost is in alternating classes and not in the run
alone: 200,000 of U+FF9E, all of one class, take 19 ms in NFKC, and 200,000 of U+0301 and U+0316 in turn 7.4 s in NFC.

**The order a value is read in, each step bounded by a limit counted before it:** the document's bytes (document size)
→ the lexer (nesting depth, token bytes, marks in a row) → escapes decoded → the type's form → the facets and the
libraries (code points) → the schema's own rules.

**What is running.** Facets count code points, after the form (`TextTypeConstructor`, `TextType`), as here. Messages say
"characters". `max_token_length` and `max_text_length` are configured and reported, and counted by neither encoding
(`BACKLOG.md`). The marks in a row are counted at an `identifier_type` value alone (#22). The `ltr8-*` libraries published
since #17 count their lengths in UTF-8 bytes, ruled there, and would change before more of them are published.
`ltr8-unicode-units`, on a branch, counts both units over `CharSequence`, `byte[]` and `ByteBuffer`.

### 20. §5.5: `hostname`, `host` and `media_type` have no length facet, and nothing else bounds a media type

**The problem.** In `net.tn` and `http.tn` (#29) only `email_type` and `uri_type` compose `unicode.text_type` (as
`iri_type` does in `meta.tn`), so only they offer `min_length`, `max_length`, `length` and `pattern`. Of the rest,
three have a value whose text varies without a useful bound:

- **`media_type`.** Its parameters are unbounded in number and length, so no facet bounds it: a `media_type` admits a
  10 MB value, and an author cannot write `max_length` to stop it. #17's library limit of 1,024 code points is a
  processor's and not the schema's.
- **`hostname`.** The 253 octets of its A-label form are the grammar's own bound. An author who wants a single label,
  or a short name for a column, cannot write it; `pattern` (`[^.]+\.example\.com`) is missing for the same reason.
- **`host`.** As `hostname`, for the name member.

A refinement that writes one, `!hostname ^ { max_length: 63 }`, is a resolver error (§5.7: a field the type does not
declare).

The others should not get one. `ipv4`, `ipv6`, `cidr4`, `cidr6`, `mac` and `uuid` have values that are octets and
numbers with fixed-shape texts, and their facets (`within`, `excluding`, the prefix bounds, `version`) already
constrain the value. A length would judge only a spelling (`::1` and `0:0:0:0:0:0:0:1` are one `ipv6`), which a facet
never does.

**Why composing `text_type` as it stands is not the fix.** `text_type` says a value *is* its token's text put into
`normalization`'s form, and that every facet and comparison judges that text. A host name's value is the name, and a
media type's is its type, subtype and parameter map: compared without case, with spellings merged. Composing
`text_type` would bring in that rule, along with `normalization` and `members`. The rule that does fit is that each of
the three has a **canonical text**, one per value (`net.tn` and `http.tn` state each: U-labels; the member's own text;
lowercase with sorted parameters). So a facet that judges the canonical text judges the value, and never a spelling.

**What is running.** As `net.tn` and `http.tn` declare: no length or pattern facet on the three, and the refinement
above is a resolver error. The `ltr8-*` libraries bound each text at a processor's limit (#17), not at a schema's.

**Suggested resolution.**
- Split `text_type`'s length facets into a constructor of their own, `unicode.length_type` with `min_length`,
  `max_length` and `length`, counting code points of the value's text as #18 counts. `text_type` composes it.
- `hostname_type`, `host_type` and `media_type_type` compose it, and gain `pattern` beside it. §5.5 says that for an
  atom with a canonical text, these facets judge that text.
- The other six do not compose it. §5.5 states why: a fixed-shape value is constrained by its value facets.
- One point to state outright: `hostname`'s length facets count code points of the U-label text, while its grammar
  counts octets of the A-label form. `max_length: 10` and the 253-octet bound are different measures, and the doc
  comment says so.

### 35. §5.7, §5.5, §9, [TSON-DATA] §5.5: a permission facet's name does not say which way it moves the type

**The problem.** §5.7 names eight *permission* facets, each a boolean spelled `allow_…`. Seven default to granted and
exist only to be withdrawn; one defaults to withheld and exists only to be granted. So one prefix names both
directions: a reader cannot tell from `allow_relative` and `allow_parameters` which of them tightens a type when
written, and the only useful spelling of the seven is the negative one, `allow_nan: false`.

The `ltr8-*` libraries these atoms are read by hold a rule that says it: a format's standard is what is admitted
with no option set, an `allow…` option admits more than the standard, and a `refuse…` option admits less. Under it
`ltr8-number`'s float format has `refuseSubnormal` and `refuseNegativeZero`, and a facet named as §5.7 names it
reaches its option inverted (`refuseSubnormal(!allow_subnormal)`).

**What is running.** The suggested resolution below, in the libraries' documents and their constructors; Parts 1 and 2
keep the old names. All eight are `refuse_…` facets defaulting to `false`: `allow_parameters` is `refuse_parameters`,
which also moves what a `media_type` with no facet admits (#49). Two facets have joined them, `numeric.float_type`'s
`refuse_overflow` (#43) and `binary.bytes_type`'s `allow_missing_padding` (#42). A refinement moves a `refuse_x` from
`false` to `true` and an `allow_x` from `true` to `false`, the direction read from the prefix, and the other way is
refused. An old name is an unknown field.

| Constructor | Facet | Default |
|---|---|---|
| `numeric.float_type` | `refuse_nan`, `refuse_infinity`, `refuse_overflow`, `refuse_subnormal`, `refuse_negative_zero` | `false` |
| `net.uri_type`, `net.iri_type` | `refuse_relative`, `refuse_fragment` | `false` |
| `net.hostname_type` | `refuse_idn` | `false` |
| `http.media_type_type` | `refuse_parameters` | `false` |
| `binary.bytes_type` | `allow_missing_padding` | `false` |

**Suggested resolution.** A permission facet is named for the direction it moves the type from what the constructor
admits with no facet written, and its default is `false`: `allow_x` admits more, `refuse_x` admits less. The seven
become `refuse_nan`, `refuse_infinity`, `refuse_subnormal`, `refuse_negative_zero`, `refuse_relative`,
`refuse_fragment` and `refuse_idn`, each `~ false`, and `allow_parameters` becomes `refuse_parameters` (#49). net.tn's
`uri => !uri_reference ^ { allow_relative: false }` is then `^ { refuse_relative: true }`. §5.7's rule for the kind
is stated by prefix: an `allow_x` may go from `true` to `false` and a `refuse_x` from `false` to `true`, never the
reverse. §5.4's, §5.5's and [TSON-DATA] §5.5's uses of the names follow.

**What it costs.** Every schema writing one of the seven changes, and each library's document with it, so it lands
with a revision that moves their identities. No vector in the pinned corpus names any of the eight.

**Open with it.**
- Whether the rule reaches the booleans §5.7 also calls permissions and that carry no prefix: `unique_items` and
  `voidable`, each `~ false`.
- A name is relative to its own layer's standard. A number's text has no special value, so `ltr8-number` says
  `allowNan`; a float type admits NaN until told otherwise, so TSON would say `refuse_nan`. The two disagree in
  spelling and agree in rule, and the mapping between them stays an inversion for NaN and infinity.

## `numeric.tn`

### 36. §5.5, §5.7, `numeric.tn`: a float's bound is rounded onto the grid, and the text says it is exact

**The problem.** §5.5's value-space clause has "A float's bounds are exact. `numeric.float_type`'s bounds are
`number`s, validated against the value as written, before rounding". Judging a text as written needs the exact value of
every text, which a reader that rounds once onto the grid does not keep, and it parts texts the type holds as one
value: under `!float64 ^ { max: 0.1 }`, `0.10000000000000000001` is refused, though it reads as the float `0.1` reads
as, which the bound admits. A reader that rounds the value and holds the bound exactly refuses `0.1` itself under
`!float32 ^ { max: 0.1 }`, since the float nearest 0.1 is above 0.1. `ltr8-number`'s `FloatFormat`, which reads the
floats here, rounds each bound once onto the grid and judges the value rounded there, and the owner ruled that reading
the right one for every language (ltr8-io/ltr8-number#93). The clause also says nothing of a bound the grid cannot
hold, `!float32 ^ { max: 1e40 }`, nor of bounds that leave no value of the grid between them once rounded,
`!float32 ^ { min: 0.1  exclusive_max: 0.10000000001 }`, though as written they leave some.

**What is running.** A bound is rounded once onto the grid `format` names, to nearest, ties to even, a binary32 bound
never through binary64, and a value is judged against it there, rounded the same way. `0.1` is within
`!float32 ^ { max: 0.1 }` and `0.10000000000000000001` within `!float64 ^ { max: 0.1 }`; `0.09999999999999999999` is not
below `!float64 ^ { exclusive_max: 0.1 }`; each rounds onto the bound. A bound orders the infinities and admits no NaN,
as the clause has it. A bound that rounds to an infinity, and bounds leaving no value of the grid between them once
rounded, are a schema-load coherence error. A refusal names the bound as the schema wrote it. numeric.tn's
`float_type` `@doc` states the rule. §5.7's tightening still compares a refinement's bounds as written, so a refinement
whose bound rounds onto its source's but is written past it is refused.

**Suggested resolution.** §5.5's bullet reads: "**A float's bounds are rounded as its values are.**
`numeric.float_type`'s bounds are `number`s, each rounded once onto the grid `format` names, to nearest, ties to even,
and a value is judged against the bound so rounded, so a text that rounds onto a bound meets it: `0.1` is within
`!float32 ^ { max: 0.1 }`, and `0.10000000000000000001` within `!float64 ^ { max: 0.1 }`. They are typed by `number`
and not by the grid, so a `float32` bound is rounded once, from the value written. A bound that rounds to an infinity,
or bounds that leave no value of the grid between them once rounded, are a schema-load coherence error." The
rest of the bullet, from "A bound admits a value inside its interval", is unchanged.

**Open with it.** Whether §5.7's tightening compares a float's bounds rounded too, so that two bounds rounding to one
value are one bound; this implementation compares them as written.

### 43. §5.5, [TSON-DATA] §5.6: a finite text that rounds to an infinity is not said to be one

**The problem.** A float is "rounded onto the grid, to nearest, ties to even", and IEEE 754 rounds a magnitude past
the greatest finite value to an infinity. Neither Part says whether `1e999` at a `float64` is the infinity, as that
rounding gives, or no value of the type, and no facet lets a schema that admits `.inf` refuse a finite text that
overflows.

**What is running.** `1e999` is read as the infinity where the type admits infinities. `numeric.float_type` has
`refuse_overflow ~ false`, which refuses it; under `refuse_infinity` it is refused whatever `refuse_overflow` says,
since the type holds no infinity to answer. No write is changed: no finite value's text overflows.

**Suggested resolution.** `numeric.tn`'s document states both, and [TSON-DATA] §5.6 that the rounding of an overflow
is to an infinity.

## `binary.tn`

### 42. §5.5, [TSON-DATA] §5.3: base16 is named `HEX`, and a base64 text short of its padding has no facet

**The problem.** `bytes_encoding`'s members are `BASE64`, `BASE64URL`, `BASE32` and `HEX`: three are RFC 4648's names
and the fourth is not, the RFC's being base16. And a base64 or base64url text is read only with its padding, RFC 4648
§3.2's reading, where RFC 7515's base64url and RFC 9651's Byte Sequence leave the `=` off; no facet admits those.

**What is running.** The member is `BASE16`, and `HEX` is an unknown member. `binary.bytes_type` has
`allow_missing_padding ~ false`: set, the last quantum of a base64 or base64url text may be short of its `=`, and a
write pads always. Beside `BASE32` or `BASE16` it is a resolver error at schema load, and it narrows from `true` to
`false` (#35).

**Suggested resolution.** `binary.tn`'s document states both; §5.5's list of members follows.

## `temporal.tn`

### 8. [TSON-DATA] §5.4: "preserves the offset as written" cannot hold in every host

§5.4: a `!datetime` is the instant and a `!time` the time of day in UTC, "the offset RFC 3339 makes mandatory is a
*spelling*", `-00:00` "is the same instant as `Z`", and then: "This notation preserves the offset as written;
equality, ordering and bounds compare the instant". The admitted form is RFC 3339's without second 60, so an offset
runs to 23:59 either side and `-00:00` is distinct text from `+00:00`. Read as an obligation on a processor, the
sentence makes an offset a host cannot hold a value that host cannot read: `10:00:00+20:00`, which
`java.time.ZoneOffset` does not hold, and `-00:00`, where a host's offset has one zero.

**What is running.** Every offset RFC 3339 admits is read. The offset is kept as written where the host's type
holds it; otherwise the value is read at UTC, the same instant: `10:00:00+20:00` is `14:00:00Z` and `-00:00` is
`Z`, and each is written back so. Bounds judge the instant in either case.

**Suggested resolution: ruled by the spec's author, awaiting the text.** A host can mutate a value and write a
different but equal one, so §5.4's "preserves the offset as written" gives way to: a processor may write an equal
value in another spelling. A processor reads every offset the form admits and refuses no token for an offset its host
does not hold; what it writes back is the same instant, its offset as written or another.

### 10. [TSON-DATA] §5.4, §5.5: the two statements of a `duration`'s form disagree on `PT1H30S` and are silent on `P1DT`

§5.4's table pins the form by RFC 3339's productions: "RFC 3339 Appendix A `dur-date` / `dur-time` / `dur-week`,
with no `Y` or month-`M` component; an optional leading `-`; a fraction on the seconds component only".
`temporal.tn`'s `duration_type` and [TSON-SCHEMA] §5.5 state it by which components are present: "any of D, H, M, S
omitted, at least one present and in order".

RFC 3339 Appendix A has `dur-time = "T" (dur-hour / dur-minute / dur-second)`, `dur-hour = 1*DIGIT "H" [dur-minute]`
and `dur-minute = 1*DIGIT "M" [dur-second]`. `PT1H30S`, hours and seconds with no minutes, falls between the
statements: the productions refuse it, a `dur-hour` being followed by a `dur-minute` or nothing, and "any of D, H, M,
S omitted" admits it. `P1DT`, a `T` with no time component, the productions refuse and the statement by components
does not: "at least one present" is met by its `D`.

**What is running.** `PT1H30S` is read, as an hour and thirty seconds. `P1DT` is a parse error, as RFC 3339's
`dur-time` and XML Schema 1.1 Part 2's production [13] both make it, at the end of the text where a digit belongs.

**The interpretation chosen.** The statement by components is taken as the rule for which components may be
omitted, being the one `temporal.tn` carries and the one that says what a writer may omit, so `PT1H30S` is intended.
A `T` with nothing after it is no time part in either source the form is drawn from, and nothing in the statement
by components says it is one.

**Suggested resolution.** §5.4 states the form once, by components, and says that a `T` is followed by at least one
of `H`, `M` and `S`; the table cites RFC 3339's `duration` as the form it is drawn from and no longer as its
productions. That is what is running.

### 11. [TSON-DATA] §5.4: a `period` has no stated range

§5.4 makes a `!period` "a signed integer number of months" and states no range, and `temporal.tn` marks `period`
`@atom.bounded:false`. A `!duration` it does bound: "a `!duration`'s magnitude does not exceed 2⁶³ − 1 nanoseconds
... a processor MUST be able to represent every value in that range and MUST reject one outside it whether or not its
own representation could hold it — a range that depends on which implementation read the document is not a range."
The same reason applies to a period, and the section does not apply it, so whether `!period P2147483648M` is a value
every processor reads or one every processor rejects is not said.

**What is running.** A period's range is fixed at a signed 32-bit number of months, -2147483648 to 2147483647, and a
period outside it is rejected as a duration past its magnitude is: a validation error (`ATOM_CONSTRAINT_VIOLATION`)
at the value's position, with the range as the diagnostic's `expected` (`>= -P2147483648M and <= P2147483647M`).
The range is two's complement, so it is lopsided by one: `-P2147483648M` is read and `P2147483648M` is not. The same
period stated in a schema, as a facet or a field's default, is a schema error.

**The interpretation chosen.** Ruled by the spec's author: the range is fixed and every implementation holds it,
which is the duration's case exactly, so §5.4's rule for the duration's range is applied to the period's.

**Suggested resolution.** §5.4 states the period's range beside the duration's, with the same MUST: every processor
represents every value in it and rejects one outside it whether or not its own representation could hold it.
`temporal.tn` then marks `period` `@atom.bounded:true`. If the range is stated as a magnitude, 2³¹ − 1 months, as the
duration's is, negation stays closed and `-P2147483648M` becomes an error, which changes what is running at that one
value.

## `net.tn`

### 9. [TSON-DATA] §5.5: the `dot-atom "@" dot-atom` core of `!email` admits comments, which the prose rejects

§5.5's table gives `!email` as "RFC 5322 `addr-spec`, restricted to the `dot-atom "@" dot-atom` core", and the prose
below it says quoted local parts, domain literals "and comments" are rejected. RFC 5322 §3.2.3 defines
`dot-atom = [CFWS] dot-atom-text [CFWS]`, and `CFWS` is comments and folding white space. Read by the production it
names, the core admits `a(note)@example.com` and `a@example.com ` with its trailing space; the prose rejects the
first and says nothing of the second.

Three more things the section does not say:

- whether the obsolete forms of RFC 5322 §4.4 (`obs-local-part`, `obs-domain`), which a conformant receiver "MUST"
  accept, are rejected: `a. b@example.com`;
- whether the domain is judged as a host name, as RFC 5322 §3.4.1 interprets a `dot-atom` domain, or as `atext`
  alone: `a@-example.com`, `a@ex!ample.com` and `a@192.0.2.1` are each `dot-atom-text` and none is a host name;
- whether RFC 5321's length limits apply (a 64-octet local part, a 255-octet domain).

**What is running.** `dot-atom-text "@" dot-atom-text`, in US-ASCII: no comment, no white space anywhere, no
obsolete form. The domain is `atext` atoms and is not judged as a host name, and no length limit applies beyond
`email_type`'s own facets.

**The interpretation chosen.** The prose states the intent, an interchange scalar with no comments, and
`dot-atom-text` is the production that says it; `dot-atom` in the table is taken as naming that.

**Suggested resolution.** §5.5 names `dot-atom-text "@" dot-atom-text`, says that white space and the obsolete
forms are rejected with comments, and says whether the domain is a host name (RFC 1123, and RFC 5321 §4.1.2's
`Domain`) or any `dot-atom-text`.

### 12. [TSON-DATA] §5.5: an `!email` domain that is no host name is read, and no mail system delivers to one

§5.5 reads an `!email` as RFC 5322's `addr-spec` "restricted to the `dot-atom "@" dot-atom` core", so its domain is
any `dot-atom-text`: `a@-example.com`, `a@ex!ample.com`, `a@#.com`, `a@192.0.2.1` and a domain with a label of 64
octets are each an email address. RFC 5322 §3.4.1 interprets that domain as a domain name of RFC 1034, RFC 1035 and
RFC 1123, and RFC 5321 §4.1.2, which is how mail reaches the address, admits only a `Domain` of letter-digit-hyphen
labels (or an address literal, which §5.5 already rejects). An `!email` value is a mailbox an interchange document
names, so text no mail system can deliver to is an error worth reporting; #9 asks whether the domain is a host name,
and this entry answers it.

**What is running.** `!email` reads `dot-atom-text "@" dot-atom-text`, in US-ASCII, with no length limit beyond
`email_type`'s own facets, as #9 states: `EmailTypeConstructor` (`ltr8-tson-internet`) reads through `ltr8-internet`'s
mailbox parser with its `allowDotAtomDomain` option set. That option is not the library's default. `ltr8-internet`'s
`Mailbox` and `MailboxParser.SMTP` read RFC 5321's mailbox: a `dot-atom-text` local part of at most 64 octets, and a domain
that is a host name as `HostName` reads one (letters, digits and hyphens, no hyphen at a label's ends, a label of at most 63
octets, a last label that begins with no digit, at most 253 octets), its labels in ASCII. Under the default the five
texts above are refused as `DOMAIN`, and a domain over 253 octets as `DOMAIN_TOO_LONG`.

**The interpretation chosen.** §5.5 names `dot-atom` and says nothing of the domain's form, so `!email` keeps
`dot-atom-text` until the spec says otherwise.

**Suggested resolution.** §5.5 requires an `!email`'s domain to be a host name, RFC 1123 §2.1's with RFC 5321
§4.1.2's `Domain`, and its local part at most 64 octets (RFC 5321 §4.5.3.1.1); the `email` atom then reads through the
library's default, and the five texts above become errors. Whether an internationalised address (RFC 6531) is an
`!email` is a separate question, and `ltr8-internet`'s `allowInternationalized` option would answer it.

### 15. [TSON-DATA] §5.5: a `cidr4` or `cidr6` value's text is not stated

§5.5 states the text a `!host` or an `!ipv6` is written as, and not a network's: whether
`!cidr6 "2001:0DB8:0000:0000:0000:0000:0000:0000/32"` is written back as read or in RFC 5952's form is not said.

**What is running.** A network is written with its address in canonical form, a dotted quad or RFC 5952's form,
and its prefix in decimal, whatever spelling was read: the text above is written `2001:db8::/32`
(`InternetValueFormsTest`).

**The interpretation chosen.** Ruled by the spec's author: the network's address is an address, so it is written as
an address is.

**Suggested resolution.** §5.5 states that a `cidr4` or `cidr6` is written with its address as an `ipv4` or `ipv6`
is, and its prefix length in decimal with no leading zero.

### 45. §5.5, [TSON-DATA] §5.5: `net.tn` declares a host with a port and a URI Template, which neither Part names

**The problem.** [TSON-DATA] §5.5's table and [TSON-SCHEMA] §5.5 list net.tn's types, and two values a schema of an
interface needs are not among them: a host with an optional port (RFC 3986 §3.2.2, §3.2.3), which a listener or an
allowlist names, and a URI Template (RFC 6570), which a route is written as. Each is written today as `text` with a
`pattern`, which states neither grammar.

**What is running.** `net.tn` declares both. `host_port`, of `net.host_port_type`, is a host as `host` has it, an IPv6
address always bracketed, and a port of 0 to 65535; an empty port is no port. Its value is the host and the port's
number, so `example.com:080` and `EXAMPLE.com:80` are one value. `refuse_no_port` requires a port, `refuse_idn`
refuses an internationalized label, and `min_port` and `max_port` bound a port where there is one. `uri_template`, of
`net.uri_template_type` over `unicode.text_type`, is its text as written, two templates being one value only where
their texts are, and `max_level` admits RFC 6570 §1.2's levels up to it, 1 to 4. Both are JSON strings. They read
through `ltr8-internet`'s formats, which its released version does not yet hold.

**Suggested resolution.** `net.tn`'s document states the two types; Part 1's table of net.tn's forms, where it stays,
gains their rows.

### 46. [TSON-DATA] §5.5: what a MAC address's value is goes unsaid, and an EUI-64 has no type

**The problem.** [TSON-DATA] §5.5 gives `mac` its text form, EUI-48 with `:` or `-` between octets in either case, and
does not say what its value is. Every other net type's value is the thing its text names, so two spellings of one host
or one address are one value; a `mac` read as its text made `AA-BB-CC-DD-EE-FF` and `aa:bb:cc:dd:ee:ff` two elements
of a set and two keys of a map. RFC 9542's eight-octet EUI-64 has no type at all.

**What is running.** Ruled by the owner: a MAC address's value is its octets, and identity is judged on them. Two
spellings of one address are one value, for `unique_items` and for a map's keys; a text is never respelled, so a
position bound to a string holds the address as written. `net.mac_type` gains `width`, `EUI_48` by default or
`EUI_64`, and `net.tn` declares `eui64 => !net.mac_type { width: EUI_64 }`. `width` picks the type and is no
narrowing, as a UUID's `form` and a `bytes` type's `encoding` are. An EUI-48 and an EUI-64 are never one value,
whatever mapping takes one to the other.

**Suggested resolution.** `net.tn`'s document states the value and the two widths; Part 1's table of net.tn's forms,
where it stays, says `mac`'s value is its octets and gains `eui64`'s row.

## `uuid.tn`

### 4. §5.5: `uuid`'s `version` facet does not say that it judges the variant

"`net.uuid_type.version` admits a UUID whose RFC 9562 version field equals it." RFC 9562 defines the version field
for one variant of four (§4.1's `10x`); under the other three the same four bits belong to a layout the RFC does
not define, and the Nil and Max UUIDs carry 0 and 15 there. §5.5 does not say whether the variant is part of the
test, so `!uuid ^ { version: 4 }` either admits `9f1c8e2a-4b7d-4e6f-1a3b-2c5d8e7f1a09`, whose variant is not the
RFC's and whose four bits are 4, or refuses it. Nothing but the facet enforces a version: the text form admits any
128 bits, and the variant and the version are both what the maker wrote.

**What is running.** The facet judges both, under #6's name for it. A `uuid` stating `versions` admits a UUID whose
variant is RFC 9562's and whose version is a member, and every other UUID is a validation error: one of another
variant "is not of RFC 9562's variant and has no version", the Nil and Max UUIDs among them. A `uuid` stating neither
`versions` nor `variants` admits every variant.

**The interpretation chosen.** A UUID has a version only within RFC 9562's variant, so "whose RFC 9562 version
field equals it" is read as naming a field that exists there alone. The literal reading compares four bits that
are not a version, and so admits under `version: 7` a value the facet exists to refuse.

**Suggested resolution.** §5.5 and `uuid_type`'s `@doc` (#29) say it: `version` admits a UUID of RFC 9562's variant
whose version field equals it, and a UUID of any other variant is a validation error under any `version`.

### 5. §7.4, §5.5: `uuid`'s `version` has no stated bound, so whether `version: 99` is a schema is not said

§7.4: "A body's facets MUST between them admit a value", followed by a list of the rules that follow from it, each
"a resolver error at schema load". The list does not name `net.uuid_type`, whose `version` is a `meta.count`.
RFC 9562's version field is four bits, so a UUID's version is 0 to 15, and `!uuid ^ { version: 99 }` admits no
value. Either the list is the rule's extent and the schema stands, or the sentence is the rule and the schema is a
resolver error; and the second needs a bound that no text states, the field's width (0 to 15) and the versions RFC
9562 defines (1 to 8) both being candidates.

**What is running.** A member of `versions` (#6) outside 0 to 15 is a resolver error at schema load, judged by
`ltr8-uuid`'s own check of the two sets. 0 and 9 to 15, which RFC 9562 defines no layout for, are accepted.

**The interpretation chosen.** The sentence is the rule and the list its examples: a body that admits no value is
refused whether or not the list names its family. The bound is the field's width, because that is what no UUID
can exceed; the versions defined today are what a later RFC adds to.

**Suggested resolution.** §5.5 bounds `version` to 0 to 15, and §7.4's list and `uuid_type`'s `@doc` (#29) name it.

### 6. §5.5: a `uuid` is narrowed to one version, and neither to several nor to a variant

"`uuid`'s `version` admits one version." Three sets of UUIDs an author asks for are not one version:

- the versions that carry a timestamp, 1, 6 and 7;
- a UUID of RFC 9562's variant of any version, which refuses the Nil and Max UUIDs and one of another variant;
- a UUID of another variant, the one RFC 9562 reserves for Microsoft's among them, which is what a GUID read from
  a system that predates the RFC may be.

`version` is a single `meta.count`, and no facet names a variant.

**What is running.** The suggested resolution below, in `uuid.tn` and its constructor; §5.5 keeps `version`, which is
now an unknown field. Each set narrows to a subset, a member of `versions` lies in 0 to 15 (#5), and `versions` beside
a `variants` without `IETF` is a resolver error at schema load.

**Suggested resolution.** `uuid_type` (#29) takes two set facets in place of `version`, each declared as
`net.scheme_set` is, beside it in `uuid.tn`:

    uuid_variant     => !enum [NCS_COMPATIBLE IETF MICROSOFT_COMPATIBLE RESERVED_FUTURE]
    uuid_variant_set => !meta.set_type { element_type: uuid_variant  min_items: 1 }
    uuid_version_set => !meta.set_type { element_type: meta.count  min_items: 1 }

    uuid_type => meta.atom & atom.specification & {
      spec?:     = "https://www.rfc-editor.org/rfc/rfc9562"
      variants?: uuid_variant_set
      versions?: uuid_version_set
    }

`variants` admits a UUID whose variant is a member. `versions` admits a UUID of RFC 9562's variant whose version is a
member, so it implies that variant as `version` does in #4. Each narrows to a subset (§5.5's value tightening), where
`version` may only be set once. Under §7.4 a member of `versions` lies in 0 to 15 (#5), and `versions` beside a
`variants` without `IETF` admits nothing. `!uuid ^ { version: 4 }` is written `!uuid ^ { versions: [4] }`.

The four variants are RFC 9562 §4.1's, every UUID being of exactly one, and are named as `ltr8-uuid` names them:
`IETF` for the body that defines the layouts and not `rfc9562`, so that the name outlives the RFC's number.

### 44. §5.5, [TSON-DATA] §5.5: a UUID has one text, and other systems write it in two more

**The problem.** A `uuid` is RFC 9562's 36 characters and nothing else. Two other texts are common: the 32 digits with
no hyphen, and the 36 characters in braces. A value of a UUID type does not keep the spelling it was read from, so a
document exchanged with a system that writes one of those can be neither read nor written back in it.

**What is running.** `uuid_type` has `form?: uuid_form ~ HYPHENATED`, with `uuid_form => !enum [HYPHENATED COMPACT
BRACED]`. It picks the one text a type reads and writes and changes no value, so equality is over the 128 bits
whatever the form. Like `bytes_type`'s `encoding` it is no narrowing: another form is another instance, `!uuid_type {
form: COMPACT }`, and a refinement may not state it. `COMPACT` and `BRACED` are declared and not built: a schema
stating either is refused at load as not implemented, until `ltr8-uuid` reads them (ltr8-io/ltr8-uuid#62). A
`urn:uuid:` is no form of this type: a URN is a type of its own.

**Suggested resolution.** `uuid.tn`'s document states the facet and its three forms: each reads its own form alone, in
either case, and writes lower case.

## `http.tn`

### 7. §5.5: what an entry of `media_type`'s `types` and `suffixes` must be is not said

`http.media_type_type`'s (#29) `types` and `suffixes` are each `[text]`. Its `@doc` says "`types` lists the top-level types
admitted" and "`suffixes` lists RFC 6839 structured suffixes: a suffix admits a subtype ending `+` and the suffix,
and the subtype that is the suffix itself", and §5.5 adds nothing. Neither says which texts are entries, and three
kinds of text separate the readings:

- `""`, which no name is, though a subtype may end in `+` (`application/ld+`);
- `-json`, which may follow a `+` and is no subtype, a restricted name beginning with a letter or a digit;
- a text of 126 or 127 characters, which is a subtype and follows no `+`, a subtype being at most 127.

A processor that judges an entry by building a media type from it and reading that (`x/x+` and the suffix) accepts
the first two, refuses the third, and accepts `json;a=b`, taking the `;` for a parameter's separator.

**What is running.** An entry of `types` or of `suffixes` is an RFC 6838 §4.2 `restricted-name`, and a suffix holds
no `+`; any other is a resolver error at schema load. So `""`, `-json` and `json;a=b` are refused and a suffix of
127 characters is accepted.

**The interpretation chosen.** The `@doc`'s second clause decides it: a suffix admits the subtype that is the
suffix itself, so a suffix is a possible subtype, which is a restricted name. Reading it as "what may follow a `+`"
admits entries for which that clause names no subtype.

**Suggested resolution.** `http.media_type_type`'s `@doc` and §5.5 say that an entry of `types` and of `suffixes`
is an RFC 6838 `restricted-name`, that a suffix holds no `+`, and that any other entry is a resolver error.

### 47. §5.5, [TSON-DATA] §5.5: `http.tn` has no type for a media range

**The problem.** `media_type` refuses a range by design: `text/*` is a pattern over media types and not one. A schema
of an interface states what an operation consumes or accepts in ranges, an `Accept` field's elements (RFC 9110
§12.5.1), and has only `text` with a `pattern` to write them in.

**What is running.** `http.tn` declares `media_range`, of `http.media_range_type`: `*/*`, `type/*` or `type/subtype`,
with parameters as a media type has them and a weight, the parameter `q` wherever it stands, 1 where it is absent. Its
value is the type, the subtype, the parameter map and the weight, so `text/html;q=0.5` and `TEXT/HTML; Q=0.500` are
one value, and `text/html` and `text/html;q=1` are. The weight is part of the value, as it is of the library's
`MediaRange`, so one range under two weights is two values and `unique_items` admits both. The type has no facet: a
range always admits parameters and a weight, which is what an element of `Accept` is. It is a JSON string. The field's
list is `[media_range]`; there is no type for the field's whole comma-joined value.

**Suggested resolution.** `http.tn`'s document states the type; Part 1's table of the libraries' forms, where it
stays, gains its row.

### 49. [TSON-DATA] §5.5, §5.5: a `media_type` admits no parameters until an instance grants them

**The problem.** [TSON-DATA] §5.5 gives `!media_type` no parameters, "a media type proper and not a `Content-Type`
value", and §5.5 has a position that takes them declare an instance with `allow_parameters: true`. Both documents the
type names define a media type with them: RFC 6838 §4.3 registers a type's parameters and RFC 9110 §8.3.1's
`media-type` is `type "/" subtype parameters`. So the type with no facet written is narrower than its standard, its
facet is §5.7's one permission that grants where the other seven withdraw (#35), and `media_range` beside it (#47)
admits parameters with no facet. The value was never the narrower one: its identity, its canonical text and its host value
all hold a parameter map.

**What is running.** `http.media_type_type` has `refuse_parameters?: boolean ~ false` and no `allow_parameters`.
`media_type` admits `text/plain;charset=utf-8`, tagged or at a typed position;
`kind => !media_type ^ { refuse_parameters: true }` is the type and subtype alone, and a refinement moves the facet
from `false` to `true` and never back. A parameter refused by the facet is a constraint violation whatever it holds,
its own fault unread. `ltr8-http`'s format has the same option under the same name.

**Suggested resolution.** `http.tn`'s document states the type as its standards do, with the facet that narrows it;
[TSON-DATA] §5.5's "admits no parameters" and its table row's "without parameters" go.

## `jsonpointer.tn`

### 48. §9, §13.2: a JSON Pointer has no type, and no library that would hold one

**The problem.** A schema of a patch, of an error's location or of a reference into a document writes an RFC 6901 JSON
Pointer, and the series has no type for one: it is `text` with a `pattern` that cannot state `~0` and `~1`, and the
URI fragment form (§6) has no statement at all. §9 lists no library that would hold it.

**What is running.** A ninth document, `jsonpointer.tn` (`https://tson.io/2027/41/m/jsonpointer.tn`), importing the
kernel alone, with the map `jsonpointer` and the instance `json_pointer => !jsonpointer.json_pointer_type {}`. The
value is the pointer's reference tokens, never a spelling. `form` is `TEXT` by default, the pointer's own text, or
`FRAGMENT`, its URI fragment identifier without the `#`, where `/%61` and `/a` are one pointer; it picks the type and
is no narrowing, as a UUID's `form` is. `min_length` and `max_length` count the code points of the text as written. It
is a JSON string. §13.2 has no row for it.

**Suggested resolution.** The library's own document states the type; §9 lists `jsonpointer.tn` among the libraries
and §13.2 gains its row.

## `policy.tn`

### 28. [TSON-DATA] §9.1, `policy.tn`: a policy document's default numeric literal length is past this processor's ceiling

**The problem.** `policy.tn` defaults `max_numeric_literal_length` to §9.1's 4,096, so a deployment's policy document
that leaves the limit out states 4,096. This processor reads no numeric literal over 1,024 code points
(`ltr8-number`'s ceiling, #17), at any configuration, and documents that figure. §9.1 has "a processor holding a limit
in a narrower type than that range caps a larger configured value at the widest it holds", and `policy.tn`'s
`policy.limit` says the same. Both speak of a narrower *type*: an `int` holding an `int64`. Neither says whether a
processor's documented ceiling inside its type is capped on the same terms, or whether a value past it is a
configuration to refuse. Read the second way, every policy document that does not state the limit is refused here,
the default included.

**What is running.** A policy document is capped, every limit alike: one past what its component holds is held at the
most it can be, a count or depth at 2^31-1, the numeric literal length at 1,024 and the binary size at 134,217,728
octets; below 1 is refused. The policy reported (`tson policy --policy FILE`) states the capped figure, so a document
leaving the limit out is reported as 1,024. A figure set directly on the processor's configuration, past a ceiling, is
still refused, since there the deployment states the figure itself rather than inheriting a default.

**Suggested resolution.** §9.1's sentence covers both: "a processor holding a limit in a narrower type than that
range, or documenting a lower ceiling for it, caps a larger configured value at the most it holds, and reports the
limit it applies". `policy.tn`'s `policy.limit` `@doc` follows. #17's ruling that `max_numeric_literal_length`
becomes 1,024 removes this case for that limit and leaves the rule for `max_binary_size` and any later ceiling.
