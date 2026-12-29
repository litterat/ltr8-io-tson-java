package io.ltr8.tson.temporal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.Period;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TsonTemporalTest {

    private static final AtomVocabulary ALONE = AtomVocabulary.of(List.of(TsonTemporal.LIBRARY.atoms()));

    private static final Map<String, Class<?>> HOSTS = Map.of(
            "date", LocalDate.class,
            "time", OffsetTime.class,
            "datetime", OffsetDateTime.class,
            "duration", Duration.class,
            "period", Period.class);

    @Test
    void theLibraryAloneReadsEachOfItsAtomsByNameAndByHostClass() {
        Map<String, String> tokens = Map.of(
                "date", "2026-12-22",
                "time", "12:00:00Z",
                "datetime", "2026-12-22T12:00:00Z",
                "duration", "PT1H30M",
                "period", "P1Y2M");
        HOSTS.forEach((name, host) -> {
            RuntimeAtom<?, ?> byName = ALONE.instance(name).orElseThrow(() -> new AssertionError(name + " has no atom"));
            Object value = byName.read(tokens.get(name));
            assertTrue(host.isInstance(value), name + " read to " + value.getClass());
            AtomVocabulary.HostAtom byHost = ALONE.atomReading(host)
                    .orElseThrow(() -> new AssertionError(host + " has none"));
            assertEquals(Optional.of(name), byHost.name());
            assertEquals(value, byHost.atom().read(tokens.get(name)), name);
        });
    }

    @Test
    void theLibrarysTextIsTheDocumentItsDigestNames() {
        String text = TsonTemporal.LIBRARY.text();
        assertEquals(TsonTemporal.ID, TsonTemporal.LIBRARY.id());
        assertEquals(TsonTemporal.SHA256, TsonTemporal.LIBRARY.sha256());

        int lineEnd = text.indexOf('\n');
        assertEquals("!!id:\"" + TsonTemporal.ID + "?sha256=" + TsonTemporal.SHA256 + "\"", text.substring(0, lineEnd));
        // [TSON-DATA] §2.2.1: the content hash is over every byte past the !!id line.
        byte[] content = text.substring(lineEnd + 1).getBytes(StandardCharsets.UTF_8);
        assertEquals(TsonTemporal.SHA256, HexFormat.of().formatHex(sha256().digest(content)));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
