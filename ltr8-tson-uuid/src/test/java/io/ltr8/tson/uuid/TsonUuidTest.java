package io.ltr8.tson.uuid;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.uuid.schema.UuidType;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TsonUuidTest {

    private static final AtomVocabulary ALONE = AtomVocabulary.of(List.of(TsonUuid.LIBRARY.atoms()));

    private static final String TEXT = "9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09";

    @Test
    void theLibraryAloneReadsItsAtomByNameAndByHostClass() {
        UUID expected = UUID.fromString(TEXT);
        assertEquals(expected, ALONE.instance("uuid").orElseThrow().read(TEXT));
        assertEquals(expected, ALONE.atomReading(UUID.class).orElseThrow().atom().read(TEXT));
    }

    /** The one class the library binds is its constructor's record, and it binds nothing else. */
    @Test
    void theLibraryBindsItsConstructorAlone() {
        assertEquals(List.of(UuidType.class), List.copyOf(TsonUuid.LIBRARY.bound().values()));
    }

    @Test
    void theLibrarysTextIsTheDocumentItsDigestNames() {
        String text = TsonUuid.LIBRARY.text();
        assertEquals(TsonUuid.ID, TsonUuid.LIBRARY.id());
        assertEquals(TsonUuid.SHA256, TsonUuid.LIBRARY.sha256());

        int lineEnd = text.indexOf('\n');
        assertEquals("!!id:\"" + TsonUuid.ID + "?sha256=" + TsonUuid.SHA256 + "\"", text.substring(0, lineEnd));
        // [TSON-DATA] §2.2.1: the content hash is over every byte past the !!id line.
        byte[] content = text.substring(lineEnd + 1).getBytes(StandardCharsets.UTF_8);
        assertEquals(TsonUuid.SHA256, HexFormat.of().formatHex(sha256().digest(content)));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
