package io.ltr8.internet;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** The EUI grammars, against RFC 9542 and against the laxer readings beside it. */
class AddressFormsTest {

    @Test
    void eui48IsSixOctetsWithOneSeparator() {
        assertArrayEquals(new byte[] {(byte) 0xAA, (byte) 0xBB, (byte) 0xCC, (byte) 0xDD, (byte) 0xEE, (byte) 0xFF},
                MacAddress.parseEui48("aa-bb-cc-dd-ee-ff"));
        assertTrue(MacAddress.isEui48("AA:BB:CC:DD:EE:FF"));
        for (String bad : List.of("AA-BB:CC-DD:EE-FF", "AA:BB:CC:DD:EE", "AA:BB:CC:DD:EE:FG", "AABBCCDDEEFF",
                "\uFF10\uFF10:00:00:00:00:00")) {
            assertFalse(MacAddress.isEui48(bad), bad);
        }
    }

    @Test
    void eui64IsEightOctetsWithOneSeparator() {
        assertArrayEquals(new byte[] {0x02, 0x00, 0x5E, (byte) 0xFF, (byte) 0xFE, 0x00, 0x53, 0x01},
                MacAddress.parseEui64("02-00-5E-FF-FE-00-53-01"));
        assertTrue(MacAddress.isEui64("02:00:5e:ff:fe:00:53:01"));
        for (String bad : List.of("02-00-5E-FF:FE-00-53-01", "02-00-5E-FF-FE-00-53", "02005EFFFE005301",
                "0200.5EFF.FE00.5301", "02-00-5E-FF-FE-00-53-01-00", "02-00-5E-00-53-01")) {
            assertFalse(MacAddress.isEui64(bad), bad);
        }
    }
}
