package io.ltr8.tson.http;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.ltr8.http.MediaRange;
import io.ltr8.http.MediaType;
import io.ltr8.tson.http.schema.MediaRangeType;
import io.ltr8.tson.http.schema.MediaTypeType;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TsonHttpTest {

    private static final AtomVocabulary ALONE = AtomVocabulary.of(List.of(TsonHttp.LIBRARY.atoms()));

    @Test
    void theLibraryAloneReadsItsAtomsByNameAndByHostClass() {
        Object byName = ALONE.instance("media_type").orElseThrow().read("Text/HTML");
        assertEquals(MediaType.class, byName.getClass());
        assertEquals("text/html", byName.toString());
        assertEquals(byName, ALONE.atomReading(MediaType.class).orElseThrow().atom().read("text/html"));
        Object range = ALONE.instance("media_range").orElseThrow().read("Text/*; Q=0.50");
        assertEquals(MediaRange.class, range.getClass());
        assertEquals("text/*;q=0.5", range.toString());
        assertEquals(range, ALONE.atomReading(MediaRange.class).orElseThrow().atom().read("text/*;q=0.5"));
    }

    /** The classes the library binds are its constructors' records, and it binds nothing else. */
    @Test
    void theLibraryBindsItsConstructorsAlone() {
        assertEquals(Set.of(MediaTypeType.class, MediaRangeType.class), Set.copyOf(TsonHttp.LIBRARY.bound().values()));
    }

    @Test
    void theLibrarysTextIsTheDocumentItsDigestNames() {
        String text = TsonHttp.LIBRARY.text();
        assertEquals(TsonHttp.ID, TsonHttp.LIBRARY.id());
        assertEquals(TsonHttp.SHA256, TsonHttp.LIBRARY.sha256());

        int lineEnd = text.indexOf('\n');
        assertEquals("!!id:\"" + TsonHttp.ID + "?sha256=" + TsonHttp.SHA256 + "\"", text.substring(0, lineEnd));
        // [TSON-DATA] §2.2.1: the content hash is over every byte past the !!id line.
        byte[] content = text.substring(lineEnd + 1).getBytes(StandardCharsets.UTF_8);
        assertEquals(TsonHttp.SHA256, HexFormat.of().formatHex(sha256().digest(content)));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
