package io.ltr8.tson.binary;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import io.ltr8.tson.binary.schema.BytesType;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;

class TsonBinaryTest {

    private static final AtomVocabulary ALONE = AtomVocabulary.of(List.of(TsonBinary.LIBRARY.atoms()));

    @Test
    @SuppressWarnings("unchecked") // bytes is the atom byte[] is written as.
    void theLibraryAloneReadsItsAtomByNameAndByHostClass() {
        byte[] expected = {1, 2, 3};
        assertArrayEquals(expected, (byte[]) ALONE.instance("bytes").orElseThrow().read("AQID"));
        RuntimeAtom<?, ?> bytes = ALONE.atomReading(byte[].class).orElseThrow().atom();
        assertArrayEquals(expected, (byte[]) bytes.read("AQID"));
        assertSame(bytes, ALONE.atomWriting(byte[].class).orElseThrow().atom());
        StringBuilder written = new StringBuilder();
        ((RuntimeAtom<?, byte[]>) bytes).write(written, expected);
        assertEquals("AQID", written.toString());
    }

    /** A byte[] has Java's identity equality, so the library states what two decoded values compare as. */
    @Test
    void twoReadsOfOneOctetStringAreOneValue() {
        Object first = ALONE.identity(ALONE.instance("bytes").orElseThrow().read("AQID"));
        Object second = ALONE.identity(ALONE.instance("bytes").orElseThrow().read("AQID"));
        assertEquals(first, second);
        assertNotEquals(first, ALONE.identity(ALONE.instance("bytes").orElseThrow().read("AQIE")));
    }

    /** The one class the library binds is its constructor's record, and it binds nothing else. */
    @Test
    void theLibraryBindsItsConstructorAlone() {
        assertEquals(List.of(BytesType.class), List.copyOf(TsonBinary.LIBRARY.bound().values()));
    }

    @Test
    void theLibrarysTextIsTheDocumentItsDigestNames() {
        String text = TsonBinary.LIBRARY.text();
        assertEquals(TsonBinary.ID, TsonBinary.LIBRARY.id());
        assertEquals(TsonBinary.SHA256, TsonBinary.LIBRARY.sha256());

        int lineEnd = text.indexOf('\n');
        assertEquals("!!id:\"" + TsonBinary.ID + "?sha256=" + TsonBinary.SHA256 + "\"", text.substring(0, lineEnd));
        // [TSON-DATA] §2.2.1: the content hash is over every byte past the !!id line.
        byte[] content = text.substring(lineEnd + 1).getBytes(StandardCharsets.UTF_8);
        assertEquals(TsonBinary.SHA256, HexFormat.of().formatHex(sha256().digest(content)));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
