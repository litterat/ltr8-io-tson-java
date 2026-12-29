package io.ltr8.tson.docs;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.ltr8.tson.schema.atom.AtomVocabulary;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TsonDocsTest {

    @Test
    void theLibraryDeclaresNoAtomAndBindsNoClass() {
        assertEquals(Map.of(), AtomVocabulary.of(List.of(TsonDocs.LIBRARY.atoms())).instances());
        assertEquals(List.of(), List.copyOf(TsonDocs.LIBRARY.bound().values()));
    }

    @Test
    void theLibrarysTextIsTheDocumentItsDigestNames() {
        String text = TsonDocs.LIBRARY.text();
        assertEquals(TsonDocs.ID, TsonDocs.LIBRARY.id());
        assertEquals(TsonDocs.SHA256, TsonDocs.LIBRARY.sha256());

        int lineEnd = text.indexOf('\n');
        assertEquals("!!id:\"" + TsonDocs.ID + "?sha256=" + TsonDocs.SHA256 + "\"", text.substring(0, lineEnd));
        // [TSON-DATA] §2.2.1: the content hash is over every byte past the !!id line.
        byte[] content = text.substring(lineEnd + 1).getBytes(StandardCharsets.UTF_8);
        assertEquals(TsonDocs.SHA256, HexFormat.of().formatHex(sha256().digest(content)));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
