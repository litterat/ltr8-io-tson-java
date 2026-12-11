package io.ltr8.number;

import static io.ltr8.number.AllocationProbe.doubleSink;
import static io.ltr8.number.AllocationProbe.floatSink;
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

    private static final NumberParser BOUNDED = NumberParser.builder(NumberGrammar.JSON).min(new BigDecimal("-1e15"))
            .max(new BigDecimal("1e40")).build();
    private static final NumberParser STEPPED = NumberParser.builder(NumberGrammar.JSON)
            .multipleOf(new BigDecimal("3")).build();
    private static final NumberParser FRACTION_STEPPED = NumberParser.builder(NumberGrammar.JSON)
            .multipleOf(new BigDecimal("1e-7")).build();
    private static final NumberParser AT_A_BOUND = NumberParser.builder(NumberGrammar.JSON)
            .min(new BigDecimal(DECIMAL)).build();
    private static final NumberParser BELOW_INTEGER = NumberParser.builder(NumberGrammar.JSON).max(BigDecimal.ONE)
            .build();
    private static final NumberRefusal<Long> LONG_CONSTRAINT_SENTINEL = new NumberRefusal<>() {
        @Override
        public Long syntax(CharSequence text, int begin, int end, NumberSyntaxException.Reason reason, int index) {
            return HELD_LONG;
        }

        @Override
        public Long constraint(CharSequence text, int begin, int end, NumberConstraintException.Constraint broken) {
            return HELD_LONG;
        }
    };

    /** A parser's constraints, each judged on a value it admits, and a refusal by one. */
    @Test
    void underConstraints() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("under constraints");
        ledger.none("parseLong, bounds", () -> longSink = BOUNDED.parseLong(INTEGER));
        ledger.none("parseLong ranged, bounds", () -> longSink = BOUNDED.parseLong(BUFFER, INTEGER_BEGIN,
                INTEGER_END, NumberRefusal.throwing()));
        ledger.none("parseLong, multipleOf 3", () -> longSink = STEPPED.parseLong(INTEGER));
        ledger.none("parseLong, multipleOf 1e-7", () -> longSink = FRACTION_STEPPED.parseLong(INTEGER));
        ledger.none("parseLong refused by max, a held sentinel",
                () -> longSink = BELOW_INTEGER.parseLong(BUFFER, INTEGER_BEGIN, INTEGER_END,
                        LONG_CONSTRAINT_SENTINEL));
        ledger.throwsAtMost("parseLong refused by max", NumberConstraintException.class,
                () -> longSink = BELOW_INTEGER.parseLong(INTEGER), 3_730);
        ledger.atMost("parseDouble, bounds", () -> doubleSink = BOUNDED.parseDouble(DECIMAL), 80);
        ledger.atMost("parseDouble, at a bound's double", () -> doubleSink = AT_A_BOUND.parseDouble(DECIMAL), 700);
        ledger.atMost("parseDouble, multipleOf 1e-7", () -> doubleSink = FRACTION_STEPPED.parseDouble(DECIMAL),
                750);
        ledger.noneBeyond("parseBigInteger \"" + INTEGER + "\", bounds", () -> sink = BOUNDED.parseBigInteger(INTEGER),
                () -> sink = BigInteger.valueOf(1234567890123L));
        ledger.beyondAtMost("parseBigInteger \"" + WIDE + "\", bounds", () -> sink = BOUNDED.parseBigInteger(WIDE),
                () -> sink = new BigInteger(WIDE), 50);
        ledger.noneBeyond("parseBigDecimal \"" + DECIMAL + "\", bounds", () -> sink = BOUNDED.parseBigDecimal(DECIMAL),
                () -> sink = new BigDecimal(DECIMAL));
        ledger.beyondAtMost("parseBigDecimal \"" + DECIMAL + "\", multipleOf 1e-7",
                () -> sink = FRACTION_STEPPED.parseBigDecimal(DECIMAL), () -> sink = new BigDecimal(DECIMAL), 340);
    }

    private static final String HEX_FLOAT = "-0x1.91eb851eb851fp1";
    private static final String HEX_BUFFER = "[" + HEX_FLOAT + "]";
    private static final Float HELD_FLOAT = Float.NaN;
    private static final NumberRefusal<Float> FLOAT_SENTINEL = (text, begin, end, reason, index) -> HELD_FLOAT;
    private static final NumberGrammar ALL_ON = NumberGrammar.builder().allowPlusSign(true).allowLeadingPoint(true)
            .allowSeparators(true).allowRadixPrefixes(true).allowSpecialValues(true).build();

    /** The host's readings of a hexadecimal text, which the library calls once the grammar has taken the text. */
    @Test
    void hexFloatAndBinary32() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("hex-float and binary32");
        ledger.atMost("parseHexFloat \"" + HEX_FLOAT + "\"", () -> doubleSink = NumberGrammar.JSON.parseHexFloat(
                HEX_FLOAT), 40);
        ledger.atMost("parseHexFloat ranged", () -> doubleSink = NumberGrammar.JSON.parseHexFloat(HEX_BUFFER, 1,
                HEX_BUFFER.length() - 1, NumberRefusal.throwing()), 110);
        ledger.none("parseHexFloat refused, a held sentinel", () -> doubleSink = NumberGrammar.JSON.parseHexFloat(
                REFUSED, 0, REFUSED.length(), DOUBLE_SENTINEL));
        ledger.none("tryParseHexFloat refused", () -> sink = NumberGrammar.JSON.tryParseHexFloat(REFUSED));
        ledger.atMost("Double.parseDouble \"" + HEX_FLOAT + "\", for comparison",
                () -> doubleSink = Double.parseDouble(HEX_FLOAT), 40);
        ledger.atMost("parseBinary32 \"" + DECIMAL + "\"", () -> floatSink = NumberGrammar.JSON.parseBinary32(DECIMAL),
                380);
        ledger.atMost("parseBinary32 ranged", () -> floatSink = NumberGrammar.JSON.parseBinary32(BUFFER,
                DECIMAL_BEGIN, DECIMAL_END, NumberRefusal.throwing()), 450);
        ledger.atMost("parseBinary32 \"" + HEX_FLOAT + "\"", () -> floatSink = NumberGrammar.JSON.parseBinary32(
                HEX_FLOAT), 40);
        ledger.atMost("parseBinary32 \"0x7fff_ffff\", radix prefixes", () -> floatSink = ALL_ON.parseBinary32(
                "0x7fff_ffff"), 340);
        ledger.none("parseBinary32 refused, a held sentinel", () -> floatSink = NumberGrammar.JSON.parseBinary32(
                REFUSED, 0, REFUSED.length(), FLOAT_SENTINEL));
        ledger.atMost("Float.parseFloat \"" + DECIMAL + "\", for comparison",
                () -> floatSink = Float.parseFloat(DECIMAL), 380);
    }

    @Test
    void theGrammar() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("the grammar");
        ledger.none("isValid \"" + DECIMAL + "\"", () -> sink = NumberGrammar.JSON.isValid(DECIMAL));
        ledger.none("isValid ranged", () -> sink = NumberGrammar.JSON.isValid(BUFFER, DECIMAL_BEGIN, DECIMAL_END));
        ledger.none("isValid refused", () -> sink = NumberGrammar.JSON.isValid(REFUSED));
        ledger.none("scan of a buffer", () -> sink = NumberGrammar.JSON.scan(BUFFER, DECIMAL_BEGIN, BUFFER.length()));
        ledger.none("scan refused", () -> sink = NumberGrammar.JSON.scan("1.x", 0, 3));
        ledger.none("tryParse refused", () -> sink = NumberGrammar.JSON.tryParse(REFUSED));
        ledger.atMost("tryParse \"" + DECIMAL + "\"", () -> sink = NumberGrammar.JSON.tryParse(DECIMAL), 220);
        ledger.atMost("parse \"" + DECIMAL + "\"", () -> sink = NumberGrammar.JSON.parse(DECIMAL), 200);
        ledger.throwsAtMost("parse refused \"" + REFUSED + "\"", NumberSyntaxException.class,
                () -> sink = NumberGrammar.JSON.parse(REFUSED), 3_790);
    }
}
