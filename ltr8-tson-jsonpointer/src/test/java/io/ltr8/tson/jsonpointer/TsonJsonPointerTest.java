package io.ltr8.tson.jsonpointer;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.ltr8.jsonpointer.JsonPointer;
import io.ltr8.tson.jsonpointer.schema.JsonPointerType;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;

class TsonJsonPointerTest {

    private static final AtomVocabulary ALONE = AtomVocabulary.of(List.of(TsonJsonPointer.LIBRARY.atoms()));

    @Test
    void theLibraryAloneReadsItsAtomByNameAndByHostClass() {
        JsonPointer expected = JsonPointer.of("a/b", "~");
        assertEquals(expected, ALONE.instance("json_pointer").orElseThrow().read("/a~1b/~0"));
        assertEquals(expected, ALONE.atomReading(JsonPointer.class).orElseThrow().atom().read("/a~1b/~0"));
    }

    /** The one class the library binds is its constructor's record, and it binds nothing else. */
    @Test
    void theLibraryBindsItsConstructorAlone() {
        assertEquals(List.of(JsonPointerType.class), List.copyOf(TsonJsonPointer.LIBRARY.bound().values()));
    }

    /** A pointer is a scalar: the binder would otherwise take it apart, or refuse it. */
    @Test
    void thePointerIsAScalar() {
        assertEquals(List.of(JsonPointer.class), TsonJsonPointer.LIBRARY.scalars());
    }

    @Test
    void theLibrarysTextIsTheDocumentItsDigestNames() {
        String text = TsonJsonPointer.LIBRARY.text();
        assertEquals(TsonJsonPointer.ID, TsonJsonPointer.LIBRARY.id());
        assertEquals(TsonJsonPointer.SHA256, TsonJsonPointer.LIBRARY.sha256());

        int lineEnd = text.indexOf('\n');
        assertEquals("!!id:\"" + TsonJsonPointer.ID + "?sha256=" + TsonJsonPointer.SHA256 + "\"",
                text.substring(0, lineEnd));
        // [TSON-DATA] §2.2.1: the content hash is over every byte past the !!id line.
        byte[] content = text.substring(lineEnd + 1).getBytes(StandardCharsets.UTF_8);
        assertEquals(TsonJsonPointer.SHA256, HexFormat.of().formatHex(sha256().digest(content)));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
