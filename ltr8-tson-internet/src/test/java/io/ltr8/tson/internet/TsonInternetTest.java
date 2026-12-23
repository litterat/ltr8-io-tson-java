package io.ltr8.tson.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.internet.schema.HostType;
import io.ltr8.tson.schema.atom.AtomFamily;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import java.util.List;
import org.junit.jupiter.api.Test;

class TsonInternetTest {

    private static final AtomVocabulary ALONE = AtomVocabulary.of(List.of(TsonInternet.LIBRARY.atoms()));

    /**
     * A host name, an IPv4 address and a bracketed IPv6 address are each a string, so {@code host} is one string-class
     * type and a choice reads it untagged ([TSON-SCHEMA] §5.4).
     */
    @Test
    void aHostIsOneStringClassType() {
        AtomFamily<?> hosts = ALONE.family(HostType.class).orElseThrow();
        assertEquals(AtomFamily.Form.STRING, hosts.form());
        assertTrue(hosts.classStableFor(HostType.UNCONSTRAINED));
    }
}
