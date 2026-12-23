package io.ltr8.tson.numeric;

import static io.ltr8.tson.schema.atom.AtomLibrary.Content.NUMBER;

import io.ltr8.number.Complex;
import io.ltr8.number.Rational;
import io.ltr8.tson.schema.atom.AtomFamily;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.numeric.schema.ComplexType;
import io.ltr8.tson.numeric.schema.DecimalType;
import io.ltr8.tson.numeric.schema.FloatType;
import io.ltr8.tson.numeric.schema.IntegerSize;
import io.ltr8.tson.numeric.schema.IntegerType;
import io.ltr8.tson.numeric.schema.RationalType;
import java.math.BigDecimal;
import java.math.BigInteger;

/**
 * numeric.tn, the numeric library: its identity, its content-hash digest, and the library it states.
 *
 * <p>Every primitive is read beside its box, the pair easiest to leave half-stated: a component declared
 * {@code Integer} and one declared {@code int} are one position to a document, so a hole in one half is invisible
 * until a caller declares the other. {@code StandardAtomsByHostClassTest} pins the pairing. {@link Number} is not
 * read: it is abstract and names no family.
 *
 * <p>A Java {@code int} reads as {@code int32} rather than as an {@code integer} bounded to 32 bits. The two admit
 * the same values, and the first makes a schemaless read a preview of the schema-directed one: an {@code int}
 * component reaches the reader the same {@code int32} field would.
 *
 * <p>Nothing here writes a number under a name: many names share one host class, so a bound {@code long} carries no
 * way to know which produced it.
 */
public final class TsonNumeric {

    /** numeric.tn's published identity, its {@code !!id} without the pin. */
    public static final String ID = "https://tson.io/2027/41/m/numeric.tn";

    /**
     * numeric.tn's published content-hash digest, the {@code ?sha256=} on its {@code !!id} ([TSON-SCHEMA] §10.2),
     * which the packaged text is checked against where it is loaded.
     */
    public static final String SHA256 = "bec57d0218afe40b0f12b76f84e3457342c2348b0902d7cce91a2498aa45303b";

    private static final int[] INTEGER_WIDTHS = {8, 16, 32, 64, 128, 256};

    /** numeric.tn's five families and their instances, over its packaged text. */
    public static final TsonLibrary LIBRARY = library();

    private TsonNumeric() {
    }

    private static TsonLibrary library() {
        TsonLibrary.Builder library = TsonLibrary.of(ID, SHA256, TsonNumeric.class, "/numeric.tn")
                .family(IntegerType.class, IntegerParser::new, AtomFamily.Form.NUMBER, body -> true)
                .binds(IntegerSize.class)
                .family(DecimalType.class, DecimalParser::new, AtomFamily.Form.NUMBER, body -> true)
                // A NaN or an infinity is a number token in TSON text and a string in JSON.
                .family(FloatType.class, FloatParser::new, AtomFamily.Form.NUMBER_OR_STRING,
                        body -> !body.allowNan() && !body.allowInfinity())
                // A rational's typed forms straddle classes, as a complex's do, so neither has one.
                .family(RationalType.class, RationalParser::new, AtomFamily.Form.STRING, body -> false)
                // The body selects the parser without configuring it: ComplexParser does not model its component
                // facet.
                .family(ComplexType.class, body -> ComplexParser.UNCONSTRAINED, AtomFamily.Form.STRING, body -> false);

        for (int bits : INTEGER_WIDTHS) {
            library.name("int" + bits, signed(bits))
                    .name("uint" + bits, new IntegerParser(new IntegerSize(bits, false)));
        }
        library.reads(BigInteger.class, NUMBER, IntegerParser.UNCONSTRAINED)
                .reads(byte.class, NUMBER, signed(8)).reads(Byte.class, NUMBER, signed(8))
                .reads(short.class, NUMBER, signed(16)).reads(Short.class, NUMBER, signed(16))
                .reads(int.class, NUMBER, signed(32)).reads(Integer.class, NUMBER, signed(32))
                .reads(long.class, NUMBER, signed(64)).reads(Long.class, NUMBER, signed(64));

        return library
                .name(DecimalParser.TYPENAME, DecimalParser.UNCONSTRAINED)
                .reads(BigDecimal.class, NUMBER, DecimalParser.UNCONSTRAINED)
                // Scale is a spelling, not part of the value: [TSON-SCHEMA] §5.5 puts the value space outside the
                // lexical one, so 1 and 1.0 are one `number` and 199.90 and 199.9 are one too. BigDecimal.equals
                // separates them by scale, which would have a `= 1.0` field turn away a document writing 1,
                // refusing a conforming document rather than admitting a malformed one. stripTrailingZeros
                // normalises both directions, including 100 and 1E+2.
                .identity(BigDecimal.class, BigDecimal::stripTrailingZeros)
                .name(FloatParser.FLOAT32.typeName(), FloatParser.FLOAT32)
                .reads(float.class, NUMBER, FloatParser.FLOAT32).reads(Float.class, NUMBER, FloatParser.FLOAT32)
                .name(FloatParser.FLOAT64.typeName(), FloatParser.FLOAT64)
                .reads(double.class, NUMBER, FloatParser.FLOAT64).reads(Double.class, NUMBER, FloatParser.FLOAT64)
                // Written, never read from a host class: each binds structurally rather than as an atom.
                .name(RationalParser.TYPENAME, RationalParser.UNCONSTRAINED)
                .writes(Rational.class, RationalParser.TYPENAME, RationalParser.UNCONSTRAINED)
                .name(ComplexParser.TYPENAME, ComplexParser.UNCONSTRAINED)
                .writes(Complex.class, ComplexParser.TYPENAME, ComplexParser.UNCONSTRAINED)
                .build();
    }

    /** {@code int<bits> => !integer ^ { size: { bits: <bits> signed: true } } }. */
    private static IntegerParser signed(int bits) {
        return new IntegerParser(new IntegerSize(bits, true));
    }
}
