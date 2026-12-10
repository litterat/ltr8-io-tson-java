package io.ltr8.number;

import static io.ltr8.number.AllocationProbe.doubleSink;
import static io.ltr8.number.AllocationProbe.longSink;
import static io.ltr8.number.AllocationProbe.sink;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.math.BigDecimal;
import java.math.BigInteger;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * What each read allocates: on success, beyond the value it returns; on a refusal, by the throwing form and through a
 * refusal function that answers with a value it holds. The README's table states these figures, and this test holds
 * each. A text is read in place, so each read is measured whole, as a range of a larger buffer and from a
 * {@code StringBuilder}.
 */
class NumberParseAllocationTest {

    private static final NumberParser PARSER = NumberParser.builder(NumberGrammar.JSON).build();
    private static final NumberParser SEPARATED = NumberParser.builder(NumberGrammar.builder()
            .allowSeparators(true).allowRadixPrefixes(true).build()).build();

    private static final String INTEGER = "1234567890123";
    private static final String DECIMAL = "-122.4194155";
    private static final String WIDE = "123456789012345678901234567890";
    private static final String BUFFER = "[1234567890123,-122.4194155,123456789012345678901234567890,1.5]";
    private static final int INTEGER_BEGIN = 1;
    private static final int INTEGER_END = INTEGER_BEGIN + INTEGER.length();
    private static final int DECIMAL_BEGIN = INTEGER_END + 1;
    private static final int DECIMAL_END = DECIMAL_BEGIN + DECIMAL.length();
    private static final int WIDE_BEGIN = DECIMAL_END + 1;
    private static final int WIDE_END = WIDE_BEGIN + WIDE.length();
    private static final int FRACTION_BEGIN = WIDE_END + 1;
    private static final int FRACTION_END = FRACTION_BEGIN + 3;
    private static final StringBuilder INTEGER_BUILDER = new StringBuilder(INTEGER);
    private static final StringBuilder DECIMAL_BUILDER = new StringBuilder(DECIMAL);
    private static final String REFUSED = "12x";

    private static final Long HELD_LONG = -1L;
    private static final Double HELD_DOUBLE = Double.NaN;
    private static final NumberRefusal<Long> LONG_SENTINEL = (text, begin, end, reason, index) -> HELD_LONG;
    private static final NumberRefusal<Double> DOUBLE_SENTINEL = (text, begin, end, reason, index) -> HELD_DOUBLE;
    private static final NumberRefusal<BigInteger> BIG_INTEGER_SENTINEL = (text, begin, end, r, i) -> BigInteger.ZERO;
    private static final NumberRefusal<BigDecimal> BIG_DECIMAL_SENTINEL = (text, begin, end, r, i) -> BigDecimal.ZERO;

    @BeforeAll
    static void measurable() {
        assumeTrue(AllocationProbe.supported(), "needs HotSpot's per-thread allocation counter");
    }

    @Test
    void longAndDouble() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("long and double");
        ledger.none("parseLong \"" + INTEGER + "\"", () -> longSink = PARSER.parseLong(INTEGER));
        ledger.none("parseLong ranged", () -> longSink = PARSER.parseLong(BUFFER, INTEGER_BEGIN, INTEGER_END,
                NumberRefusal.throwing()));
        ledger.none("parseLong StringBuilder", () -> longSink = PARSER.parseLong(INTEGER_BUILDER, 0,
                INTEGER.length(), NumberRefusal.throwing()));
        ledger.none("parseLong \"1_234_567_890_123\", separators",
                () -> longSink = SEPARATED.parseLong("1_234_567_890_123"));
        ledger.none("parseLong \"0x7fff_ffff\"", () -> longSink = SEPARATED.parseLong("0x7fff_ffff"));
        ledger.none("parseLong refused, a held sentinel",
                () -> longSink = PARSER.parseLong(REFUSED, 0, REFUSED.length(), LONG_SENTINEL));
        ledger.none("parseLong of a decimal refused, a held sentinel",
                () -> longSink = PARSER.parseLong(BUFFER, FRACTION_BEGIN, FRACTION_END, LONG_SENTINEL));
        ledger.none("parseLong out of range refused, a held sentinel",
                () -> longSink = PARSER.parseLong(BUFFER, WIDE_BEGIN, WIDE_END, LONG_SENTINEL));
        ledger.throwsAtMost("parseLong refused \"" + REFUSED + "\"", NumberSyntaxException.class,
                () -> longSink = PARSER.parseLong(REFUSED), 3_790);

        ledger.atMost("parseDouble \"" + DECIMAL + "\"", () -> doubleSink = PARSER.parseDouble(DECIMAL), 80);
        ledger.atMost("parseDouble ranged", () -> doubleSink = PARSER.parseDouble(BUFFER, DECIMAL_BEGIN,
                DECIMAL_END, NumberRefusal.throwing()), 150);
        ledger.atMost("parseDouble StringBuilder", () -> doubleSink = PARSER.parseDouble(DECIMAL_BUILDER, 0,
                DECIMAL.length(), NumberRefusal.throwing()), 150);
        ledger.atMost("parseDouble \"" + INTEGER + "\"", () -> doubleSink = PARSER.parseDouble(INTEGER), 80);
        ledger.none("parseDouble refused, a held sentinel",
                () -> doubleSink = PARSER.parseDouble(REFUSED, 0, REFUSED.length(), DOUBLE_SENTINEL));
        ledger.atMost("Double.parseDouble \"" + DECIMAL + "\", for comparison",
                () -> doubleSink = Double.parseDouble(DECIMAL), 80);
    }

    @Test
    void bigIntegerAndBigDecimal() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("BigInteger and BigDecimal");
        ledger.noneBeyond("parseBigInteger \"" + INTEGER + "\"", () -> sink = PARSER.parseBigInteger(INTEGER),
                () -> sink = BigInteger.valueOf(1234567890123L));
        ledger.noneBeyond("parseBigInteger \"" + WIDE + "\"", () -> sink = PARSER.parseBigInteger(WIDE),
                () -> sink = new BigInteger(WIDE));
        ledger.beyondAtMost("parseBigInteger ranged", () -> sink = PARSER.parseBigInteger(BUFFER, WIDE_BEGIN,
                WIDE_END, NumberRefusal.throwing()), () -> sink = new BigInteger(WIDE), 90);
        ledger.noneBeyond("parseBigDecimal \"" + INTEGER + "\"", () -> sink = PARSER.parseBigDecimal(INTEGER),
                () -> sink = BigDecimal.valueOf(1234567890123L));
        ledger.noneBeyond("parseBigDecimal \"" + DECIMAL + "\", beyond new BigDecimal(String)",
                () -> sink = PARSER.parseBigDecimal(DECIMAL), () -> sink = new BigDecimal(DECIMAL));
        ledger.noneBeyond("parseBigDecimal ranged", () -> sink = PARSER.parseBigDecimal(BUFFER, DECIMAL_BEGIN,
                DECIMAL_END, NumberRefusal.throwing()), () -> sink = new BigDecimal(DECIMAL));
        ledger.none("parseBigInteger refused, a held sentinel",
                () -> sink = PARSER.parseBigInteger(REFUSED, 0, REFUSED.length(), BIG_INTEGER_SENTINEL));
        ledger.none("parseBigDecimal refused, a held sentinel",
                () -> sink = PARSER.parseBigDecimal(REFUSED, 0, REFUSED.length(), BIG_DECIMAL_SENTINEL));
    }

    @Test
    void theGrammar() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("the grammar");
        ledger.none("isValid \"" + DECIMAL + "\"", () -> sink = NumberGrammar.JSON.isValid(DECIMAL));
        ledger.none("isValid ranged", () -> sink = NumberGrammar.JSON.isValid(BUFFER, DECIMAL_BEGIN, DECIMAL_END));
        ledger.none("isValid refused", () -> sink = NumberGrammar.JSON.isValid(REFUSED));
        ledger.none("tryParse refused", () -> sink = NumberGrammar.JSON.tryParse(REFUSED));
        ledger.atMost("tryParse \"" + DECIMAL + "\"", () -> sink = NumberGrammar.JSON.tryParse(DECIMAL), 220);
        ledger.atMost("parse \"" + DECIMAL + "\"", () -> sink = NumberGrammar.JSON.parse(DECIMAL), 200);
        ledger.throwsAtMost("parse refused \"" + REFUSED + "\"", NumberSyntaxException.class,
                () -> sink = NumberGrammar.JSON.parse(REFUSED), 3_790);
    }
}
