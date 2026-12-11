# ltr8-uuid

ltr8-uuid reads and examines UUIDs, the Universally Unique Identifiers of
[RFC 9562](https://www.rfc-editor.org/rfc/rfc9562): values of 128 bits, written as 32 hexadecimal digits in five
groups. The value is `java.util.UUID`, and the library defines no type of its own; `Uuids` holds the functions
`UUID` lacks: text read strictly, the 16 octets both ways, their order, the variant as a family, the version where
the variant gives one, and the time a time-based UUID carries. It makes no UUID: there is no clock, no randomness and
no hashing here.

## Requirements

- Java 21: the jar is compiled with `--release 21`.
- JPMS module `io.ltr8.uuid`, exporting `io.ltr8.uuid`.
- No dependencies.

## What it reads, and what it refuses

The text is RFC 9562's one form: exactly 36 characters, groups of 8, 4, 4, 4 and 12 hexadecimal digits in either
case, separated by single hyphens. Braces, a `urn:uuid:` prefix, the digits without hyphens, a space before or
after, a group shorter or longer than its place, and a digit of another script are refused with a
`UuidSyntaxException` naming the first character out of place, or for a text whose every character up to the 36th
is in place, `LENGTH` at its 37th character or at the end of a text that is short. `UUID.fromString` accepts some of
those, `1-2-3-4-5` among them.

Text is a `CharSequence`, or ASCII or UTF-8 octets in a `byte[]`, either read whole or over a range `[from, to)` of a
larger buffer, and every index is into the caller's own buffer. Over octets an index counts octets; every one before
the refused character is ASCII, so it counts characters too.

The 16 octets are in RFC 9562's order, network order, the most significant first, the order of the text's digits.
Microsoft's mixed-endian GUID order, which reverses the octets of each of the first three groups, is not provided.

## Use

```java
UUID id = Uuids.parse("017F22E2-79B0-7CC3-98C4-DC0C0C07398F");          // UuidSyntaxException if not
Optional<UUID> maybe = Uuids.tryParse(text);
boolean isOne = Uuids.isValid(buffer, from, to);                         // a range of a larger CharSequence
UUID fromOctets = Uuids.parse(utf8, from, to);                            // a range of a byte[], read in place

int end = Uuids.writeText(id.getMostSignificantBits(), id.getLeastSignificantBits(), out, at);  // 36 octets at `at`
Uuids.writeText(most, least, builder);                                    // appended, lower case, no String made
end = Uuids.toBytes(id, out, end);                                        // the 16 octets at `end`
UUID again = Uuids.ofBytes(out, end - 16);

Uuids.version(id);                                                        // OptionalInt[7]
Uuids.unixMillis(id);                                                     // OptionalLong[1645557742000]
Uuids.timestampInstant(id);                                               // Optional[2022-02-22T19:22:22Z]
```

`writeText` writes RFC 9562's form in lower case, as `UUID.toString` does, from the two halves, so a caller holding
them builds no `UUID` to write one. Each writer into a `byte[]` returns the index after what it wrote, and refuses an
array too short from the offset with an `IndexOutOfBoundsException` before writing anything; a `StringBuilder` grows.

A configured parser admits only some variants or versions, and refuses the rest with a `UuidConstraintException`:

```java
UuidParser timeOrdered = Uuids.parser().versions(7).build();
timeOrdered.parse("017f22e2-79b0-7cc3-98c4-dc0c0c07398f");                // a UUID
timeOrdered.tryParse("919108f7-52d1-4320-9bac-f847db4148a8");             // Optional.empty(): version 4
```

`UuidParser.ANY` is the parser with no option set. An option set is the set it holds: an unset `variants` or
`versions` admits every UUID, and an empty one admits none, so no parser is built with it. A refusal names the option
that refused: `variants` first, then `versions`, which refuses a UUID of a variant other than `IETF`, that variant
alone having a version. A parser is immutable and safe to share between threads.

Options no parser can be built with are judged without building: `validate` calls the caller's `UuidOptionRefusal`
once for each violation, with the option, what is wrong with it, the other option where two conflict, and the
version out of range, so the caller words its own refusal from the values it set. Every violation is reported: an
empty `variants`, then an empty `versions`, then a version outside 0 to 15, in the order given, then `versions` with
`variants` that lack `IETF`. `build()` is
`validate` with a refusal that throws `IllegalArgumentException` at the first.

```java
List<String> wrong = new ArrayList<>();
Uuids.parser().variants(UuidVariant.NCS_COMPATIBLE).versions(4, 16).validate((option, violation, other, value) ->
        wrong.add(switch (violation) {
            case EMPTY -> option + " admits nothing";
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
caller with a value function of its own keeps the library's exceptions. `constraint` throws the same unless it is
overridden, so where the parser has no option set, and refuses no UUID, the refusal is a lambda of `syntax` alone:

```java
UUID orNil = Uuids.parse(text, UUID::new, (refused, start, end, reason, index) -> Uuids.NIL);
```

Over octets the refusal is handed them as a `CharSequence` whose every character is the octet of its value, made
only for a refusal and only for the caller's own function.

## What a parse allocates

Bytes allocated per call, for `919108f7-52d1-4320-9bac-f847db4148a8`, refused with its last digit a `g`. **Beyond the
value** is what a successful call allocates and drops: its bytes less those of `new UUID(most, least)`. A
`tryParse`'s `Optional` (16 bytes) is counted beyond the value. For a form that returns a `boolean`, the figure is
everything it allocates. A thrown refusal is the exception, its message and its stack trace, most of it the stack
trace, which grows with the caller's stack: these were measured with the parse called from a frame 93 deep.

The text is read by index and never copied short of a refusal, so a whole text, a range `[from, to)`, a
`CharSequence` that is not a `String` and a range of octets cost the same on success; each is measured.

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
| `Uuids.parse(byte[], from, to)`, `UuidParser.parse(byte[], from, to)` | `UUID` (32) | 0 | 3,192; by a constraint 3,120 | |
| `tryParse(byte[], from, to)`, either | `Optional<UUID>` | 16 | | 0 |
| `isValid(byte[], from, to)`, either | `boolean` | 0 | | 0 |

A refusal thrown over octets costs 16 bytes more, the `CharSequence` it is handed. What is written into the caller's
buffer allocates nothing: `writeText` into a `byte[]`, `writeText` into a `StringBuilder` with room for the 36
characters, and `toBytes(uuid, destination, offset)`; `ofBytes(octets, offset)` allocates the `UUID` alone.

The caller's functions, per call (`Uuids.parse(text, value, refusal)` and the `versions(4, 7)` parser's) and bound
once (that parser's `reader(value, refusal).read`), each measured whole, ranged, over a `StringBuilder` and over a
range of octets; the version-1 text is the constraint refusal. A held value or sentinel is a `UUID` the function
holds in a static field, and the functions capture nothing.

| Functions | On success | Refusal of the text | Refusal by a constraint |
|---|---|---|---|
| `UUID::new`, `UuidRefusal.throwing()` | the `UUID` (32), nothing beyond | 3,176; over octets 3,192 | 3,104; over octets 3,120 |
| a value function returning a held `UUID`, a refusal returning a held sentinel | 0 | 0; over octets 16 | 0; over octets 16 |

Measured on JDK 25.0.2 (Oracle HotSpot, 64-bit, arm64), with compressed oops and class pointers and without compact
object headers, **in the interpreter** (`-Xint`). The interpreter allocates exactly what the bytecode does, the same
on every run; compiled code only allocates less, because C2's escape analysis removes an object, such as the
`Optional` a `tryParse` returns, at some call sites and not at others. So each figure is the most a call allocates.

`UuidParseAllocationTest` holds every figure, asserting zero where it is zero and otherwise a ceiling a quarter above
it. `./gradlew :ltr8-uuid:parseAllocation` runs it, and `test` runs it.

## Speed

Every form reads the exact 36-character form first: the four hyphens, then the 32 digits through a table of
ASCII's hexadecimal digits. Anything that is not exactly that falls back to the scan of one character at a time,
which alone names a refusal's reason and index. `UUID.fromString` is not used: it takes a `String` alone, it builds
a `UUID` a caller's value function may not want, and off its own fast path it is lenient, taking
`+1234567-89ab-cdef-0123-456789abcdef`, so its answer is not this grammar's.

Nanoseconds a call, median of 14 timed runs over two JVMs, cycling through 1,024 distinct version-4 texts, JDK 25.0.2,
Apple M3 Max, JIT warmed, with the JDK's own call beside each where it has one:

| | ns | The JDK's |
|---|---|---|
| `Uuids.parse`, a `String`, a range of one, or a `StringBuilder` | 25 | `UUID.fromString`: 18 |
| `Uuids.tryParse` | 41 | |
| `Uuids.isValid` | 27 | |
| `versions(4, 7)` parser, `.parse` | 25 | |
| `Uuids.parse(text, UUID::new, throwing())` / its bound reader's `.read` | 25 / 26 | |
| `Uuids.parse(byte[], from, to)` / `isValid` / the bound reader's `.read` | 22 / 22 / 23 | |
| `Uuids.writeText` into a `byte[]` | 6.1 | `UUID.toString()`: 7.9 |
| `Uuids.writeText` into a `StringBuilder` | 25 | `append(uuid.toString())`: 9.6 |

The JDK writes a `UUID`'s text into a `String` of its own faster than a `StringBuilder` takes one character at a time,
so `append(uuid.toString())` is quicker where a `String` and the `UUID` it is written from are allocations the
caller can afford.
