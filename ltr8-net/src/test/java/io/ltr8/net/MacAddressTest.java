package io.ltr8.net;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.net.MacAddressSyntaxException.Reason;
import java.util.List;
import org.junit.jupiter.api.Test;

/** EUI-48's refusals, each character judged from the left before the length. */
class MacAddressTest {

    private static void refuses(String text, Reason reason, int index) {
        MacAddressSyntaxException thrown = assertThrows(MacAddressSyntaxException.class,
                () -> MacAddress.parseEui48(text));
        assertEquals(List.of(reason, index), List.of(thrown.reason(), thrown.index()), text);
        assertFalse(MacAddress.isEui48(text), text);
        assertTrue(MacAddress.tryParseEui48(text).isEmpty(), text);
    }

    @Test
    void eachReasonWithItsIndex() {
        assertAll(
                () -> refuses("nope", Reason.DIGIT, 0),
                () -> refuses("AA:BB:CC:DD:EE:FG", Reason.DIGIT, 16),
                () -> refuses("００:00:00:00:00:00", Reason.DIGIT, 0),
                () -> refuses("AA:B:CC:DD:EE:FF", Reason.DIGIT, 4),
                () -> refuses("AA-BB:CC-DD:EE-FF", Reason.SEPARATOR, 5),
                () -> refuses("AABBCCDDEEFF", Reason.SEPARATOR, 2),
                () -> refuses("AA.BB.CC.DD.EE.FF", Reason.SEPARATOR, 2),
                () -> refuses("", Reason.LENGTH, 0),
                () -> refuses("AA:BB:CC:DD:EE", Reason.LENGTH, 14),
                () -> refuses("AA:BB:CC:DD:EE:F", Reason.LENGTH, 16),
                () -> refuses("AA:BB:CC:DD:EE:FF:", Reason.LENGTH, 17),
                () -> refuses("AA:BB:CC:DD:EE:FFé", Reason.LENGTH, 17));
    }

    @Test
    void theFormsThatDoNotThrowReadTheSameOctets() {
        byte[] expected = {0x00, 0x1B, 0x63, (byte) 0x84, 0x45, (byte) 0xE6};
        for (String text : List.of("00-1B-63-84-45-E6", "00:1b:63:84:45:e6", "00:1B:63:84:45:e6")) {
            assertArrayEquals(expected, MacAddress.parseEui48(text), text);
            assertArrayEquals(expected, MacAddress.tryParseEui48(text).orElseThrow(), text);
            assertTrue(MacAddress.isEui48(text), text);
        }
        assertArrayEquals(new byte[] {-1, -1, -1, -1, -1, -1}, MacAddress.parseEui48("ff-ff-ff-ff-ff-ff"));
    }

    @Test
    void nullIsRefusedAtEntry() {
        assertThrows(NullPointerException.class, () -> MacAddress.parseEui48(null));
        assertThrows(NullPointerException.class, () -> MacAddress.isEui48(null));
    }
}
