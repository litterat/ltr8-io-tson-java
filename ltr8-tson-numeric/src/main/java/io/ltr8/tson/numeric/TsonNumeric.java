package io.ltr8.tson.numeric;


import io.ltr8.number.Rational;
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
 * until a caller declares the other. {@code AtomsByHostClassTest} pins the pairing. {@link Number} is not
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
    public static final String SHA256 = "cdbb3b6dc40275dd91b617e3d3f0db1aba15fca41beefe864e140319def1a438";

    private static final int[] INTEGER_WIDTHS = {8, 16, 32, 64, 128, 256};

    /** numeric.tn's five families and their instances, over its packaged text. */
    public static final TsonLibrary LIBRARY = builder().build();

    private TsonNumeric() {
    }

    /**
     * A builder of {@link #LIBRARY}, each call a new one, for a caller to register its own reads and writes on before
     * it builds.
     */
    public static TsonLibrary.Builder builder() {
        TsonLibrary.Builder library = TsonLibrary.of(ID, SHA256, TsonNumeric.class, "/numeric.tn")
                .binds(IntegerType.class)
                .binds(IntegerSize.class)
                .binds(DecimalType.class)
                .binds(FloatType.class)
                .binds(RationalType.class)
                .binds(ComplexType.class)
                .constructor(ComplexTypeConstructor.builder())
                .instance("complex", ComplexType.UNCONSTRAINED)
                .constructor(IntegerTypeConstructor.builder())
                .instance("integer", IntegerType.UNCONSTRAINED)
                .constructor(DecimalTypeConstructor.builder())
                .instance("number", DecimalType.UNCONSTRAINED)
                .constructor(FloatTypeConstructor.builder())
                .instance(FloatType.FLOAT32.typeName(), FloatType.FLOAT32)
                .instance(FloatType.FLOAT64.typeName(), FloatType.FLOAT64)
                .constructor(RationalTypeConstructor.builder())
                .instance("rational", RationalType.UNCONSTRAINED);
        for (int bits : INTEGER_WIDTHS) {
            library.instance("int" + bits, new IntegerType(new IntegerSize(bits, true)))
                    .instance("uint" + bits, new IntegerType(new IntegerSize(bits, false)));
        }
        // An unsigned width holds its values in the next signed width's class, and every width past 64 bits
        // and integer itself in a BigInteger, so each of these classes is two atoms' natural type or more:
        // the signed width of the class, and integer, admit every value the others do.
        library.defaultFor(BigInteger.class, "integer")
                .defaultFor(short.class, "int16")
                .defaultFor(int.class, "int32")
                .defaultFor(long.class, "int64");

        return library
                // Scale is a spelling, not part of the value: [TSON-SCHEMA] §5.5 puts the value space outside the
                // lexical one, so 1 and 1.0 are one `number` and 199.90 and 199.9 are one too. BigDecimal.equals
                // separates them by scale, which would have a `= 1.0` field turn away a document writing 1,
                // refusing a conforming document rather than admitting a malformed one. stripTrailingZeros
                // normalises both directions, including 100 and 1E+2.
                .identity(BigDecimal.class, BigDecimal::stripTrailingZeros)
                .identity(Byte.class, IntegerTypeConstructor::identity)
                .identity(Short.class, IntegerTypeConstructor::identity)
                .identity(Integer.class, IntegerTypeConstructor::identity)
                .identity(Long.class, IntegerTypeConstructor::identity)
                .identity(BigInteger.class, IntegerTypeConstructor::identity)
                // The rational atom holds a TsonRational, and reads and writes the library's Rational beside it.
                .defaultFor(Rational.class, "rational");
    }
}
