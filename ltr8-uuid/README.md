# ltr8-uuid

ltr8-uuid reads and examines UUIDs, the Universally Unique Identifiers of
[RFC 9562](https://www.rfc-editor.org/rfc/rfc9562): values of 128 bits, written as 32 hexadecimal digits in five
groups. The value is `java.util.UUID`, and the library defines no type of its own; `Uuids` holds the functions
`UUID` lacks: text read strictly, the 16 octets both ways, their order, the variant as a family, the version where
the variant gives one, and the time a time-based UUID carries. It makes no UUID: there is no clock, no randomness and
no hashing here.

## Requirements

- The source is Java 21 and compiles with `--release 21`. This build compiles it with JDK 25, so its jar needs
  Java 25.
- JPMS module `io.ltr8.uuid`, exporting `io.ltr8.uuid`.
- No dependencies.

## What it reads, and what it refuses

The text is RFC 9562's one form: exactly 36 characters, groups of 8, 4, 4, 4 and 12 hexadecimal digits in either
case, separated by single hyphens. Braces, a `urn:uuid:` prefix, the digits without hyphens, a space before or
after, a group shorter or longer than its place, and a digit of another script are refused with a
`UuidSyntaxException` naming the first character out of place. `UUID.fromString` accepts some of those, `1-2-3-4-5`
among them.

## Use

```java
UUID id = Uuids.parse("017F22E2-79B0-7CC3-98C4-DC0C0C07398F");          // UuidSyntaxException if not
Optional<UUID> maybe = Uuids.tryParse(text);
boolean isOne = Uuids.isValid(buffer, from, to);                         // a range of a larger CharSequence

Uuids.version(id);                                                        // OptionalInt[7]
Uuids.unixMillis(id);                                                     // OptionalLong[1645557742000]
Uuids.timestampInstant(id);                                               // Optional[2022-02-22T19:22:22Z]
```

A configured parser admits only some variants or versions, and refuses the rest with a `UuidConstraintException`:

```java
UuidParser timeOrdered = Uuids.parser().versions(7).build();
timeOrdered.parse("017f22e2-79b0-7cc3-98c4-dc0c0c07398f");                // a UUID
timeOrdered.tryParse("919108f7-52d1-4320-9bac-f847db4148a8");             // Optional.empty(): version 4
```

`UuidParser.ANY` is the parser with no option set. A parser is immutable and safe to share between threads.

Options no parser can be built with are judged without building: `validate` calls the caller's `UuidOptionRefusal`
once for each violation, with the option, what is wrong with it, the other option where two conflict, and the
version out of range, so the caller words its own refusal from the values it set. Every violation is reported, a
version outside 0 to 15 first, in the order given, then `versions` with `variants` that lack `IETF`. `build()` is
`validate` with a refusal that throws `IllegalArgumentException` at the first.

```java
List<String> wrong = new ArrayList<>();
Uuids.parser().variants(UuidVariant.NCS_COMPATIBLE).versions(4, 16).validate((option, violation, other, value) ->
        wrong.add(switch (violation) {
            case OUT_OF_RANGE -> "no UUID has version " + value;
            case CONFLICT -> option + " conflicts with " + other;
        }));
// [no UUID has version 16, VERSIONS conflicts with VARIANTS]
```

## The caller's functions

The library scans and judges; the caller can decide what is built. `parse(text, value, refusal)` takes a
`UuidValue<T>`, which makes the result from the UUID's two 64-bit halves, and a `UuidRefusal<T>`, which answers text
not of the form (with the reason and the index `UuidSyntaxException` would carry) or a UUID the options refuse (with
the constraint and the two halves). Each receives the text and the range given, so a function that captures nothing
serves every call. A refusal returns the result or throws; what it returns is not judged again. The options are
judged before the value function is called, so a refused UUID is never built. `parse(text)` is this form with
`UUID::new` and `UuidRefusal.throwing()`; `tryParse`, `isValid` and `violation` take no function and state what the
options admit.

Use it to throw an exception of your own without the library's being built first, to return values you already hold,
or to read many texts through one parser with the functions bound once:

```java
// The caller's own exception: one exception per refusal, not two.
UuidRefusal<UUID> mine = new UuidRefusal<>() {
    public UUID syntax(CharSequence text, int from, int to, UuidSyntaxException.Reason reason, int index) {
        throw new BadRequest("not a UUID at " + index);
    }
    public UUID constraint(CharSequence text, int from, int to, UuidConstraintException.Constraint constraint,
            long most, long least) {
        throw new BadRequest("not a version 7 UUID");
    }
};
UUID id = timeOrdered.parse(text, UUID::new, mine);

// An interned value: the nil UUID is the instance held, and nothing is allocated for it.
UUID same = Uuids.parse(text, (most, least) -> most == 0 && least == 0 ? Uuids.NIL : new UUID(most, least),
        UuidRefusal.throwing());

// Bound once: an immutable reader, safe to share where its functions are.
UuidReader<UUID> reader = timeOrdered.reader(UUID::new, mine);
UUID read = reader.read(buffer, from, to);
```

`UuidRefusal.throwing()` throws `UuidSyntaxException` and `UuidConstraintException` exactly as `parse` does, so a
caller with a value function of its own keeps the library's exceptions.

## What a parse allocates

Bytes allocated per call, for `919108f7-52d1-4320-9bac-f847db4148a8`, refused with its last digit a `g`. **Beyond the
value** is what a successful call allocates and drops: its bytes less those of `new UUID(most, least)`. A
`tryParse`'s `Optional` (16 bytes) is counted beyond the value. For a form that returns a `boolean`, the figure is
everything it allocates. A thrown refusal is the exception, its message and its stack trace, most of it the stack
trace, which grows with the caller's stack: these were measured with the parse called from a frame 93 deep.

The text is read by index and never copied short of a refusal, so a whole text, a range `[from, to)` and a
`CharSequence` that is not a `String` cost the same; each is measured.

| Entry point | Returns | Beyond the value, on success | Refusal, throwing | Refusal, not throwing |
|---|---|---|---|---|
| `Uuids.parse` | `UUID` (32) | 0 | 3,176 | |
| `Uuids.tryParse` | `Optional<UUID>` | 16: the `Optional` | | 0 |
| `Uuids.isValid` | `boolean` | 0 | | 0 |
| `UuidParser.ANY.parse` | `UUID` (32) | 0 | 3,176 | |
| `UuidParser.ANY.tryParse` | `Optional<UUID>` | 16 | | 0 |
| `UuidParser.ANY.isValid` | `boolean` | 0 | | 0 |
| `versions(4, 7)` parser, `.parse` | `UUID` (32) | 0 | 3,104, version 1's `c232ab00-9414-11ec-b3c8-9f6bdeced846` | |
| the same parser, `.tryParse` | `Optional<UUID>` | 16 | | 0 |
| the same parser, `.isValid` | `boolean` | 0 | | 0 |

The caller's functions, per call (`Uuids.parse(text, value, refusal)` and the `versions(4, 7)` parser's) and bound
once (that parser's `reader(value, refusal).read`), each measured whole, ranged and over a `StringBuilder`; the
version-1 text is the constraint refusal. A held value or sentinel is a `UUID` the function holds in a static field,
and the functions capture nothing.

| Functions | On success | Refusal of the text | Refusal by a constraint |
|---|---|---|---|
| `UUID::new`, `UuidRefusal.throwing()` | the `UUID` (32), nothing beyond | 3,176 | 3,104 |
| a value function returning a held `UUID`, a refusal returning a held sentinel | 0 | 0 | 0 |

Measured on JDK 25.0.2 (Oracle HotSpot, 64-bit, arm64), with compressed oops and class pointers and without compact
object headers, **in the interpreter** (`-Xint`). The interpreter allocates exactly what the bytecode does, the same
on every run; compiled code only allocates less, because C2's escape analysis removes an object, such as the
`Optional` a `tryParse` returns, at some call sites and not at others. So each figure is the most a call allocates.

`UuidParseAllocationTest` holds every figure, asserting zero where it is zero and otherwise a ceiling a quarter above
it. `./gradlew :ltr8-uuid:parseAllocation` runs it, and `test` runs it.
