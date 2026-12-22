package io.ltr8.tson.policy;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.ltr8.tson.policy.schema.IdentifierPolicy;
import io.ltr8.tson.policy.schema.Limits;
import io.ltr8.tson.policy.schema.Processor;
import io.ltr8.tson.policy.schema.TokenPolicy;
import io.ltr8.unicode.identifier.RestrictionLevel;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TsonPolicyTest {

    /** Every entry policy.tn declares at a path binds a class, but {@code policy.limit}, a refined {@code int64}. */
    @Test
    void theLibraryBindsEachOfItsRecordsAndTheLevelsByTheirEntries() {
        assertEquals(Map.of(
                "policy.restriction_level", RestrictionLevel.class,
                "policy.token_policy", TokenPolicy.class,
                "policy.identifier_policy", IdentifierPolicy.class,
                "policy.limits", Limits.class,
                "policy.processor", Processor.class), TsonPolicy.LIBRARY.bound());
    }

    @Test
    void theLibrarysTextIsTheDocumentItsDigestNames() {
        String text = TsonPolicy.LIBRARY.text();
        assertEquals(TsonPolicy.ID, TsonPolicy.LIBRARY.id());
        assertEquals(TsonPolicy.SHA256, TsonPolicy.LIBRARY.sha256());

        int lineEnd = text.indexOf('\n');
        assertEquals("!!id:\"" + TsonPolicy.ID + "?sha256=" + TsonPolicy.SHA256 + "\"", text.substring(0, lineEnd));
        // [TSON-DATA] §2.2.1: the content hash is over every byte past the !!id line.
        byte[] content = text.substring(lineEnd + 1).getBytes(StandardCharsets.UTF_8);
        assertEquals(TsonPolicy.SHA256, HexFormat.of().formatHex(sha256().digest(content)));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
