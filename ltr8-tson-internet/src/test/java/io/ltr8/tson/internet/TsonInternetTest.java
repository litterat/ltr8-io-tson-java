package io.ltr8.tson.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.ltr8.tson.internet.schema.HostType;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.unicode.identifier.Normalization;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.atom.CompiledAtoms;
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
        RuntimeAtom<?, ?> hosts = CompiledAtoms.construct(ALONE, HostType.UNCONSTRAINED, Normalization.NONE)
                .orElseThrow();
        assertEquals(AtomCarriage.STRING, hosts.carriage());
    }
}
