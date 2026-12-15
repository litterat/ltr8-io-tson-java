# ltr8-unicode-units

A small Java library for what a parser needs to know about a text before it reads a format in it: how long the text
is in code points, UTF-8 octets or UTF-16 units, whether it is within a bound, whether octets are UTF-8 (and if not,
why and where), and how to quote a text it refused in an error message. It works over UTF-16 (`CharSequence`) and
UTF-8 (`byte[]`, `ByteBuffer`) alike, and every other `ltr8` library builds on it.

## Requirements

- Java 21: the jar is compiled with `--release 21`.
- JPMS module `io.ltr8.unicode.units`, exporting `io.ltr8.unicode.units`.
- No dependencies.

## Why not the JDK

`s.getBytes(UTF_8).length` allocates the whole encoding to learn one number, and writes `?`, one octet, for a lone
surrogate. `new String(bytes, UTF_8)` replaces what is not UTF-8 with U+FFFD and says nothing. A `CharsetDecoder` set
to `REPORT` refuses, but reports only a malformed length: not the reason, nor where the sequence began, and it is
slower than a scan.

## What it holds

Each class but `Quote` is named by the unit it counts. Each takes a `CharSequence`, and where it means anything a
`byte[]` or a `ByteBuffer` read as UTF-8, whole or over a range `[from, to)`.

- `CodePoints`: a text's length in code points (`length`), whether it is longer or shorter than a bound
  (`isLongerThan`, `isShorterThan`), and the code point at an index within a range (`at`).
- `Utf8`: a text's length in UTF-8 octets (`length`) and its bounds (`isLongerThan`, `isShorterThan`); and RFC 3629's
  UTF-8 judged, checked and decoded (`isValid`, `check`, `decode`) from a `byte[]` or a `ByteBuffer`, and read to
  a value of the caller's or answered by the caller's refusal (`read`, with a `Utf8Value` and a `Utf8Refusal`).
- `Utf16`: the length in UTF-16 units of the text UTF-8 octets decode to (`length`), and where a text's first lone
  surrogate is (`loneSurrogateIndex`).
- `Quote`: the quotation a message gives text it refused (`of`).

## The rules

- **Decoding never substitutes.** Octets that are not UTF-8 -- an octet that begins no sequence, a sequence not
  continued or cut short, an overlong form, a surrogate, a value past U+10FFFF -- are refused with a
  `Utf8SyntaxException`. Its `reason()` is which check of the Unicode Standard's Table 3-7 the sequence fails first,
  Python's three: `INVALID_START`, `INVALID_CONTINUATION` or `TRUNCATED`. Its `index()` is the first octet of the
  sequence refused, and its `length()` is the octets of that sequence's maximal subpart, so a caller can resume at
  `index() + length()`. All three are the contract; the message, which names an overlong form, a surrogate or a value
  past U+10FFFF where that is what the octets begin, may change. `Utf8.read` hands the same three to a
  `Utf8Refusal` in place of throwing, as every `ltr8` library's refusal function is handed its reason and index, and
  nothing is caught; `Utf8Refusal.throwing()` is the one place the exception is built.
- **Measuring never refuses.** Over UTF-16 a lone surrogate counts as the one code point it is, and as U+FFFD's three
  octets in UTF-8: so `Utf8.length` is not `getBytes(UTF_8).length` where the text holds one, and a caller that must
  agree with what it writes refuses a lone surrogate first, with `Utf16.loneSurrogateIndex`. Over UTF-8 each maximal
  subpart of an ill-formed sequence (Unicode §3.9: the longest prefix of a well-formed sequence, and at least one
  octet) counts as one U+FFFD, as WHATWG's `TextDecoder`, Python and Rust substitute one. So `E2 82 41` is two code
  points and `ED A0 80` is three. The JDK agrees everywhere but a surrogate's encoding, `ED A0 80`, for which it
  writes one. A byte order mark is the U+FEFF it encodes, decoded and counted as any code point is: removing it is
  the caller's (RFC 3629 §6).
- **A bound reads as little as it can.** A UTF-16 unit is one to three octets, so the length in units alone can
  answer: `Utf8.isLongerThan(s, 255)` reads no character of a text under 86 units or over 255. Otherwise it reads only
  until the characters left cannot change the answer. Over UTF-8 the code point bounds read the same way: n octets
  are between n / 4 and n code points, so `CodePoints.isLongerThan(octets, 255)` reads no octet of fewer than 256 or
  more than 1,020.
- **A quotation is bounded and escaped**, so that a refused text cannot break a log line or reorder how it displays,
  and a megabyte refused is not a megabyte message. `Quote.of` writes the text in double quotes, its first 40 code
  points and then `...` where more follow, with a fixed set escaped as `\uXXXX`, or `\u{XXXXX}` beyond the Basic
  Multilingual Plane: the controls (U+0000 to U+001F, U+007F to U+009F), U+2028 and U+2029, surrogates, `"` and `\`,
  and the invisible characters: every format character (bidirectional controls, zero-width characters and tags
  among them) and every other default ignorable code point (the Hangul fillers, the variation selectors, the
  combining grapheme joiner), with the ranges Unicode reserves for invisible characters it has yet to assign. The
  set is frozen: it does not change with Unicode and is never asked of the runtime, so every runtime and port quotes
  a text alike. Octets are quoted as the text their UTF-8 encodes, each maximal subpart of an ill-formed sequence as
  one U+FFFD. Every `ltr8` library quotes refused text by this rule. A quotation is a contract between the ports at
  one version, which the hub's conformance cases hold; a minor release may change it.
- **A `ByteBuffer` is read by absolute index**, its position and limit untouched: the whole form reads
  `[position, limit)`, and a range is absolute within the limit.

## Use

```java
CodePoints.length("café");              // 4
Utf8.length("café");                    // 5
Utf8.isLongerThan(text, 255);           // reads no character of a text under 86 units or over 255
Utf16.loneSurrogateIndex("a\uD800");    // 1
Quote.of("a\nb");                       // "a\u000Ab", quotes included
Utf8.check(octets);                     // Utf8SyntaxException if they are not UTF-8
Utf8.decode(octets);                    // the same, or the text
Utf8.isValid(buffer);                   // from position to limit
Utf8.read(octets, (o, from, to) -> true, (o, from, to, reason, index, length) -> false);  // no exception
```
