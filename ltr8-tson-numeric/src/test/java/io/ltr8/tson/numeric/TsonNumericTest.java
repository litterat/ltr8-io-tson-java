package io.ltr8.tson.numeric;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.ltr8.number.Rational;
import io.ltr8.tson.numeric.schema.IntegerType;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;

class TsonNumericTest {

    private static final AtomVocabulary ALONE = AtomVocabulary.of(List.of(TsonNumeric.LIBRARY.atoms()));

    @Test
    void theLibraryAloneReadsItsAtomsByNameAndByHostClass() {
        assertEquals(42, ALONE.forName("int32").orElseThrow().read("42"));
        assertEquals(42L, ALONE.forTypedPosition(long.class).orElseThrow().read("42"));
        assertEquals(new BigInteger("123456789012345678901234567890"),
                ALONE.forBody(IntegerType.UNCONSTRAINED).orElseThrow().read("123456789012345678901234567890"));
        assertEquals(1.5, ALONE.forTypedPosition(double.class).orElseThrow().read("1.5"));
        assertEquals(new Rational(BigInteger.ONE, BigInteger.TWO), ALONE.forName("rational").orElseThrow().read("1/2"));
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
