# ltr8-http

ltr8-http reads the values an HTTP field carries, each to its RFC. It holds one: `MediaType`, an RFC 6838 media type
with its RFC 9110 parameters, such as `text/html;charset=utf-8`.

## Requirements

- The source is Java 21 and compiles with `--release 21`. This build compiles it with JDK 25, so its jar needs
  Java 25.
- JPMS module `io.ltr8.http`, exporting `io.ltr8.http`.
- No dependencies.

## What it reads, and what it refuses

The type and subtype are RFC 6838 §4.2's `restricted-name`: 1 to 127 characters, the first a letter or digit.
Parameters are RFC 9110 §8.3.1's: `;` with optional whitespace around it, a token name, `=`, and a token or
quoted-string value. The value is the type, the subtype and a map of parameters, so every spelling of one is one
value: names compare without ASCII case, a quoted value equals its token form, parameter order carries no meaning,
and `charset`'s value folds (RFC 9110 §8.3.2). `suffix()` is RFC 6839's structured suffix.

Refused with a `MediaTypeSyntaxException`: anything beyond US-ASCII, a repeated parameter, a parameter with no
value, and a media range (`text/*`), which is `Accept`'s pattern over media types and not one. Its `reason()` is a
code saying what is wrong, its `index()` where in the text, and both are the contract; `detail()` is a sentence for a
person, whose words may change. `MediaType.isRestrictedName` judges a type, subtype or suffix on its own.

A configured parser also refuses a media type its options do not admit: one with parameters, a top-level type not
listed, or a subtype that neither is nor ends `+` and a structured suffix listed. That refusal is a
`MediaTypeConstraintException`, a different type, whose `constraint()` names the option and `mediaType()` is the
value refused.

## Use

```java
MediaType type = MediaType.parse("Text/HTML; Charset=\"UTF-8\"");       // MediaTypeSyntaxException if not
type.type();                                                             // "text"
type.parameters();                                                       // {charset=utf-8}
type.toString();                                                         // "text/html;charset=utf-8"
MediaType.parse("application/ld+json").suffix();                         // Optional[json]
Optional<MediaType> maybe = MediaType.tryParse(text);                    // empty if not
boolean isOne = MediaType.isValid(text);
```

A configured parser reads as `MediaType.parse` does and judges what it read against its options:

```java
MediaTypeParser json = MediaType.parser().allowParameters(false).types("application").suffixes("json").build();
json.parse("application/ld+json");                                       // a MediaType
json.tryParse("application/xml");                                        // Optional.empty(): no json suffix
json.parse("text/html");                                                 // MediaTypeConstraintException: TYPE
json.violation(MediaType.parse("application/json;q=1"));                 // Optional[PARAMETERS]
```

`MediaTypeParser.ANY` is the parser with no option set. A parser is immutable and safe to share between threads.

## The caller's functions

The library scans and judges; the caller can decide what is built. A parser's `parse(text, value, refusal)` takes a
`MediaTypeValue<T>`, which makes the result from the text and the ranges of its components (the type is
`[from, slash)`, the subtype `[slash + 1, subtypeEnd)`, the parameters `[subtypeEnd, to)`), and a
`MediaTypeRefusal<T>`, which answers text that is not a media type (with the reason and the index
`MediaTypeSyntaxException` would carry) or one the options refuse (with the constraint and the same ranges). Each
receives the text and the range given, so a function that captures nothing serves every call. A refusal returns the
result or throws; what it returns is not judged again. The text and the options are judged in place before the value
function is called, so a refused media type is never built. `parse(text)` is this form with `MediaType::of` and
`MediaTypeRefusal.throwing()`; `tryParse`, `isValid` and `violation` take no function and state what the options
admit.

`MediaTypeRefusal` is functional on `syntax`: `constraint` throws the `MediaTypeConstraintException` `parse` throws
unless overridden, so a caller of a parser with no option set writes one lambda. `MediaTypeSyntaxException.detail`
words a refusal from the arguments `syntax` receives, for a caller that leads with its own subject and builds no
exception of the library's. `MediaType.of` judges the components again as it builds, so no arguments a parse would
not give make a media type.

```java
// The caller's own exception: one exception per refusal, not two.
MediaType type = json.parse(text, MediaType::of, (t, from, to, reason, index) -> {
    throw new BadRequest("not a media type: it " + MediaTypeSyntaxException.detail(t, from, to, reason, index));
});

// An interned value: the instance held, where the text names it.
MediaTypeValue<MediaType> interned = (t, from, to, slash, subtypeEnd) -> subtypeEnd == to
        && t.subSequence(from, to).toString().equalsIgnoreCase("application/json") ? JSON
        : MediaType.of(t, from, to, slash, subtypeEnd);

// Bound once: an immutable reader, safe to share where its functions are.
MediaTypeReader<MediaType> reader = json.reader(MediaType::of, MediaTypeRefusal.throwing());
MediaType read = reader.read(buffer, from, to);
```

## What a parse allocates

Bytes allocated per call, for the input named. **Beyond the value** is what a successful call allocates and drops:
its bytes less the bytes of building the same value directly, over fresh copies of the same strings. A `tryParse`'s
`Optional` (16 bytes) is counted beyond the value. For a form that returns a `boolean`, the figure is everything it
allocates. A thrown refusal is the exception, its message and its stack trace, most of it the stack trace, which
grows with the caller's stack: these were measured with the parse called from a frame 93 deep.

| Entry point | Returns | Beyond the value, on success | Refusal, throwing | Refusal, not throwing |
|---|---|---|---|---|
| `MediaType.parse` of `text/html;charset=utf-8` | `MediaType` (336) | 0 | 2,928, `text/html;charset` | |
| `MediaType.parse` of `application/json` | `MediaType` (208) | 0 | | |
| `MediaType.parse` of `Text/HTML; Charset="UTF-8"` | `MediaType` (336) | 248: the strings read before folding, and the quoted value's `StringBuilder` | | |
| `MediaType.parse` of a `StringBuilder` holding `text/html;charset=utf-8` | `MediaType` (336) | 0 | | |
| `MediaType.tryParse` | `Optional<MediaType>` | 16: the `Optional` | | 0 |
| `MediaType.isValid` | `boolean` | 0 | | 0 |
| `MediaType.isValid` of `text/plain;a=1;b=2` | `boolean` | 304: the names read, held to find a repeat | | 320, `text/plain;a=1;A=2` |
| `MediaTypeParser.ANY.parse` | `MediaType` (336) | 0 | 2,928 | |
| `MediaTypeParser.ANY.tryParse` | `Optional<MediaType>` | 16 | | 0 |
| `MediaTypeParser.ANY.isValid` | `boolean` | 0 | | 0 |
| no parameters, `types("application")`, `suffixes("json")`: `.parse` of `application/ld+json` | `MediaType` (208) | 0 | 2,928, `text/html;charset`; 3,400, `application/xml`, a `MediaTypeConstraintException` | |
| the same parser, `.tryParse` | `Optional<MediaType>` | 16 | | 0 |
| the same parser, `.isValid` | `boolean` | 0 | | 0 |

The caller's functions, per call (`MediaTypeParser.ANY`'s and the configured parser's) and bound once (that parser's
`reader(value, refusal).read`), each measured whole, ranged and over a `StringBuilder`; `application/xml` is the
constraint refusal. A held value or sentinel is a `MediaType` the function holds in a static field, and the functions
capture nothing.

| Functions | On success | Refusal of the text | Refusal by a constraint |
|---|---|---|---|
| `MediaType::of`, `MediaTypeRefusal.throwing()` | the `MediaType`, nothing beyond | 2,928 | 3,400 |
| a value function returning a held `MediaType`, a refusal returning a held sentinel | 0 | 0; 320 for `text/plain;a=1;A=2` | 0 |

The text is read by index, judged in place, and copied only into the strings of the value built, so a whole text, a
range `[from, to)` and a `CharSequence` that is not a `String` cost the same. Text already in lowercase and unquoted
allocates nothing beyond the value; folding and unquoting build new strings. A media type with a second parameter
holds the names read so far, folded, so that a repeat is found without reading the parameters again.

Measured on JDK 25.0.2 (Oracle HotSpot, 64-bit, arm64), with compressed oops and class pointers and without compact
object headers, **in the interpreter** (`-Xint`). The interpreter allocates exactly what the bytecode does, the same
on every run; compiled code only allocates less, because C2 removes some objects at some call sites and not at
others. So each figure is the most a call allocates.

`MediaTypeParseAllocationTest` holds every figure, asserting zero where it is zero and otherwise a ceiling a quarter
above it. `./gradlew :ltr8-http:parseAllocation` runs it, and `test` runs it.
