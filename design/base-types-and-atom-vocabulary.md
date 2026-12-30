# Base types and atom vocabulary

What a token means: §4 base type resolution for untyped tokens, and the built-in atom vocabulary that reads typed
ones. Current form only; history lives in git.

**Invariants**

- An atom reads text alone (`RuntimeAtom.read(CharSequence)`); only the kernel's `value` and `Token` need the lexical
  form, and they stay with the text encoding.
- A token's form is consulted exactly once, by base type resolution: a quoted token is a `StringValue` only at an
  *untyped* position, and no atom parser consults `TokenForm` ([TSON-DATA] §2.4).
- There is no `null`: absence is `_` and is lexical, never a `TokenValue`; the unquoted token `null` is the string
  `null`.
- `NumberGrammar` identifies and extracts a `NumberForm`; it does not convert to a host numeric type — binding does.
- Three questions — name (`instance`), resolved body (`CompiledAtoms.atom`), host class (`atomReading`, `atomWriting`) —
  answered by an `AtomVocabulary` built from each document's `AtomLibrary`, so a family is stated once; a
  second table drifts. No engine reads a static vocabulary: each is given one, and a reader or writer made for a schema,
  a registry, a `Tson` or a `Json` is given the registry's (`TsonSchemaRegistry.atoms()`), so a schemaless read through
  a `Tson` answers in the vocabulary its schemas link in. A registry's vocabulary is the atoms of the libraries it is
  built over (`TsonLibrary.atoms()`); a kernel constant reads in the kernel's atoms alone (`KernelAtoms.forType(Top)`).
  No engine names a list of libraries, so an engine default that does not ask its registry knows the kernel's atoms and
  no others. The resolver's refinement writer asks: it registers every class one named atom of its registry's
  vocabulary writes, or a temporal refinement would fail to re-serialise its source. An atom states its [TSON-JSON] §5
  form and its class stability, and a host class's identity is its library's: the engines ask the vocabulary and
  enumerate no family.
- A resolved atom body is constructed once into the `RuntimeAtom` everything asks of it, and held by the linked schema
  whose body it is (`TsonSchema.compiledAtoms()`, shared with the schema's copies in forks), or by the link checking it.
  Keyed by the body object, never its value: a `RefBody`'s equality leaves out the index its atom judges with,
  computed over each schema's own closure. Not held by the registry, which outlives every schema linked in it and
  never registered (a failed link, an evicted combination): a body held there keeps that schema's closure alive.
- `Atom` is not sealed, so a library's bodies can live in its own module, and no switch tells one family from another
  by its class. Its `@Union` is what binding describes `meta.atom` by in the seal's place.
- Pattern facets are `String`, validated and matched through `ltr8-iregex` (I-Regexp), never `java.util.regex`.
- Every atom is told apart by its body's constructor, never by its declared name — `value`, `void` and
  `meta.identifier` included, each with a constructor of its own. `boolean` is the one name-keyed read, and only for
  its host value.
- `IdentifierGrammar` is §7.7's grammar and nothing else: `PROFILE` is `IdentifierType.IDENTIFIER.profile()`, never
  restated, and `validate`/`hygiene` report a violation and never throw.
- Facet comparisons are on the value denoted, never the token: `members` uses §4.3 identity (`compareTo`), and no facet
  counts written digits.

Related: `design/lexer-and-data-parsing.md` (the tokens these rules read), `design/atom-refinement-and-coherence.md`
(refinement, narrowing and the per-family coherence checks over these facets), `design/json-encoding.md` (the other
encoding the vocabulary serves), `design/readers-and-diagnostics.md`.

## Where the atom vocabulary lives

`tson-schema` (`schema.atom`, and the kernel's constructors in `schema.atom.constructor`) and each library's own
module, not `tson-compiler`, because [TSON-JSON] §5.1 hands a JSON string's content to the atom's own read exactly as
a TSON quoted token's text would be: which families a reader can bind, and what each produces, is the type system's,
not an encoding's. `design/modules.md` has each module's share.

**An atom reads text alone.** What needs the lexical form is no atom of this vocabulary: §4 base type resolution,
whose §4.4 rule is that a quoted token is a string (`ValueParser`, what an untyped position holds), and `Token`, which
*is* the token because §8's resolved form records the spelling (`RawTokenParser`). Those two,
`TokenValue`/`TokenForm` and `BaseTypeResolver` stay in `tson-compiler`, JSON having no token forms.

**Three questions, one vocabulary.** `AtomVocabulary.instance` maps a built-in *name* to the atom of the definition
its library declares under it; `CompiledAtoms.atom` maps a resolved *body* to the atom of whatever the schema resolved,
which is what a user's own `!integer ^ { max: 100 }` needs; `atomReading`/`atomWriting` map a *host class* to the named
atom that reads or writes it. All answer from an `AtomVocabulary`, built from the `AtomLibrary` each document declares
(its type constructors and instances, and what its host classes default to and compare as) and refusing a key stated
twice, so a constructor is stated once, by its document. The compiled readers (`AtomTypeReader.ATOM`) and the linker
both build through the vocabulary's constructors, so there is no second opinion about which atom reads which body.
`meta.void_type` is the *encoding's*: `CompiledAtoms` declines it, its reading depending on a sentinel no token is.

A host class finds its atom by the rule (`atomReading`), never by the kind its token took: JSON's kinds are a check
on the atom found (`Form.admits`), for TSON a typed position never consults the form and `12` and `"12"` are one
`int32` ([TSON-SCHEMA] §7.3).

## Base type resolution (`tson-compiler/.../base/`, over `ltr8-number`)

`BaseTypeResolver.resolve(TokenValue)` implements §4's fixed order (boolean → number → string, §4.5) for untyped
tokens. `DataNumbers.GRAMMAR.tryParse` (`tson-schema`'s instance of `ltr8-number`'s grammar, every switch on)
recognizes the `number` production; `BaseValue`, the result, sits beside the resolver in `base`.

**What counts as untyped is narrower than "no `!!import`".** [TSON-DATA] §4.1 states its applicability over what
types a position, and names a declared host type naming a §5 family among what does. So a document with no `!!import`
read *into a Java class* is **typed**: `{ i: "12" }` reads as `12` at an `int`, exactly as at a schema's `int32`. §4 is
reached only where nothing types the position: a **tree** read (`TsonValue`, and `JsonValue` beside it), and targets
no built-in family names — `char`, an opaque `Object`, a host type outside §5's vocabulary. [TSON-JSON] §4.1 and §5.7
answer the same way. `AtomVocabulary.atomReading` is the lookup (`DataClassObjectReader`), and
`ClassTypedPositionTest` asserts every case against a schema declaring the same types, the schema being the oracle.

- **Identification is separate from binding to a host numeric type.** `NumberGrammar` decides which grammar
  alternative matches and extracts its structural pieces into `NumberForm`; it does **not** convert to
  `long`/`double`/`BigInteger`/`BigDecimal`. The spec leaves that mapping to the implementation (§4.3); binding is
  where the required `255`/`0xFF`, `.5`/`0.5` equivalences are enforced, and different consumers want different host
  types.
- **The grammar is hand-written, one method per ABNF rule** (`NumberScanner`, package-private beneath
  `NumberGrammar`), because of what a *reference* implementation should contain: a `java.util.regex` pattern with
  named groups is stated in a dialect no other language shares, an unspecified host dependency in the artifact other
  implementations copy. `ltr8-iregex` is not the substitute: I-Regexp has no named groups, so it cannot extract what
  `NumberForm` carries. The scanner is single-pass and commits on the character that opens an optional group a regex
  would backtrack over (a fraction, an exponent, a radix prefix): every entry point reads the whole text, so a text
  needing the backtrack is refused either way, and committing makes a refusal's index the first character no number
  continues with. It is checked against a regex oracle: `NumberScannerEquivalenceTest` runs both over every string up
  to length three across the grammar's alphabet, 120,000 seeded fuzzed longer ones and near-misses of real numbers,
  comparing whole `NumberForm`s and, by `Matcher.hitEnd`, each refusal's index.
- **Quoted tokens always resolve to `StringValue`** regardless of content (§4.4) — `"42"` and unquoted `42` differ
  though their text is identical. **And the form is consulted exactly once** ([TSON-DATA] §2.4), the half that is
  easy to re-derive backwards: a quoted token at a *typed* position — a field declared `int32`, an `array`'s own
  `min_items`, a `~`/`=` value — is that type's value if its text is. Reading §4.4 as a rule about quoting rather than
  about *untyped* tokens rejects documents the spec requires accepted.
  `FieldValueConformanceTest.aQuotedNumericIsAValueOfAnIntegerFieldBecauseFormIsNotMeaning` pins it.
- **There is no `null`, and the order has three steps.** Absence has one spelling, `_`, and it is lexical (`TokenType.VOID`),
  so it is never a `TokenValue` and no order here could reach it. The unquoted token `null` is the string `null`, as
  `frobnicate` is — §7.7 rule 3 holds with no word to except. `BaseValue` carries a `VoidValue` member all the same,
  which `BaseTypeResolver` never returns: binding an identified value to a host type is one switch
  (`AtomBinder.bind`), and a schemaless bind reaching `_` needs a way into it.
- **§9.1's numeric-literal length limit** is counted at the token, in the stream, and only for a token the number
  grammar reads, so a long word is still a string and a long number is never one. Every atom read past it is also held
  to `ltr8-number`'s ceiling (`DataNumbers.GRAMMAR`), which no policy raises: a quoted or JSON-string number does not
  pass the stream's count.

## Built-in atom vocabulary

A `RuntimeAtom` is a built-in atom (§5.2), over text: it reads and writes its natural type, and `bindReaderTo`/
`bindWriterTo` bind it to a caller's class once, where the reader or writer is built.

**Each name denotes the type its library declares under it** — the kernel's (meta.tn), numeric.tn's, temporal.tn's,
net.tn's (`uri`, `email` and the network types `ipv4`, `ipv6`, `cidr4`, `cidr6`, `mac`, `hostname`, `host`), uuid.tn's
(`uuid`) or http.tn's (`media_type`, `media_range`) — so a document keeps its meaning when it moves under a schema
importing that library ([TSON-DATA] §5.6). `HostnameTypeConstructor` reads a domain name in either label form to an
`io.ltr8.internet.HostName`, `HostTypeConstructor` a host name or an address to an `io.ltr8.internet.Host`, and
`MediaTypeTypeConstructor` a media type with its parameters to an `io.ltr8.http.MediaType` ([TSON-DATA] §5.5). All
three are string-class, and each states its `String` read, the text as written once the atom judged it: reading a
string returns the text given, never a canonical spelling, so a `List<String>` of names compares by spelling, and a
component that compares by name declares the value's class. A token outside the grammar is a parse failure; one
outside a facet (`refuse_idn`, `refuse_parameters`, `types`, `suffixes`) is a constraint violation, the value being
one. A text a `refuse_` facet excludes is that facet's refusal whatever else is wrong with it: the libraries judge
the option where it stands in the grammar, before what follows, so the message says only what the facet says.

**`boolean` is in that table** ([TSON-DATA] §5.5): the tokens `true` and `false`, case-sensitive, over the kernel's
`!enum [true false]`. A typed position does not consult the form, so `!boolean "true"` and `!boolean true` are one
value — §4.2's special status for the two tokens is a base-resolution rule a typed position never reaches.
`EnumTypeConstructor`'s `BooleanAtom` is the one statement of what `boolean` reads, built for the enum of exactly those
two members, and both encodings' atom factories ask it rather than keeping a second. A token that is neither member is the
enum miss it is — `ATOM_CONSTRAINT_VIOLATION`, matching every other enum. It has no `writes()` entry, on `text`'s own terms:
base resolution recovers a boolean from an unquoted `true`, so a writer annotating every one would restate the token.

**An enum's members are text and its `type` says what they are labels of**, which changes nothing here: matching is
an identity check of the token's text against the members, and the host value is the member that matched. `type`
governs what may be *declared* — each member a value of it, none two of one value — so it is a schema-load question the
linker asks (`EnumLabels`). The one fact a reader needs from it is the name type's `normalization`: the token and each
member are compared in that form, so under a case-folding name type `Content-Type` is the member written
`content-type`. The type may be an imported entry, which only linking resolves, so the linker records each
enum's form (`EnumLabels.labelForm`, `TsonSchema.enumForms`) and every site that builds an enum's atom passes it
to `CompiledAtoms.atom(body, form)` — both encodings' atom readers, map keys, pins and selectors, and the
linker's own default and pin checks. `unicode.text_type.members` is an ordinary facet on the shared atom, which
`TextTypeConstructor` checks last, as the numeric tiers do: a member set names the whole value space, so the other facets
hold vacuously where it is present.

**A text family's value is its text in the type's `normalization` form** (`Normalization`, `ltr8-unicode-identifier`'s, which
the schema model binds the kernel's enum to directly, by name, so the forms it holds beyond the kernel's, `NFD` and
`NFKD`, are unreachable from a schema; [TSON-SCHEMA] §5.5). `unicode.text_type` carries the facet and every
family composing it inherits it — `NONE` by default, `NFC` on `unicode.identifier_type`, fixed to `NONE` on
`unicode.regex_type` (folding a pattern changes what it matches) and on `net.uri_type`, `net.iri_type` and `net.email_type`
(a URI's path and query and a mailbox's local part compare with case). Each atom puts the text into the form first and
judges the result: the lengths, `pattern`, the members (normalised the same way, `TextType.normalizedMembers`), an
identifier's profile, a URI's or an address's grammar. The three lengths are one helper, `TextRefusal.checkLengths`
(`schema.atom`), which `TextTypeConstructor`, `UriTypeConstructor` and `EmailTypeConstructor` call, and they count code
points, as `unicode.text_type` says. Every comparison downstream — map keys, set elements, pins, look-alike scopes, hygiene —
runs on the atom's value rather than the token. A refusal
names the token as written and then the value it was judged as —
`'PUT' (read as 'put' under NFKC_CASEFOLD) is not a member of this type` — through `TextRefusal.subject`: the written
spelling is what a reader or a repair loop has to find, and the value is what the facet compared.

- **`ASCII_CASEFOLD` against `NFKC_CASEFOLD`** (`ltr8-unicode-identifier`'s `Unicode.nfkcCasefold`): the first
  lowercases A..Z and touches nothing else — no NFC either — so a profile of ASCII letters under it refuses the
  full-width and Kelvin-sign spellings `NFKC_CASEFOLD` would fold into the profile. It is the form of the
  case-insensitive ASCII naming systems (field names, schemes, DNS names), and `net.scheme_name` uses it;
  `NFKC_CASEFOLD` is for names compared without case across Unicode.
- **No comparison goes below NFC** ([TSON-SCHEMA] §5.5), whatever the form: two values are one when, each in its
  form, they are NFC-equal, so `NONE` and `NFC` share one equality and differ in the value. `ValueIdentity` compares
  map keys, set elements, FIXED values and pins in NFC of the value, and the `members` checks in `TextTypeConstructor` and
  `EnumTypeConstructor` compare NFC of the form, so under `NONE` or `ASCII_CASEFOLD` a composed and a decomposed `É` are one
  key and one member while each value keeps its spelling.

**`unicode.text_type` has no facet for the text's format, deliberately.** A facet narrows a value space (§5.7), and a format
such as CommonMark narrows nothing — every string is valid CommonMark — so it would fail §6's test for an annotation
rather than a facet; that is why `doc`'s CommonMark is its type's documented contract and not a facet. A format that
does narrow, such as a media type that must parse, is a type of its own.

- **Each constructor splits into two classes:** a constraint-*values* record in the package of its namespace
  (`unicode.TextType`, `numeric.schema.IntegerType`, …, the kernel's `*_type` shape) and a same-named `*TypeConstructor`
  whose atom does the `read`/`write`/validate work, both in the module of the library that declares the family. The
  kernel's constructors are in `tson-schema`'s `schema.atom.constructor`; a library's records are public in
  `io.ltr8.tson.<name>.schema` and its constructors beside the library, in `io.ltr8.tson.<name>`.
- **The regex atom reads a `String`, and `TextType.pattern`/`UriType.pattern` are `Optional<String>`, not `Pattern`**:
  `regex` IS-A piece of text (§5.8), and a plain equatable `String` binds generically with no `DataBridge`. The text is
  validated by `IRegex.parse` (`unicode.regex_type`'s `spec` is fixed to RFC 9485; `java.util.regex`'s grammar is a superset)
  and matched by `IRegex.matches`, linear-time and ReDoS-safe.
- **`void` and `meta.identifier` each have a constructor**, and are read by it: `meta.void_type` by `VoidReader` (the
  void sentinel `_` alone), and `unicode.identifier_type` by `IdentifierTypeConstructor` — the text put into its
  `normalization` form, matched against the type's own `IdentifierProfile` (a profile failure is a parse failure), then
  `unicode.text_type`'s facets through `TextTypeConstructor`. So a naming convention is a `pattern`, a closed vocabulary of
  names is `members`, and an identifier is string-class (§5.4). The kernel's `void` is `!meta.void_type {}`, so the linker's
  refusal of a `void` variant and the inhabitance check ask the body (`AliasChain.resolvesToVoid`), not the name.
- **`meta.count` is a family of its own, never a refinement of `integer`**: `CountTypeConstructor` reads `0` or a digit 1 to
  9 then digits to a `long`, 0 to 2^63-1, and reads nothing through the integer family, so a processor holding the
  kernel alone reads every count facet without arbitrary-precision arithmetic. One value has one spelling: a sign, a
  leading zero, a radix, a separator, a fraction or an exponent is outside the grammar (`ATOM_FORM_INVALID`, a
  resolver error), and a well-formed count past 2^63-1 is out of range (`ATOM_CONSTRAINT_VIOLATION`). It registers no
  host-class read, a `long` component being `int64`'s. Lost: a count taking an integer's spellings, which keeps every
  facet spelling `numeric.count` admitted but makes the kernel's count an integer reading.
- **`unicode.identifier_type` is a UAX #31 profile**: `start`/`continue` bases (`XID`, `ID`, `ASCII`, `NONE`), `start_add`,
  `continue_add`, `medial` and `exclude` code-point sets, with `unicode.text_type`'s `normalization` defaulting to `NFC`.
  `IdentifierType.profile()` builds the `IdentifierProfile` on each call, and `IdentifierTypeConstructor` holds the one it
  built, so a read builds nothing. A profile that admits nothing or admits ambiguously is never built, so
  `profile()` throws for that body: `coherenceCheck` asks the builder instead and reports it as the author's error,
  and nothing else asks a body the resolver has not passed. The kernel declares one instance,
  `meta.identifier => !unicode.identifier_type { continue_add: "-" }` (`IdentifierType.IDENTIFIER`), the constant the
  name grammar reads with; `KernelBootstrapResolverTest` holds the two equal, so they cannot drift. `net.scheme_name` is
  net.tn's, an instance like any library's. Every schema whose closure holds the kernel reaches its `meta.identifier`,
  and so cannot declare one of its own; a differently named identifier family is a `unicode.identifier_type` instance. How
  the profile facets behave under refinement and what `coherenceCheck` holds them to is
  `design/atom-refinement-and-coherence.md`'s.
- **`IdentifierGrammar` is the series' name grammar, beside the atom it is the profile of.** `PROFILE` is built from
  `IdentifierType.IDENTIFIER` and held statically by both encodings' readers, the schema parser, the resolver and the
  linker, since the kernel's own names are read before the kernel exists. `validate` is [TSON-DATA] §7.7 and
  `hygiene` §8.2's restricted-character rule, both over `PROFILE`, and both **report** a violation rather than
  throwing one, so one check serves a caller that owes a parse error and one that owes a diagnostic: the identical
  violation is a `ParseException` from the lexer and a refusal from the linker. It is not a parser — it refuses text
  not in NFC, where the identifier atom reads a value and puts it into NFC first. It lives in `tson-schema`
  rather than `tson-base` because its one definition, `IdentifierType.IDENTIFIER`, is `tson-schema`'s.
- **The network family reuses one grammar per address form, never a second copy, and judges no facet of its
  own.** Both are `ltr8-internet`'s `InternetAddress`, which `Iri`'s grammar reads its IP literals through too: its IPv6
  half reads RFC 4291 §2.2's embedded IPv4 tail by the same strict `dec-octet` rule, and a CIDR network's address
  half is read by those two — so the JDK leniency `InternetAddress`'s Javadoc documents is shut out in one place.
  §5.5's two network rules (prefix length inside the family range; host bits zero, since a network that accepted
  and masked would be lossy), `min_prefix`/`max_prefix`, and **`within`/`excluding` across all four** are
  `ltr8-internet`'s parser options (`InternetAddressParser`, `CidrNetworkParser`), each family asking its own question
  of the same arithmetic: an address must fall inside some permitted network and outside every excluded one; a
  network must be a subnet of a permitted one and must not overlap an excluded one, since a block partly inside an
  exclusion is partly excluded. `within` is absent or a non-empty list: absent admits the whole space, and an empty
  one is refused at schema load, so the bodies hold it as an `Optional` and never read an empty list as either. The
  four constructors build the library's format once from their facet record and word its refusals (`NetworkRefusal`); a
  refusal's class is §5.5's, so the library's `PREFIX_ABOVE_WIDTH`, filed with the text's syntax, is a validation
  error here only where the text before the slash is an address of the family, and a parse error otherwise.
- **`uri`/`uri_reference` (`net.uri_type`, RFC 3986) and `iri`/`iri_reference` (`net.iri_type`, RFC 3987) share one
  recognizer, `ltr8-internet`'s `Iri`**, under its URI or IRI grammar, and read to the `Iri` itself: the text as written,
  split into its components. `java.net.URI` (RFC 2396) is a binding target, never the judge — the atom holds a
  value as the `URI` `Iri.toJavaUri` converts it to, or refuses it as a binding failure (`IllegalArgumentException`,
  which `AtomRefusal` files as `TYPE_MISMATCH`), and writes one as `Iri.fromJavaUri` reads it under the family's
  grammar, a `WriteException` where the grammar refuses it: percent-encoding is never the way out, because
  `URI.equals` holds a character and its escaped octets apart, and what is written must read back to an equal
  value. Every one is an IRI-reference, so the host-class index answers `URI` and `Iri` with `iri_reference`, the widest —
  one class over several families answers here, where the CIDR pair's does not, because one family's value space
  contains the others'. net.tn's `writes()` names the narrowest atom per value, so a
  written value reads back. `net.iri_type`'s facets are `net.uri_type`'s, compared through `IriType.uriFacets`. A
  directive argument is no `iri_reference`: the parser takes any single-line token, and `SchemaReference` reads it
  where the reference is read, so the header names no `net` type. An extern's `schema` is the kernel's
  `meta.schema_reference`, read by the same `SchemaReference`, so no kernel declaration names `net` either and the
  IRI family is net.tn's alone. `schemes` is a member set of `net.scheme_name`
  values, so a scheme is held folded and two casings of one are a duplicate. `schemes`, `refuse_relative` and
  `refuse_fragment` are options of `ltr8-internet`'s `IriFormat` under the same names, which compares a
  scheme without ASCII case (RFC 3986 §3.1) and judges them before the `text_type` facets the family keeps here,
  lengths then pattern; so a value breaking a facet of each reports the reference's. `UriTypeConstructor` words a
  character beyond US-ASCII from the library's `NON_ASCII` reason, which the URI grammar says before any other, so the
  refusal names `!iri` wherever in the text the character stands.
- **A CIDR value is a network, not its text, and a family each** — `cidr4` reads to `io.ltr8.internet.CidrInet4Network`
  and `cidr6` to `CidrInet6Network` (the prefix octets and the prefix length), so `2001:0db8:0000:…/32` binds equal to
  `2001:db8::/32`, and writing goes through RFC 5952's canonical form, as an `ipv6`'s does. **A type each because
  a host type is how a component names a family**: the host-class index inverts the vocabulary by class, so a class two
  families produce answers nothing — the reason `Inet4Address` and `Inet6Address` are separate too. They share the
  sealed `CidrNetwork` supertype and, through `CidrBits`, one implementation of the prefix arithmetic; a component
  naming the supertype binds as a union, which is what it is. `email` keeps `String`: nothing about its text
  decomposes into a value a schema compares. `mac` and `eui64` keep `String` too, and compare by their octets through
  the atom's key: the octets' class, `byte[]`, is `bytes`', so offering it would hand a write to `bytes`. Both
  networks are Java records registered as **atoms** (`TsonLibrary.scalars()`), or `ltr8-bind`'s record
  auto-detection would expect `{ prefix: … prefixLength: … }` on the wire where one token stands.
- **The exact tiers' sparse `members` set is a facet, and its identity is [TSON-DATA] §4.3's.** `integer` and `number`
  carry a member set (§5.6) for a value set that is neither a contiguous range nor an arithmetic progression;
  `IntegerTypeConstructor`/`DecimalTypeConstructor` apply it beside the bounds and `multiple_of`. Membership is the value
  denoted: `0x50` is the member written `80`, having reduced to one `BigInteger`, and `2.5` is the member written `2.50`,
  which needs `compareTo` — `BigDecimal`'s own equality carries scale and is not §4.3's. `numeric.decimal_type.members` is a
  set of `number`, so every element arrives as the `BigDecimal` `number`'s reader produced, kept as written; `DecimalType`'s
  constructor forms the set under `compareTo`, which is where "`1` and `1.0` are one member and a duplicate" is enforced
  and what lets the read, the tightening (`AtomNarrowing.checkSubset`) and the coherence check
  (`AtomCoherence.checkMembers`) share one identity. `numeric.float_type` carries no member set, on the
  rationale it carries no `multiple_of`: a step cannot hold on a binary grid.
- **No facet counts written digits, because scale is not part of the value.** numeric.tn and temporal.tn say it for both
  families that carry a digit-count facet — `numeric.decimal_type`'s "`1`, `1.0` and `1.00` are one value", and
  `temporal.time_type`'s "`12:00:00.500` is admitted under `fraction_digits: 1`". So on the temporal families
  `fraction_digits: N` tests that the value is a whole number of 10⁻ᴺ seconds (`ltr8-datetime`'s parsers, over the
  nanosecond field, for `time`, `datetime` and `duration`), and
  on `decimal_type` `total_digits`/`fraction_digits` measure `stripTrailingZeros()` (`DecimalTypeConstructor`). The value
  handed back is exactly as written — only the measurement strips, the same split `members` makes.
- **`duration` is a signed exact decimal number of seconds, bounded at both ends by a signed 64-bit count of
  nanoseconds** ([TSON-DATA] §5.4, [TSON-SCHEMA] §5.5) — the spec's range, not `java.time.Duration`'s, which is three
  orders of magnitude wider. `ltr8-datetime`'s `Durations` enforces it on read and `DurationType.coherenceCheck` on
  every bound and `fraction_digits`, so a `DurationType` built in Java cannot carry one outside it either; that is what makes
  `DurationType.isMultiple`'s `toNanos` total.
