# ltr8-internet — network text formats (`io.ltr8.internet`)

Native recognizers for the text forms of network identifiers, each to its RFC: `Iri` (RFC 3986 URIs, RFC 3987 IRIs),
`InternetAddress` (IPv4, IPv6), the `CidrNetwork` pair (CIDR prefixes), `MacAddress` (EUI-48, EUI-64), `HostName` (IDNA2008
host names), `Idna` (IDNA2008's mechanisms over a label: RFC 5892's derived property, RFC 5893's Bidi rule, RFC 3492's
Punycode), `Host` (a host name or an address), `HostPort` (RFC 3986 §3.2.2's host with §3.2.3's port), `UriTemplate`
(RFC 6570) and `Mailbox` (RFC 5321's mailbox, which `MailboxParser`'s options widen to RFC 5322's `dot-atom`
`addr-spec` and RFC 6531). Depends only on `ltr8-unicode-identifier`, for NFC, the Unicode
properties the IDNA derivation reads and the runtime Unicode version, and knows nothing of TSON, so it carries no
`Tson` prefix and is usable on its own, as `io.ltr8.bind` is. A type here
parses to a value or refuses the text. What narrows a format is an option of its configurable parser
(`InternetAddressParser`, `CidrNetworkParser`, `HostNameParser`, `HostPortParser`, `IriReferenceParser`,
`MailboxParser`, `UriTemplateParser`), never
rebuilt by an engine; diagnostics and schema vocabulary are `tson-atom`'s, which maps its facets onto those options.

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
  which is not the contract. The non-throwing forms (`tryParse…`, `is…`, `isValid`, `violation`) never catch: every
  judgement answers a refusal as a packed `long` of reason and index, and only the throwing form builds an exception
  from it. A host's and a reference's sentence is built by reading the text again (`HostSyntaxException.detail`,
  `IriSyntaxException.detail`), since a refusal function is handed the reason and index alone; the judgement builds
  its words only when asked for them (`HostJudgement.WORDS`, `IriGrammar.WORDS`), and a read that is not asked
  allocates nothing for a refusal. `Iri.tryToJavaUri` is the one that catches, since `java.net.URI` answers only by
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
- Text is a `CharSequence` or a range of a `byte[]` read as UTF-8 (`Octets`). Every format reads it by `charAt`
  within `[from, to)` and never calls `toString()`, `subSequence()`, `indexOf` or `substring` on it short of building
  a value or a refusal, and a refusal's index is into the caller's sequence, in octets for octets; the unranged form
  is the ranged one over `[0, length)`. The one exception is a host-name label beyond ASCII or an A-label, decoded to
  a `String` for IDNA2008. `CharSequenceInputTest` holds it with a sequence that throws on a copy or an out-of-range
  read.
- A hot read is sized for the JIT, which inlines a hot callee only under 325 bytes of bytecode: `MailboxParser.scan`
  keeps the host-name domain apart, and `Octets.string` the octets' decoding, and a `String` is searched by its own
  `indexOf` (`HostName.indexOf`, `plainLdh`). Time a change to one with each row in its own JVM against `main`'s
  classes, a `parse` as well as an `isValid`: the gap between them is the build.
- A parse given the library's own value function (`HostName.value()`, `Mailbox.value()`, `Iri.NEW`) recognises it
  by identity and builds the value it has judged. `HostName.value()` and `Mailbox.value()` called directly judge their
  range again, since a caller can hand them anything, so an equal lambda in their place judges twice; `Iri.of` trusts
  its boundaries, as the record's constructor does.
- A mailbox's language is the owner's ruling, never a fix: by default RFC 5321's, its domain `HostName`'s to judge
  and nothing else's, so a mailbox and a host name never disagree on a domain. `allowDotAtomDomain` is the pattern the
  default replaced, `LegacyMailboxPattern`, which `MailboxEquivalenceTest` holds it to; `allowInternationalized`
  widens `atext` and lets the domain hold U-labels. The judging order and the reasons match the `ltr8-internet` hub's
  mailbox cases. Its scanner answers the `@`'s index or a refusal with the sign bit set, and a parse copies the range
  once, into the value (`MailboxCharSequenceTest`).
- `HostPort` judges its host through `HostGrammar.judge`, a packed copy of `HostGrammar.read`'s routing (an IPv6
  host's numbers it leaves to `AddressGrammar.admitIpv6`, with the port's `:` passed in place of a prefix length),
  so that no function capturing the port is made per call. Change how `Host` routes a text and change both:
  `HostPortTest.hostGrammarsPackedJudgementIsHostsReading` holds them to one verdict, and `HostPortSyntaxException`'s
  cause is built by `HostSyntaxException.of`, which throws where they disagree.
- `UriTemplate` refuses a literal `'`, as RFC 6570 §2.1's ABNF does, though two cases of the uritemplate-test
  corpus expect it read; an exploded pair with an empty value follows §3.2.1, not Appendix A's hint. Neither is a
  bug to fix toward the corpus or the hint: the README's table is the ruling.
