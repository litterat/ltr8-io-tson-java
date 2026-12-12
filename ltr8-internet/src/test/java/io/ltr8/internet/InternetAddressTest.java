package io.ltr8.internet;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.internet.InternetAddressSyntaxException.Reason;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.HexFormat;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

/** RFC 3986's {@code IPv4address} and RFC 4291 §2.2's IPv6 text forms, read to the JDK's values and written back. */
class InternetAddressTest {

    private static byte[] hex(String octets) {
        return HexFormat.of().parseHex(octets);
    }

    @ParameterizedTest
    @CsvSource({
        "192.0.2.1,       c0000201",
        "0.0.0.0,         00000000",
        "255.255.255.255, ffffffff",
        "10.0.0.1,        0a000001",
        "1.20.199.250,    0114c7fa"})
    void readsAnIpv4Address(String text, String octets) {
        assertArrayEquals(hex(octets), InternetAddress.parseIpv4(text).getAddress());
        assertEquals(text, InternetAddress.text(InternetAddress.parseIpv4(text)));
    }

    /** {@code InetAddress.ofLiteral} admits the first six of these; RFC 3986's {@code IPv4address} admits none. */
    @ParameterizedTest
    @CsvSource(value = {
        "0177.0.0.1   | LEADING_ZERO         | 1",
        "1.2.3        | UNEXPECTED_END       | 5",
        "3232235521   | OCTET_ABOVE_255      | 2",
        "256.0.0.1    | OCTET_ABOVE_255      | 2",
        "1.2.3.4.5    | OCTET_COUNT          | 7",
        "''           | UNEXPECTED_END       | 0",
        "00.0.0.0     | LEADING_ZERO         | 1",
        "1.2.3.1000   | OCTET_ABOVE_255      | 9",
        "1.2.3.4x     | UNEXPECTED_CHARACTER | 7",
        "1..2.3       | UNEXPECTED_CHARACTER | 2",
        "1.2.3.       | UNEXPECTED_END       | 6",
        "' 1.2.3.4'   | UNEXPECTED_CHARACTER | 0",
        "::1          | UNEXPECTED_CHARACTER | 0",
        "1.2.3.4/8    | UNEXPECTED_CHARACTER | 7",
        "1.2.3.\u0664 | UNEXPECTED_CHARACTER | 6"}, delimiter = '|')
    void refusesTextNotAnIpv4Address(String text, Reason reason, int index) {
        InternetAddressSyntaxException thrown =
                assertThrows(InternetAddressSyntaxException.class, () -> InternetAddress.parseIpv4(text));
        assertEquals(reason, thrown.reason(), text);
        assertEquals(index, thrown.index(), text);
        assertTrue(InternetAddress.tryParseIpv4(text).isEmpty());
        assertFalse(InternetAddress.isIpv4(text));
    }

    @ParameterizedTest
    @CsvSource({
        "1:2:3:4:5:6:7:8,                         00010002000300040005000600070008",
        "::,                                      00000000000000000000000000000000",
        "::1,                                     00000000000000000000000000000001",
        "1::,                                     00010000000000000000000000000000",
        "2001:db8::1,                             20010db8000000000000000000000001",
        "2001:DB8:0:0:0:0:0:1,                    20010db8000000000000000000000001",
        "1:2::4:5:6:7:8,                          00010002000000040005000600070008",
        "1:2:3:4:5:6:7::,                         00010002000300040005000600070000",
        "::2:3:4:5:6:7:8,                         00000002000300040005000600070008",
        "0000:0000:0000:0000:0000:0000:0000:0001, 00000000000000000000000000000001",
        "::ffff:192.0.2.1,                        00000000000000000000ffffc0000201",
        "1:2:3:4:5:6:1.2.3.4,                     00010002000300040005000601020304",
        "::1.2.3.4,                               00000000000000000000000001020304",
        "1:2:3:4:5::1.2.3.4,                      00010002000300040005000001020304",
        "fE80::aBcD,                              fe80000000000000000000000000abcd"})
    void readsAnIpv6Address(String text, String octets) {
        assertArrayEquals(hex(octets), InternetAddress.parseIpv6(text).getAddress());
    }

    @ParameterizedTest
    @CsvSource(value = {
        "1::2::3               | SECOND_COMPRESSION   | 5",
        "1:2:3:4:5:6:7:8:9     | GROUP_COUNT          | 15",
        "12345::               | GROUP_TOO_LONG       | 4",
        "1:2:3:4:5:6:7:8::     | GROUP_COUNT          | 15",
        "[::1]                 | UNEXPECTED_CHARACTER | 0",
        "::1%eth0              | UNEXPECTED_CHARACTER | 3",
        "fe80::1%eth0          | UNEXPECTED_CHARACTER | 7",
        "1:::2                 | UNEXPECTED_CHARACTER | 3",
        "1:2:3:4:5:6:7         | UNEXPECTED_END       | 13",
        "1:2:3:4:5:6:7::8      | GROUP_COUNT          | 15",
        "1::2:3:4:5:6:7:8      | GROUP_COUNT          | 14",
        "1.2.3.4::5            | GROUP_COUNT          | 1",
        "192.168.0.1           | GROUP_COUNT          | 3",
        "1:2:3:4:5:6:7:1.2.3.4 | GROUP_COUNT          | 15",
        "1:2:3:4:5:6::1.2.3.4  | GROUP_COUNT          | 14",
        "::ffff:192.0.02.1     | LEADING_ZERO         | 14",
        "::ffff:01.2.3.4       | LEADING_ZERO         | 9",
        "::ffff:1a.2.3.4       | UNEXPECTED_CHARACTER | 9",
        "::ffff:256.2.3.4      | OCTET_ABOVE_255      | 10",
        "::ffff:1.2.3.256      | OCTET_ABOVE_255      | 15",
        "::1.2.3               | UNEXPECTED_END       | 7",
        "::1.2.3.4:5           | UNEXPECTED_CHARACTER | 9",
        "::1.2.3.4.5           | OCTET_COUNT          | 9",
        "1:2:3:4:5:6:7:8x      | UNEXPECTED_CHARACTER | 15",
        "''                    | UNEXPECTED_END       | 0",
        ":                     | UNEXPECTED_END       | 1",
        ":1                    | UNEXPECTED_CHARACTER | 1",
        "1:                    | UNEXPECTED_END       | 2",
        "g::                   | UNEXPECTED_CHARACTER | 0"}, delimiter = '|')
    void refusesTextNotAnIpv6Address(String text, Reason reason, int index) {
        InternetAddressSyntaxException thrown =
                assertThrows(InternetAddressSyntaxException.class, () -> InternetAddress.parseIpv6(text));
        assertEquals(reason, thrown.reason(), text);
        assertEquals(index, thrown.index(), text);
        assertTrue(InternetAddress.tryParseIpv6(text).isEmpty());
        assertFalse(InternetAddress.isIpv6(text));
    }

    @ParameterizedTest
    @ValueSource(strings = {"192.0.2.1", "0.0.0.0", "::", "::ffff:192.0.2.1", "2001:db8::1", "1:2:3:4:5:6:1.2.3.4"})
    void theNonThrowingFormsAgreeWithParse(String text) {
        assertEquals(InternetAddress.isIpv4(text), InternetAddress.tryParseIpv4(text).isPresent());
        InternetAddress.tryParseIpv4(text).ifPresent(address -> assertEquals(InternetAddress.parseIpv4(text), address));
        assertEquals(InternetAddress.isIpv6(text), InternetAddress.tryParseIpv6(text).isPresent());
        InternetAddress.tryParseIpv6(text).ifPresent(address -> assertEquals(InternetAddress.parseIpv6(text), address));
        assertTrue(InternetAddress.isIpv4(text) != InternetAddress.isIpv6(text), text);
    }

    /** {@code InetAddress.getByAddress(byte[])} would return an {@code Inet4Address} for these octets. */
    @Test
    void anIpv4MappedAddressStaysAnIpv6Address() throws Exception {
        Inet6Address mapped = InternetAddress.parseIpv6("::ffff:192.0.2.1");
        assertInstanceOf(Inet4Address.class, InetAddress.getByAddress(mapped.getAddress()));
        assertInstanceOf(Inet6Address.class, InternetAddress.tryParseIpv6("::ffff:192.0.2.1").orElseThrow());
        assertEquals(0, mapped.getScopeId());
        assertFalse(InternetAddress.parseIpv4("192.0.2.1").equals(mapped));
    }

    @ParameterizedTest
    @CsvSource({
        "2001:DB8:0:0:0:0:0:1,  2001:db8::1",
        "::ffff:192.0.2.1,      ::ffff:192.0.2.1",
        "1:0:0:2:0:0:0:3,       1:0:0:2::3",
        "1:0:0:2:0:0:3:4,       1::2:0:0:3:4",
        "1:2:3:4:5:6:0:8,       1:2:3:4:5:6:0:8",
        "0:0:0:0:0:0:0:0,       ::",
        "2001:db8:0:0:0:0:0:0,  2001:db8::",
        "0:0:0:0:0:0:0:1,       ::1",
        "fe80:0000:0000:0000:0204:61ff:fe9d:f156, fe80::204:61ff:fe9d:f156"})
    void writesRfc5952sText(String text, String written) {
        assertEquals(written, InternetAddress.text(InternetAddress.parseIpv6(text)));
    }

    @Test
    void nullIsRefusedAtEntry() {
        assertThrows(NullPointerException.class, () -> InternetAddress.parseIpv4(null));
        assertThrows(NullPointerException.class, () -> InternetAddress.tryParseIpv6(null));
        assertThrows(NullPointerException.class, () -> InternetAddress.isIpv4(null));
    }

    @Test
    void theMessageQuotesTheTextEscaped() {
        String message = assertThrows(InternetAddressSyntaxException.class,
                () -> InternetAddress.parseIpv4("1.2.3.\n")).getMessage();
        assertTrue(message.contains("\"1.2.3.\\u000A\""), message);
        assertTrue(message.contains("IPv4"), message);
    }
}
