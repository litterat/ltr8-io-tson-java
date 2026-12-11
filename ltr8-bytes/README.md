# ltr8-bytes

ltr8-bytes reads and writes the base encodings of [RFC 4648](https://www.rfc-editor.org/rfc/rfc4648): base64 (§4),
base64url (§5), base32 (§6) and base16 (§8). The value is the octets, a `byte[]`, and the library defines no type
for it; `BytesEncoding` names the four encodings and reads text to octets and octets to text, and `BytesParser` also
judges the number of octets against a length, a minimum and a maximum. Every host library decides padding, case,
whitespace and trailing bits differently, and `java.util.Base64` takes text whose padding is missing; this library
decides each once, as stated below, and refuses with a reason code, and an index wherever it scans the text itself.

## Requirements

- Java 21: the jar is compiled with `--release 21`.
- JPMS module `io.ltr8.bytes`, exporting `io.ltr8.bytes`.
- No dependencies.

## What it reads, and what it refuses

Every encoding reads its alphabet and nothing else: a space, a tab, a line break, a character beyond ASCII and a
character of another alphabet are refused, as RFC 4648 §3.3 requires where nothing says otherwise. The length of
every text, in code points, is a whole number of the encoding's quanta, and is judged before any character.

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

A `parse` of base64 or base64url text of 24 characters or more held in a `String` or a `StringBuilder`, or of 64 or
more held as octets, is decoded by `java.util.Base64` (see [Speed](#speed)) once its length is judged, so its refusal
is `DECODER`, which names no character: do not rely on an index there. Every other text is scanned by this library
and refused for one of the other four reasons.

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

### Into the caller's array, and from octets

A serializer holds encoded text as ASCII octets in a buffer of its own, and writes octets into one. Every read also
takes a range of a `byte[]`, read in place, with the verdicts, reasons and indexes of the same text as characters;
and both sides take the caller's array at an offset, its length known first:

```java
int count = BytesEncoding.BASE64.count(in, from, to);              // -1 where the length already refuses it
int end = sha256.parse(in, from, to, octets, at, BytesRefusal.throwing());        // at + count
int length = (int) BytesEncoding.BASE64.textLength(octets.length); // 44 for 32 octets
int written = BytesEncoding.BASE64.writeText(octets, 0, octets.length, out, offset);  // offset + length
```

A parse into the caller's array judges the text's length, then the options, then the room in the array, and only
then writes: an array too short is an `IndexOutOfBoundsException` before anything is written, and a text refused
after that may leave some octets written. It takes a `BytesRefusal`, which it calls in place of throwing, handing it
the reason and index, the JDK's exception where the JDK refused (`decoder`, which is `syntax` of `DECODER` unless
overridden), or the constraint, count and option. What it returns is the parse's result, so a caller reads -1 as
refused, or it throws the caller's own exception: one exception, not the library's and then the caller's. Its
`constraint` throws the library's `BytesConstraintException` unless overridden, so a parser with no option set takes a
lambda, and `BytesRefusal.throwing()` throws what `parse` throws. There is no value function: the value is the
caller's array. Over octets, a refusal is handed them as a `CharSequence` whose every character is the octet of its
value, made only for it.

Every array returned is new and the caller's, every array given is not kept, and an array given to be written into
is written from the offset given and no further than what is written.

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
catches. Octets it decodes, 64 characters or more, are read in place, but the JDK reads all of an array only, and
writes into the caller's array only from its start: a range is decoded through two `ByteBuffer`s into an array of the
JDK's, which a `parse` returns and a parse into the caller's array copies across. Every other text is read in place,
by index, so a whole text, a range `[from, to)`, any other `CharSequence` and octets cost the same; `isValid` always
reads in place. Each is measured.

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
| the same parser, `.violation` | `Optional<Constraint>` | | | 0: one `Optional` held for each constraint |
| `BytesEncoding.text`, base64, base64url and base32 | `String` (88 base64, 96 base32) | the text's length rounded up to 8, plus 16: the array it is built in, which `String` copies (64, 72); base64 of part of an array also copies the part (40 more for 30 of 32 octets) | | |
| the same, base16 | `String` (104) | 0: `HexFormat` builds the `String` on the array it writes | | |
| `count`, of characters or of octets | `int` | 0 | | |
| `parse` into the caller's array: base32, base16, and any text read in place | the end | 0 | 3,888 for a character | 0 with a refusal that captures nothing |
| the same, base64 and base64url, a whole `String` | the end | 64: the copy | 7,896 for a character (base64url 8 more) | 3,832: the copy and the JDK's exception |
| the same, a range of a `String` into the array from offset 3 | the end | 200: the range, its copy and the JDK's array (2,424 for 1,024 octets, whole) | | |
| the same, a `StringBuilder` | the end | 152 | | |
| the `length(16)` parser, into the caller's array | | | | 0 with a refusal that captures nothing |
| `parse(byte[], from, to)`, whole or ranged, below 64 characters | `byte[]` (48) | 0 | 3,952 for a character (base64url 8 more) | |
| the same, octets the JDK decodes: 1,024, whole | `byte[]` (1,040) | 0 | | |
| the same, ranged | `byte[]` (1,040) | 112: the JDK's two `ByteBuffer`s; the array they wrap is the value | | |
| `tryParse(byte[], from, to)` | `Optional<byte[]>` | 16 | | 0 for the length; 48 for a character |
| `isValid(byte[], from, to)` | `boolean` | 0 | | 0 |
| `parse(byte[], ...)` into the caller's array, below 64 characters | the end | 0 | | 16: the `CharSequence` the refusal is handed |
| the same, octets the JDK decodes: 1,024, whole, from index 0 | the end | 0 | | 3,784 for a character: the JDK's exception and the `CharSequence` |
| the same, ranged, or from offset 3 | the end | 1,152 | | |
| `writeText`: base32, base16, base64 of fewer than 24 octets, and all of an array written from index 0 | the end | 0 | | |
| the same, base64 and base64url of part of an array or from an offset | the end | 168 for 30 octets, 1,496 for 1,024: the JDK's array and its two `ByteBuffer`s | | |

Measured on JDK 25.0.2 (Oracle HotSpot, 64-bit, arm64), with compressed oops and class pointers and without compact
object headers, **in the interpreter** (`-Xint`). The interpreter allocates exactly what the bytecode does, the same
on every run; compiled code only allocates less. So each figure is the most a call allocates.

`BytesParseAllocationTest` holds every figure, asserting zero where it is zero and otherwise a ceiling a quarter above
it. `./gradlew :ltr8-bytes:parseAllocation` runs it, and `test` runs it.

## Speed

`java.util.Base64`'s decoder and encoder are compiled by HotSpot to vector instructions, so each entry point takes
the JDK where it is faster, and this library's own scanner and writer elsewhere:

- **`parse` and `tryParse` of base64 and base64url**: the length is judged here, which is where the JDK is lenient
  (it takes text with its padding left off), and then a `String` or a `StringBuilder` of 24 characters or more, or
  octets of 64 or more, are decoded by the JDK, which accepts exactly what the scanner does. Below those lengths the
  copy the JDK needs costs what it saves, and any other `CharSequence` would be copied one `charAt` at a time, which
  costs what the scan does; those are scanned. A refusal by the JDK is `DECODER`. A `parse` returns the array the
  JDK decodes into; a parse into the caller's array is decoded into it where the JDK can, all of a text from index 0,
  and is otherwise copied across.
- **`isValid`** always scans: it builds no array and no exception, so it allocates nothing. Octets are scanned a
  quantum at a time.
- **Base32 and base16 are always scanned**: the JDK has no base32, and `HexFormat.parseHex` is a `charAt` loop like
  the scanner, no faster, which copies a range before reading it and names no index.
- **`text`**: base64 and base64url by the JDK's encoder, base16 by `HexFormat`, base32 by this library.
- **`writeText`**: base64 and base64url of 24 octets or more by the JDK's encoder, into the caller's array where it
  is all of an array written from index 0, and otherwise copied across; fewer octets, base32 and base16 by this
  library, since `HexFormat` writes into no array of octets.

There is no form that appends to a `StringBuilder`: one character at a time it is slower than
`builder.append(encoding.text(octets, from, to))` at every length measured, from 256 octets by eight times or more for
base64, and `HexFormat.formatHex` builds a `String` to append too.

Throughput in MB/s of octets, median of 14 timed runs over two JVMs (interquartile range in brackets), JDK 25.0.2,
Apple M3 Max, JIT warmed. The caller's array is written from offset 3, and a range is read from within a larger
`String` or array:

| | 16 octets | 256 | 4 KiB | 64 KiB |
|---|---|---|---|---|
| `BASE64.parse`, `String` | 380 (370-454) | 3,882 (3,726-4,059) | 6,281 (6,178-6,477) | 7,408 (7,379-7,443) |
| `BASE64.parse`, a range of a `String` | 748 | 3,750 | 4,984 | 6,154 |
| `BASE64.parse`, `StringBuilder` | 732 | 3,408 | 4,982 | 6,154 |
| `BASE64.parse`, `CharBuffer` (scanned) | 666 | 980 | 964 | 778 |
| `BASE64.tryParse`, `String` | 443 | 3,854 | 6,421 | 7,485 |
| `BASE64.isValid`, `String` | 1,138 | 1,707 | 2,156 | 2,157 |
| `BASE16.parse`, `String` | 845 | 1,352 | 1,784 | 1,984 |
| `BASE32.parse`, `String` | 578 | 706 | 721 | 748 |
| `BASE64.parse` into the caller's array, `String`, from index 0 | 896 | 4,568 | 7,402 | 7,866 |
| the same, a range of a `String` | 518 | 3,292 | 4,685 | 5,386 |
| `BASE64.parse` into the caller's array, octets, from index 0 | 1,198 | 4,776 | 9,293 | 10,288 |
| the same, a range of octets | 1,170 | 4,030 | 6,892 | 7,948 |
| `BASE64.parse`, a range of octets | 972 | 4,488 | 6,756 | 9,526 |
| `BASE64.isValid`, a range of octets | 1,548 | 3,402 | 4,004 | 4,024 |
| `BASE16.parse` into the caller's array, a range of octets | 1,048 | 1,536 | 2,228 | 2,156 |
| `BASE32.parse` into the caller's array, a range of octets | 616 | 747 | 730 | 753 |
| `BASE64.text` | 1,210 | 6,438 | 7,792 | 10,450 |
| `BASE16.text` | 1,464 | 3,284 | 3,900 | 3,924 |
| `BASE32.text` | 318 | 472 | 553 | 552 |
| `BASE64.writeText`, all of an array from index 0 | 1,285 | 10,414 | 17,599 | 19,545 |
| the same, from offset 3 | 1,280 | 7,538 | 10,196 | 11,392 |
| `BASE16.writeText` / `BASE32.writeText` | 1,288 / 420 | 1,738 / 500 | 2,204 / 546 | 2,147 / 522 |
| the JDK: `Base64.getDecoder().decode(String)` | 432 | 4,022 | 6,130 | 7,410 |
| the JDK: `decode(byte[], byte[])` | 1,324 | 5,464 | 9,422 | 10,557 |
| the JDK: `Base64.getEncoder().encode(byte[], byte[])` | 1,774 | 10,533 | 17,552 | 19,810 |
| the JDK: `HexFormat.of().formatHex(byte[])` | 758 | 2,634 | 2,802 | 3,280 |

At 16 octets (24 characters) the figures move by a third between JVMs.
