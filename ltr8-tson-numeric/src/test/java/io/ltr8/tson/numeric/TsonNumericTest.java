package io.ltr8.tson.numeric;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.number.Rational;
import io.ltr8.tson.numeric.schema.FloatType;
import io.ltr8.tson.numeric.schema.IntegerSize;
import io.ltr8.tson.numeric.schema.IntegerType;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.unicode.identifier.Normalization;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.atom.CompiledAtoms;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TsonNumericTest {

    private static final AtomVocabulary ALONE = AtomVocabulary.of(List.of(TsonNumeric.LIBRARY.atoms()));

    @Test
    void theLibraryAloneReadsItsAtomsByNameAndByHostClass() throws Throwable {
        assertEquals(42, ALONE.instance("int32").orElseThrow().read("42"));
        assertEquals(42L, ALONE.atomReading(long.class).orElseThrow().atom().read("42"));
        assertEquals(new BigInteger("123456789012345678901234567890"),
                atom(IntegerType.UNCONSTRAINED).read("123456789012345678901234567890"));
        assertEquals(1.5, ALONE.atomReading(double.class).orElseThrow().atom().read("1.5"));
        assertEquals(new Rational(BigInteger.ONE, BigInteger.TWO), (Rational) TextReads.bind(ALONE.instance("rational")
                .orElseThrow(), Rational.class).invokeExact((CharSequence) "1/2"));
    }

    /** Every integer body is carried as a number, the kernel's {@code count} too, so a choice of the two is not disjoint. */
    @Test
    void anIntegerIsCarriedAsANumberWhateverItsBody() {
        assertEquals(AtomCarriage.NUMBER, atom(IntegerType.UNCONSTRAINED).carriage());
        assertEquals(AtomCarriage.NUMBER,
                atom(new IntegerType(new IntegerSize(BigInteger.valueOf(3_000_000_000L), false))).carriage());
    }

    @Test
    void anApproximateBodyIsCarriedAsANumberOrAStringWhateverItsFacets() {
        assertEquals(AtomCarriage.NUMBER_OR_STRING, atom(FloatType.FLOAT64).carriage());
        assertEquals(AtomCarriage.NUMBER_OR_STRING, atom(float64(true, false)).carriage());
        assertEquals(AtomCarriage.NUMBER_OR_STRING, atom(float64(false, true)).carriage());
        assertEquals(AtomCarriage.NUMBER_OR_STRING, atom(float64(false, false)).carriage());
    }

    @Test
    void aRationalAndAComplexAreCarriedAsStrings() {
        assertEquals(AtomCarriage.STRING, ALONE.instance("rational").orElseThrow().carriage());
        assertEquals(AtomCarriage.STRING, ALONE.instance("complex").orElseThrow().carriage());
    }

    private static RuntimeAtom<?, ?> atom(Atom body) {
        return CompiledAtoms.construct(ALONE, body, Normalization.NONE).orElseThrow();
    }

    private static FloatType float64(boolean refuseNan, boolean refuseInfinity) {
        Optional<BigDecimal> none = Optional.empty();
        return new FloatType(FloatType.Format.BINARY64, none, none, none, none, refuseNan, refuseInfinity, false,
                false, false);
    }

    @Test
    void theLibrarysTextIsTheDocumentItsDigestNames() {
        String text = TsonNumeric.LIBRARY.text();
        assertEquals(TsonNumeric.ID, TsonNumeric.LIBRARY.id());
        assertEquals(TsonNumeric.SHA256, TsonNumeric.LIBRARY.sha256());

        int lineEnd = text.indexOf('\n');
        assertEquals("!!id:\"" + TsonNumeric.ID + "?sha256=" + TsonNumeric.SHA256 + "\"", text.substring(0, lineEnd));
        // [TSON-DATA] §2.2.1: the content hash is over every byte past the !!id line.
        byte[] content = text.substring(lineEnd + 1).getBytes(StandardCharsets.UTF_8);
        assertEquals(TsonNumeric.SHA256, HexFormat.of().formatHex(sha256().digest(content)));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
