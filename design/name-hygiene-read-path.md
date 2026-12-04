# Name hygiene on the read path

Where [TSON-DATA] §8.2's name-hygiene rules and the token policy run during a data read, what they cost, and how a
refusal interacts with the verdicts around it. Current form only; history lives in git.

**Invariants**

- The token policy is the stream's, not the context's: a context rewinds, a stream produces each token exactly once.
- The per-name rules run in `DefaultTsonReadContext`, only on a freshly pulled event — never on a replayed one. A
  field name a lookahead pulls is the one deferral: it is judged when a reader reads it, under that reader's rule.
- A record reader pulls its own names through `nextFieldName(rule)`, its name type (`FieldNameRule.DEFAULT_NAME_TYPE` where
  it states none, never `null`); every other pull of a field name — schemaless readers, `EventSkip` — judges it as a
  schemaless record's, an identifier or `ATOM_FORM_INVALID`, except a root value a read abandons, which
  `discardUnjudged` skips with no name rule at all, the value of a field its record does not declare, which
  `TsonReadContext.skipUnjudged` skips the same way (as the JSON reader skips the member), and a document that names
  a schema read without it (`leavingFieldNamesToTheSchema`), whose field names are that schema's to judge.
- A name its record's type refuses is reported nothing at the pull: the reader reports it `UNRECOGNIZED_FIELD` with
  the type's reason (`FieldNameRule.refusal`), in both encodings. A field name's refusals are at the field's pointer.
- A refused name draws no verdict beside its refusal: both record readers checkpoint `ctx.reported()` across the pull
  and skip their `UNRECOGNIZED_FIELD`.
- Both surfaces are allocation-free when nothing is refused: `IdentifierPolicy.judge` answers a passing name with the
  constant empty list, and the call sites test `isEmpty()` rather than passing a lambda to `forEach`.
- `Confusables.skeleton` must never skip the table for ASCII: `m → rn` and `1 → l` carry mappings.
- The token policy defaults to `unrestricted()`, the identifier policy to `IdentifierPolicy.defaults()` — all three
  mechanisms, Highly Restrictive over the whole name; a relaxation is stated in code, in the `ProcessorPolicy` a
  `Tson` or a schemaless reader is built under, never ambient.
- The per-name rules are applied by `IdentifierPolicy.judge(name, profile)` alone, which gates the restricted-character
  rule on the level; every look-alike scope asks `appliesSkeletonDistinctness()` before it builds one.
- A value whose type is an identifier family is a name: it meets the per-name rules under its family's own profile and
  is read as nothing when refused, and the keys of a map keyed by one, and the elements of a set of one, are a
  look-alike scope checked as each arrives.

Related: `design/readers-and-diagnostics.md`, `design/reader-naming-and-schema-location.md`, `design/declared-positions.md`,
`design/record-dispatch.md`, `design/diagnostic-model.md`, `design/diagnostic-rules-and-messages.md`,
`design/processor-policy.md`, `design/schema-side-diagnostics.md`. The schema-side walk is
`design/name-hygiene.md`.

## Name hygiene on the read path ([TSON-DATA] §8.2)

**The look-alike rule is decidable because the series names its scopes.** `ConfusableNames` (`ltr8-unicode`) is
UTS #39's skeleton relation over a set the caller supplies; a relation answers nothing about one name, which is why
a general-purpose language can only "consider it". TSON supplies the sets: the fields of one record, the members of
one enum, the variants of one choice, the declared names of one schema, the merged namespace at an `!!import`, and
the keys of one identifier-keyed map ([TSON-SCHEMA] §11.4, met one at a time through a `ConfusableNames.Scope` and
reported at the second name's own position, as §8.2's detection rule asks). Each is closed, and known when the check
runs. A relation has no false positives on a lone name — `id_пользователя` collides with nothing — which is why it
is the rule and a per-name restriction level is an option.

**The token policy is the stream's, not the context's.** Both `TsonDataStream` and `JsonStream` apply it as
an event leaves them; neither read context takes one, and `TsonReadContext.of` has no parameter for
it. The reason is that a context **rewinds** — an event consumed during
lookahead is delivered again, and a probe context can be built over events already seen — so a check there
reports one token once per lookahead that crossed it, where a stream produces each token exactly once. It is
the stream's own step rather than a decorator over it because both encodings' streams need the same rule: a
wrapper is a second place to forget to
apply it, and two encodings with one rule should not have two mechanisms. At `unrestricted()` — the default,
and every ordinary read — the check is a field read and a branch.

**A refused name draws no verdict beside its refusal.** Name hygiene runs inside `ctx.next()`, so a name
§8.2 refused is reported before the reader has looked it up — and then the reader does not look it up:
`RecordAbstractReader.readFields` and `DataClassObjectReader.bindRecord` both checkpoint `ctx.reported()`
across that one pull and skip their `UNRECOGNIZED_FIELD` when the delta is non-zero. Only one event is
consumed between the two reads and nothing but the hygiene check reports during it, so the delta is exactly
"this name was refused".

The reason is not tidiness. A homoglyph of a declared name would otherwise draw both the refusal *and* "unknown
field 'pаssword' — the type declares (password)", which instructs the sender to add a field that is already
there when the fix is one character. **A refused name was never read, so nothing downstream can hold a
verdict about it** — reporting it unrecognised claims to have looked it up, which the processor declined to
do. Both readers apply the rule because a document's verdict must not depend on which one read it.

Two consequences, both deliberate. A name that is refused *and* genuinely undeclared yields only the
refusal; the sender fixes the character and learns on the next round whether the field exists. And a
`FIELD_REQUIRED` for the field the homoglyph was reaching for still stands, because it is true and useful —
the pair reads coherently where the suppressed one contradicted it.

**The look-alike rule is not reached by this** and is left alone: `CONFUSABLE_NAMES` is a property of a
*set*, asked of a record's field names after the record is read, so there is no `next()` to checkpoint
around — and it produces no comparable misinstruction.

Beside its field names a Class 1 document carries two names, a tag's and an annotation's, each a qualified name whose
segments are identifiers (§7.4, §7.7), and §8.2's restricted-character and restricted-script rules apply to both, **on
by default**. They run in `DefaultTsonReadContext` as the name's event is first pulled, that being the first point on
the read path holding the read's diagnostics receiver for names: what `TsonDataStream` raises of its own is a thrown
`ParseException`, so a name check there could only say "invalid", which is the one thing a refusal is not. What stays
in the stream is §7.7's grammar, where a failure really is a parse error.

**Only on a freshly pulled event.** `lookingAhead` rewinds what it consumed and a reader replays it, and
`AnnotationCapture` builds a probe context over events already seen — so checking every event would report
one name once per lookahead that crossed it. `NameHygieneTest` counts every shape an annotation takes,
because that is the failure that would survive every other test.

**A field name is judged by the record that reads it** ([TSON-SCHEMA] §5.2). The grammar admits any single-line
token in name position, and the match against the record's `name_type` is here: a name the type refuses meets no
hygiene rule and is reported nothing at the pull, since it can match no declared field and `RecordAbstractReader`
reports it `UNRECOGNIZED_FIELD` — plain under the default, naming the type and its reason under a declared one; one it
admits meets the per-name rules under the type's profile, an identifier family's, at the field's pointer. The JSON
reader's `RecordPlan.unmatched` gives the same verdicts in the same order, so the two encodings agree on one code.
Only a schemaless record, with no field list to be unknown against, reports a name that is no identifier as
`ATOM_FORM_INVALID`. The default rule asks §7.7's grammar rather than the identifier parser, so the check on every
name of an ordinary document allocates nothing. The rule is the reading record's, passed on the one pull
(`TsonReadContext.nextFieldName`), so a record nested in a relaxed one keeps identifier names. A name it admits is
matched against the declared ones in the type's `normalization` (`FieldNameRule.form`, from
`TsonSchema.nameForm`), the equality the linker judged them distinct under; under NFC, every name's form
already, the index is the declared names themselves. A lookahead — `RecordMemberDispatchReader`'s discriminator scan —
crosses a member's names before the member is chosen, so a field name pulled while one is running is held in the
cursor's `unjudged` set and judged when a reader outside any lookahead reads it. The set is allocated only when a
lookahead crosses a field name.

**Not in `TsonDataStream`**, which is where the *token* surface's policy runs and gets exactly-once
for free by sitting upstream of the rewind. The two surfaces sit on opposite sides of the rewind because they
default differently: the token policy defaults *off* — `unrestricted()`, which is every ordinary read — so the
stream's check is a field read and a branch, where the name rules §8.2 defaults *on* have to run wherever a
name is actually delivered.

**Both surfaces are allocation-free when nothing is refused**, which is what makes the on-by-default one
affordable. `IdentifierPolicy.judge` scans each rule — the script rule over a range, so even a per-segment unit takes
no substring — and answers a passing name with the constant `List.of()`: no split array, no script set, no stream. The
call sites test `isEmpty()` rather than passing a lambda to `forEach`. That last part is not a style preference: a
lambda capturing the name and the receiver allocates whether or not there is anything to report, and at one per rule
per name it is the whole measured cost of a check that is otherwise free — ~110 bytes per bound record and ~640 per
read on the name surface, and most of what a raised *token* policy would add. `AllocationHarnessTest` carries the
figures and the ceiling that catches a capturing lambda.

**The look-alike rule is the expensive one, and `Confusables.skeleton` is where its cost is controlled.** It runs
per name per record on the schemaless tree path, so normalising, building and re-normalising for every name
whether or not it carries a confusable character is what it must not do. It scans first and returns the
decomposition untouched when nothing maps — no builder, no second normalisation, and none of the stream and
capturing lambda a `forEach` over `codePoints()` costs — which is worth ~2.4 KB of a ~27 KB tree read. **What it must never
do is skip the table for ASCII**: eight ASCII code points carry a mapping, `m → rn` and `1 → l` among them,
so `payment` and `payrnent` read alike without a single non-ASCII character. `ConfusablesTest`
pins that pair for exactly this reason.

**A small scope is compared pairwise** (`ConfusableNames.firstCollision`): with a skeleton free for most names, the
map a scope used to build per record was nearly the whole cost of the rule, so up to sixteen names are checked as
one array of names and skeletons, and only a larger scope builds a map. A schemaless read's check is ~420 bytes over
the harness document's four records (`AllocationHarnessTest`), where the map cost ~1,140. No skeleton is cached
across records: the few names that map allocate one per record, and a per-read cache would cost a map of its own.

**Two surfaces, two defaults, and §8.2 sets both.** The token policy defaults to `unrestricted()` because a value is
data and may legitimately be anything; the identifier policy defaults to all three mechanisms with Highly Restrictive
over the whole name. Relaxing either is code rather than a setting on purpose — §8.2 requires a deployment be able
to relax any of the three rules and requires the relaxation not be silent, and a policy read from the environment is
invisible at the call site and absent from review. The relaxation to reach for first is the *unit* (`perSegment()`),
which still refuses `id_pаy` while admitting `url_адрес`; a name's segments are divided at its profile's own
separators (`IdentifierProfile.separates`), `_` and `-` for §7.7's profile, and `$` or a medial `.` for a family that
adds one. Skeleton distinctness has a switch of its own (`withSkeletonDistinctness`), reaching every scope — a
schemaless record, the schema-layer scopes, an identifier-keyed map's keys and a unique array of names in either encoding. A
token policy stricter than the identifier policy subsumes it: a name is a token — which §8.2 asks an implementation's
documentation to say, and this is where it is said. The two names are §8.2's own: it defines the **identifier policy**
and the **token policy** as the two parts of a processor's configuration for that section, precisely so that two
implementations reporting them agree on what they are called, and `ProcessorConfig` uses those names.

**Field** names see all three, being names at every layer (§2.5, §7.7): the two per-name rules in the read
context beside a type-ref's and an annotation's, and the look-alike rule in `SchemalessTreeReader`, which is
where it belongs because it is a property of a *set* rather than of a name. One consequence worth knowing when
reading a report: a within-word homograph in a field name is refused as a restricted script before the
look-alike rule has a pair to compare, so a corpus vector isolating that rule wants two names each of which is
single-script. A refusal reports one code per rule —
`CONFUSABLE_NAMES`, `RESTRICTED_CHARACTER`, `RESTRICTED_SCRIPT` — each a verdict on the document like any other in
that the caller must change it or relax the policy. What these codes carry that a validity error does not is
that another processor at another Unicode version may accept the same document.

**A value whose type is an identifier family is a name too**, because the type says so (§8.2, [TSON-SCHEMA]
§11.4): a field value or a map key typed by any entry whose body `unicode.identifier_type` made — the kernel's
`meta.identifier`, a schema's own, a refinement of either. `AtomTypeReader` holds the family's profile, built once when
the reader compiles, and after the family parses a value it asks `TsonReadContext.refusesName` of that value — the
text in the family's `normalization` form, never the spelling, so a folded name is judged as the name it is — the
same two rules
`checkNameHygiene` applies to the stream's names, through one method, under that profile rather than §7.7's, so a
character the profile adds (`$` in a JavaScript-name profile) is the profile's and meets no restricted-character
rule (`IdentifierProfile.restrictedCharacter`), as §7.7's `-` is. A refused value reads as nothing, as a refused
field name is never looked up, so it is in no scope a later rule judges.

**The keys of an identifier-keyed map are a data scope under a schema, and the elements of a unique array of
names the other.** `MapAbstractReader` knows from the
compiled key type whether its keys are names (`keysAreNames`, decided once per reader), and for such a map builds a
`ConfusableNames.Scope` per read and adds each cleanly-read key's value as it arrives (`ValueIdentity.nameOf`, the
name in its type's form rather than the token), so a pair is reported at the second
key's own position, as §8.2's detection rule asks, and its entry read normally. A repeat is `DUPLICATE_MAP_KEY` and
nothing else: the scope ignores an equal name. A map keyed by `text` builds nothing — its keys are data. The scope
costs one small `HashMap` per such map read, and the per-name rules nothing; `AllocationHarnessTest` reports both
against the same map keyed by `text`. JSON applies the same two rules at the same positions (`json-unicode-policies.md`).

An array whose elements are unique — a set, or any array marked `unique_items` — and whose element type is an
identifier family is the same scope over its elements (`ArrayAbstractReader`,
`elementsAreNames`, decided once per reader): a pair is reported at the second element's index, and a repeat is the
set's duplicate and nothing else. An array that admits repetition is no scope — nothing says two of its elements
name two things — and neither is a set of `text`. **An element that fails to read is in neither check**: it reads as
`null`, which has no identity to compare, whether its form failed or the policy refused it as a name.

**The restricted-character rule is gated on the level, as the restricted-script rule is.** §8.2's
Unrestricted "drops the
profile too", taking that rule with it, so `appliesIdentifierProfile()` guards the `IdentifierGrammar.hygiene`
call at both walks — the read context's and the linker's. Every other level keeps the profile, the
restricted-script rule gating itself inside `violation()`.

**And the run names the policy and the data version it judged under** (`design/processor-policy.md`). §8.2
reports a refusal under a *stated policy and a stated data version* and makes naming the version a MUST,
because §8.3 marks all three rules unstable across Unicode releases. Both are stated once, off the reader
that judged, rather than on each refusal.
`PolicyRefusalTest`/`SchemaPolicyRefusalTest` pin the data and schema ends against each other.
