package io.ltr8.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.internet.CidrSyntaxException.Reason;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** A CIDR network's text, read to a value of its family, and the value's containment. */
class CidrNetworkTest {

    @Test
    void aNetworkIsAValueWithContainment() {
        CidrInet4Network ten = CidrInet4Network.parse("10.0.0.0/8");
        assertEquals(ten, CidrInet4Network.parse("10.0.0.0/8"));
        assertTrue(ten.contains(CidrInet4Network.parse("10.1.0.0/16")));
        assertFalse(CidrInet4Network.parse("10.1.0.0/16").contains(ten));
        assertTrue(ten.hostBitsAreZero());
        assertFalse(CidrInet4Network.parse("10.1.0.0/8").hostBitsAreZero());
        assertEquals(CidrInet6Network.parse("2001:db8::/32"), CidrInet6Network.parse("2001:0db8:0000::/32"));
        assertEquals("2001:db8::/32", CidrInet6Network.parse("2001:0db8:0000::/32").text());
    }

    @Test
    void aNetworkContainsAnAddressOfItsFamily() {
        CidrInet4Network ten = CidrInet4Network.parse("10.0.0.0/8");
        assertTrue(ten.contains(InternetAddress.parseIpv4("10.255.0.1")));
        assertFalse(ten.contains(InternetAddress.parseIpv4("11.0.0.1")));
        CidrInet6Network documentation = CidrInet6Network.parse("2001:db8::/32");
        assertTrue(documentation.contains(InternetAddress.parseIpv6("2001:db8:ffff::1")));
        assertFalse(documentation.contains(InternetAddress.parseIpv6("2001:db9::1")));
        assertTrue(CidrInet6Network.parse("::ffff:0:0/96").contains(InternetAddress.parseIpv6("::ffff:192.0.2.1")));
    }

    /** Host bits are the value's question, not the text's. */
    @ParameterizedTest
    @ValueSource(strings = {"10.0.0.0/8", "0.0.0.0/0", "203.0.113.5/32", "192.0.2.128/25", "10.1.0.0/8"})
    void readsAnIpv4Network(String text) {
        assertEquals(text, CidrInet4Network.parse(text).text());
        assertEquals(CidrInet4Network.parse(text), CidrInet4Network.tryParse(text).orElseThrow());
        assertTrue(CidrInet4Network.isWellFormed(text));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2001:db8::/32", "::/0", "fe80::/10", "::ffff:192.0.2.0/120",
        "2001:db8:abcd:1234:5678:9abc:def0:1/128", "2001:db8::1/32"})
    void readsAnIpv6Network(String text) {
        assertEquals(text, CidrInet6Network.parse(text).text());
        assertEquals(CidrInet6Network.parse(text), CidrInet6Network.tryParse(text).orElseThrow());
        assertTrue(CidrInet6Network.isWellFormed(text));
    }

    @ParameterizedTest
    @CsvSource(value = {
        "10.0.0.0       | SLASH              | 8",
        "''             | SLASH              | 0",
        "10.0.0.0/8/16  | SLASH              | 10",
        "10.0.0.0/      | PREFIX_LENGTH      | 9",
        "10.0.0.0/08    | PREFIX_LENGTH      | 10",
        "10.0.0.0/+8    | PREFIX_LENGTH      | 9",
        "10.0.0.0/ 8    | PREFIX_LENGTH      | 9",
        "10.0.0.0/8a    | PREFIX_LENGTH      | 10",
        "10.0.0.0/1000  | PREFIX_LENGTH      | 12",
        "10.0.0.0/33    | PREFIX_ABOVE_WIDTH | 9",
        "10.0.0.0/999   | PREFIX_ABOVE_WIDTH | 9",
        "10.0.0/999     | PREFIX_ABOVE_WIDTH | 7",
        "10.0.0/1000    | PREFIX_LENGTH      | 10",
        "10.0.0/8       | ADDRESS            | 6",
        "/8             | ADDRESS            | 0",
        "0177.0.0.0/8   | ADDRESS            | 1",
        "2001:db8::/32  | ADDRESS            | 3"}, delimiter = '|')
    void refusesTextNotAnIpv4Network(String text, Reason reason, int index) {
        CidrSyntaxException thrown = assertThrows(CidrSyntaxException.class, () -> CidrInet4Network.parse(text));
        assertEquals(reason, thrown.reason(), text);
        assertEquals(index, thrown.index(), text);
        assertTrue(CidrInet4Network.tryParse(text).isEmpty());
        assertFalse(CidrInet4Network.isWellFormed(text));
        assertTrue(CidrInet4Network.parser().build().tryParse(text).isEmpty());
    }

    @ParameterizedTest
    @CsvSource(value = {
        "2001:db8::        | SLASH              | 10",
        "2001:db8::/32/48  | SLASH              | 13",
        "2001:db8::/032    | PREFIX_LENGTH      | 12",
        "2001:db8::/1000   | PREFIX_LENGTH      | 14",
        "2001:db8::/129    | PREFIX_ABOVE_WIDTH | 11",
        "2001:db8::/999    | PREFIX_ABOVE_WIDTH | 11",
        "2001:db8:::/32    | ADDRESS            | 10",
        "fe80::1%eth0/64   | ADDRESS            | 7",
        "10.0.0.0/8        | ADDRESS            | 2"}, delimiter = '|')
    void refusesTextNotAnIpv6Network(String text, Reason reason, int index) {
        CidrSyntaxException thrown = assertThrows(CidrSyntaxException.class, () -> CidrInet6Network.parse(text));
        assertEquals(reason, thrown.reason(), text);
        assertEquals(index, thrown.index(), text);
        assertTrue(CidrInet6Network.tryParse(text).isEmpty());
        assertFalse(CidrInet6Network.isWellFormed(text));
    }

    /** The prefix length's text runs from the index to the end, which is how a caller quotes it. */
    @Test
    void anOverlongPrefixLengthIsTheTextFromTheIndex() {
        CidrSyntaxException thrown =
                assertThrows(CidrSyntaxException.class, () -> CidrInet4Network.parse("10.0.0/999"));
        assertEquals("999", "10.0.0/999".substring(thrown.index()));
    }

    @Test
    void anAddressRefusalCarriesTheAddressReasonAsItsCause() {
        CidrSyntaxException thrown =
                assertThrows(CidrSyntaxException.class, () -> CidrInet4Network.parse("0177.0.0.0/8"));
        InternetAddressSyntaxException cause = assertInstanceOf(InternetAddressSyntaxException.class, thrown.getCause());
        assertEquals(InternetAddressSyntaxException.Reason.LEADING_ZERO, cause.reason());
        assertEquals(1, cause.index());
        assertNull(assertThrows(CidrSyntaxException.class, () -> CidrInet4Network.parse("10.0.0.0/33")).getCause());
    }

    @Test
    void nullIsRefusedAtEntry() {
        assertThrows(NullPointerException.class, () -> CidrInet4Network.parse(null));
        assertThrows(NullPointerException.class, () -> CidrInet6Network.tryParse(null));
        assertThrows(NullPointerException.class, () -> CidrInet6Network.isWellFormed(null));
    }
}
