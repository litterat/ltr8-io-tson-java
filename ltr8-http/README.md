# ltr8-http

ltr8-http reads the values an HTTP field carries, each to its RFC. It holds one: `MediaType`, an RFC 6838 media type
with its RFC 9110 parameters, such as `text/html;charset=utf-8`.

## Requirements

- Java 21: the jar is compiled with `--release 21`.
- JPMS module `io.ltr8.http`, exporting `io.ltr8.http`.
- No dependencies.

## What it reads, and what it refuses

The type and subtype are RFC 6838 §4.2's `restricted-name`: 1 to 127 characters, counted in code points, the first a
letter or digit. Parameters are RFC 9110 §8.3.1's: `;` with optional whitespace around it, a token name, `=`, and a
token or quoted-string value. The value is the type, the subtype and a map of parameters, so every spelling of one is one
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
json.parse("text/html");                                                 // MediaTypeConstraintException: TYPES
json.violation(MediaType.parse("application/json;q=1"));                 // Optional[ALLOW_PARAMETERS]
```

`MediaTypeParser.ANY` is the parser with no option set. A list is the set it holds: an unset `types` or `suffixes`
admits every media type, and an empty one admits none, so `build()` refuses it. A parser is immutable and safe to
share between threads.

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

// Bound once: an immutable reader, safe to share where its functions are.
MediaTypeReader<MediaType> reader = json.reader(MediaType::of, MediaTypeRefusal.throwing());
MediaType read = reader.read(buffer, from, to);
```

## Held media types

A library reading the same few media types over and over need not build each one again. `HeldMediaTypes` is a
`MediaTypeValue<MediaType>` that holds a fixed set of media types: where the media type a text spells is equal to one
it holds, it returns that instance, compared in place and allocating nothing, and otherwise it builds the value as
`parse` does.

```java
MediaType type = HeldMediaTypes.COMMON.parse("Application/JSON");       // the instance held, nothing allocated
HeldMediaTypes.COMMON.parse(buffer, from, to);                           // the same, over a range
HeldMediaTypes.COMMON.parse("application/hal+json");                     // held by none: what parse returns

// Through a configured parser, per call or bound once, it is a value function like any other.
MediaTypeReader<MediaType> reader = json.reader(HeldMediaTypes.COMMON, MediaTypeRefusal.throwing());

// The caller's own set, built once.
HeldMediaTypes mine = HeldMediaTypes.holding(MediaType.parse("application/vnd.example+json"),
        MediaType.parse("text/plain;format=flowed;charset=utf-8"));
```

**What matches.** A text matches a held media type exactly where `equals` would say so of the value `parse` builds
from it: the type, subtype and parameter names without case, the parameters as a map whatever their order, spacing
and empty separators, a quoted value as its token, and `charset`'s value without case. So
`text/plain; Charset="UTF-8"` returns the held `text/plain;charset=utf-8`, and `text/plain;format=flowed` does not.
A text with parameters can match, because `charset=utf-8` is the parameter HTTP's `Content-Type` most often carries,
and building a media type for `text/html; charset=utf-8` on every response is the cost this exists to remove. The
instance returned is equal to what `parse` returns, with the same `toString()`, components and hash, in every
respect but identity, since a media type holds no trace of how it was spelled.

**What is held.** `HeldMediaTypes.COMMON` holds the media types HTTP APIs and web servers exchange most, each
registered with [IANA](https://www.iana.org/assignments/media-types/) but for `text/event-stream`, which the HTML
standard defines and the registry does not list, and the `charset=utf-8` form of the three that servers commonly
send with it:

`application/atom+xml`, `application/cbor`, `application/x-www-form-urlencoded`, `application/gzip`,
`application/json`, `application/json;charset=utf-8`, `application/ld+json`, `application/octet-stream`,
`application/pdf`, `application/problem+json`, `application/problem+xml`, `application/protobuf`,
`application/xhtml+xml`, `application/xml`, `application/yaml`, `application/zip`, `font/woff2`, `image/avif`,
`image/gif`, `image/jpeg`, `image/png`, `image/svg+xml`, `image/webp`, `multipart/form-data`, `multipart/mixed`,
`multipart/related`, `text/css`, `text/csv`, `text/event-stream`, `text/html`, `text/html;charset=utf-8`,
`text/javascript`, `text/markdown`, `text/plain`, `text/plain;charset=utf-8`, `text/xml`.

A media type in wide use that IANA does not register, `application/x-ndjson` or `application/rss+xml`, is not
held; `holding` takes it.

A body's `multipart/form-data` carries its own `boundary`, so it matches nothing held and is built; the bare one held
is the value a caller names. `holding` takes the caller's own set, of any media types with up to 64 parameters; of
two equal, the first is held, and `mediaTypes()` lists them in the order given.

`HeldMediaTypes.parse` reads a held text without the parser's judgement: a match is a media type by construction,
its type and subtype equal to names held and its parameters read by RFC 9110's grammar, and a text that matches
none goes to the parser. Given to a parser as a value function, it is called after the judgement, as any value
function is, so a configured parser's options are judged first.

## What a parse allocates

Bytes allocated per call, for the input named. **Beyond the value** is what a successful call allocates and drops:
its bytes less the bytes of building the same value directly, over fresh copies of the same strings and with the
empty map and the name `charset` that every value shares. A `tryParse`'s `Optional` (16 bytes) is counted beyond the
value. For a form that returns a `boolean`, the figure is everything it allocates. A thrown refusal is the exception,
its message and its stack trace, most of it the stack trace, which grows with the caller's stack: these were measured
with the parse called from a frame 93 deep.

| Entry point | Returns | Beyond the value, on success | Refusal, throwing | Refusal, not throwing |
|---|---|---|---|---|
| `MediaType.parse` of `text/html;charset=utf-8` | `MediaType` (288) | 0 | 2,928, `text/html;charset` | |
| `MediaType.parse` of `application/json` | `MediaType` (128) | 0 | | |
| `MediaType.parse` of `text/html;charset="utf-8"` | `MediaType` (288) | 0 | | |
| `MediaType.parse` of `Text/HTML; Charset="UTF-8"` | `MediaType` (288) | 144: `Text`, `HTML` and `UTF-8` as read, each copied before it is folded | | |
| `MediaType.parse` of a `StringBuilder` holding `text/html;charset=utf-8` | `MediaType` (288) | 0 | | |
| `MediaType.tryParse` | `Optional<MediaType>` | 16: the `Optional` | | 0 |
| `MediaType.isValid` | `boolean` | 0 | | 0 |
| `MediaType.isValid` of `text/plain;a=1;b=2` | `boolean` | 304: the names read, held to find a repeat | | 320, `text/plain;a=1;A=2` |
| `MediaTypeParser.ANY.parse` | `MediaType` (288) | 0 | 2,928 | |
| `MediaTypeParser.ANY.tryParse` | `Optional<MediaType>` | 16 | | 0 |
| `MediaTypeParser.ANY.isValid` | `boolean` | 0 | | 0 |
| no parameters, `types("application")`, `suffixes("json")`: `.parse` of `application/ld+json` | `MediaType` (128) | 0 | 2,928, `text/html;charset`; 3,400, `application/xml`, a `MediaTypeConstraintException` | |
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

`HeldMediaTypes.COMMON`, through its own `parse` (whole, ranged and over a `StringBuilder`) and as the value function
of `MediaTypeParser.ANY`, of the configured parser and of a reader bound to either:

| Input | On success |
|---|---|
| a media type held, in any spelling: `application/json`, `Application/Problem+JSON`, `Text/HTML; Charset="UTF-8"` | 0 |
| a media type held by none: `application/hal+json`, `text/html;charset=iso-8859-1` | the `MediaType` (128, 296), nothing beyond |

A refusal costs what `parse`'s does.

The text is read by index, judged in place, and copied only into the strings of the value built, so a whole text, a
range `[from, to)` and a `CharSequence` that is not a `String` cost the same. Text already in lowercase, quoted or
not, allocates nothing beyond the value. A type, a subtype, a parameter name other than `charset` or a `charset`
value with a capital in it is copied, then folded into the string kept by `String.toLowerCase`: folding it in an
array instead drops less, and makes the parse slower. A quoted value with a `quoted-pair` is built in an array the
string is copied from. A media type with no parameters holds the one empty map every such value shares, and the name
`charset` is one string in any spelling, so a parse builds neither. A media type with a second parameter holds the
names read so far, folded, so that a repeat is found without reading the parameters again.

Measured on JDK 25.0.2 (Oracle HotSpot, 64-bit, arm64), with compressed oops and class pointers and without compact
object headers, **in the interpreter** (`-Xint`). The interpreter allocates exactly what the bytecode does, the same
on every run; compiled code only allocates less, because C2 removes some objects at some call sites and not at
others. So each figure is the most a call allocates.

`MediaTypeParseAllocationTest` holds every figure, asserting zero where it is zero and otherwise a ceiling a quarter
above it. `./gradlew :ltr8-http:parseAllocation` runs it, and `test` runs it.

## Speed

`HeldMediaTypes.parse` finds the slash and the end of the subtype in one pass, hashing the name without case, and
compares the held candidates in place; a text that matches none is then parsed, so it pays for that pass as well.
Given to a parser as a value function, it is called after the parser's own scan and judgement, so a match saves only
the building of the value, and a miss costs little more than the parse.

Nanoseconds a call, each form in its own JVM, median of 7 timed runs in each of two JVMs, over a range of a larger
`String`, JDK 25.0.2, Apple M3 Max, JIT warmed. Beside them is the table a caller would otherwise write: a
`HashMap<String, MediaType>` of the same media types keyed on their canonical text, `get` of the range's substring,
and `MediaType.parse` of it where that is null.

| Text | `MediaTypeParser.ANY.parse` with `MediaType::of` | `HeldMediaTypes.COMMON.parse` | `ANY.reader(COMMON, throwing()).read` | `HashMap`, then `parse` |
|---|---|---|---|---|
| `application/json` | 52 | 24 | 37 | 12 |
| `Application/JSON` | 66 | 21 | 40 | 71 |
| `text/plain;charset=utf-8` | 99 | 30 | 60 | 11 |
| `text/plain; charset=UTF-8` | 101 | 31 | 62 | 108 |
| `application/hal+json`, held by none | 70 | 82 | 81 | 83 |
| `text/html;charset=iso-8859-1`, held by none | 102 | 128 | 128 | 124 |

A match is two to three times quicker than `parse`, in every spelling. A text held by none costs 10 to 25 ns more
than `parse` through `HeldMediaTypes.parse`, which is the pass that found no match; through a reader, 10 ns more for
a text with no parameters and some 25 ns for one with a parameter whose subtype is held with other parameters. The
`HashMap` is quicker on the canonical spelling, even though each lookup allocates its substring, and slower than
`parse` on any other, which it does not hold: it compares text, and a media type's equality is not the text's.
