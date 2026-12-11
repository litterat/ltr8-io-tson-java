package io.ltr8.datetime;

import io.ltr8.vectors.HubSuite;
import io.ltr8.vectors.HubSuite.Case;
import io.ltr8.vectors.HubSuite.Format;
import io.ltr8.vectors.HubSuite.Refusal;
import java.math.BigInteger;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;
import java.util.function.Supplier;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * The hub's conformance suite ({@code ltr8-datetime/conformance/cases/}). A case of a read format is judged through
 * each entry point of its parser and, where it sets no option, of its facade: the value function, which receives the
 * fields as written, and the {@code java.time} value; whole and over a range; as text and as UTF-8 octets. An accepted
 * case's {@code written} is {@code writeText} of the fields read. A case of a {@code value} is a host value written
 * by {@code text}.
 */
class HubVectorsTest {

    private static final Set<String> BOUNDS = Set.of("min", "exclusive_min", "max", "exclusive_max");
    private static final Map<String, Format> FORMATS = formats();
    /** The most offset, in minutes, a {@code ZoneOffset} holds; a read past it is the instant at UTC. */
    private static final int MOST_OFFSET = 18 * 60;
    private static final BigInteger NANOS = BigInteger.valueOf(1_000_000_000);

    // Text about a range, so that a refusal's index is seen to count from the start of the caller's buffer, and a
    // read that ran past the range would meet a digit.
    private static final String BEFORE = "xyz";
    private static final String AFTER = "00";

    private static Map<String, Format> formats() {
        Map<String, Boolean> dateTime = indexed(DateTimeSyntaxException.Reason.values(), true);
        Map<String, Boolean> span = indexed(SpanSyntaxException.Reason.values(), true);
        Set<String> fraction = with(BOUNDS, "fraction_digits");
        Set<String> step = with(fraction, "multiple_of");
        Set<String> periodOptions = with(BOUNDS, "multiple_of");
        return Map.of(
                "date", new Format(BOUNDS, writes(dateTime, "YEAR"), BOUNDS),
                "time", new Format(fraction, dateTime, fraction),
                "date-time", new Format(fraction, writes(dateTime, "YEAR"), fraction),
                "duration", new Format(step, span, step),
                "period", new Format(periodOptions, span, periodOptions));
    }

    /** {@code reasons} with those only a writer gives. */
    private static Map<String, Boolean> writes(Map<String, Boolean> reasons, String... written) {
        Map<String, Boolean> map = new HashMap<>(reasons);
        for (String reason : written) {
            map.put(reason, false);
        }
        return map;
    }

    private static Map<String, Boolean> indexed(Enum<?>[] reasons, boolean index) {
        Map<String, Boolean> map = new HashMap<>();
        for (Enum<?> reason : reasons) {
            map.put(reason.name(), index);
        }
        return map;
    }

    private static Set<String> with(Set<String> names, String name) {
        Set<String> set = new HashSet<>(names);
        set.add(name);
        return set;
    }

    @TestFactory
    List<DynamicTest> everyCaseOfTheHubsSuiteHolds() {
        return HubSuite.tests("ltr8-datetime", FORMATS, Set.of(), HubVectorsTest::judge);
    }

    private static List<String> judge(Case c) {
        if (c.value() != null) {
            return written(c);
        }
        List<Reads> readers = new ArrayList<>();
        try {
            readers.add(parser(c));
        } catch (IllegalArgumentException e) {
            return c.refused() != null && c.refused().options() ? List.of()
                    : List.of("building the parser was refused: " + e.getMessage());
        }
        if (c.refused() != null && c.refused().options()) {
            return List.of("the parser was built, and the case refuses its options");
        }
        if (c.options() == null) {
            readers.add(facade(c.format()));
        }
        List<String> differences = new ArrayList<>();
        Object host = c.accepted() == null ? null : host(c.format(), fields(c.accepted()));
        for (Reads r : readers) {
            if (c.octets() != null) {
                octets(r, c, host, differences);
            } else {
                text(r, c, host, differences);
            }
        }
        if (c.accepted() != null) {
            Map<String, Object> fields = fields(c.accepted());
            String writes = writeText(c.format(), fields);
            if (!writes.equals(c.written())) {
                differences.add(HubSuite.differs("writeText", c.written(), writes));
            }
            if (exact(fields)) {
                String text = text(host);
                if (!text.equals(c.written())) {
                    differences.add(HubSuite.differs("text of the value read", c.written(), text));
                }
            }
            readers.getFirst().violation().apply(host)
                    .ifPresent(broken -> differences.add("parser.violation answered " + broken));
        } else if (c.refused().constraint() != null) {
            Object read = facade(c.format()).host().whole(c.input());
            Optional<String> broken = readers.getFirst().violation().apply(read);
            if (!broken.equals(Optional.of(c.refused().constraint().toUpperCase(Locale.ROOT)))) {
                differences.add(HubSuite.differs("parser.violation", c.refused().constraint(), broken));
            }
        }
        return differences;
    }

    private static void text(Reads r, Case c, Object host, List<String> differences) {
        String text = c.input();
        String buffer = BEFORE + text + AFTER;
        int from = BEFORE.length();
        int to = from + text.length();
        byte[] octets = text.getBytes(StandardCharsets.UTF_8);
        byte[] bufferOctets = buffer.getBytes(StandardCharsets.UTF_8);
        int octetsTo = from + octets.length;
        IntUnaryOperator utf16 = index -> Case.utf16(text, index);
        IntUnaryOperator utf8 = index -> Case.utf8(text, index);
        String p = r.name();
        same(p + ".parse(text, value, refusal)", r.fields().whole(text), c, 0, utf16, differences);
        same(p + ".parse(text, from, to, value, refusal)", r.fields().ranged(buffer, from, to), c, from, utf16,
                differences);
        same(p + ".parse(CharBuffer, from, to, value, refusal)",
                r.fields().ranged(CharBuffer.wrap(buffer), from, to), c, from, utf16, differences);
        same(p + ".parse(byte[], from, to, value, refusal)", r.fieldsOctets().at(octets, 0, octets.length), c, 0,
                utf8, differences);
        same(p + ".parse(byte[] range, value, refusal)", r.fieldsOctets().at(bufferOctets, from, octetsTo), c, from,
                utf8, differences);
        sameHost(p + ".parse(text)", r.host().whole(text), c, host, 0, utf16, differences);
        sameHost(p + ".parse(text, from, to)", r.host().ranged(new StringBuilder(buffer), from, to), c, host, from,
                utf16, differences);
        sameHost(p + ".parse(byte[], from, to)", r.hostOctets().at(bufferOctets, from, octetsTo), c, host, from, utf8,
                differences);
        boolean accepts = c.accepted() != null;
        quiet(p + ".tryParse(text)", (Optional<?>) r.tryParse().whole(text), host, accepts, differences);
        quiet(p + ".tryParse(text, from, to)", (Optional<?>) r.tryParse().ranged(buffer, from, to), host, accepts,
                differences);
        answered(p + ".isValid(text)", r.isValid().whole(text), accepts, differences);
        answered(p + ".isValid(text, from, to)", r.isValid().ranged(buffer, from, to), accepts, differences);
        answered(p + ".isValid(byte[], from, to)", r.isValidOctets().at(bufferOctets, from, octetsTo), accepts,
                differences);
    }

    private static void octets(Reads r, Case c, Object host, List<String> differences) {
        byte[] octets = c.octets();
        byte[] buffer = new byte[octets.length + BEFORE.length() + AFTER.length()];
        System.arraycopy(octets, 0, buffer, BEFORE.length(), octets.length);
        Arrays.fill(buffer, BEFORE.length() + octets.length, buffer.length, (byte) '0');
        int from = BEFORE.length();
        int to = from + octets.length;
        String p = r.name();
        same(p + ".parse(byte[], from, to, value, refusal)", r.fieldsOctets().at(octets, 0, octets.length), c, 0,
                index -> index, differences);
        same(p + ".parse(byte[] range, value, refusal)", r.fieldsOctets().at(buffer, from, to), c, from,
                index -> index, differences);
        sameHost(p + ".parse(byte[], from, to)", r.hostOctets().at(buffer, from, to), c, host, from, index -> index,
                differences);
        answered(p + ".isValid(byte[], from, to)", r.isValidOctets().at(buffer, from, to), c.accepted() != null,
                differences);
    }

    /** One read's answer, fields or a refusal, against the case's; {@code units} takes the case's index to its own. */
    private static void same(String name, Object answer, Case c, int offset, IntUnaryOperator units,
            List<String> differences) {
        if (answer instanceof Refusal refusal) {
            refused(name, refusal, c, offset, units, differences);
        } else if (c.accepted() == null) {
            differences.add(name + " accepted " + answer + ", expected " + HubSuite.expected(c.refused()));
        } else if (!answer.equals(c.accepted())) {
            differences.add(HubSuite.differs(name + " read", c.accepted(), answer));
        }
    }

    private static void sameHost(String name, Object answer, Case c, Object host, int offset, IntUnaryOperator units,
            List<String> differences) {
        if (answer instanceof Refusal refusal) {
            refused(name, refusal, c, offset, units, differences);
        } else if (c.accepted() == null) {
            differences.add(name + " accepted " + answer + ", expected " + HubSuite.expected(c.refused()));
        } else if (!answer.equals(host)) {
            differences.add(HubSuite.differs(name + " read", host, answer));
        }
    }

    private static void refused(String name, Refusal refusal, Case c, int offset, IntUnaryOperator units,
            List<String> differences) {
        Refusal expected = c.refused();
        String answered = refusal.reason() != null ? refusal.reason() + " at " + (refusal.index() - offset)
                : "the constraint " + refusal.constraint();
        if (expected == null) {
            differences.add(name + " refused " + answered + ", expected " + c.accepted());
        } else if (expected.reason() != null ? !expected.reason().equals(refusal.reason())
                || units.applyAsInt(expected.index()) != refusal.index() - offset
                : !expected.constraint().toUpperCase(Locale.ROOT).equals(refusal.constraint())) {
            differences.add(name + " refused " + answered + ", expected " + HubSuite.expected(expected)
                    + (expected.index() == null ? "" : " (" + units.applyAsInt(expected.index()) + " in its units)"));
        }
    }

    private static void quiet(String name, Optional<?> read, Object host, boolean accepts, List<String> differences) {
        if (read.isPresent() != accepts) {
            differences.add(name + (accepts ? " refused" : " accepted " + read.get()));
        } else if (accepts && !read.get().equals(host)) {
            differences.add(HubSuite.differs(name + " read", host, read.get()));
        }
    }

    private static void answered(String name, boolean answered, boolean expected, List<String> differences) {
        if (answered != expected) {
            differences.add(name + " answered " + answered);
        }
    }

    // The entry points of one parser or facade, each answering fields, a value or a refusal.

    private interface Ranged {
        Object ranged(CharSequence text, int from, int to);
    }

    private interface Whole {
        Object whole(CharSequence text);
    }

    private interface Octets {
        Object at(byte[] text, int from, int to);
    }

    /** Each entry point, the whole-text forms called as themselves so that each is judged. */
    private record Reads(String name, Both fields, Octets fieldsOctets, Both host, Octets hostOctets, Both tryParse,
            BothTest isValid, OctetsTest isValidOctets, Function<Object, Optional<String>> violation) {
    }

    private record Both(Whole w, Ranged r) {
        Object whole(CharSequence text) {
            return w.whole(text);
        }

        Object ranged(CharSequence text, int from, int to) {
            return r.ranged(text, from, to);
        }
    }

    private interface WholeTest {
        boolean whole(CharSequence text);
    }

    private interface RangedTest {
        boolean ranged(CharSequence text, int from, int to);
    }

    private interface OctetsTest {
        boolean at(byte[] text, int from, int to);
    }

    private record BothTest(WholeTest w, RangedTest r) {
        boolean whole(CharSequence text) {
            return w.whole(text);
        }

        boolean ranged(CharSequence text, int from, int to) {
            return r.ranged(text, from, to);
        }
    }

    private static Reads parser(Case c) {
        return switch (c.format()) {
            case "date" -> {
                DateParser.Builder b = Dates.parser();
                bounds(c, Dates::parse, b::min, b::exclusiveMin, b::max, b::exclusiveMax);
                DateParser p = b.build();
                yield new Reads("parser", new Both(t -> p.parse(t, DATE, DATE_REFUSAL),
                        (t, f, e) -> p.parse(t, f, e, DATE, DATE_REFUSAL)), (t, f, e) -> p.parse(t, f, e, DATE,
                        DATE_REFUSAL), new Both(t -> raising(() -> p.parse(t)), (t, f, e) -> raising(() -> p.parse(t,
                        f, e))), (t, f, e) -> raising(() -> p.parse(t, f, e)), new Both(p::tryParse, p::tryParse),
                        new BothTest(p::isValid, p::isValid), p::isValid,
                        v -> p.violation((LocalDate) v).map(HubVectorsTest::name));
            }
            case "time" -> {
                TimeParser.Builder b = Times.parser();
                bounds(c, Times::parse, b::min, b::exclusiveMin, b::max, b::exclusiveMax);
                if (c.option("fraction_digits") != null) {
                    b.fractionDigits(HubSuite.integer(c.option("fraction_digits")));
                }
                TimeParser p = b.build();
                yield new Reads("parser", new Both(t -> p.parse(t, TIME, TIME_REFUSAL),
                        (t, f, e) -> p.parse(t, f, e, TIME, TIME_REFUSAL)), (t, f, e) -> p.parse(t, f, e, TIME,
                        TIME_REFUSAL), new Both(t -> raising(() -> p.parse(t)), (t, f, e) -> raising(() -> p.parse(t,
                        f, e))), (t, f, e) -> raising(() -> p.parse(t, f, e)), new Both(p::tryParse, p::tryParse),
                        new BothTest(p::isValid, p::isValid), p::isValid,
                        v -> p.violation((OffsetTime) v).map(HubVectorsTest::name));
            }
            case "date-time" -> {
                DateTimeParser.Builder b = DateTimes.parser();
                bounds(c, DateTimes::parse, b::min, b::exclusiveMin, b::max, b::exclusiveMax);
                if (c.option("fraction_digits") != null) {
                    b.fractionDigits(HubSuite.integer(c.option("fraction_digits")));
                }
                DateTimeParser p = b.build();
                yield new Reads("parser", new Both(t -> p.parse(t, DATE_TIME, DATE_TIME_REFUSAL),
                        (t, f, e) -> p.parse(t, f, e, DATE_TIME, DATE_TIME_REFUSAL)), (t, f, e) -> p.parse(t, f, e,
                        DATE_TIME, DATE_TIME_REFUSAL), new Both(t -> raising(() -> p.parse(t)),
                        (t, f, e) -> raising(() -> p.parse(t, f, e))), (t, f, e) -> raising(() -> p.parse(t, f, e)),
                        new Both(p::tryParse, p::tryParse), new BothTest(p::isValid, p::isValid), p::isValid,
                        v -> p.violation((OffsetDateTime) v).map(HubVectorsTest::name));
            }
            case "duration" -> {
                DurationParser.Builder b = Durations.parser();
                bounds(c, Durations::parse, b::min, b::exclusiveMin, b::max, b::exclusiveMax);
                if (c.option("fraction_digits") != null) {
                    b.fractionDigits(HubSuite.integer(c.option("fraction_digits")));
                }
                if (c.option("multiple_of") != null) {
                    b.multipleOf(Durations.parse((String) c.option("multiple_of")));
                }
                DurationParser p = b.build();
                yield new Reads("parser", new Both(t -> p.parse(t, DURATION, DURATION_REFUSAL),
                        (t, f, e) -> p.parse(t, f, e, DURATION, DURATION_REFUSAL)), (t, f, e) -> p.parse(t, f, e,
                        DURATION, DURATION_REFUSAL), new Both(t -> raising(() -> p.parse(t)),
                        (t, f, e) -> raising(() -> p.parse(t, f, e))), (t, f, e) -> raising(() -> p.parse(t, f, e)),
                        new Both(p::tryParse, p::tryParse), new BothTest(p::isValid, p::isValid), p::isValid,
                        v -> p.violation((Duration) v).map(HubVectorsTest::name));
            }
            case "period" -> {
                PeriodParser.Builder b = Periods.parser();
                bounds(c, Periods::parse, b::min, b::exclusiveMin, b::max, b::exclusiveMax);
                if (c.option("multiple_of") != null) {
                    b.multipleOf(Periods.parse((String) c.option("multiple_of")));
                }
                PeriodParser p = b.build();
                yield new Reads("parser", new Both(t -> p.parse(t, PERIOD, PERIOD_REFUSAL),
                        (t, f, e) -> p.parse(t, f, e, PERIOD, PERIOD_REFUSAL)), (t, f, e) -> p.parse(t, f, e,
                        PERIOD, PERIOD_REFUSAL), new Both(t -> raising(() -> p.parse(t)),
                        (t, f, e) -> raising(() -> p.parse(t, f, e))), (t, f, e) -> raising(() -> p.parse(t, f, e)),
                        new Both(p::tryParse, p::tryParse), new BothTest(p::isValid, p::isValid), p::isValid,
                        v -> p.violation((Period) v).map(HubVectorsTest::name));
            }
            default -> throw new IllegalStateException(c.format());
        };
    }

    private static Reads facade(String format) {
        return switch (format) {
            case "date" -> new Reads("Dates", new Both(t -> Dates.parse(t, DATE, DATE_REFUSAL),
                    (t, f, e) -> Dates.parse(t, f, e, DATE, DATE_REFUSAL)), (t, f, e) -> Dates.parse(t, f, e, DATE,
                    DATE_REFUSAL), new Both(t -> raising(() -> Dates.parse(t)), (t, f, e) -> raising(() -> Dates
                    .parse(t, f, e))), (t, f, e) -> raising(() -> Dates.parse(t, f, e)), new Both(Dates::tryParse,
                    Dates::tryParse), new BothTest(Dates::isValid, Dates::isValid), Dates::isValid, v -> Optional.empty());
            case "time" -> new Reads("Times", new Both(t -> Times.parse(t, TIME, TIME_REFUSAL),
                    (t, f, e) -> Times.parse(t, f, e, TIME, TIME_REFUSAL)), (t, f, e) -> Times.parse(t, f, e, TIME,
                    TIME_REFUSAL), new Both(t -> raising(() -> Times.parse(t)), (t, f, e) -> raising(() -> Times
                    .parse(t, f, e))), (t, f, e) -> raising(() -> Times.parse(t, f, e)), new Both(Times::tryParse,
                    Times::tryParse), new BothTest(Times::isValid, Times::isValid), Times::isValid, v -> Optional.empty());
            case "date-time" -> new Reads("DateTimes", new Both(t -> DateTimes.parse(t, DATE_TIME, DATE_TIME_REFUSAL),
                    (t, f, e) -> DateTimes.parse(t, f, e, DATE_TIME, DATE_TIME_REFUSAL)), (t, f, e) -> DateTimes
                    .parse(t, f, e, DATE_TIME, DATE_TIME_REFUSAL), new Both(t -> raising(() -> DateTimes.parse(t)),
                    (t, f, e) -> raising(() -> DateTimes.parse(t, f, e))), (t, f, e) -> raising(() -> DateTimes
                    .parse(t, f, e)), new Both(DateTimes::tryParse, DateTimes::tryParse),
                    new BothTest(DateTimes::isValid, DateTimes::isValid), DateTimes::isValid, v -> Optional.empty());
            case "duration" -> new Reads("Durations", new Both(t -> Durations.parse(t, DURATION, DURATION_REFUSAL),
                    (t, f, e) -> Durations.parse(t, f, e, DURATION, DURATION_REFUSAL)), (t, f, e) -> Durations
                    .parse(t, f, e, DURATION, DURATION_REFUSAL), new Both(t -> raising(() -> Durations.parse(t)),
                    (t, f, e) -> raising(() -> Durations.parse(t, f, e))), (t, f, e) -> raising(() -> Durations
                    .parse(t, f, e)), new Both(Durations::tryParse, Durations::tryParse),
                    new BothTest(Durations::isValid, Durations::isValid), Durations::isValid, v -> Optional.empty());
            case "period" -> new Reads("Periods", new Both(t -> Periods.parse(t, PERIOD, PERIOD_REFUSAL),
                    (t, f, e) -> Periods.parse(t, f, e, PERIOD, PERIOD_REFUSAL)), (t, f, e) -> Periods.parse(t, f, e,
                    PERIOD, PERIOD_REFUSAL), new Both(t -> raising(() -> Periods.parse(t)), (t, f, e) -> raising(()
                    -> Periods.parse(t, f, e))), (t, f, e) -> raising(() -> Periods.parse(t, f, e)),
                    new Both(Periods::tryParse, Periods::tryParse), new BothTest(Periods::isValid, Periods::isValid),
                    Periods::isValid, v -> Optional.empty());
            default -> throw new IllegalStateException(format);
        };
    }

    private static <T> void bounds(Case c, Function<String, T> parse, Function<T, ?> min, Function<T, ?> exclusiveMin,
            Function<T, ?> max, Function<T, ?> exclusiveMax) {
        Map<String, Function<T, ?>> setters = Map.of("min", min, "exclusive_min", exclusiveMin, "max", max,
                "exclusive_max", exclusiveMax);
        setters.forEach((option, setter) -> {
            if (c.option(option) != null) {
                setter.apply(parse.apply((String) c.option(option)));
            }
        });
    }

    private static Object raising(Supplier<?> read) {
        try {
            return read.get();
        } catch (DateTimeSyntaxException e) {
            return new Refusal(e.reason().name(), e.index(), null, false);
        } catch (SpanSyntaxException e) {
            return new Refusal(e.reason().name(), e.index(), null, false);
        } catch (DateConstraintException e) {
            return constraint(e.constraint());
        } catch (TimeConstraintException e) {
            return constraint(e.constraint());
        } catch (DateTimeConstraintException e) {
            return constraint(e.constraint());
        } catch (DurationConstraintException e) {
            return constraint(e.constraint());
        } catch (PeriodConstraintException e) {
            return constraint(e.constraint());
        }
    }

    private static Refusal constraint(Enum<?> constraint) {
        return new Refusal(null, null, name(constraint), false);
    }

    private static Refusal syntax(Enum<?> reason, int index) {
        return new Refusal(reason.name(), index, null, false);
    }

    /** The constant's name, which a port gives as its option's name in its own casing: the case's, in upper case. */
    private static String name(Enum<?> constraint) {
        return constraint.name();
    }

    // The value functions, each answering the fields it receives as the case states them.

    private static final DateValue<Object> DATE = (year, month, day) -> map("year", year, "month", month, "day", day);
    private static final TimeValue<Object> TIME = (hour, minute, second, nano, offsetSeconds, unknownOffset) -> map(
            "hour", hour, "minute", minute, "second", second, "nanosecond", nano, "offset_minutes",
            minutes(offsetSeconds), "unknown_offset", unknownOffset);
    private static final DateTimeValue<Object> DATE_TIME = (year, month, day, hour, minute, second, nano,
            offsetSeconds, unknownOffset) -> map("year", year, "month", month, "day", day, "hour", hour, "minute",
            minute, "second", second, "nanosecond", nano, "offset_minutes", minutes(offsetSeconds), "unknown_offset",
            unknownOffset);
    private static final DurationValue<Object> DURATION = (seconds, nano) -> map("nanoseconds",
            BigInteger.valueOf(seconds).multiply(NANOS).add(BigInteger.valueOf(nano)).toString());

    /** The offset in the suite's minutes, or, where it has seconds, a value no case holds, so that it differs. */
    private static Object minutes(int offsetSeconds) {
        return offsetSeconds % 60 == 0 ? offsetSeconds / 60 : offsetSeconds + " seconds";
    }
    private static final PeriodValue<Object> PERIOD = months -> map("months", months);

    private static final DateRefusal<Object> DATE_REFUSAL = new DateRefusal<>() {
        @Override
        public Object syntax(CharSequence text, int from, int to, DateTimeSyntaxException.Reason reason, int index) {
            return HubVectorsTest.syntax(reason, index);
        }

        @Override
        public Object constraint(CharSequence text, int from, int to, DateParser parser,
                DateConstraintException.Constraint constraint, int year, int month, int day) {
            return HubVectorsTest.constraint(constraint);
        }
    };
    private static final TimeRefusal<Object> TIME_REFUSAL = new TimeRefusal<>() {
        @Override
        public Object syntax(CharSequence text, int from, int to, DateTimeSyntaxException.Reason reason, int index) {
            return HubVectorsTest.syntax(reason, index);
        }

        @Override
        public Object constraint(CharSequence text, int from, int to, TimeParser parser,
                TimeConstraintException.Constraint constraint, int hour, int minute, int second, int nano,
                int offsetSeconds, boolean unknownOffset) {
            return HubVectorsTest.constraint(constraint);
        }
    };
    private static final DateTimeRefusal<Object> DATE_TIME_REFUSAL = new DateTimeRefusal<>() {
        @Override
        public Object syntax(CharSequence text, int from, int to, DateTimeSyntaxException.Reason reason, int index) {
            return HubVectorsTest.syntax(reason, index);
        }

        @Override
        public Object constraint(CharSequence text, int from, int to, DateTimeParser parser,
                DateTimeConstraintException.Constraint constraint, int year, int month, int day, int hour,
                int minute, int second, int nano, int offsetSeconds, boolean unknownOffset) {
            return HubVectorsTest.constraint(constraint);
        }
    };
    private static final DurationRefusal<Object> DURATION_REFUSAL = new DurationRefusal<>() {
        @Override
        public Object syntax(CharSequence text, int from, int to, SpanSyntaxException.Reason reason, int index) {
            return HubVectorsTest.syntax(reason, index);
        }

        @Override
        public Object constraint(CharSequence text, int from, int to, DurationParser parser,
                DurationConstraintException.Constraint constraint, long seconds, int nano) {
            return HubVectorsTest.constraint(constraint);
        }
    };
    private static final PeriodRefusal<Object> PERIOD_REFUSAL = new PeriodRefusal<>() {
        @Override
        public Object syntax(CharSequence text, int from, int to, SpanSyntaxException.Reason reason, int index) {
            return HubVectorsTest.syntax(reason, index);
        }

        @Override
        public Object constraint(CharSequence text, int from, int to, PeriodParser parser,
                PeriodConstraintException.Constraint constraint, int months) {
            return HubVectorsTest.constraint(constraint);
        }
    };

    /** The fields as the suite's JSON holds them: each integer a {@code BigInteger}. */
    private static Map<String, Object> map(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            Object value = pairs[i + 1];
            map.put((String) pairs[i], value instanceof Number n ? BigInteger.valueOf(n.longValue()) : value);
        }
        return map;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> fields(Object value) {
        return (Map<String, Object>) value;
    }

    private static int field(Map<String, Object> fields, String name) {
        return HubSuite.integer(fields.get(name));
    }

    // The java.time value of the fields read, and the text of each, derived here and not by the module.

    private static Object host(String format, Map<String, Object> f) {
        return switch (format) {
            case "date" -> date(f);
            case "time" -> {
                LocalTime local = clock(f);
                int offset = field(f, "offset_minutes");
                yield Math.abs(offset) <= MOST_OFFSET ? OffsetTime.of(local, offset(f))
                        : OffsetTime.of(local.minusMinutes(offset), ZoneOffset.UTC);
            }
            case "date-time" -> {
                LocalDateTime local = LocalDateTime.of(date(f), clock(f));
                int offset = field(f, "offset_minutes");
                yield Math.abs(offset) <= MOST_OFFSET ? OffsetDateTime.of(local, offset(f))
                        : OffsetDateTime.of(local.minusMinutes(offset), ZoneOffset.UTC);
            }
            case "duration" -> duration(f);
            case "period" -> Period.ofMonths(field(f, "months")).normalized();
            default -> throw new IllegalStateException(format);
        };
    }

    private static LocalDate date(Map<String, Object> f) {
        return LocalDate.of(field(f, "year"), field(f, "month"), field(f, "day"));
    }

    private static LocalTime clock(Map<String, Object> f) {
        return LocalTime.of(field(f, "hour"), field(f, "minute"), field(f, "second"), field(f, "nanosecond"));
    }

    private static ZoneOffset offset(Map<String, Object> f) {
        return ZoneOffset.ofTotalSeconds(field(f, "offset_minutes") * 60);
    }

    /** The case's {@code nanoseconds}, split as a {@code Duration} holds it: the nanosecond never negative. */
    private static Duration duration(Map<String, Object> f) {
        BigInteger[] split = new BigInteger((String) f.get("nanoseconds")).divideAndRemainder(NANOS);
        if (split[1].signum() < 0) {
            split[0] = split[0].subtract(BigInteger.ONE);
            split[1] = split[1].add(NANOS);
        }
        return Duration.ofSeconds(split[0].longValueExact(), split[1].intValueExact());
    }

    /** Whether the value read holds the fields as written, so that its text is the text written from them. */
    private static boolean exact(Map<String, Object> f) {
        return !f.containsKey("offset_minutes") || !Boolean.TRUE.equals(f.get("unknown_offset"))
                && Math.abs(field(f, "offset_minutes")) <= MOST_OFFSET;
    }

    private static String text(Object value) {
        return switch (value) {
            case LocalDate date -> Dates.text(date);
            case OffsetTime time -> Times.text(time);
            case OffsetDateTime dateTime -> DateTimes.text(dateTime);
            case Duration duration -> Durations.text(duration);
            case Period period -> Periods.text(period);
            default -> throw new IllegalStateException(String.valueOf(value));
        };
    }

    private static String writeText(String format, Map<String, Object> f) {
        byte[] destination = new byte[64];
        int at = 3;
        int end = switch (format) {
            case "date" -> Dates.writeText(field(f, "year"), field(f, "month"), field(f, "day"), destination, at);
            case "time" -> Times.writeText(field(f, "hour"), field(f, "minute"), field(f, "second"),
                    field(f, "nanosecond"), field(f, "offset_minutes") * 60, (Boolean) f.get("unknown_offset"),
                    destination, at);
            case "date-time" -> DateTimes.writeText(field(f, "year"), field(f, "month"), field(f, "day"),
                    field(f, "hour"), field(f, "minute"), field(f, "second"), field(f, "nanosecond"),
                    field(f, "offset_minutes") * 60, (Boolean) f.get("unknown_offset"), destination, at);
            case "duration" -> {
                Duration d = duration(f);
                yield Durations.writeText(d.getSeconds(), d.getNano(), destination, at);
            }
            case "period" -> Periods.writeText(field(f, "months"), destination, at);
            default -> throw new IllegalStateException(format);
        };
        return new String(destination, at, end - at, StandardCharsets.US_ASCII);
    }

    /**
     * A case of a {@code value}: the host value its fields make, written by {@code text}, the writer that meets a
     * value wider than its form. A period's months past an {@code int} are years and months, as a {@code Period}
     * holds them.
     */
    private static List<String> written(Case c) {
        Map<String, Object> f = fields(c.value());
        Object value = switch (c.format()) {
            case "date" -> date(f);
            case "time" -> OffsetTime.of(clock(f), offset(f));
            case "date-time" -> OffsetDateTime.of(date(f), clock(f), offset(f));
            case "duration" -> duration(f);
            case "period" -> {
                long months = HubSuite.longValue(f.get("months"));
                yield Period.of(Math.toIntExact(months / 12), (int) (months % 12), 0);
            }
            default -> throw new IllegalStateException(c.format());
        };
        String text;
        try {
            text = text(value);
        } catch (DateTimeTextException e) {
            return refusedText(c, e.reason().name());
        } catch (SpanTextException e) {
            return refusedText(c, e.reason().name());
        }
        if (c.written() == null) {
            return List.of("text wrote " + HubSuite.show(text) + ", expected " + HubSuite.expected(c.refused()));
        }
        return text.equals(c.written()) ? List.of() : List.of(HubSuite.differs("text", c.written(), text));
    }

    private static List<String> refusedText(Case c, String reason) {
        return c.refused() != null && reason.equals(c.refused().reason()) ? List.of()
                : List.of("text refused " + reason + ", expected " + (c.written() != null
                ? HubSuite.show(c.written()) : HubSuite.expected(c.refused())));
    }
}
