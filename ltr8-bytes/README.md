# ltr8-bytes

ltr8-bytes reads and writes the base encodings of [RFC 4648](https://www.rfc-editor.org/rfc/rfc4648): base64 (§4),
base64url (§5), base32 (§6) and base16 (§8). The value is the octets, a `byte[]`, and the library defines no type
for it; `BytesEncoding` names the four encodings and reads text to octets and octets to text, and `BytesParser` also
judges the number of octets against a length, a minimum and a maximum. Every host library decides padding, case,
whitespace and trailing bits differently, and `java.util.Base64` takes text whose padding is missing; this library
decides each once, as stated below, and refuses with a reason code, and an index wherever it scans the text itself.

## Requirements

- The source is Java 21 and compiles with `--release 21`. This build compiles it with JDK 25, so its jar needs
  Java 25.
- JPMS module `io.ltr8.bytes`, exporting `io.ltr8.bytes`.
- No dependencies.

## What it reads, and what it refuses

Every encoding reads its alphabet and nothing else: a space, a tab, a line break, a character beyond ASCII and a
character of another alphabet are refused, as RFC 4648 §3.3 requires where nothing says otherwise. The length of
every text is a whole number of the encoding's quanta, and is judged before any character.

| Encoding | Alphabet | Quantum | Padding | Case |
|---|---|---|---|---|
| `BASE64` | `A`-`Z` `a`-`z` `0`-`9` `+` `/` | 4 | required: the last quantum is 4 characters, 3 and `=`, or 2 and `==` | as the alphabet |
| `BASE64URL` | `A`-`Z` `a`-`z` `0`-`9` `-` `_` | 4 | as base64 | as the alphabet |
| `BASE32` | `A`-`Z` `2`-`7` | 8 | required: the run of `=` that ends the text is 0, 1, 3, 4 or 6 long | upper case only |
| `BASE16` | `0`-`9` `A`-`F` `a`-`f` | 2 | none | either, mixed included; written in lower case |

- **Base64 and base64url** are judged from the left: a `=` that begins a quantum, or follows its first character, or
  follows its second without a second `=`, is refused, and so is any character after the padding. Each refuses the
  other's two characters (`+` `/` against `-` `_`).
- **Base32** is judged for its length, then for the run of `=` that ends it, then from the left, so a `=` before that
  run is a character outside the alphabet.
- **Non-canonical trailing bits are accepted** (RFC 4648 §3.5, where a decoder MAY refuse them): the bits of a final
  character beyond the last whole octet are ignored, so `TR==` reads as the one octet `TQ==` names, and `text` writes
  it back as `TQ==`. Base16 has no such bits.
- **Writing** pads always, writes base32 in upper case and base16 in lower case, and reads back to the same octets.

A refusal is a `BytesSyntaxException` with a reason and an index into the caller's sequence:

| Reason | What is wrong | Index |
|---|---|---|
| `LENGTH` | the length is not a whole number of quanta | -1 |
| `CHARACTER` | a character outside the alphabet where one of it belongs | that character |
| `PADDING` | padding that cannot end the text: in base64, misplaced within its quantum; in base32, a run of a length §6 has no quantum for | the quantum's first `=`; in base32 the run's first `=` |
| `TRAILING` | a character after the padding, in base64 and base64url | the first character after it |
| `DECODER` | base64 or base64url that `java.util.Base64` judged and refused; its exception is the cause | -1 |

A `parse` of base64 or base64url text of 24 characters or more held in a `String` or a `StringBuilder` is decoded by
`java.util.Base64` (see [Speed](#speed)) once its length is judged, so its refusal is `DECODER`, which names no
character: do not rely on an index there. Every other text is scanned by this library and
refused for one of the other four reasons.

## Use

```java
byte[] digest = BytesEncoding.BASE16.parse("e3b0c44298fc1c149afbf4c8996fb924");  // BytesSyntaxException if not
Optional<byte[]> maybe = BytesEncoding.BASE64.tryParse(text);
boolean isOne = BytesEncoding.BASE64URL.isValid(buffer, from, to);              // a range of a larger CharSequence
String text = BytesEncoding.BASE32.text(octets);                                // "MZXW6YTBOI======" for "foobar"
```

A configured parser admits only some numbers of octets, and refuses the rest with a `BytesConstraintException`, which
names the option and the count. The count is known from the text's length and padding, so the refusal decodes
nothing; text not of the encoding is refused as such first.

```java
BytesParser sha256 = BytesEncoding.BASE64.parser().length(32).build();
sha256.parse("47DEQpj8HBSa+/TImW+5JCeuQeRkm5NMpJWZG3hSuFU=");             // 32 octets
sha256.tryParse("TWFu");                                                   // Optional.empty(): 3 octets
```

`BytesParser.BASE64`, `BASE64URL`, `BASE32` and `BASE16` are the parsers with no option set. A parser is immutable
and safe to share between threads. The options are judged in the order `MIN_LENGTH`, `MAX_LENGTH`, `LENGTH`, and
`build()` refuses options that admit nothing: a negative one, a minimum above the maximum, a length outside them.

Every array returned is new and the caller's, and every array given is read and not kept.

## What a parse allocates

Bytes allocated per call, for the 32 octets of a SHA-256 digest: 44 characters of base64 or base64url, 56 of base32,
64 of base16. **Beyond the value** is what a successful call allocates and drops: its bytes less those of
`new byte[32]` (48). A `tryParse`'s `Optional` (16 bytes) is counted beyond the value. For a form that returns a
`boolean`, the figure is everything it allocates. A thrown refusal is the exception, its message and its stack trace,
most of it the stack trace, which grows with the caller's stack, as does that of the JDK's exception a `tryParse`
catches: these were measured with the call made from a frame 145 deep. The figures are the same in every encoding
but where the row says otherwise.

A text that `java.util.Base64` decodes, base64 or base64url of 24 characters or more held in a `String` or a
`StringBuilder`, is copied to octets for it, because it reads octets and not characters: a whole `String` once
(`getBytes`), a range of one or a `StringBuilder` twice (a `String` of the range, then its octets). The copy grows
with the text and is dropped when the call returns, and a refusal adds the JDK's exception, which a `tryParse`
catches. Every other text is read in place, by index, so a whole text, a range `[from, to)` and any other
`CharSequence` cost the same; `isValid` always reads in place. Each is measured.

| Entry point | Returns | Beyond the value, on success | Refusal, throwing | Refusal, not throwing |
|---|---|---|---|---|
| `BytesEncoding.parse`: base32, base16, and any text read in place | `byte[]` (48) | 0 | 3,936 for a character, 3,904 for the length | |
| the same, base64 and base64url, a whole `String` | `byte[]` (48) | 64: the copy (1,384 for 1,024 octets) | 7,944 for a character (base64url 8 more): the copy, the JDK's exception and the library's (10,256 for 1,024 octets); 3,904 for the length | |
| the same, a range of a `String`, or a `StringBuilder` | `byte[]` (48) | 152: the range as a `String`, and its copy (2,792 for 1,024 octets) | as above, and the range's `String` | |
| `BytesEncoding.tryParse`: base32, base16, and any text read in place | `Optional<byte[]>` | 16: the `Optional` | | 0 for the length; 48 for a character: the array, sized before the scan finds it |
| the same, base64 and base64url, a whole `String` | `Optional<byte[]>` | 80: the copy and the `Optional` (1,400 for 1,024 octets) | | 0 for the length; 3,880 for a character: the copy and the JDK's exception, caught (6,192 for 1,024 octets) |
| the same, a range of a `String` | `Optional<byte[]>` | 168 | | |
| `BytesEncoding.isValid` | `boolean` | 0 | | 0 |
| `BytesParser.BASE64.parse` and the other three | `byte[]` (48) | as `BytesEncoding.parse` | as `BytesEncoding.parse` | |
| the same, `.tryParse` | `Optional<byte[]>` | as `BytesEncoding.tryParse` | | as `BytesEncoding.tryParse` |
| the same, `.isValid` | `boolean` | 0 | | 0 |
| `length(16)` parser, `.parse` of 32 octets | | | 3,624 | |
| the same parser, `.tryParse` and `.isValid` | | | | 0: the count is refused before anything is copied or made |
| the same parser, `.violation` | `Optional<Constraint>` | | | 16: the `Optional` |
| `BytesEncoding.text`, base64, base64url and base32 | `String` (88 base64, 96 base32) | the text's length rounded up to 8, plus 16: the array it is built in, which `String` copies (64, 72); base64 of part of an array also copies the part (40 more for 30 of 32 octets) | | |
| the same, base16 | `String` (104) | 0: `HexFormat` builds the `String` on the array it writes | | |

Measured on JDK 25.0.2 (Oracle HotSpot, 64-bit, arm64), with compressed oops and class pointers and without compact
object headers, **in the interpreter** (`-Xint`). The interpreter allocates exactly what the bytecode does, the same
on every run; compiled code only allocates less. So each figure is the most a call allocates.

`BytesParseAllocationTest` holds every figure, asserting zero where it is zero and otherwise a ceiling a quarter above
it. `./gradlew :ltr8-bytes:parseAllocation` runs it, and `test` runs it.

## Speed

`java.util.Base64`'s decoder and encoder are compiled by HotSpot to vector instructions, so each entry point takes
the JDK where it is faster, and this library's own scanner and writer elsewhere:

- **`parse` and `tryParse` of base64 and base64url**: the length is judged here, which is where the JDK is lenient
  (it takes text with its padding left off), and then a `String` or a `StringBuilder` of 24 characters or more is
  decoded by the JDK, which accepts exactly what the scanner does. Below 24 characters the copy the JDK needs costs
  what it saves, and any other `CharSequence` would be copied one `charAt` at a time, which costs what the scan does;
  those are scanned. A refusal by the JDK is `DECODER`.
- **`isValid`** always scans: it builds no array and no exception, so it allocates nothing.
- **Base32 and base16 are always scanned**: the JDK has no base32, and `HexFormat.parseHex` is a `charAt` loop like
  the scanner, no faster, which copies a range before reading it and names no index.
- **`text`**: base64 and base64url by the JDK's encoder, base16 by `HexFormat`, base32 by this library.

Throughput in MB/s of octets, median of 14 timed runs over two JVMs (interquartile range in brackets), JDK 25.0.2,
Apple M3 Max, JIT warmed; the library before (all scanned) and after:

| | 16 octets | 256 | 4 KiB | 64 KiB | 1 MiB |
|---|---|---|---|---|---|
| `BASE64.parse`, `String`, before | 514 | 371 | 356 | 352 | 339 |
| the same, after | 387 (376-438) | 4,193 (4,178-4,205) | 6,400 (6,377-6,408) | 7,485 (7,426-7,511) | 7,898 (7,872-7,925) |
| `BASE64.parse`, a range of a `String`, after | 693 | 3,555 | 4,908 | 6,077 | 6,567 |
| `BASE64.parse`, `StringBuilder`, before / after | 512 / 698 | 842 / 3,710 | 913 / 5,014 | 926 / 6,112 | 903 / 6,587 |
| `BASE64.parse`, `CharBuffer` (scanned) | 562 | 458 | 471 | 480 | 478 |
| `BASE64.tryParse`, `String`, before / after (the JDK's decode with its catch, measured alone) | 528 / 573 | 323 / 4,216 | 424 / 6,512 | 426 / 7,404 | 402 / 7,908 |
| `BASE64.isValid`, `String` | 896 | 405 | 354 | 428 | 550 |
| `BASE16.parse`, `String`, before / after | 533 / 628 | 227 / 394 | 248 / 417 | 232 / 418 | 230 / 394 |
| `BASE64.text`, before / after | 408 / 826 | 1,096 / 7,498 | 1,116 / 7,777 | 1,157 / 10,214 | 1,183 / 11,791 |
| `BASE16.text`, before / after | 708 / 715 | 1,369 / 2,456 | 1,414 / 2,526 | 1,512 / 2,875 | 1,518 / 2,923 |
| `BASE32.parse` / `BASE32.text` | 408 / 296 | 214 / 454 | 184 / 464 | 227 / 465 | 223 / 471 |

At 16 octets (24 characters) the figures move by a third between JVMs; from 20 characters the JDK was ahead for
every kind of text in every run.
