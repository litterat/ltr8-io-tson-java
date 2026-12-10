package io.ltr8.net;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** The EUI-48 grammar, against RFC 9542 and against the laxer readings beside it. */
class AddressFormsTest {

    @Test
    void eui48IsSixOctetsWithOneSeparator() {
        assertArrayEquals(new byte[] {(byte) 0xAA, (byte) 0xBB, (byte) 0xCC, (byte) 0xDD, (byte) 0xEE, (byte) 0xFF},
                MacAddress.parseEui48("aa-bb-cc-dd-ee-ff"));
        assertTrue(MacAddress.isEui48("AA:BB:CC:DD:EE:FF"));
        for (String bad : List.of("AA-BB:CC-DD:EE-FF", "AA:BB:CC:DD:EE", "AA:BB:CC:DD:EE:FG", "AABBCCDDEEFF",
                "００:00:00:00:00:00")) {
            assertFalse(MacAddress.isEui48(bad), bad);
        }
    }
}
