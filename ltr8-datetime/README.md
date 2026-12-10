# ltr8-datetime

ltr8-datetime reads and writes the dates and times of [RFC 3339](https://www.rfc-editor.org/rfc/rfc3339) --
`full-date`, `full-time` and `date-time` -- and the two spans cut from its Appendix A `duration`, to and from
`java.time`'s values: `LocalDate`, `OffsetTime`, `OffsetDateTime`, `Duration` and `Period`. It defines no value type of
its own. `Dates`, `Times`, `DateTimes`, `Durations` and `Periods` read the text strictly and write it; a configured
parser also judges the value against bounds, a grid of fractional seconds and, for a span, a step.

## Requirements

- The source is Java 21 and compiles with `--release 21`. This build compiles it with JDK 25, so its jar needs
  Java 25.
- JPMS module `io.ltr8.datetime`, exporting `io.ltr8.datetime`.
- No dependencies.

## What it reads, and what it refuses

**A date, a time and a date-time are RFC 3339's form and nothing else**, read by the library's own scanner rather
than by `java.time`'s parsers, which take ISO 8601's wider forms, a signed or five-digit year among them. A date is
`YYYY-MM-DD`; a time is `HH:MM:SS`, an optional fraction of one to nine digits, and an offset, `Z`, `z` or `±HH:MM`,
which is required; a date-time is the two joined by `T` or `t`, never a space. A field out of its range, month 13 or
the 30th of February, is refused with the rest, by a `DateTimeSyntaxException` that names a reason and the index of
the first character out of place.

What the host cannot hold is refused, never approximated, each with a reason of its own:

- **A leap second**, second `60`: `LocalTime` has no 61st second, and `java.time` smooths a leap second away rather
  than naming it.
- **A fraction finer than a nanosecond**, more than nine digits, whatever the digits are: refused, not rounded.

**An offset is kept as written to `-18:00` and `+18:00`, the range `ZoneOffset` holds.** RFC 3339 admits any offset
to `±23:59`; one beyond eighteen hours is read to the same instant at UTC, losing only its spelling:
`21:30:00+20:00` is `01:30:00Z`. `-00:00`, which RFC 3339 reserves for an unknown local offset, reads as `+00:00`.

**A span is one of the two cuts XML Schema 1.1 Part 2 makes of ISO 8601's duration**, because a month has no fixed
number of seconds:

- **A duration** is `dayTimeDuration`'s cut (§3.4.27), a signed number of seconds: `-`, `P`, then a week `nW`
  standing alone, or a day `nD` and a time part `T` with `nH`, `nM` and `nS` in that order, any of them left out;
  only the seconds carry a fraction. `P1M` is refused: a minute is `PT1M`, and a month is a period. Its magnitude is
  at most 2<sup>63</sup> - 1 nanoseconds, about 292 years, though `Duration` holds more.
- **A period** is `yearMonthDuration`'s cut (§3.4.26), a signed number of months: `-`, `P`, then `nY`, `nM` or both,
  with no fraction. Its months lie within an `int`. A week, a day and a time part are refused.

`Durations` and `Periods` state each form exactly against RFC 3339 and XML Schema. A span's refusal is a
`SpanSyntaxException`, with a reason and an index.

## What it writes, and what it refuses

`text` writes what `parse` reads back to an equal value, with each fraction in the fewest digits that state it:

| Value | Written | Refused with a `…TextException`, the value having no text of the form |
|---|---|---|
| `LocalDate` | `2026-01-31` | a year outside `0000` to `9999` |
| `OffsetTime` | `10:15:30.25+05:30`; an offset of zero as `Z` | an offset with a seconds component |
| `OffsetDateTime` | `2026-01-31T10:15:30.25Z` | either of the above |
| `Duration` | `PT25H30M0.5S`: hours carry the days, so `P3W` is `PT504H`; zero is `PT0S` | a magnitude past 2<sup>63</sup> - 1 ns |
| `Period` | `P1Y6M`: years carry every twelve months; zero is `P0M` | days, or months outside an `int` |

## Use

```java
LocalDate day = Dates.parse("2026-01-31");                                // DateTimeSyntaxException if not
Optional<OffsetDateTime> at = DateTimes.tryParse(text);
boolean isOne = Times.isValid(buffer, from, to);                          // a range of a larger CharSequence
Duration elapsed = Durations.parse("PT1H30M");                            // SpanSyntaxException if not
String written = Periods.text(Period.ofMonths(18));                       // "P1Y6M"
```

A configured parser admits only the values within its bounds, on its grid or step, and refuses the rest with the
format's constraint exception, `DateConstraintException` to `PeriodConstraintException`:

```java
DurationParser slot = Durations.parser().min(Duration.ZERO).max(Duration.ofHours(8))
        .multipleOf(Duration.ofMinutes(15)).build();
slot.parse("PT1H45M");                                                   // a Duration
slot.tryParse("PT1H50M");                                                // Optional.empty(): off the step
TimeParser millis = Times.parser().fractionDigits(3).build();
millis.isValid("10:15:30.0001Z");                                        // false: finer than a millisecond
```

`DateParser.ANY` and its siblings are the parsers with no option set. A parser is immutable and safe to share between
threads. A builder refuses options that admit no value.

## What a parse allocates

Bytes allocated per call, for `2026-01-31`, `10:15:30.25+05:30`, `2026-01-31T10:15:30.25+05:30`, `P1DT1H30M0.5S`
and `P1Y6M`, each refused with one character out of place or one field out of range. **Beyond the value** is what a
successful call allocates and drops: its bytes less those of the value built directly. A `tryParse`'s `Optional`
(16 bytes) is counted beyond the value. For a form that returns a `boolean`, the figure is everything it allocates.
A thrown refusal is the exception, its message and its stack trace, most of it the stack trace, which grows with the
caller's stack: these were measured with the parse called from a frame 93 deep.

The text is read by index and never copied short of a refusal, so a whole text, a range `[from, to)` and a
`CharSequence` that is not a `String` cost the same; each is measured, and each gives the figure in its row.

| Entry point | Returns | Beyond the value, on success | Refusal, throwing | Refusal, not throwing |
|---|---|---|---|---|
| `Dates.parse`, `DateParser.ANY.parse` | `LocalDate` (24) | 0 | 3,280 | |
| `Dates.tryParse` and `ANY`'s | `Optional<LocalDate>` | 16: the `Optional` | | 0 |
| `Dates.isValid` and `ANY`'s | `boolean` | 24: the date, built and dropped | | 0 |
| a bounded `DateParser`, `.parse` | `LocalDate` (24) | 0 | 3,200, outside its bounds | |
| the same parser, `.tryParse` / `.isValid` | | 16 / 24 | | 24: the date judged and refused |
| `Times.parse`, `TimeParser.ANY.parse` | `OffsetTime` (48) | 0 | 3,208 | |
| `Times.tryParse` and `ANY`'s | `Optional<OffsetTime>` | 16 | | 0 |
| `Times.isValid` and `ANY`'s | `boolean` | 48 | | 0 |
| a bounded `TimeParser`, `.parse` | `OffsetTime` (48) | 0 | 3,224 | |
| the same parser, `.tryParse` / `.isValid` | | 16 / 48 | | 48 |
| `DateTimes.parse`, `DateTimeParser.ANY.parse` | `OffsetDateTime` (96) | 0 | 3,216 | |
| `DateTimes.tryParse` and `ANY`'s | `Optional<OffsetDateTime>` | 16 | | 0 |
| `DateTimes.isValid` and `ANY`'s | `boolean` | 96 | | 0 |
| a bounded `DateTimeParser`, `.parse` | `OffsetDateTime` (96) | 0 | 3,360 | |
| the same parser, `.tryParse` / `.isValid` | | 16 / 96 | | 96 |
| `Durations.parse`, `DurationParser.ANY.parse` | `Duration` (24) | 0 | 3,200 | |
| `Durations.tryParse` and `ANY`'s | `Optional<Duration>` | 16 | | 0 |
| `Durations.isValid` and `ANY`'s | `boolean` | 24 | | 0 |
| a configured `DurationParser`, `.parse` | `Duration` (24) | 0 | 3,232, off its step | |
| the same parser, `.tryParse` / `.isValid` | | 16 / 24 | | 24 |
| `Periods.parse`, `PeriodParser.ANY.parse` | `Period` (24) | 0 | 3,320 | |
| `Periods.tryParse` and `ANY`'s | `Optional<Period>` | 16 | | 0 |
| `Periods.isValid` and `ANY`'s | `boolean` | 24 | | 0 |
| a configured `PeriodParser`, `.parse` | `Period` (24) | 0 | 3,200, off its step | |
| the same parser, `.tryParse` / `.isValid` | | 16 / 24 | | 24 |

`text` allocates the `String` it returns and, beyond it, the `char[]` the text is built in: 40 bytes for the date,
56 for the time, 72 for the date-time, 40 for the duration and 32 for the period above.

Measured on JDK 25.0.2 (Oracle HotSpot, 64-bit, arm64), with compressed oops and class pointers and without compact
object headers, **in the interpreter** (`-Xint`). The interpreter allocates exactly what the bytecode does, the same
on every run; compiled code only allocates less, because C2's escape analysis removes an object, such as the value
`isValid` drops, at some call sites and not at others. So each figure is the most a call allocates.

`DateTimeParseAllocationTest` and `SpanParseAllocationTest` hold every figure, asserting zero where it is zero and
otherwise a ceiling a quarter above it. `./gradlew :ltr8-datetime:parseAllocation` runs them, and `test` runs them.
