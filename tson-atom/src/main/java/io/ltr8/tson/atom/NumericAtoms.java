package io.ltr8.tson.atom;

import static io.ltr8.tson.schema.atom.AtomLibrary.Content.NUMBER;

import io.ltr8.number.Complex;
import io.ltr8.number.Rational;
import io.ltr8.tson.atom.parser.ComplexParser;
import io.ltr8.tson.atom.parser.DecimalParser;
import io.ltr8.tson.atom.parser.FloatParser;
import io.ltr8.tson.atom.parser.IntegerParser;
import io.ltr8.tson.atom.parser.RationalParser;
import io.ltr8.tson.schema.atom.AtomFamily;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.numeric.ComplexType;
import io.ltr8.tson.schema.numeric.DecimalType;
import io.ltr8.tson.schema.numeric.FloatType;
import io.ltr8.tson.schema.numeric.IntegerSize;
import io.ltr8.tson.schema.numeric.IntegerType;
import io.ltr8.tson.schema.numeric.RationalType;
import java.math.BigDecimal;
import java.math.BigInteger;

/**
 * {@code numeric.tn}'s atoms.
 *
 * <p>Every primitive is read beside its box, the pair easiest to leave half-stated: a component declared
 * {@code Integer} and one declared {@code int} are one position to a document, so a hole in one half is invisible
 * until a caller declares the other. {@code HostAtomsTest} pins the pairing. {@link Number} is not read: it is
 * abstract and names no family.
 *
 * <p>A Java {@code int} reads as {@code int32} rather than as an {@code integer} bounded to 32 bits. The two admit
 * the same values, and the first makes a schemaless read a preview of the schema-directed one: an {@code int}
 * component reaches the reader the same {@code int32} field would.
 *
 * <p>Nothing here writes a number under a name: many names share one host class, so a bound {@code long} carries no
 * way to know which produced it.
 */
final class NumericAtoms {

    private static final int[] INTEGER_WIDTHS = {8, 16, 32, 64, 128, 256};

    static final TsonLibrary LIBRARY = library();

    private NumericAtoms() {
    }

    private static TsonLibrary library() {
        TsonLibrary.Builder library = TsonLibrary.of(TsonBundledSchemas.NUMERIC_ID, TsonBundledSchemas.NUMERIC_SHA256,
                () -> TsonBundledSchemas.fetch(TsonBundledSchemas.NUMERIC_ID))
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
