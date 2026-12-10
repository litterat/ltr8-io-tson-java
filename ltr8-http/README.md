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

A configured parser reads as `MediaType.parse` does and then judges the value against its options:

```java
MediaTypeParser json = MediaType.parser().allowParameters(false).types("application").suffixes("json").build();
json.parse("application/ld+json");                                       // a MediaType
json.tryParse("application/xml");                                        // Optional.empty(): no json suffix
json.parse("text/html");                                                 // MediaTypeConstraintException: TYPE
json.violation(MediaType.parse("application/json;q=1"));                 // Optional[PARAMETERS]
```

`MediaTypeParser.ANY` is the parser with no option set. A parser is immutable and safe to share between threads.

## What a parse allocates

Bytes allocated per call, for the input named. **Beyond the value** is what a successful call allocates and drops:
its bytes less the bytes of building the same value directly, over fresh copies of the same strings. A `tryParse`'s
`Optional` (16 bytes) is counted beyond the value. For a form that returns a `boolean`, the figure is everything it
allocates. A thrown refusal is the exception, its message and its stack trace, most of it the stack trace, which
grows with the caller's stack: these were measured with the parse called from a frame 93 deep.

| Entry point | Returns | Beyond the value, on success | Refusal, throwing | Refusal, not throwing |
|---|---|---|---|---|
| `MediaType.parse` of `text/html;charset=utf-8` | `MediaType` (336) | 0 | 3,144, `text/html;charset` | |
| `MediaType.parse` of `application/json` | `MediaType` (208) | 0 | | |
| `MediaType.parse` of `Text/HTML; Charset="UTF-8"` | `MediaType` (336) | 248: the strings read before folding, and the quoted value's `StringBuilder` | | |
| `MediaType.parse` of a `StringBuilder` holding `text/html;charset=utf-8` | `MediaType` (336) | 64: the copy of the text | | |
| `MediaType.tryParse` | `Optional<MediaType>` | 16: the `Optional` | | 216: the type, subtype and parameter name read, the parameter map, and the refusal |
| `MediaType.isValid` | `boolean` | 336: the value, built and dropped | | 216 |
| `MediaTypeParser.ANY.parse` | `MediaType` (336) | 0 | 3,144 | |
| `MediaTypeParser.ANY.tryParse` | `Optional<MediaType>` | 32: the `Optional` and the judging lambda | | 232 |
| `MediaTypeParser.ANY.isValid` | `boolean` | 336 | | 216 |
| no parameters, `types("application")`, `suffixes("json")`: `.parse` of `application/ld+json` | `MediaType` (208) | 32: the iterator over the suffixes | 3,144, `text/html;charset`; 3,432, `application/xml`, a `MediaTypeConstraintException` | |
| the same parser, `.tryParse` | `Optional<MediaType>` | 64 | | 232; 272 for `application/xml`, the value judged and refused |
| the same parser, `.isValid` | `boolean` | 240 | | 216; 240 for `application/xml` |

The parse reads the `String` the text converts to: a `String` is not copied, and a sequence that is not one is
copied once and dropped. Text already in lowercase and unquoted allocates nothing beyond the value; folding and
unquoting build new strings. Each form that does not throw reads the text as `parse` does, so `isValid` builds the
value it answers for, and a refusal what was read before it.

Measured on JDK 25.0.2 (Oracle HotSpot, 64-bit, arm64), with compressed oops and class pointers and without compact
object headers, **in the interpreter** (`-Xint`). The interpreter allocates exactly what the bytecode does, the same
on every run; compiled code only allocates less, because C2 removes some objects at some call sites and not at
others. So each figure is the most a call allocates.

`MediaTypeParseAllocationTest` holds every figure, asserting zero where it is zero and otherwise a ceiling a quarter
above it. `./gradlew :ltr8-http:parseAllocation` runs it, and `test` runs it.
