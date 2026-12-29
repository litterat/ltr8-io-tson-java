package io.ltr8.tson.temporal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.Period;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * temporal.tn's names read with no schema ([TSON-DATA] §5.4): each token as a reader hands it over, after escape
 * processing, read by name through the library alone, and the value it reads to or the refusal that turns it away.
 */
class TemporalValueFormsTest {

    private static final AtomVocabulary ALONE = AtomVocabulary.of(List.of(TsonTemporal.LIBRARY.atoms()));

    /** A token outside the atom's grammar is a resolver error, a value outside its value space a validation one (§5.2). */
    private static final Class<AtomParseException> FORM = AtomParseException.class;
    private static final Class<AtomValidationException> CONSTRAINT = AtomValidationException.class;

    static Stream<Arguments> accepted() {
        return Stream.of(
                accepts("date", "2024-02-29", LocalDate.parse("2024-02-29")),
                accepts("date", "2025-03-13", LocalDate.parse("2025-03-13")),
                accepts("datetime", "2025-03-13t10:15:30z", OffsetDateTime.parse("2025-03-13T10:15:30Z")),
                accepts("datetime", "2025-03-13T10:15:30Z", OffsetDateTime.parse("2025-03-13T10:15:30Z")),
                accepts("duration", "PT1H30M", new BigDecimal("5400")),
                accepts("duration", "PT0.000000001S", new BigDecimal("0.000000001")),
                accepts("duration", "P3W", new BigDecimal("1814400")),
                accepts("duration", "PT9223372036.854775807S", new BigDecimal("9223372036.854775807")),
                accepts("duration", "-PT9223372036.854775807S", new BigDecimal("-9223372036.854775807")),
                accepts("period", "P18M", 18L),
                accepts("period", "-P3M", -3L),
                accepts("period", "P2147483647M", 2147483647L),
                accepts("period", "-P2147483648M", -2147483648L),
                accepts("period", "P1Y", 12L),
                accepts("period", "P1Y6M", 18L),
                accepts("period", "P0M", 0L),
                accepts("time", "10:15:30+05:30", OffsetTime.parse("10:15:30+05:30")),
                accepts("time", "10:15:30Z", OffsetTime.parse("10:15:30Z")));
    }

    static Stream<Arguments> refused() {
        return Stream.of(
                refuses("date", "+12025-03-13", FORM),
                refuses("date", "2023-02-29", FORM),
                refuses("datetime", "2025-03-13 10:15:30Z", FORM),
                refuses("duration", "P", FORM),
                refuses("duration", "P1Y2M3D", FORM),
                refuses("duration", "P1Y2M3DT4H5M6S", FORM),
                refuses("duration", "P400000D", CONSTRAINT),
                refuses("duration", "PT0.0000000001S", FORM),
                refuses("duration", "pt1h", FORM),
                refuses("duration", "-PT9223372036.854775808S", CONSTRAINT),
                refuses("duration", "PT9223372036.854775808S", CONSTRAINT),
                refuses("duration", "P1DT", FORM),
                refuses("duration", "P1W2D", FORM),
                refuses("period", "P", FORM),
                refuses("period", "P1M15D", FORM),
                refuses("period", "P6M1Y", FORM),
                refuses("period", "-P2147483649M", CONSTRAINT),
                refuses("period", "P2147483648M", CONSTRAINT),
                refuses("period", "P1YT1H", FORM),
                refuses("period", "P2W", FORM),
                refuses("period", "P178956971Y", CONSTRAINT),
                refuses("time", "10:15:30", FORM));
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("accepted")
    void readsTheValue(String name, String token, Object value) throws Throwable {
        RuntimeAtom<?, ?> atom = atom(name);
        switch (name) {
            // A duration's value is its seconds and a period's its months, so P3W and PT504H are one duration.
            case "duration" -> {
                Duration read = (Duration) read(atom, Duration.class, token);
                BigDecimal seconds = BigDecimal.valueOf(read.getSeconds()).add(BigDecimal.valueOf(read.getNano(), 9));
                assertEquals(0, ((BigDecimal) value).compareTo(seconds), () -> seconds + "s is not " + value + "s");
            }
            case "period" -> assertEquals(value, ((Period) read(atom, Period.class, token)).toTotalMonths());
            default -> assertEquals(value, read(atom, value.getClass(), token));
        }
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("refused")
    void refusesTheToken(String name, String token, Class<? extends AtomTypeException> refusal) {
        assertThrows(refusal, () -> atom(name).read(token));
    }

    private static Arguments accepts(String name, String token, Object value) {
        return Arguments.of(name, token, value);
    }

    private static Arguments refuses(String name, String token, Class<? extends AtomTypeException> refusal) {
        return Arguments.of(name, token, refusal);
    }

    private static RuntimeAtom<?, ?> atom(String name) {
        return ALONE.instance(name).orElseThrow(() -> new AssertionError("the library names no atom '" + name + "'"));
    }

    private static Object read(RuntimeAtom<?, ?> atom, Class<?> target, String token) throws Throwable {
        return TextReads.bind(atom, target).invoke((CharSequence) token);
    }
}
