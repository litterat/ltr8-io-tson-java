# Conformance

← back to the [README](README.md)

A handful of implementation choices are worth calling out on their own — not *what's* implemented (see
[STATUS.md](STATUS.md)), but *how* it behaves at the edges, where a well-known JDK parser and the
RFC/ISO standard the spec cites don't quite agree.

**Stricter than the underlying JDK default, matching the cited RFC exactly.** Several built-in atoms
delegate to a JDK type for the bulk of parsing, but only after an explicit shape check of their own —
because the relevant JDK parser, checked empirically in each case rather than assumed, is consistently
*more lenient* than the RFC/ISO grammar the spec cites:

- `!uuid` requires RFC 9562's canonical 8-4-4-4-12 grouping; `UUID.fromString` alone accepts unpadded
  groups (`"1-2-3-4-5"` succeeds, silently reinterpreting where the groups fall).
- `!base64`/`!base64url` require padding; `Base64.getDecoder()` alone accepts it missing. `ltr8-bytes` refuses a
  length that is not a whole number of quanta before the decoder sees the text, which is where that leniency lies.
- `!date`/`!datetime`/`!time` reject ISO 8601's "extended year" form (a leading sign, more than 4 digits);
  `LocalDate`/`OffsetDateTime`/`OffsetTime.parse()` alone accept it, even though RFC 3339's `full-date`
  grammar requires exactly 4 digits and no sign. These three delegate nothing: `ltr8-datetime` scans the text and
  builds the `java.time` value from fields it has already judged.
- `!duration`/`!period` require uppercase designators and no leading `+`; `Duration.parse`/`Period.parse` alone
  accept both. These two delegate nothing either: `ltr8-datetime` scans the text.

See the relevant class's Javadoc for the specific check in each case.

**`!ipv4` doesn't delegate text parsing to the JDK at all, for a security reason, not just a
spec-fidelity one.** `InetAddress.ofLiteral` — the modern, no-DNS, literal-only entry point, confirmed
empirically before deciding this — is still far more lenient than RFC 3986's `IPv4address`/`dec-octet`
grammar: it accepts a leading zero (`"0177.0.0.1"`), the legacy BSD short/class-based form (`"1.2.3"`
→ `1.2.0.3`), and even a bare 32-bit integer literal (`"3232235521"` → `192.168.0.1`). That's not merely
looser than the cited RFC, it's the same leniency class behind real-world SSRF-filter-bypass techniques
(a validator and the actual network stack disagreeing about what address a string denotes). `ltr8-internet`'s
`InternetAddress` reads the token against the RFC 3986 grammar itself and constructs the address from the
octets it read via `InetAddress.getByAddress(byte[])` — a pure bytes-to-object call, never handing the
original text to any JDK parser.

**`!ipv6` parses RFC 4291 §2.2's text representation itself too, for the same reason, plus a second,
unrelated JDK quirk.** Handing the token text to a JDK parser would reintroduce `!ipv4`'s exact
leniency gap through RFC 4291's IPv4-mapped alternative form (`x:x:x:x:x:x:d.d.d.d`, e.g.
`"::ffff:192.0.2.1"`), which embeds a dotted-quad tail. So `InternetAddress` parses the full grammar itself
— the 8-group preferred form, at most one `::` compression, and a dotted-quad tail checked against
the same strict `dec-octet` grammar `!ipv4` uses — and builds the address from raw bytes. Separately:
`InetAddress.getByAddress(byte[16])` itself was confirmed empirically to silently return an
`Inet4Address`, not an `Inet6Address`, for any 16-byte value in the IPv4-mapped range — the same
value ending up as a different, mutually non-`equals` Java type depending on which narrow sub-range
it falls in. `InternetAddress` uses `Inet6Address.getByAddress(String, byte[], int)` with `scope_id = -1`
instead (confirmed to behave like "no scope" and match the generic method's result for every
non-mapped address tried) to guarantee `!ipv6` always returns `Inet6Address`, regardless of the
address's value. A value is written in RFC 5952's text (`2001:db8::1`).

**`!cidr4`/`!cidr6` read to a network value.** The host value is `CidrInet4Network`/`CidrInet6Network` (`ltr8-internet`),
the prefix octets and the prefix length, or the authored text for a text-typed target; a round trip is exact in value,
not in spelling. The address half reuses `!ipv4`/`!ipv6`'s grammar whole, so both inherit the strictness
above; the prefix half must be a canonical decimal, rejecting `/08` for the same reason a `dec-octet` rejects `010`.
§5.5's own split between the two failure categories is followed exactly: a token that isn't CIDR-shaped is a parse
error, while a prefix outside the family range and an address with nonzero host bits are validation errors.
`min_prefix`/`max_prefix`, `within` and `excluding` are applied. The network lists are typed `[cidr4]`/`[cidr6]`, so a
malformed entry is refused at schema load by that reader, and a pair that admits no value, or a declared prefix bound
outside the family range, is refused at schema load as incoherent.

**A leap second is refused.** RFC 3339's grammar admits `time-second` `60`, but `!time` is the time of day on
`[00:00:00, 24:00:00)` and `!datetime` an instant on the UTC timeline, and second 60 is neither: `23:59:60Z` is a
parse error, as hour 25 is ([TSON-DATA] §5.4).

**An offset beyond ±18:00 is read at UTC.** RFC 3339's `time-numoffset` runs to ±23:59, and every such offset is
accepted, but `java.time.ZoneOffset` holds ±18:00 at most: where it cannot hold the offset as written, the value is
the same instant at `Z`, so `21:30:00+20:00` is read, and written back, as `01:30:00Z`: an equal value in another
spelling ([SPEC-FEEDBACK.md](SPEC-FEEDBACK.md) #8). Within ±18:00 the offset is kept as written, except that `-00:00`
is `Z`, `ZoneOffset` having one zero.

**A date, a time or a datetime is written as RFC 3339 text that reads back to the same value**: the seconds always,
a fraction in the fewest digits that state it (`12:00:00.500` is written `12:00:00.5`) and none for a whole second,
`T` upper case and an offset of zero as `Z`. A host value the form cannot spell is a `WriteException`, never text
that reads as another value: a year outside 0000 to 9999, which an offset beyond ±18:00 can reach
(`0000-01-01T00:00:00+20:00` is read as `-0001-12-31T04:00:00Z`), and a `ZoneOffset` with seconds.

**URIs and IRIs are recognised natively.** `!uri`/`!uri_reference` (§5.5) are RFC 3986's grammar and
`!iri`/`!iri_reference` RFC 3987's, both through `ltr8-internet`'s `io.ltr8.internet.Iri`, not `java.net.URI`, which
implements RFC 2396: `https://`, `https://?q=1` (an empty host), `a:` (an empty path) and `http://[v7.abc]/`
(IPvFuture) are URIs, and `http://a:b/` (a port that is not digits) is not. A URI is US-ASCII; an IRI admits
`ucschar` wherever `unreserved` stands and `iprivate` in the query. RFC 3987 §4's bidirectional-text rules, a
SHOULD, are not checked. The value is the text as written, so a percent-encoded spelling is another value; a
component declared `java.net.URI` binds every value RFC 2396 can hold and refuses the rest as a binding failure,
holding the handful of `ucschar` characters it reads as spaces (U+00A0, U+2000–U+200A, U+3000) percent-encoded. A
`java.net.URI` is written as its text where the atom's grammar admits it, which reads back to an equal `URI`, and is
otherwise a `WriteException`: under `!uri` one holding a character beyond US-ASCII, since `URI.equals` holds a
character and its percent-encoding apart, and under every URI atom a zone identifier (`http://[fe80::1%eth0]/`), a
port that is not digits and a bracket in the query, which RFC 2396 admits and RFC 3986 does not.

**`!host_port` and `!uri_template` are net.tn's, and in neither §5.5 table.** `!host_port` is RFC 3986's
`host [":" port]` through `ltr8-internet`'s `HostPort`: an IPv6 host only in brackets (`::1:80` is a parse error), a
port of 0 to 65535 with leading zeros admitted, and an empty port no port, so `example.com:` and `example.com` are one
value, as are `bücher.example:080` and `XN--BCHER-KVA.example:80`. `min_port` and `max_port` judge a port that is
there; a value with none meets them, and `refuse_no_port` is what requires one. `!uri_template` is RFC 6570's grammar
through `UriTemplate`, and a template is its text: `/~{a}` and `/%7e{a}` are two values, and nothing expands one.
`max_level` refuses a template of a higher level as a validation error, never a parse error.

**A MAC address is its octets, and `!eui64` is net.tn's, in neither §5.5 table.** `!mac` reads six octets and `!eui64`
eight, through `ltr8-internet`'s `EuiFormat` of that width: hex pairs of either case, `:` or `-` throughout. Two
spellings of one address are one value, so `AA-BB-CC-DD-EE-FF` and `aa:bb:cc:dd:ee:ff` are duplicates under
`unique_items` and one key of a map; a `String` still holds the text as written. An EUI-48 address is never an EUI-64
one, its RFC 9542 mapping included, and `width` picks the instance: `!mac ^ { width: EUI_64 }` is refused.

**`!media_range` is http.tn's, in neither §5.5 table.** It is one element of RFC 9110 §12.5.1's `Accept`, through
`ltr8-http`'s `AcceptFormat.readMediaRange`: `*/*`, `type/*` or `type/subtype`, with parameters as `!media_type` reads
them and a weight. A `q` parameter in any case is the weight, a `qvalue` unquoted, and 1 where absent, so
`text/html;q=0.5` and `TEXT/HTML; Q=0.500` are one value and duplicates under `unique_items`, and `text/html` and
`text/html;q=1` are one value too. A comma is refused: `[media_range]` is the list. A plain media type is a range;
`!media_type` refuses a wildcard (`*/*`, `type/*`), and to it `q` is a parameter like any other. One range under two
weights is two values, so `unique_items` admits `text/html;q=0.5` beside `text/html;q=0.4`. The type has no facet, and
a range is at most 1,024 code points, the format's default bound.

**`!json_pointer` is jsonpointer.tn's, in neither §5.5 table.** It reads RFC 6901 through `ltr8-jsonpointer`'s
`JsonPointerFormat`, and its value is the reference tokens. `form` picks the text: `TEXT`, the pointer's own (§3), in
which a pointer has one text, or `FRAGMENT`, its URI fragment without the `#` (§6), percent-decoded to UTF-8, in which
`/%61` and `/a` are one value, and so are `/~0`, `/%7E0` and `/%7e%30`, duplicates under `unique_items`. The two forms
are two languages (`/a b` is a text and no fragment, `%2Fa` a fragment and no text), so `form` is no refinement:
`!json_pointer ^ { form: FRAGMENT }` is refused, `!jsonpointer.json_pointer_type { form: FRAGMENT }` declared.
`min_length` and `max_length` count the code points of the text as written; unset, a text is at most 1,024 code points
in the text form and 8,192 in the fragment form, a §9.1 refusal and no verdict. A fragment's write spells the fewest
percent-encodings, so a pointer read under a `min_length` may be written shorter than it and is then refused.

**The vocabulary is the published one.** §5.6 lists the full `int8`..`int256`/`uint8`..`uint256` ladder plus
the four bound-only refinements, and §5.5 carries `!email` beside its "Network Types" siblings, so what is
seeded here matches both the tables and numeric.tn, binary.tn, net.tn, uuid.tn and http.tn — the two read paths agree by
construction rather than by this implementation choosing the libraries over a shorter table.

**`!email` implements a subset of RFC 5322, not the whole grammar.** `email_type`'s `spec` is
fixed to RFC 5322, but the `email` atom accepts only the `dot-atom "@" dot-atom` core; quoted local
parts (`"a b"@example.com`), domain literals (`user@[192.0.2.1]`) and embedded comments are rejected though
the RFC admits them. Accepting them would admit spaces, brackets and parentheses into a scalar consumers
treat as a token — and §5.5 scopes the pin to exactly that core, so this is the contract rather than a
narrowing of it. Pinned by `EmailTypeConstructorTest`.

**The `regex` atom is a real RFC 9485 (I-Regexp) validator, not `java.util.regex`.** The `ltr8-iregex` library
parses I-Regexp to its own AST and matches with a Thompson-NFA/Pike-VM — linear-time, so ReDoS-safe — which
means this implementation defines I-Regexp behaviour rather than inheriting the JVM's Perl-derived superset.
The `text` and `uri` atoms match their `pattern` constraint through the same engine. [TSON-SCHEMA] §9 makes
the pin a strict gate and requires an implementation to document any divergence it cannot avoid; that
statement is `io.ltr8.iregex`'s own `package-info`. The short version: the grammar admits exactly RFC
9485 §3's, matching is whole-string, and the one divergence is not a departure from the RFC but a limit of
its silence — it pins no Unicode version, so `\p{...}` answers against the running JDK's, and two
conforming implementations can disagree about a code point assigned between two Unicode releases.

**A pattern the library declines is a limit, not a malformed pattern.** `ltr8-iregex` builds no automaton past 200,000
instructions, nests no more than 1,000 groups, takes no count past 2^31 - 1 and reads no pattern past 1,024 code
points. Each pattern may be an I-Regexp another processor reads, so it is §9.1's `LIMIT_EXCEEDED`, as a `regex` value
and as a `pattern` facet when a schema loads, and never `SCHEMA_ERROR`; `a{2,1}` is no I-Regexp and stays one
(`SPEC-FEEDBACK.md` #21). Pinned by `RegexPatternLimitTest`.

**A name longer than the identifier library reads is a limit, not a malformed name.** At an `identifier_type` value,
`ltr8-unicode-identifier` reads no text past 8,192 code points and none with more than 30 marks in a row as written,
before any form, and no value past 2,048 code points in its form. Each is §9.1's `LIMIT_EXCEEDED`, never
`ATOM_FORM_INVALID` (`SPEC-FEEDBACK.md` #17, #22). Pinned by `IdentifierLimitTest`.

**`!duration` accepts the `PnW` week form, standing alone.** RFC 3339 Appendix A's production is an
alternation — `duration = "P" (dur-date / dur-time / dur-week)` — so `P3W` is a duration, `P1W2D` and
`P1WT1H` are not, and a week is exactly 7 days, making `P2W`, `P14D` and `PT336H` one value. §5.4 states all
three rules and gives `!duration` and `!period` a row each. A canonical write emits the `PTnHnMnS` form, so
`PnW` and `PnD` are reading conveniences the way `0x50` is for an integer — the value is a count of seconds
and carries no memory of how it was spelled.

**A `!duration` has a component after every `T`.** RFC 3339 Appendix A's `dur-time` is `"T" (dur-hour / dur-minute /
dur-second)`, so `P1DT` is a parse error, as `PT` is. `PT1H30S`, hours and seconds with no minutes, is read
([SPEC-FEEDBACK.md](SPEC-FEEDBACK.md) #10).

**A `!period` is -2147483648 to 2147483647 months, and one outside is a validation error**, as a `!duration` past its
magnitude is ([TSON-DATA] §5.4): `P2147483648M` and `P178956971Y` are `ATOM_CONSTRAINT_VIOLATION`, with the range as
the diagnostic's `expected`. The range is a signed 32-bit number of months, so `-P2147483648M` is read. A schema
stating such a period, as a bound or a default, is a schema error. §5.4 states the duration's range and not yet the
period's ([SPEC-FEEDBACK.md](SPEC-FEEDBACK.md) #11).

**An exact decimal's exponent is held to decimal128's, -6,176 to 6,144, as a limit.** The exponent is the power of
ten of the leading digit, so `1e6144` and `1e-6176` are read, and `1e6145`, `1e-6177` and `1e9007199254740993`, each
well within the literal-length limit, are `LIMIT_EXCEEDED` at the number's position, the range as the `expected`:
schemaless, bound to a class, at `!number` and `!complex`, in TSON text and in JSON. A `float32` or `float64` position
reads it as its rounding. The JSON tree, which holds a number's text and not its value, reads it, and
`JsonNumber.toBigDecimal` throws for one whose scale `BigDecimal` cannot hold. §4.3 states no verdict for a value a
processor cannot hold ([SPEC-FEEDBACK.md](SPEC-FEEDBACK.md) #16).

**`toTson`'s round trip is intentionally lossy in a few specific, documented ways.** It's a debugging
tool, not a guaranteed-lossless serializer: a `!typeName` type-ref is only re-emitted where a value
wouldn't read back correctly without one (the built-in vocabulary's JDK-backed host types); anything
default value resolution (§4) already recovers on its own — the whole integer family, plain
`number`/`float32`/`float64` — is written bare, so a field bound from `!uint8 42` writes back as plain
`42`, indistinguishable from one that was never `!uint8`-typed at all — the width lived in the wire
annotation, and a bound `int` no longer carries it. (The read direction isn't symmetric here: a schemaless
read *does* hold a wire annotation to account, checking `!uint8 300` against `uint8`'s own range. What the
writer lacks is the annotation, not the vocabulary.) `byte[]` values
always write back as `!base64`, regardless of which of `base64`/`base64url`/`base32`/`hex` they were
originally decoded from — that information doesn't survive decoding, so `!base64` is an arbitrary but
reasonable default. Tuples write as plain arrays, with nothing marking them as tuples at all. Wire-format annotations do
round trip on both paths: `TsonTreeWriter` re-emits a node's own, and `TsonObjectWriter` re-emits those a
bound class captured by declaring an `Annotations` component.

**An extern's schema is loaded as an import is, and judged before it is fetched where it can be.** ([TSON-SCHEMA]
§5.13.) An extern whose `schema` is no schema reference — a relative reference, another scheme, a fragment, a
query that is no pin — is refused, as an `!!import` of one is, naming the extern and the rule. A schema that
reaches itself is a cycle named by its path, each extern edge marked with its entry
(`a.tn -[extern 'x']-> b.tn -> a.tn`), and that holds for a schema handed over as text as for one loaded by
identity: the document is in flight under its own `!!id`, so a reference to that identity is never fetched. A closure
reaching the kernel of another revision through an extern is refused before that kernel is fetched, naming both
kernels. A foreign schema that is not available keeps its own classification, `SCHEMA_NOT_FOUND` with the extern
named, and does not become a schema error.

**The tag in front of a foreign value is judged by identity.** ([TSON-SCHEMA] §7.9, [TSON-JSON] §8.6.) A tag at a
position an extern types may be any name of the enclosing scope that reaches the extern's target, an entry IS-A it,
or a variant of it where it is a choice; a tag naming the position's own extern is read as no tag. In JSON the
`$type` that selects a variant at a choice or a declared position is that boundary tag, and a position whose
extern's target is a map is map-typed, so a leading `$type` there is a key. An annotation named through an extern in
a schema document binds where the bind context binds the foreign schema's classes and is read as a tree where it
does not.

Ambiguities, inconsistencies, and errors in the spec text itself — as opposed to this implementation's own
behavior at the edges — are tracked separately in [SPEC-FEEDBACK.md](SPEC-FEEDBACK.md).
