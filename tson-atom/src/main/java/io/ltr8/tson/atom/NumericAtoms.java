package io.ltr8.tson.atom;

import static io.ltr8.tson.atom.AtomLibrary.Content.NUMBER;

import io.ltr8.number.Complex;
import io.ltr8.number.Rational;
import io.ltr8.tson.atom.parser.ComplexParser;
import io.ltr8.tson.atom.parser.DecimalParser;
import io.ltr8.tson.atom.parser.FloatParser;
import io.ltr8.tson.atom.parser.IntegerParser;
import io.ltr8.tson.atom.parser.RationalParser;
import io.ltr8.tson.schema.numeric.ComplexType;
import io.ltr8.tson.schema.numeric.DecimalType;
import io.ltr8.tson.schema.numeric.FloatType;
import io.ltr8.tson.schema.numeric.IntegerSize;
import io.ltr8.tson.schema.numeric.RationalType;
import java.math.BigDecimal;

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

    static final AtomLibrary LIBRARY = library();

    private NumericAtoms() {
    }

    private static AtomLibrary library() {
        AtomLibrary.Builder library = AtomLibrary.declaredBy("numeric.tn")
                .family(DecimalType.class, DecimalParser::new)
                .family(FloatType.class, FloatParser::new)
                .family(RationalType.class, RationalParser::new)
                // The body selects the parser without configuring it: ComplexParser does not model its component
                // facet.
                .family(ComplexType.class, body -> ComplexParser.UNCONSTRAINED);

        for (int bits : INTEGER_WIDTHS) {
            library.name("int" + bits, signed(bits))
                    .name("uint" + bits, new IntegerParser(new IntegerSize(bits, false)));
        }
        library.reads(byte.class, NUMBER, signed(8)).reads(Byte.class, NUMBER, signed(8))
                .reads(short.class, NUMBER, signed(16)).reads(Short.class, NUMBER, signed(16))
                .reads(int.class, NUMBER, signed(32)).reads(Integer.class, NUMBER, signed(32))
                .reads(long.class, NUMBER, signed(64)).reads(Long.class, NUMBER, signed(64));

        return library
                .name(DecimalParser.TYPENAME, DecimalParser.UNCONSTRAINED)
                .reads(BigDecimal.class, NUMBER, DecimalParser.UNCONSTRAINED)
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
