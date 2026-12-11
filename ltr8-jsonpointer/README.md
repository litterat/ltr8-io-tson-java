# ltr8-jsonpointer

ltr8-jsonpointer reads and writes JSON Pointers, [RFC 6901](https://www.rfc-editor.org/rfc/rfc6901): a sequence of
reference tokens, written as text in which each token follows a `/`. The value is `JsonPointer`, immutable and equal
by its tokens; `JsonPointer` also holds the functions over it: its text read to its tokens and written back, in both
of the RFC's textual forms, and §4's rule for a token that indexes an array. A pointer here is text and tokens: the
library holds no document and evaluates nothing.

## Requirements

- Java 21: the jar is compiled with `--release 21`.
- JPMS module `io.ltr8.jsonpointer`, exporting `io.ltr8.jsonpointer`.
- No dependencies.

## What it covers, and what it does not

- **§3, the pointer's text**, exactly: `json-pointer = *( "/" reference-token )`, a `~` in a token written `~0` and a
  `/` written `~1`. The empty pointer, and tokens that are empty strings, are pointers like any other.
- **§6, the URI fragment identifier**: the text in UTF-8 with every octet RFC 3986's `fragment` does not admit
  percent-encoded.
- **§4's array index**, as functions over a decoded token: whether it is an index (`0`, or digits not led by `0`),
  its value, and whether it is `-`, the element after the last.

Not here:

- **§4's evaluation** against a document, and **§7's error handling**, which the RFC leaves to each application. A
  caller evaluating a pointer takes its tokens, or reads them one at a time as they are parsed (below), and judges a
  token against an array with `arrayIndex` and `isAfterLast`.
- **§5's JSON string representation**: a pointer in a JSON string is that string's own escaping, which the JSON
  parser reads. Parse the string's value, not its JSON spelling.
- **Relative JSON Pointer**, an Internet-Draft and not a published standard, and **JSON Patch**, RFC 6902.

## What it reads, and what it refuses

A pointer is a sequence of Unicode code points (§3, "specified in characters"). Text that is not one is refused,
never passed through: a lone surrogate in a `CharSequence`, and octets that are not well-formed UTF-8 (an overlong
form, an encoded surrogate, a code point past U+10FFFF, a sequence cut short).

**The text** is any `CharSequence`, or its UTF-8 in a `byte[]`. Every code point stands for itself but `/`, which
begins a token, and `~`, which must be followed by `0` or `1`. Escapes are read from left to right, so `~01` is the
token `~1`, never `/`, as §4 requires. A pointer has exactly one text, so the text written is the text read.

**The fragment** is RFC 3986's `fragment` production, **without the `#`** that separates it from the rest of a URI:
what a URI parser hands back as the fragment, `java.net.URI.getRawFragment()` among them. A `#` is refused like any
other character the production does not admit, so `#/foo` is refused at index 0; a caller holding the whole URI
reads the range after its `#`. The fragment is a URI's, not an IRI's: a character beyond ASCII is refused, and must
be percent-encoded. Percent-encoding is read in either case, any octet may be percent-encoded, and the decoded
octets are the pointer's text: `%2F` is a `/` and separates tokens, and `%7E30` is the escape `~0`. A fragment is
written with the fewest percent-encodings, in upper case, as RFC 3986 §2.1 recommends, so it may differ from the
spelling read; `JsonPointer.parseFragment("/%61").fragment()` is `/a`.

The text is judged in layers, and the refusal is the first in text order of the lowest layer that refuses: the
fragment's grammar, read only in the fragment form; then the encoding; then the pointer. A refusal is a
`JsonPointerSyntaxException` with a reason and an index into the caller's sequence, which counts `char`s, UTF-16
units, over a `CharSequence`, and octets over a `byte[]`:

| Reason | What is wrong | Index |
|---|---|---|
| `CHARACTER` | in the fragment, a character its grammar does not admit: anything but a letter, a digit, one of ``-._~!$&'()*+,;=:@/?`` and a `%` that begins an encoding; the `#`, a space, and anything beyond ASCII among them | that character |
| `PERCENT` | in the fragment, a `%` not followed by two hexadecimal digits | the `%` |
| `ENCODING` | not a sequence of code points: a lone surrogate; octets, or a fragment's decoded octets, that are not well-formed UTF-8 | the surrogate, or the first octet of the ill-formed sequence (in the fragment, the character it is written in, a `%` if encoded) |
| `START` | a non-empty pointer whose first character is not `/` | its first character |
| `ESCAPE` | a `~` not followed by `0` or `1`, the end included | the `~` (in the fragment, the `%` of a `%7E`) |

**An array index** is `0` or digits not led by `0`, of any length, as §4's `array-index` says (`isArrayIndex`). Its
value (`arrayIndex`) is from 0 to 2<sup>53</sup> - 1, the greatest integer every port of this library holds exactly,
JavaScript's included; past it, and for a token that is not an index, the value is -1. `isAfterLast` is the token
`-`.

## Use

```java
JsonPointer pointer = JsonPointer.parse("/a~1b/m~0n/0");                // JsonPointerSyntaxException if not
pointer.tokens();                                                        // [a/b, m~n, 0]
pointer.size(); pointer.token(2);                                        // 3, "0"
JsonPointer.parseFragment("/c%25d");                                     // the token c%d; no '#'
JsonPointer.parseFragment(uri, uri.indexOf('#') + 1, uri.length());      // a range of the whole URI
Optional<JsonPointer> maybe = JsonPointer.tryParse(text);
boolean isOne = JsonPointer.isValid(buffer, from, to);                   // a range of a larger CharSequence
JsonPointer fromOctets = JsonPointer.parse(utf8, from, to);               // a range of a byte[], read in place

JsonPointer.of("a/b", "", "~").text();                                   // "/a~1b//~0"
JsonPointer.of("a b", "é").fragment();                              // "/a%20b/%C3%A9"
pointer.parent(); pointer.child("next");                                 // without the last token; with one more

JsonPointer.arrayIndex("12");                                            // 12; -1 for "01", "-", "x"
JsonPointer.isAfterLast("-");                                            // true

int end = pointer.writeText(out, at);                                    // its UTF-8 at `at`
end = pointer.writeFragment(out, end);                                   // its ASCII at `end`
pointer.writeText(builder);                                              // appended, no String made
```

`JsonPointer.of` refuses a token holding a lone surrogate with an `IllegalArgumentException`, so every pointer is a
sequence of code points and its text is well-formed UTF-8. `parent()` of the empty pointer throws
`IllegalStateException`. Each writer into a `byte[]` returns the index after what it wrote, and refuses an array too
short from the offset with an `IndexOutOfBoundsException` before writing anything; `textOctets()` and
`fragmentOctets()` say how many it writes. A pointer parsed from a whole `String` holds it as its text, and any
other makes its text once, when first asked.

## The caller's functions

The library scans and judges; the caller can decide what is built. `parse(text, start, value, refusal)` takes a
`JsonPointerValue<T>`, a fold: given the value of the tokens so far (`start` for none) and the next token's
characters over a range, it returns the value after that token. The parse returns the last value. The whole text is
judged before the first token is handed over, so a refused text is never folded, and the `JsonPointerRefusal<T>`
answers it instead, with the reason and the index `JsonPointerSyntaxException` would carry. A refusal returns the
result or throws; what it returns is not judged again. `parse(text)` builds a `JsonPointer` and throws, as
`JsonPointerRefusal.throwing()` does.

A token is handed decoded. Where it is written as it reads, with no escape and in the fragment no percent-encoding,
it is handed in place: the caller's own sequence, and the range where the token is in it, so nothing is copied. Any
other token is handed as a `String` made for it. Over octets, a token written as it reads in ASCII is handed as one
view of the caller's array, made once a call.

Use it to evaluate a pointer as it is read, without building one:

```java
JsonPointerValue<Object> step = (node, token, from, to) -> switch (node) {
    case Map<?, ?> map -> map.get(token.subSequence(from, to).toString());
    case List<?> list -> {
        long index = JsonPointer.arrayIndex(token, from, to);
        yield index >= 0 && index < list.size() ? list.get((int) index) : null;
    }
    case null, default -> null;
};
Object found = JsonPointer.parse("/foo/1", document, step, (text, from, to, reason, index) -> null);

// Bound once: an immutable reader, safe to share where its functions are.
JsonPointerReader<Object> reader = JsonPointer.reader(step, (text, from, to, reason, index) -> null);
Object again = reader.read(buffer, from, to, document);
JsonPointerReader<Object> fragments = JsonPointer.fragmentReader(step, (text, from, to, reason, index) -> null);
```

Over octets the refusal is handed them as a `CharSequence` whose every character is the octet of its value, made only
for a refusal and only for the caller's own function.

## What a parse allocates

Bytes allocated per call, for `/foo/0`, refused as `/foo/~2`. **Beyond the value** is what a successful call
allocates and drops: its bytes less those of the `JsonPointer` (24), its array of tokens (24) and the two tokens'
`String`s (48 each), 144 in all, built directly. A `tryParse`'s `Optional` (16 bytes) is counted beyond the value.
For a form that returns a `boolean`, the figure is everything it allocates. A thrown refusal is the exception, its
message and its stack trace, most of it the stack trace, which grows with the caller's stack: these were measured
with the parse called from a frame 93 deep.

The text is read by index and never copied short of a token or a refusal, so a whole text, a range `[from, to)`, a
`CharSequence` that is not a `String` and a range of octets cost the same on success; each is measured.

| Entry point | Returns | Beyond the value, on success | Refusal, throwing | Refusal, not throwing |
|---|---|---|---|---|
| `JsonPointer.parse`, a `String`, a range, a `StringBuilder` | `JsonPointer` (144) | 0 | 3,056 | |
| `JsonPointer.tryParse` | `Optional<JsonPointer>` | 16: the `Optional` | | 0 |
| `JsonPointer.isValid` | `boolean` | 0 | | 0 |
| `JsonPointer.parse(byte[], from, to)` | `JsonPointer` (144) | 0 | 3,072 | |
| `tryParse(byte[], from, to)` | `Optional<JsonPointer>` | 16 | | 0 |
| `isValid(byte[], from, to)` | `boolean` | 0 | | 0 |
| `JsonPointer.parseFragment`, a `String`, a range of octets | `JsonPointer` (144) | 0 | 3,072, for `/foo/%2` | |
| `JsonPointer.tryParseFragment` | `Optional<JsonPointer>` | 16 | | 0 |
| `JsonPointer.isValidFragment`, a `String`, octets | `boolean` | 0 | | 0 |

A token that is not written as it reads is decoded through a buffer the parse drops: `/a~1b/0` allocates 48 bytes
beyond its value, the `StringBuilder` its escape is read through, and the fragment `/c%25d/0` 24, the octets its
percent-encoding is read into. The empty pointer allocates nothing: it is `JsonPointer.EMPTY`.

The caller's functions, per call and bound once, each measured whole, ranged and over a `StringBuilder`. The fold
returns the value it is given and the refusal a value it holds, and both capture nothing.

| Functions | On success | Refusal |
|---|---|---|
| `parse(text, start, value, refusal)`, `parseFragment`'s, a bound reader's `read` | 0 | 0 |
| the same over octets | 16, the view the tokens are handed in | 16, the view the refusal is handed |
| `JsonPointerRefusal.throwing()` | | 3,056 |

What is written into the caller's buffer allocates nothing: `writeText` and `writeFragment` into a `byte[]`, and
`writeText` into a `StringBuilder` with room for the text; nor do `textOctets`, `fragmentOctets`, `size`, `token`,
`arrayIndex` and the `text()` a pointer holds.

Measured on JDK 25.0.2 (Oracle HotSpot, 64-bit, arm64), with compressed oops and class pointers and without compact
object headers, **in the interpreter** (`-Xint`). The interpreter allocates exactly what the bytecode does, the same
on every run; compiled code only allocates less, because C2's escape analysis removes an object, such as the
`Optional` a `tryParse` returns, at some call sites and not at others. So each figure is the most a call allocates.

`JsonPointerParseAllocationTest` holds every figure, asserting zero where it is zero and otherwise a ceiling a
quarter above it. `./gradlew :ltr8-jsonpointer:parseAllocation` runs it, and `test` runs it.

## Speed

Every parse judges the whole text first, one character at a time, and only then walks its tokens, so a refused text
is never handed to a caller's function and a pointer's array is sized once. A token is copied only to become a
`String` of its own: in place, the fold copies nothing. A writer into a `byte[]` counts its octets only where the
array's room from the offset could be short of the longest text the tokens might make.

Nanoseconds a call, median of 14 timed runs over two JVMs, each entry in a JVM of its own, cycling through 1,024
distinct pointers of four tokens and 43 to 47 characters, such as `/definitions/address7/properties/street_name`,
JDK 25.0.2, Apple M3 Max, JIT warmed, with the JDK's nearest call beside each where it has one:

| | ns | The JDK's |
|---|---|---|
| `JsonPointer.parse`, a `String`, a range of one, or a `StringBuilder` | 59 / 59 / 60 | `String.split("/", -1)`, which reads no escape: 55 |
| `JsonPointer.tryParse` | 60 | |
| `JsonPointer.isValid`, a `String` / a `byte[]` | 19 / 23 | |
| `JsonPointer.parse(byte[], from, to)` | 124 | |
| `parse(text, start, value, refusal)`, a fold that keeps its value, a `String` / a `byte[]` | 38 / 47 | |
| `JsonPointer.parseFragment` / `isValidFragment` | 103 / 62 | |
| `arrayIndex`, a five-digit token | 7.8 | |
| `writeText` into a `byte[]` | 48 | `text().getBytes(UTF_8)` of a held text: 10 |
| `writeText` into a `StringBuilder`, the text not held / held | 39 / 6.8 | `append(text())`, not held: 44 |
| `fragment()` / `writeFragment` into a `byte[]` | 96 / 98 | |

A pointer read from octets makes each token's `String` through the JDK's decoder, about 11 ns a token, which is
where `parse(byte[], from, to)` spends what the fold over the same octets does not. `writeText` into a
`StringBuilder` appends the text a pointer holds, and otherwise writes it without making its `String`, so it is
never slower than `append(text())`. Where the text is held, `getBytes` writes it faster than `writeText` encodes
the tokens into the caller's array, at the cost of the array it returns.
