# ltr8-internet — network text formats (`io.ltr8.internet`)

Native recognizers for the text forms of network identifiers, each to its RFC: `Iri` (RFC 3986 URIs, RFC 3987 IRIs),
`InternetAddress` (IPv4, IPv6), the `CidrNetwork` pair (CIDR prefixes), `MacAddress` (EUI-48, EUI-64), `HostName` (IDNA2008
host names), `Idna` (IDNA2008's mechanisms over a label: RFC 5892's derived property, RFC 5893's Bidi rule, RFC 3492's
Punycode), `Host` (a host name or an address) and `Mailbox` (RFC 5322's `addr-spec` as `dot-atom-text`). Depends only on
`ltr8-unicode-identifier`, for NFC, the Unicode properties the IDNA derivation reads and the runtime Unicode version,
and knows nothing of TSON, so it carries no `Tson` prefix and is usable on its own, as `io.ltr8.bind` is. A type here
parses to a value or refuses the text. What narrows a format is an option of its configurable parser
(`InternetAddressParser`, `CidrNetworkParser`, `HostNameParser`, `IriReferenceParser`), never rebuilt by an engine;
diagnostics and schema vocabulary are `tson-atom`'s, which maps its facets onto those options.

- `Iri` rewrites nothing: no resolution, normalisation, case folding or percent-decoding; callers compare as written.
  A value type is equal by its value instead -- `HostName` by name in either label form and `Host.Address` by octets.
- IDNA2008 maps nothing: `HostName` refuses what is not already a valid label and names the fix. UTS #46's mapping
  (and `java.net.IDN`, which is IDNA2003) are never used.
- `Idna` reads `ltr8-unicode-identifier` through its public API alone, and no public signature here names one of its types,
  which keeps the dependency `implementation`. `IdnaDerivationTest` holds the derivation to IANA's Unicode 12.0
  table. Its checks keep `ltr8-unicode-identifier`'s rules: a label that passes allocates nothing for a refusal it does not
  make, data never throws and answers with the refusing value, and `null` or an index out of bounds throws at entry
  (`IdnaInvalidInputTest`).
- Never delegate to `java.net.URI` (RFC 2396, no non-ASCII host) or `InetAddress`'s literal parsing (leading
  zeros, short forms, bare integers). A JDK type holds a value, never judges text: `Iri.toJavaUri` converts a
  value already read, one method for both grammars, and `URI`'s refusal is a `JavaUriConversionException`, never
  a syntax one. `JavaUriConversionTest` holds it to `LegacyJavaUri`, the conversion per grammar it replaced.
  `Iri.fromJavaUri` is the reverse: the `URI`'s `toString()` read under a grammar, refused as an
  `IriConversionException`, never percent-encoded, since `URI.equals` holds a character and its escaped octets apart
  and the round trip back through `toJavaUri` is to an equal `URI` (`IriFromJavaUriTest`).
- Every format refuses one way, a `…SyntaxException` with a `reason()` code and an `index()` that every port of the
  library agrees on, and a value outside a parser's options is a `…ConstraintException`, another type. A host's and
  a reference's exception also carry `detail()`, the sentence naming the label and the fix, which engines show and
  which is not the contract. The non-throwing forms (`tryParse…`, `is…`, `isValid`, `violation`) never catch: the
  judgement answers a refusal as a value -- `AddressGrammar`'s and `MacAddress`'s scanners a packed `long`,
  `HostName.judge` and `Host`'s a `HostRefusal`, `IriGrammar` null with the refusal kept -- and only the throwing form
  builds an exception from it. `Iri.tryToJavaUri` is the one that catches, since `java.net.URI` answers only by
  throwing; it builds no exception of its own. `AddressScannerEquivalenceTest` holds the scanners to a
  regex-and-split oracle of the same RFC productions; `HostEquivalenceTest` and `IriEquivalenceTest` hold the host
  and reference judgements to `LegacyHostName` and `LegacyIriGrammar`, a throwing implementation of each kept as the
  oracle, message for message.
- An address, a network and an EUI are read twice over: an admit-only reader (`AddressGrammar.admitIpv4`,
  `admitIpv6`, `MacAddress.read`) that takes a `CharSequence` or a `byte[]` and yields numbers, and the scanner, the
  one judge of a refusal's reason and index, run only on what the reader did not admit. Change the language of
  either and `AdmitOracleTest` fails: the two must admit exactly the same texts, and the scanner accepting what the
  reader refused is an `IllegalStateException`. Options are judged on the numbers (`Networks`), never on a built value.
- One grammar per form: `Iri`'s IP literals read through `InternetAddress`.
- Text is a `CharSequence`. The octet formats (addresses, networks, EUIs) read it by `charAt` within
  `[from, to)` and never call `toString()`, `subSequence()`, `indexOf` or `substring` on it short of building a
  refusal, and a refusal's index is into the caller's sequence; the unranged form is the ranged one over
  `[0, length)`. `CharSequenceInputTest` holds both with a sequence that throws on a copy or an out-of-range read.
  `HostName`, `Host` and `Iri` take one `toString()` at entry and work on that `String`.
- `Mailbox` reads exactly the language of the pattern it replaced, `LegacyMailboxPattern`, which
  `MailboxEquivalenceTest` holds it to; widening or narrowing it is a ruling on a difference the README lists, never
  a fix. Its scanner answers the `@`'s index or a refusal with the sign bit set, reads by `charAt` within the range
  as the octet formats do, and a parse copies the range once, into the value (`MailboxCharSequenceTest`).
