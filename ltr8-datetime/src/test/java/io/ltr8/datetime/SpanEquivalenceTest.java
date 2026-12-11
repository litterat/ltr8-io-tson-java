package io.ltr8.datetime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import io.ltr8.datetime.LegacySpanReads.Refusal;
import io.ltr8.datetime.SpanSyntaxException.Reason;
import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Every verdict of {@link LegacySpanReads} but one ({@code bareT}) is this library's: a text it accepted is
 * accepted with an equal value, and a text it refused is refused for a reason of the same kind -- its regular
 * expression's refusal for one of the form, its check for a component for {@link Reason#EMPTY}, its digit count for
 * {@link Reason#FRACTION_LENGTH}, its ceiling for {@link Reason#MAGNITUDE}, and the {@code int} its months were
 * narrowed to for {@link Reason#MONTHS_RANGE}. Every value accepted is also written by {@code text}, and read back
 * to an equal value.
 */
class SpanEquivalenceTest {

    private static final Set<Reason> FORM = EnumSet.of(Reason.DIGIT, Reason.DESIGNATOR, Reason.COMPONENT,
            Reason.ORDER, Reason.END, Reason.TRAILING);
    private static final Map<Refusal, Set<Reason>> KIND = Map.of(Refusal.SHAPE, FORM, Refusal.NO_COMPONENT,
            EnumSet.of(Reason.EMPTY), Refusal.PRECISION, EnumSet.of(Reason.FRACTION_LENGTH), Refusal.CEILING,
            EnumSet.of(Reason.MAGNITUDE), Refusal.INT_RANGE, EnumSet.of(Reason.MONTHS_RANGE));
    private static final Pattern BARE_T = Pattern.compile("-?P\\d+DT");

    static final String[] TABLE = {"P", "PT", "-P", "-PT", "", "-", "--P1D", "+P1D", "P1D", "P0D", "-P0D", "PT0S",
        "-PT0S", "P1W", "-P3W", "P1W2D", "P1WT1H", "P1W1W", "PT1W", "P1DT", "-P1DT", "P1DT1H", "P1DT1H1M1S", "P1DT1S",
        "PT1H30S", "PT1M1H", "PT1H1H", "PT1S1H", "PT1S1S", "PT1.5H", "PT1.5M", "PT0.5S", "PT.5S", "PT0.S", "PT0.5",
        "PT0,5S", "PT1H0.5S", "P1.5D", "P1Y", "P1M", "P1Y2M3DT4H5M6S", "P1M15D", "P2W", "P1YT1H", "P1Y0D", "P6M1Y",
        "P1Y1Y", "P1.5Y", "P1Y6M", "P12M", "P0Y", "P0M", "-P0M", "-P1Y", "P1D1D", "PT1D", "P1H", "P1S", "PT1HT",
        "pt1h", "P1dT1H", "PT0.000000001S", "PT0.0000000001S", "PT0.1234567890S", "PT0.000000000000S",
        "PT9223372036.854775807S", "-PT9223372036.854775807S", "PT9223372036.854775808S",
        "-PT9223372036.854775808S", "PT2562047H47M16.854775807S", "PT2562047H47M16.854775808S", "P106751D",
        "P106752D", "P15250W", "P15251W", "P400000D", "P99999999999999999999D", "P99999999999999999999DT1.0000000000S",
        "PT99999999999999999999.1234567890S", "P00000000000000000000000001D", "PT0000000000000000000000000.5S",
        "P2147483647M", "P2147483648M", "-P2147483648M", "-P2147483649M", "P178956970Y7M", "P178956970Y8M",
        "-P178956970Y8M", "-P178956970Y9M", "P178956971Y", "P99999999999999999999999Y", "P1Y99999999999999999999M",
        "P0000000000000000000012M", " P1D", "P1D ", "P1D\u0000", "P１D", "P١D", "PT1H−", "P1D-", "PP1D",
        "PTT1H", "P-1D", "-P-1D", "P1", "PT1", "P1Y1", "PT1H1", "PT1S5", "P1M1", "PT0.5SS"};

    @Test
    void theHandTable() {
        int accepted = 0;
        for (String text : TABLE) {
            accepted += agree(text);
        }
        assertEquals(35, accepted);
    }

    @Test
    void fuzzedTextsOfDurationComponents() {
        String[] numbers = {"1", "0", "30", "90", "00", "5400", "106751", "106752", "15250", "15251", "2562047",
            "2562048", "153722867", "9223372036", "9223372037", "99999999999999999999", "", "1a", "１"};
        String[] fractions = {"", "", "", ".5", ".000000001", ".854775807", ".854775808", ".1234567890", ".", ",5",
            ".0000000000", ".٥"};
        String[] signs = {"", "", "-", "+", "--"};
        Random random = new Random(1278);
        int accepted = 0;
        for (int n = 0; n < 60_000; n++) {
            StringBuilder text = new StringBuilder(pick(random, signs)).append('P');
            if (random.nextInt(5) == 0) {
                text.append(pick(random, numbers)).append(random.nextBoolean() ? "W" : pick(random, "D", "Y", "M"));
            } else {
                if (random.nextBoolean()) {
                    text.append(pick(random, numbers)).append(random.nextInt(8) == 0 ? pick(random, "M", "Y", "W")
                            : "D");
                }
                if (random.nextInt(4) > 0) {
                    text.append('T');
                    for (String designator : new String[] {"H", "M", "S"}) {
                        if (random.nextInt(3) > 0) {
                            text.append(pick(random, numbers));
                            if (designator.equals("S") || random.nextInt(10) == 0) {
                                text.append(pick(random, fractions));
                            }
                            text.append(random.nextInt(12) == 0 ? pick(random, "H", "M", "S", "D") : designator);
                        }
                    }
                }
            }
            accepted += agree(text.toString()) + agree(mutated(random, text.toString()));
        }
        assertTrue(accepted > 20_000, "accepted: " + accepted);
    }

    @Test
    void fuzzedTextsOfPeriodComponents() {
        String[] numbers = {"1", "0", "6", "12", "18", "00", "178956970", "178956971", "2147483647", "2147483648",
            "99999999999999999999", "", "1a"};
        Random random = new Random(3339);
        int accepted = 0;
        for (int n = 0; n < 60_000; n++) {
            StringBuilder text = new StringBuilder(pick(random, "", "", "-", "+")).append('P');
            if (random.nextInt(3) > 0) {
                text.append(pick(random, numbers)).append(random.nextInt(10) == 0 ? pick(random, "M", "D", "W") : "Y");
            }
            if (random.nextInt(3) > 0) {
                text.append(pick(random, numbers)).append(random.nextInt(10) == 0 ? pick(random, "Y", "D", "W") : "M");
            }
            accepted += agree(text.toString()) + agree(mutated(random, text.toString()));
        }
        assertTrue(accepted > 20_000, "accepted: " + accepted);
    }

    @Test
    void fuzzedTextsOfFragments() {
        String[] fragments = {"P", "T", "-", "1", "0", "9", "12", "W", "D", "H", "M", "S", "Y", ".", "5", " ", "x",
            "１", "PT", "P1D", "99999999999", "0.5S"};
        Random random = new Random(40);
        for (int n = 0; n < 100_000; n++) {
            StringBuilder text = new StringBuilder();
            int parts = random.nextInt(10);
            for (int i = 0; i < parts; i++) {
                text.append(fragments[random.nextInt(fragments.length)]);
            }
            agree(text.toString());
        }
    }

    @SafeVarargs
    private static <T> T pick(Random random, T... choices) {
        return random.nextInt(3) > 0 ? choices[0] : choices[random.nextInt(choices.length)];
    }

    /** One character deleted, replaced or inserted, or none. */
    private static String mutated(Random random, String text) {
        String alphabet = "0123456789PTWDHMSY.-+, ０";
        int at = random.nextInt(text.length() + 1);
        char c = alphabet.charAt(random.nextInt(alphabet.length()));
        return switch (random.nextInt(4)) {
            case 0 -> at < text.length() ? text.substring(0, at) + text.substring(at + 1) : text;
            case 1 -> at < text.length() ? text.substring(0, at) + c + text.substring(at + 1) : text;
            case 2 -> text.substring(0, at) + c + text.substring(at);
            default -> text;
        };
    }

    /** How many of the two spans accepted the text. */
    static int agree(String text) {
        int accepted = (BARE_T.matcher(text).matches() ? bareT(text) : agree(text, LegacySpanReads::duration,
                Durations::parse, Durations::tryParse, Durations::isValid)) + agree(text, LegacySpanReads::period,
                Periods::parse, Periods::tryParse, Periods::isValid);
        Durations.tryParse(text).ifPresent(duration -> assertEquals(duration, Durations.parse(Durations.text(
                duration)), text));
        Periods.tryParse(text).ifPresent(period -> assertEquals(period, Periods.parse(Periods.text(period)), text));
        return accepted;
    }

    /**
     * The oracle's one verdict this library does not keep: it reads a {@code T} with nothing after it, which RFC 3339
     * Appendix A's {@code dur-time} refuses, so the library ends the form there, whatever the day's magnitude.
     */
    private static int bareT(String text) {
        SpanSyntaxException thrown = refusal(text, Durations::parse);
        assertEquals(Reason.END, thrown.reason(), thrown::getMessage);
        assertEquals(text.length(), thrown.index(), thrown::getMessage);
        assertFalse(Durations.isValid(text), text);
        assertTrue(Durations.tryParse(text).isEmpty(), text);
        return 0;
    }

    private static <T> int agree(String text, Function<String, T> legacy, Function<String, T> parse,
            Function<String, Optional<T>> tryParse, Function<String, Boolean> isValid) {
        T expected;
        try {
            expected = legacy.apply(text);
        } catch (LegacySpanReads.Refused refused) {
            SpanSyntaxException thrown = refusal(text, parse);
            assertTrue(KIND.get(refused.refusal).contains(thrown.reason()), () -> refused.refusal + " "
                    + thrown.reason() + " " + thrown.getMessage());
            assertTrue(thrown.index() >= 0 && thrown.index() <= text.length(), thrown::getMessage);
            assertFalse(isValid.apply(text), text);
            assertTrue(tryParse.apply(text).isEmpty(), text);
            return 0;
        }
        T value;
        try {
            value = parse.apply(text);
        } catch (SpanSyntaxException e) {
            throw new AssertionError("refused, and the oracle accepts: " + text + ": " + e.getMessage(), e);
        }
        assertEquals(expected, value, text);
        assertTrue(isValid.apply(text), text);
        assertEquals(value, tryParse.apply(text).orElseThrow(), text);
        return 1;
    }

    private static SpanSyntaxException refusal(String text, Function<String, ?> parse) {
        try {
            parse.apply(text);
        } catch (SpanSyntaxException thrown) {
            return thrown;
        }
        return fail("accepted, and the oracle refuses: " + text);
    }
}
