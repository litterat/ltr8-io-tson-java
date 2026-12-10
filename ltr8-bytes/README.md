# ltr8-bytes

ltr8-bytes reads and writes the base encodings of [RFC 4648](https://www.rfc-editor.org/rfc/rfc4648): base64 (§4),
base64url (§5), base32 (§6) and base16 (§8). The value is the octets, a `byte[]`, and the library defines no type
for it; `BytesEncoding` names the four encodings and reads text to octets and octets to text, and `BytesParser` also
judges the number of octets against a length, a minimum and a maximum. Every host library decides padding, case,
whitespace and trailing bits differently, and `java.util.Base64` takes text whose padding is missing; this library
decides each once, as stated below, and refuses with a reason code and an index.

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
most of it the stack trace, which grows with the caller's stack: these were measured with the parse called from a
frame 145 deep. The figures are the same in every encoding but where the row says otherwise.

The text is read by index and never copied short of a refusal, so a whole text, a range `[from, to)` and a
`CharSequence` that is not a `String` cost the same; each is measured.

| Entry point | Returns | Beyond the value, on success | Refusal, throwing | Refusal, not throwing |
|---|---|---|---|---|
| `BytesEncoding.parse` | `byte[]` (48) | 0 | 3,936 for a character, 3,904 for the length (base64url 8 more) | |
| `BytesEncoding.tryParse` | `Optional<byte[]>` | 16: the `Optional` | | 0 for the length; 48 for a character: the array, sized before the scan finds it |
| `BytesEncoding.isValid` | `boolean` | 0 | | 0 |
| `BytesParser.BASE64.parse` and the other three | `byte[]` (48) | 0 | 3,936 (base64url 3,944) | |
| the same, `.tryParse` | `Optional<byte[]>` | 16 | | 48 for a character |
| the same, `.isValid` | `boolean` | 0 | | 0 |
| `length(16)` parser, `.parse` of 32 octets | | | 3,624 | |
| the same parser, `.tryParse` and `.isValid` | | | | 0: the count is refused before an array is made |
| the same parser, `.violation` | `Optional<Constraint>` | | | 16: the `Optional` |
| `BytesEncoding.text`, whole and ranged | `String` (88 base64, 96 base32, 104 base16) | the text's length rounded up to 8, plus 16: the array it is built in, which `String` copies (64, 72, 80) | | |

Measured on JDK 25.0.2 (Oracle HotSpot, 64-bit, arm64), with compressed oops and class pointers and without compact
object headers, **in the interpreter** (`-Xint`). The interpreter allocates exactly what the bytecode does, the same
on every run; compiled code only allocates less. So each figure is the most a call allocates.

`BytesParseAllocationTest` holds every figure, asserting zero where it is zero and otherwise a ceiling a quarter above
it. `./gradlew :ltr8-bytes:parseAllocation` runs it, and `test` runs it.
