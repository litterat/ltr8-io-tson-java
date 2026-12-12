# ltr8-internet

ltr8-internet reads the text forms of network identifiers, each to its RFC and none delegated to the JDK: URI and IRI
references, IPv4 and IPv6 addresses, CIDR networks, EUI-48 and EUI-64 addresses, host names, hosts and mailboxes. A
parse returns a value or refuses the text; it never rewrites the text into something it would accept.

## Requirements

- Java 21: the jar is compiled with `--release 21`.
- JPMS module `io.ltr8.internet`, exporting `io.ltr8.internet`.
- One dependency, `io.ltr8:ltr8-unicode-identifier`, for NFC, the runtime's Unicode version and the Unicode
  properties IDNA2008 reads that `java.lang.Character` lacks.

## What it reads

| Format | Read by | Standard |
|---|---|---|
| URI-reference, IRI-reference | `Iri`, `IriReferenceParser` | RFC 3986 Appendix A, RFC 3987 §2.2 |
| IPv4 address | `InternetAddress`, `InternetAddressParser` | RFC 3986's `IPv4address` |
| IPv6 address | `InternetAddress`, `InternetAddressParser` | RFC 4291 §2.2, written back in RFC 5952's form |
| CIDR network | `CidrInet4Network`, `CidrInet6Network`, `CidrNetworkParser` | RFC 4632, RFC 4291 §2.3 |
| EUI-48, EUI-64 address | `MacAddress` | RFC 9542 §1.1's hexadecimal notation, hyphen-separated; `:` also read |
| Host name | `HostName`, `HostNameParser` | RFC 1123 §2.1, IDNA2008 (RFC 5890 to 5893), Punycode (RFC 3492) |
| Host | `Host` | RFC 3987's `ihost` with a DNS name: a host name, an IPv4 or an IPv6 address |
| Mailbox | `Mailbox`, `MailboxParser` | RFC 5321 §4.1.2's `Mailbox` with a `Dot-string` local part; options for RFC 5322 §3.4.1's `addr-spec` and RFC 6531 (below) |

What each refuses, and the JDK's answer it does not use:

- **Addresses.** `java.net.InetAddress`'s literal parsing accepts `0177.0.0.1`, the short form `1.2.3` and a bare
  32-bit integer. Here a `dec-octet` has no leading zero and an address is exactly its RFC form; the JDK's types hold
  the value and judge no text. An EUI-48 or EUI-64 address uses one separator throughout, `-` or `:`, and neither
  width is read as the other. An IPv6 address carries no zone identifier: RFC 4007 §11's `fe80::1%eth0` is refused,
  as an address and as a host, and so is the zone in a reference's IP literal (`http://[fe80::1%25eth0]/`), which
  RFC 6874 added to RFC 3986's syntax and RFC 9844 withdrew.
- **References.** `java.net.URI` implements RFC 2396: it refuses references RFC 3986 admits and cannot hold a host
  beyond US-ASCII. Nothing is resolved, normalised, case-folded or percent-decoded: a component is the substring the
  text holds, and two references are equal when their texts are. RFC 3987 §4's bidirectional rules are not checked.
- **Host names.** IDNA2008 maps nothing, so UTS #46 is not applied: a label must already be in its one valid form,
  and text that is not is refused with what to write instead. Refused with their fix: uppercase beyond ASCII, a
  trailing dot, percent-encoding, and a last label beginning with a digit.

A refusal is a `…SyntaxException` with a `reason()` and an `index()`; a value a configured parser's options refuse is
a `…ConstraintException` naming the option. Both extend `IllegalArgumentException`.

## Mailboxes

`Mailbox` reads RFC 5321 §4.1.2's `Mailbox` with a `Dot-string` local part: the local part RFC 5322 §3.2.3's
`dot-atom-text`, one or more atoms of `atext` separated by single dots, of at most 64 octets (RFC 5321 §4.5.3.1.1),
and the domain a host name as `HostName` reads one, its labels in ASCII:

```
mailbox       = dot-atom-text "@" host-name
dot-atom-text = 1*atext *("." 1*atext)
atext         = ALPHA / DIGIT / "!" / "#" / "$" / "%" / "&" / "'" / "*" / "+" / "-" / "/" / "=" / "?" /
                "^" / "_" / "`" / "{" / "|" / "}" / "~"
```

A host name is at most 253 octets, which keeps a domain within RFC 5321 §4.5.3.1.2's 255, so that limit never
refuses one. A `MailboxParser` widens the language by two options, each off by default and the two coherent together:

- `allowDotAtomDomain(true)`: the domain is any `dot-atom-text`, as RFC 5322 §3.4.1's `addr-spec` writes it, and
  neither side has a length limit.
- `allowInternationalized(true)`: RFC 6531's mailbox. `atext` is also any character beyond US-ASCII (RFC 6532's
  `UTF8-non-ascii`; a surrogate standing alone, or octets that are not well-formed UTF-8, is none), and a host-name
  domain's labels may be U-labels as well as A-labels. The local part's 64 octets count its UTF-8.

Under every option a quoted local part, an address literal, a comment or folding white space and RFC 5322 §4.4's
obsolete forms are refused: they are outside this library's scope.

A mailbox is its text as written: `localPart()` and `domain()` are the text either side of the `@`, nothing is
folded, and two mailboxes are equal when their texts are. A refusal's `reason()` is judged in this order: the local
part from the left up to the first `@` (`EMPTY_LOCAL_PART`, `EMPTY_ATOM`, `CHARACTER`); then `MISSING_AT`,
`LOCAL_PART_TOO_LONG` and `EMPTY_DOMAIN`; then a second `@` (`SECOND_AT`); then, without `allowInternationalized`, a
character beyond US-ASCII in the domain (`CHARACTER`); then the domain as a host name, `DOMAIN` at the index where
`HostName` refuses it, or `DOMAIN_TOO_LONG`. `LOCAL_PART_TOO_LONG` and `DOMAIN_TOO_LONG` name no index, and answer -1.
Under `allowDotAtomDomain` the whole text is read from the left, the domain as the local part is.

What it reads differs from each standard that defines a mailbox, as follows. A row holds under every option unless
it names one.

**RFC 5321 §4.1.2's `Mailbox`**, `Local-part "@" ( Domain / address-literal )`:

| Text | Here | RFC 5321 |
|---|---|---|
| `a@[192.0.2.1]`, `a@[IPv6:2001:db8::1]` | refused | read: an `address-literal` (§4.1.3) |
| `"a b"@example.com` | refused | read: `Local-part = Dot-string / Quoted-string` |
| a mailbox of 255 to 318 octets | read | §4.5.3.1.3: the maximum total length of a path, `"<" Mailbox ">"`, is 256 octets |
| `a@localhost` | read | read by `Domain`; §2.3.5 admits a top-level domain used by itself and refuses an unqualified name in a transaction, which the text does not tell apart |
| `ada@Example.COM` and `ada@example.com` | two mailboxes | §2.4: a mailbox's domain is not case-sensitive, and only its local part is |
| `a@-example.com`, `a@example-.com`, `a@_dmarc.example.com`, `a@ex!ample.com`, `a@#.com`; a local part of 65 octets; a domain of 256 octets | read under `allowDotAtomDomain` | refused: `sub-domain = Let-dig [Ldh-str]`, §4.1.2's note that the underscore is not permitted, and §4.5.3.1's lengths |

**RFC 5322 §3.4.1's `addr-spec`**, `local-part "@" domain`:

| Text | Here | RFC 5322 |
|---|---|---|
| `"a b"@example.com`, `"a\"b"@example.com` | refused | read: `local-part = dot-atom / quoted-string / obs-local-part` |
| `a@[192.0.2.1]` | refused | read: `domain = dot-atom / domain-literal / obs-domain` |
| `a(note)@example.com`, `a@example.com (note)`, `a@example.com ` | refused | read: `dot-atom = [CFWS] dot-atom-text [CFWS]` (§3.2.3), a comment or folding white space either side of each side |
| `a. b@example.com`, `"a".b@example.com`, `a@example .com` | refused | read: §4.4's `obs-local-part = word *("." word)` and `obs-domain = atom *("." atom)`, forms §4 says a conformant receiver must accept |
| `a@-example.com`, `a@#.com`, `a@192.0.2.1`, a domain with a label of 64 octets, a local part of 65 octets | refused, read under `allowDotAtomDomain` | read: a `dot-atom` domain and no length limit; §3.4.1 interprets the domain as a domain name of RFC 1034, RFC 1035 and RFC 1123, which none of these domains is |

**RFC 6531 §3.3's internationalised `Mailbox`**, which extends RFC 5321's:

| Text | Here | RFC 6531 |
|---|---|---|
| `jörg@example.com`, `用户@example.com` | refused, read under `allowInternationalized` | read: `atext =/ UTF8-non-ascii` |
| `a@bücher.example` | refused, read under `allowInternationalized` | read: `sub-domain =/ U-label` |
| a local part not in NFC | read under `allowInternationalized`, as written | RFC 6532 §3.1: a string should be normalised to NFC |

## Use

Each format reads three ways: a throwing `parse`, a `tryParse` answering an `Optional`, and a test answering a
`boolean`. Each also reads a range `[from, to)` of a larger `CharSequence`, in place (`Host` and `Iri`'s statics
through the caller's functions), and a range of a `byte[]` through the caller's functions (below). Octets are read as
UTF-8, and for octet input every index, in a refusal or handed to a function, counts octets; for a `CharSequence` it
counts UTF-16 units.

```java
Inet4Address address = InternetAddress.parseIpv4("192.0.2.1");          // InternetAddressSyntaxException if not
Optional<Inet6Address> maybe = InternetAddress.tryParseIpv6("2001:db8::1");
boolean isOne = InternetAddress.isIpv4(buffer, from, to);                 // a range of a larger CharSequence

HostName name = HostName.parse("bücher.example");
name.ascii();                                                             // "xn--bcher-kva.example"
Iri reference = Iri.parse("https://example.com/a?q=1", Iri.Grammar.URI);
URI legacy = reference.toJavaUri();                                       // for an API that takes a java.net.URI
Iri back = Iri.fromJavaUri(legacy, Iri.Grammar.URI);                      // and from one: toJavaUri() is equal again
byte[] eui64 = MacAddress.parseEui64("02-00-5E-10-00-00-00-01");          // eight octets

int end = InternetAddress.writeIpv6(high, low, out, at);                  // RFC 5952's text, as octets at `at`
InternetAddress.writeIpv4(address, builder);                              // appended, no String made
end = CidrInet4Network.writeText(address, 24, out, end);                  // "192.0.2.0/24"
end = MacAddress.writeEui48(0x00005E005301L, out, end);                   // "00-00-5E-00-53-01"
```

An address, a network and an EUI are written from their numbers, as the caller's functions receive them (below), so
a caller holding them builds no value and no `String` to write one: an IPv6 address in RFC 5952's form, as `text`
writes it, and an EUI in RFC 9542 §1.1's notation, uppercase and hyphen-separated. Each writer into a `byte[]` returns
the index after what it wrote, and refuses an array too short from the offset with an `IndexOutOfBoundsException`
before writing anything. An IPv4 address and network are also appended to a `StringBuilder`, which grows; an IPv6
address or network and an EUI are not, since appending a `String` made whole (`text`, or the JDK's
`HexFormat.ofDelimiter("-").withUpperCase().formatHex`) is as fast as a builder taking them a character at a time
(below).

`toJavaUri()` gives a `java.net.URI` for an API that takes one, percent-encoding the few space-like characters an
IRI may hold and `URI` refuses, and throws a `JavaUriConversionException` for a reference `URI` cannot hold
(`https://`, `a:`); `tryToJavaUri()` answers an `Optional` instead. `Iri.fromJavaUri(uri, grammar)` is the reverse:
the reference whose text is the `URI`'s `toString()`, so that `toJavaUri()` gives back an equal `URI`. It throws an
`IriConversionException` where the grammar does not admit that text, `tryFromJavaUri` answering an `Optional`: a
zone identifier (`http://[fe80::1%eth0]/`), a port that is not digits and a bracket in the query, which RFC 2396
admits and RFC 3986 does not, and under the URI grammar a character beyond US-ASCII. That character is not
percent-encoded, as `URI.toASCIIString()` would: `URI.equals` holds a character and its escaped octets apart, so the
encoded text reads back to another `URI`. A non-ASCII registered name is refused on the same terms; its
percent-encoding (`b%C3%BCcher.example`) is a different `URI`, and its A-label a different name.

A configured parser narrows a format by its options, and refuses what they exclude with a constraint exception:

```java
InternetAddressParser<Inet4Address, CidrInet4Network> internal = InternetAddress.ipv4Parser()
        .within(List.of(CidrInet4Network.parse("10.0.0.0/8")))
        .excluding(List.of(CidrInet4Network.parse("10.255.0.0/16")))
        .build();
internal.parse("10.1.2.3");                    // an Inet4Address
internal.tryParse("192.0.2.1");                // Optional.empty()

IriReferenceParser https = Iri.uriParser().schemes(List.of("https")).allowRelative(false).build();
CidrNetworkParser<CidrInet6Network> routes = CidrInet6Network.parser().minPrefix(32).maxPrefix(64).build();
HostNameParser ascii = HostName.parser().allowIdn(false).build();
```

`InternetAddressParser.IPV4` and `IPV6`, `CidrNetworkParser.IPV4` and `IPV6`, `HostNameParser.ANY`,
`IriReferenceParser.URI_REFERENCE` and `IRI_REFERENCE` and `MailboxParser.SMTP` are the parsers with no option set.
A list is the set it holds: an unset `within` or `schemes` admits every value, and an empty one admits none, so
`build()` refuses it; an empty `excluding` excludes nothing. A parser is immutable and safe to share between threads.

## The caller's functions

The library scans and judges; the caller can decide what is built. An address parser's `parse(text, value, refusal)`
takes an `Inet4AddressValue<T>`, which makes the result from the address's 32 bits as an `int`, or an
`Inet6AddressValue<T>`, from its two 64-bit halves, and the family's refusal, which answers text that is not an
address (with the reason and the index `InternetAddressSyntaxException` would carry) or an address the options refuse
(with the constraint and the address's numbers). A network's functions receive the address's numbers and the prefix
length, and an EUI's the address as a `long`, its refusal also the width, 48 or 64. Each receives the text and the
range given, so a function that captures nothing serves every call. A refusal returns the result or throws; what it
returns is not judged again. The options are judged on the numbers before the value function is called, so a refused
address or network is never built. `parse(text)` is this form with the value's factory
(`InternetAddress::inet4Address`, `CidrInet6Network::of`) and the family's `throwing()`; `tryParse`, `isValid` and
`violation` take no function and state what the options admit. A function of the other family is refused with an
`IllegalArgumentException`, by a reader when it is bound.

```java
// The caller's own exception: one exception per refusal, not two.
Inet4AddressRefusal<Integer> mine = new Inet4AddressRefusal<>() {
    public Integer syntax(CharSequence text, int from, int to, InternetAddressSyntaxException.Reason reason,
            int index) {
        throw new BadRequest("not an IPv4 address at " + index);
    }
    public Integer constraint(CharSequence text, int from, int to,
            InternetAddressConstraintException.Constraint constraint, int address) {
        throw new BadRequest("not an internal address");
    }
};
int bits = internal.parse(text, address -> address, mine);

// Bound once, and read from octets in place: an immutable reader, safe to share where its functions are.
InternetAddressReader<Integer> reader = internal.reader(address -> address, mine);
int read = reader.read(utf8, from, to);
MacAddressReader<Long> eui = MacAddress.eui48Reader(address -> address, MacAddressRefusal.throwing());
```

A host name, a host, a reference and a mailbox take the same forms, and their value functions receive where the
value lies in the text, not a built object:

- `HostNameValue<T>`: the name's range and `idn`, whether a label is internationalized; `HostName.value()` builds the
  library's `HostName`.
- `HostValue<T>`: a host name's as above, or an address's numbers; `HostValue.of(name, ipv4, ipv6)` makes one of the
  three functions.
- `IriValue<T>`: the reference's range and the boundaries of its components: the scheme's end, the userinfo's end,
  the host's range (an IP literal without its brackets) and its kind, the port's `:`, the path's start, the query's
  `?` and the fragment's `#`, each -1 where absent. `Iri::of` builds the library's `Iri`.
- `MailboxValue<T>`: the mailbox's range and the index of its `@`; `Mailbox.value()` builds the library's `Mailbox`.

Their refusals receive the reason and the index the exception would carry, and a constraint refusal the option and,
for a reference, where its scheme ends. `HostSyntaxException.detail(...)` and `IriSyntaxException.detail(...)` word a
refusal as the exception's `detail()` does, reading the text again. A mailbox parser's options only widen what it
reads, so a `MailboxRefusal` has no constraint. A host name, a reference and a mailbox are their text, so none has a
writer: `append(name.text())` or `append(iri.text())` is the text already made.

```java
// Read a reference from a UTF-8 buffer without building one: its scheme, compared in place.
IriReader<Boolean> secure = IriReferenceParser.URI_REFERENCE.reader(
        (text, from, to, schemeEnd, userinfoEnd, hostFrom, hostTo, kind, portAt, pathFrom, queryAt, fragmentAt)
                -> schemeEnd - from == 5 && text.charAt(from + 4) == 's',
        (text, from, to, reason, index) -> false);
boolean https = secure.read(utf8, from, to);
```

Each `throwing()` throws the format's syntax and constraint exceptions exactly as `parse` does. `constraint` throws
the same unless it is overridden, so where the parser has no option set, and refuses no value, the refusal is a lambda
of `syntax` alone. Over octets the refusal is handed them as a `CharSequence` whose every character is the octet of
its value, made only for a refusal and only for the caller's own function.

No form here admits an IPv6 address's zone (`fe80::1%eth0`), so the functions carry none.

## Speed

An address, a network and an EUI are read in one pass that admits only well-formed text and yields its numbers: IPv4
digit by digit, IPv6 group by group through a table of ASCII's hexadecimal digits, an EUI by the separator at each
third position and the same table. Anything that pass does not admit goes to the scanner, one character at a time,
which alone names a refusal's reason and index. `parseIpv6`, which builds the JDK's `Inet6Address` from octets, is
the one form that runs the scanner first, writing the octets as it goes. The JDK's own readers are not used, since
their verdicts are not the RFCs': `Inet4Address.ofLiteral` takes `0177.0.0.1` (as 177.0.0.1), `1.2.3` and
`3221225985`; `Inet6Address.ofLiteral` takes `[::1]`, `::00001`, `::0177.0.0.1` and `fe80::1%1`, and answers
`::ffff:192.0.2.1` with an `Inet4Address`; `HexFormat` reads one separator it is told and no other.

Nanoseconds a call, median of 7 timed runs in each of two JVMs, cycling through 1,024 distinct texts, JDK 25.0.2,
Apple M3 Max, JIT warmed, with the JDK's own call beside each where it has one:

| | IPv4 | IPv6 | The JDK's |
|---|---|---|---|
| `InternetAddress.parseIpv4` / `parseIpv6` | 16 | 58 | `ofLiteral`: 15 / 69 |
| `tryParseIpv4` / `tryParseIpv6` | 16 | 61 | |
| `isIpv4` / `isIpv6` | 17 | 46 | |
| a reader's `.read`, a `String` / UTF-8 octets | 18 / 25 | 45 / 40 | |
| `writeIpv4` / `writeIpv6` into a `byte[]` | 10 | 30 | |
| `writeIpv4` into a `StringBuilder` | 16 | | `append(text(address))`: 23 |
| `text` | 18 | 52 | `getHostAddress`: 11 / 78 |
| `CidrInet4Network.parse` / `CidrInet6Network.parse` | 21 | 39 | |
| `isWellFormed` | 21 | 40 | |
| a network reader's `.read`, a `String` / UTF-8 octets | 23 / 18 | 43 / 37 | |
| `writeText` into a `byte[]` | 10 | 31 | |
| `CidrInet4Network.writeText` into a `StringBuilder` | 20 | | `append(network.text())`: 30 / 43 |

| | EUI-48 | EUI-64 | The JDK's |
|---|---|---|---|
| `MacAddress.parseEui48` / `parseEui64` | 11 | 14 | `HexFormat.ofDelimiter` the text's separator, `parseHex`: 23 |
| `isEui48` / `isEui64` | 11 | 15 | |
| a reader's `.read`, a `String` / UTF-8 octets | 12 / 10 | 14 | |
| `writeEui48` into a `byte[]` | 7.8 | | `HexFormat.formatHex` into a `StringBuilder`: 10 |

`getHostAddress` writes an IPv6 address's eight groups uncompressed, not RFC 5952's form. An IPv6 address or network
and an EUI have no `StringBuilder` writer: appending the `String` written whole is as fast as a builder taking the
text a character at a time.

A host name of letters, digits and hyphens is admitted in one pass, and a parse builds its value from that pass; any
other name is judged label by label, which alone names a refusal, and an internationalized label through IDNA2008's
checks and Punycode. A reference is read in one pass that records its components' boundaries, each character tested
once against its component's set, and a mailbox's domain is judged as a host name. Texts are
`www1.example1.com`, `bücher1.example`, `https://user@example1.com:8443/a/b1?q=1#frag`,
`https://例え1.jp/パス1?q=値#節` and `ada.lovelace1@example1.com`, each with its number running to 1,023:

| | Name / URI / mailbox | IDN / IRI | The JDK's |
|---|---|---|---|
| `HostName.parse` | 37 | 522 | `IDN.toASCII`: 200 / 683 |
| `HostName.isValid` | 30 | 465 | |
| `Host.parse` / `Host.isValid` | 25 / 31 | | |
| a name reader's `.read`, a `String` / UTF-8 octets | 26 / 54 | — / 529 | |
| `Iri.parse` | 112 | 86 | `new URI`: 246 / 176 |
| `Iri.isValid` | 56 | 43 | |
| a reference reader's `.read`, a `String` / UTF-8 octets | 58 / 70 | 44 / 80 | |
| `Mailbox.parse` / `Mailbox.isValid` | 36 / 37 | | |
| an `allowDotAtomDomain` parser's `.parse` / `.isValid` | 22 / 21 | | |
| a mailbox reader's `.read`, a `String` / UTF-8 octets | 39 / 45 | | |

The JDK's verdicts are not the RFCs'. `IDN.toASCII` is IDNA2003 and maps: it reads `_dmarc.example.com`,
`-a.example`, `ab--cd.example`, `a!b.example`, `a b.example`, `xn--abc.example` and `example.com.` as written, and
reads `BÜCHER.example` as `xn--bcher-kva.example`, `ｅxample.com` (a fullwidth `e`) as `example.com` and `straße.de`
as `strasse.de`; every one of these but `straße.de` is refused here. `new URI` is RFC 2396: it reads non-ASCII text
as a URI, `http://a@b@c/` and the zone in `http://[fe80::1%25eth0]/`, and refuses `http:`, `//` and
`http://[v1.x]/`, which RFC 3986 reads.

## What a parse allocates

Bytes allocated per call, for the input named. **Beyond the value** is what a successful call allocates and drops:
its bytes less the bytes of building the same value directly, by its constructor or factory over fresh copies of the
same strings. A `tryParse`'s `Optional` (16 bytes) is counted beyond the value. For a form that returns a `boolean`,
the figure is everything it allocates. A thrown refusal is the exception, its message and its stack trace, most of
it the stack trace, which grows with the caller's stack: these were measured with the parse called from a frame 93 deep.

Measured on JDK 25.0.2 (Oracle HotSpot, 64-bit, arm64), with compressed oops and class pointers and without compact
object headers, **in the interpreter** (`-Xint`). The interpreter allocates exactly what the bytecode does, the same
on every run; compiled code only allocates less, because C2 removes some objects at some call sites and not at
others. So each figure is the most a call allocates. Another JDK's object layout moves the figures; compact object
headers make every object smaller.

`AddressParseAllocationTest` holds the addresses, networks and EUIs, and `NameParseAllocationTest` the host
names, hosts and references, each asserting zero where the figure is zero and otherwise a ceiling a quarter above
it. `./gradlew :ltr8-internet:parseAllocation` runs both, and `test` runs it. `MailboxParseAllocationTest` holds the
mailbox on the same terms.

**Every format reads the text by index, in place**, and copies it only into a value or a refusal: a whole `String`
is the value's own text, and a range or another `CharSequence` is copied once into the value (56 bytes for
`www.example.com`). A host-name label beyond ASCII or an A-label is the exception, decoded to a `String` for
IDNA2008. Read from a `byte[]`, a function is handed the octets as a `CharSequence`, 16 bytes a call.

### Addresses

IPv4 `192.0.2.1`, refused `192.0.2.256`; IPv6 `2001:db8::1`, refused `2001:db8::g`. Figures are IPv4 / IPv6.

| Entry point | Returns | Beyond the value, on success | Refusal, throwing | Refusal, not throwing |
|---|---|---|---|---|
| `InternetAddress.parseIpv4` / `parseIpv6` | `Inet4Address` (56) / `Inet6Address` (120) | 24 / 32: the octet array the JDK's factory takes | 3,184 / 3,184 | |
| `InternetAddress.tryParseIpv4` / `tryParseIpv6` | `Optional` of the address | 40 / 48 | | 0 |
| `InternetAddress.isIpv4` / `isIpv6` | `boolean` | 0 | | 0 |
| `InternetAddressParser.IPV4` / `IPV6` `.parse` | the address | 24 / 32: the octet array | 3,184 / 3,184 | |
| `InternetAddressParser.IPV4` / `IPV6` `.tryParse` | `Optional` of the address | 40 / 48 | | 0 |
| `InternetAddressParser.IPV4` / `IPV6` `.isValid` | `boolean` | 0 | | 0 |
| a parser with `within` and `excluding` set, `.parse` | the address | 24 / 32: the octet array | 3,112 / 3,208, `198.51.100.1` / `2001:db9::1` outside `within` | |
| the same parser, `.tryParse` | `Optional` of the address | 40 / 48 | | 0 |
| the same parser, `.isValid` | `boolean` | 0 | | 0 |
| the same parser, `.parse(text, value, refusal)` with functions that build nothing | what they return | 0 | | 0, refused as text or by an option |
| the same, of a `byte[]`, or its bound reader's `.read` | what they return | 0 | | 16 for text refused: the octets' view the refusal is handed |
| `InternetAddress.writeIpv4` / `writeIpv6`, into a `byte[]`; `writeIpv4` into a `StringBuilder` with room | the end / nothing | 0 | | |

### CIDR networks

IPv4 `192.0.2.0/24`, refused `192.0.2.0/33`; IPv6 `2001:db8::/32`, refused `2001:db8::/129`. Figures are IPv4 / IPv6.

| Entry point | Returns | Beyond the value, on success | Refusal, throwing | Refusal, not throwing |
|---|---|---|---|---|
| `CidrInet4Network.parse` / `CidrInet6Network.parse` | `CidrInet4Network` (48) / `CidrInet6Network` (56) | 24 / 32: the prefix octets, which the record's constructor copies | 3,088 / 3,096 | |
| `CidrInet4Network.tryParse` / `CidrInet6Network.tryParse` | `Optional` of the network | 40 / 48 | | 0 |
| `CidrInet4Network.isWellFormed` / `CidrInet6Network.isWellFormed` | `boolean` | 0 | | 0 |
| `CidrNetworkParser.IPV4` / `IPV6` `.parse` | the network | 24 / 32: the prefix octets | 3,088 / 3,096 | |
| `CidrNetworkParser.IPV4` / `IPV6` `.tryParse` | `Optional` of the network | 40 / 48 | | 0 |
| `CidrNetworkParser.IPV4` / `IPV6` `.isValid` | `boolean` | 0 | | 0 |
| a parser with `minPrefix`, `maxPrefix`, `within` and `excluding` set, `.parse` of `10.2.0.0/16` / `2001:db8:1::/48` | the network | 24 / 32: the prefix octets | 3,072 / 3,112, `10.1.2.0/24` / `2001:db8:ffff::/56` excluded | |
| the same parser, `.tryParse` | `Optional` of the network | 40 / 48 | | 0 |
| the same parser, `.isValid` | `boolean` | 0 | | 0 |
| the same parser, `.parse(text, value, refusal)` with functions that build nothing | what they return | 0 | | 0, refused as text or by an option |
| its bound reader's `.read` of a `byte[]` | what they return | 0 | | |
| `CidrInet4Network.writeText` / `CidrInet6Network.writeText`, into a `byte[]`; IPv4's into a `StringBuilder` with room | the end / nothing | 0 | | |

### EUI-48 and EUI-64

EUI-48 `00:00:5e:00:53:01`, refused `00:00:5e:00:53:0g`; EUI-64 `02:00:5e:10:00:00:00:01`, refused
`02:00:5e:10:00:00:00:0g`. Figures are EUI-48 / EUI-64.

| Entry point | Returns | Beyond the value, on success | Refusal, throwing | Refusal, not throwing |
|---|---|---|---|---|
| `MacAddress.parseEui48` / `parseEui64` | `byte[]` (24 / 24) | 0 | 3,088 / 3,112 | |
| `MacAddress.tryParseEui48` / `tryParseEui64` | `Optional<byte[]>` | 16: the `Optional` | | 0 |
| `MacAddress.isEui48` / `isEui64` | `boolean` | 0 | | 0 |
| `MacAddress.parseEui48(text, value, refusal)` / `parseEui64` with functions that build nothing, of text or a `byte[]`, or a bound reader's `.read` | what they return | 0 | | 0 |
| `MacAddress.writeEui48` / `writeEui64`, into a `byte[]` | the end | 0 | | |

### Mailbox

`ada.lovelace@example.com`, refused `ada..lovelace@example.com`. A mailbox's value is its text: a `String` taken
whole is the value's own, and a range or another `CharSequence` is copied once into it (64 bytes here), which is
counted in the value.

| Entry point | Returns | Beyond the value, on success | Refusal, throwing | Refusal, not throwing |
|---|---|---|---|---|
| `Mailbox.parse`, `MailboxParser.SMTP.parse`, an `allowDotAtomDomain` parser's | `Mailbox` (24; 88 with the copy) | 0 | 3,120 | |
| `Mailbox.tryParse` | `Optional<Mailbox>` | 16: the `Optional` | | 0 |
| `Mailbox.isValid` | `boolean` | 0 | | 0 |
| a reader's `.read` with functions that build nothing, of text / of a `byte[]` | what they return | 0 / 16: the octets' view | | 0 |

### Host names and hosts

`www.example.com`, refused `www..example.com` (an empty label). A name of letters, digits and hyphens is judged in
place, and its value holds the text's `String`: the caller's own where the text is one, which is safe to share since
a `String` cannot change. A name with a label beyond ASCII or an A-label is judged label by label, through a `String`
per label, and its value holds names the parse builds.

| Entry point | Returns | Beyond the value, on success | Refusal, throwing | Refusal, not throwing |
|---|---|---|---|---|
| `HostName.parse` | `HostName` (24; 80 with the copy) | 0 | 2,984 | |
| `HostName.parse` of `bücher.example` | `HostName` (144) | 1,984: the IDNA2008 checks of the label and its Punycode encoding, a `String` per label | | |
| `HostName.tryParse` | `Optional<HostName>` | 16: the `Optional` | | 0 |
| `HostName.isValid` | `boolean` | 0 | | 0 |
| `HostNameParser.ANY` `.parse`, `.tryParse`, `.isValid` | as `HostName`'s | 0, 16, 0 | 2,984 | 0 |
| its reader's `.read` with functions that build nothing, of text / of a `byte[]` | what they return | 0 / 16: the octets' view | | 0 |
| `allowIdn(false)` parser, `.parse` | `HostName` (24) | 0 | 7,384, `bücher.example`: judged whole, then refused | |
| the same parser, `.tryParse`, `.isValid` | as `HostName`'s | 16, 0 | | 1,600: judged whole, then refused |
| `Host.parse` | `HostName` (24) | 0 | 2,984 | |
| `Host.parse` of `192.0.2.1` / `[2001:db8::1]` | `Host.Address` (72 / 136) | 24 / 32: the octet array | 2,968, `192.0.2.256` | |
| `Host.tryParse` of the three | `Optional<Host>` | 16, 40, 48 | | 0 |
| `Host.isValid` of the three | `boolean` | 0 | | 0 |
| a `Host.reader`'s `.read` with functions that build nothing | what they return | 0 | | 0 |

### URI and IRI references

URI `https://user@example.com:8443/a/b?q=1#frag`, refused `https://example.com/a b`; IRI `https://例え.jp/パス?q=値#節`,
refused `https://例え.jp/パ ス`. Figures are URI / IRI.

| Entry point | Returns | Beyond the value, on success | Refusal, throwing | Refusal, not throwing |
|---|---|---|---|---|
| `Iri.parse` | `Iri` (528 / 496), its components substrings of the text | 0 | 3,176 / 3,248 | |
| `Iri.tryParse` | `Optional<Iri>` | 16 | | 0 |
| `Iri.isValid` | `boolean` | 0 | | 0 |
| `IriReferenceParser.URI_REFERENCE` / `IRI_REFERENCE` `.parse` | `Iri` | 0 | 3,176 (URI) | |
| `IriReferenceParser.URI_REFERENCE` / `IRI_REFERENCE` `.tryParse` | `Optional<Iri>` | 16 | | 0 (URI) |
| `IriReferenceParser.URI_REFERENCE` / `IRI_REFERENCE` `.isValid` | `boolean` | 0 | | 0 (URI) |
| its reader's `.read` with functions that build nothing, of text / of a `byte[]` | what they return | 0 / 16: the octets' view | | 0 |
| `schemes(https)`, `allowRelative(false)`, `allowFragment(false)`, `.parse` of `https://example.com/a?q=1` | `Iri` (336) | 0 | 3,392, `http://example.com/a?q=1` | |
| the same parser, `.tryParse` | `Optional<Iri>` | 16 | | 0: the options are judged on the boundaries |
| the same parser, `.isValid` | `boolean` | 0 | | 0 |
| `Iri.toJavaUri` of the IRI / of `https://例え.jp/a` U+3000 `b` | `java.net.URI` | 0 / 192: the percent-encoded text's builder, and the character's UTF-8 bytes | | |
| `Iri.tryToJavaUri` of the same | `Optional<URI>` | 16 / 208 | | |
| `Iri.fromJavaUri` of the `URI` read from each, under its grammar | `Iri` (528 / 496) | 24: the refusal function, which holds the `URI` | 10,032, the IRI's `URI` under the URI grammar: the conversion's refusal and its cause | |
| `Iri.tryFromJavaUri` of the same | `Optional<Iri>` | 16 | | 0 |

A conversion's value is `new URI` over the text it gives `URI`, so its figure is what the conversion adds to `URI`'s
own reading: nothing where no character is encoded. A reference `URI` refuses is not measured. The reverse reads the
text a `URI` read from text holds, so it costs what `Iri.parse` costs.

## After export

Work that waits until the library is in its own repository.

- **An internationalized host name costs more than it need.** A name with a label beyond ASCII or an A-label is
  judged through a `String` per label, decoded or encoded for IDNA2008 (1,984 bytes beyond the value for
  `bücher.example`, and 1,600 to refuse it under `allowIdn(false)` without throwing), and its value is built by
  decoding and encoding the labels again. Most of the time of such a parse, about three fifths, is the IDNA2008
  derivation asking of each code point whether NFKC case folding changes it; holding that answer per code point is
  the larger gain. A change keeps the judgement small enough for the JIT to inline (`CLAUDE.md`).
