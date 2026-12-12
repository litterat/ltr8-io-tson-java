package io.ltr8.internet;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.internet.MacAddressSyntaxException.Reason;
import java.util.List;
import org.junit.jupiter.api.Test;

/** EUI-48's and EUI-64's refusals, each character judged from the left before the length. */
class MacAddressTest {

    private static final String BEFORE = "mac ";
    private static final String AFTER = "-0";

    private static void refuses(String text, Reason reason, int index) {
        MacAddressSyntaxException thrown = assertThrows(MacAddressSyntaxException.class,
                () -> MacAddress.parseEui48(text));
        assertEquals(List.of(reason, index), List.of(thrown.reason(), thrown.index()), text);
        assertFalse(MacAddress.isEui48(text), text);
        assertTrue(MacAddress.tryParseEui48(text).isEmpty(), text);
        String buffer = BEFORE + text + AFTER;
        int from = BEFORE.length();
        int to = from + text.length();
        MacAddressSyntaxException ranged = assertThrows(MacAddressSyntaxException.class,
                () -> MacAddress.parseEui48(buffer, from, to));
        assertEquals(List.of(reason, index + from), List.of(ranged.reason(), ranged.index()), text);
        assertFalse(MacAddress.isEui48(buffer, from, to), text);
        assertTrue(MacAddress.tryParseEui48(buffer, from, to).isEmpty(), text);
    }

    private static void refuses64(String text, Reason reason, int index) {
        MacAddressSyntaxException thrown = assertThrows(MacAddressSyntaxException.class,
                () -> MacAddress.parseEui64(text));
        assertEquals(List.of(reason, index), List.of(thrown.reason(), thrown.index()), text);
        assertFalse(MacAddress.isEui64(text), text);
        assertTrue(MacAddress.tryParseEui64(text).isEmpty(), text);
        String buffer = BEFORE + text + AFTER;
        int from = BEFORE.length();
        int to = from + text.length();
        MacAddressSyntaxException ranged = assertThrows(MacAddressSyntaxException.class,
                () -> MacAddress.parseEui64(buffer, from, to));
        assertEquals(List.of(reason, index + from), List.of(ranged.reason(), ranged.index()), text);
        assertFalse(MacAddress.isEui64(buffer, from, to), text);
        assertTrue(MacAddress.tryParseEui64(buffer, from, to).isEmpty(), text);
    }

    @Test
    void eachReasonWithItsIndex() {
        assertAll(
                () -> refuses("nope", Reason.DIGIT, 0),
                () -> refuses("AA:BB:CC:DD:EE:FG", Reason.DIGIT, 16),
                () -> refuses("\uFF10\uFF10:00:00:00:00:00", Reason.DIGIT, 0),
                () -> refuses("AA:B:CC:DD:EE:FF", Reason.DIGIT, 4),
                () -> refuses("AA-BB:CC-DD:EE-FF", Reason.SEPARATOR, 5),
                () -> refuses("AABBCCDDEEFF", Reason.SEPARATOR, 2),
                () -> refuses("AA.BB.CC.DD.EE.FF", Reason.SEPARATOR, 2),
                () -> refuses("", Reason.LENGTH, 0),
                () -> refuses("AA:BB:CC:DD:EE", Reason.LENGTH, 14),
                () -> refuses("AA:BB:CC:DD:EE:F", Reason.LENGTH, 16),
                () -> refuses("AA:BB:CC:DD:EE:FF:", Reason.LENGTH, 17),
                () -> refuses("AA:BB:CC:DD:EE:FF\u00E9", Reason.LENGTH, 17));
    }

    @Test
    void eachEui64ReasonWithItsIndex() {
        assertAll(
                () -> refuses64("nope", Reason.DIGIT, 0),
                () -> refuses64("AA:BB:CC:DD:EE:FF:00:1G", Reason.DIGIT, 22),
                () -> refuses64("\uFF10\uFF10:00:00:00:00:00:00:00", Reason.DIGIT, 0),
                () -> refuses64("AA:BB:CC:DD:EE:FF:0:11", Reason.DIGIT, 19),
                () -> refuses64("AA-BB-CC-DD-EE-FF-00:11", Reason.SEPARATOR, 20),
                () -> refuses64("AA:BB-CC:DD:EE:FF:00:11", Reason.SEPARATOR, 5),
                () -> refuses64("AABBCCDDEEFF0011", Reason.SEPARATOR, 2),
                () -> refuses64("AA.BB.CC.DD.EE.FF.00.11", Reason.SEPARATOR, 2),
                () -> refuses64("", Reason.LENGTH, 0),
                () -> refuses64("AA:BB:CC:DD:EE:FF:00", Reason.LENGTH, 20),
                () -> refuses64("AA:BB:CC:DD:EE:FF:00:1", Reason.LENGTH, 22),
                () -> refuses64("AA:BB:CC:DD:EE:FF:00:11:", Reason.LENGTH, 23),
                () -> refuses64("AA:BB:CC:DD:EE:FF:00:11\u00E9", Reason.LENGTH, 23));
    }

    /** Neither width reads the other: the shorter text ends early, and the longer has a separator past the end. */
    @Test
    void aTextOfOneWidthIsNotAnAddressOfTheOther() {
        assertAll(
                () -> refuses64("00-1B-63-84-45-E6", Reason.LENGTH, 17),
                () -> refuses64("00:1b:63:84:45:e6", Reason.LENGTH, 17),
                () -> refuses("02-00-5E-10-00-00-00-01", Reason.LENGTH, 17),
                () -> refuses("02:00:5e:10:00:00:00:01", Reason.LENGTH, 17));
    }

    @Test
    void theFormsThatDoNotThrowReadTheSameOctets() {
        byte[] expected = {0x00, 0x1B, 0x63, (byte) 0x84, 0x45, (byte) 0xE6};
        for (String text : List.of("00-1B-63-84-45-E6", "00:1b:63:84:45:e6", "00:1B:63:84:45:e6")) {
            assertArrayEquals(expected, MacAddress.parseEui48(text), text);
            assertArrayEquals(expected, MacAddress.tryParseEui48(text).orElseThrow(), text);
            assertTrue(MacAddress.isEui48(text), text);
            String buffer = BEFORE + text + AFTER;
            int to = BEFORE.length() + text.length();
            assertArrayEquals(expected, MacAddress.parseEui48(buffer, BEFORE.length(), to), text);
            assertArrayEquals(expected, MacAddress.tryParseEui48(buffer, BEFORE.length(), to).orElseThrow(), text);
            assertTrue(MacAddress.isEui48(buffer, BEFORE.length(), to), text);
        }
        assertArrayEquals(new byte[] {-1, -1, -1, -1, -1, -1}, MacAddress.parseEui48("ff-ff-ff-ff-ff-ff"));
    }

    /** RFC 9542 §2.2.1's examples are hyphenated; the colon spelling reads to the same octets. */
    @Test
    void theEui64FormsThatDoNotThrowReadTheSameOctets() {
        byte[] expected = {0x02, 0x00, 0x5E, 0x10, 0x00, 0x00, 0x00, (byte) 0xAB};
        for (String text : List.of("02-00-5E-10-00-00-00-AB", "02:00:5e:10:00:00:00:ab", "02:00:5E:10:00:00:00:aB")) {
            assertArrayEquals(expected, MacAddress.parseEui64(text), text);
            assertArrayEquals(expected, MacAddress.tryParseEui64(text).orElseThrow(), text);
            assertTrue(MacAddress.isEui64(text), text);
            String buffer = BEFORE + text + AFTER;
            int to = BEFORE.length() + text.length();
            assertArrayEquals(expected, MacAddress.parseEui64(buffer, BEFORE.length(), to), text);
            assertArrayEquals(expected, MacAddress.tryParseEui64(buffer, BEFORE.length(), to).orElseThrow(), text);
            assertTrue(MacAddress.isEui64(buffer, BEFORE.length(), to), text);
        }
        assertArrayEquals(new byte[] {-1, -1, -1, -1, -1, -1, -1, -1},
                MacAddress.parseEui64("ff-ff-ff-ff-ff-ff-ff-ff"));
    }

    @Test
    void theMessageNamesTheWidth() {
        assertEquals("not an EUI-64 address: expected 23 characters at index 17 in \"00-1B-63-84-45-E6\"",
                assertThrows(MacAddressSyntaxException.class, () -> MacAddress.parseEui64("00-1B-63-84-45-E6"))
                        .getMessage());
        assertEquals("not an EUI-48 address: expected 17 characters at index 17 in \"02-00-5E-10-00-00-00-01\"",
                assertThrows(MacAddressSyntaxException.class, () -> MacAddress.parseEui48("02-00-5E-10-00-00-00-01"))
                        .getMessage());
    }

    @Test
    void nullIsRefusedAtEntry() {
        assertThrows(NullPointerException.class, () -> MacAddress.parseEui48(null));
        assertThrows(NullPointerException.class, () -> MacAddress.isEui48(null));
        assertThrows(NullPointerException.class, () -> MacAddress.parseEui64(null));
        assertThrows(NullPointerException.class, () -> MacAddress.tryParseEui64(null));
        assertThrows(NullPointerException.class, () -> MacAddress.isEui64(null));
    }
}
