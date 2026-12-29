package io.ltr8.tson.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.internet.CidrInet4Network;
import io.ltr8.internet.CidrInet6Network;
import io.ltr8.tson.schema.atom.AtomConstructors;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.internet.schema.Cidr4Type;
import io.ltr8.tson.internet.schema.Cidr6Type;
import io.ltr8.tson.internet.schema.Ipv4Type;
import io.ltr8.tson.internet.schema.Ipv6Type;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * Each refusal of the four network families, by its exception class, its message and its {@code expected}, and the
 * order the facets are judged in where a value breaks more than one. [TSON-DATA] §5.5 sorts the classes: a token
 * not of the format is a parse error, a prefix length outside the family's range and nonzero host bits are
 * validation errors.
 */
class NetworkRefusalTextTest {

    private static final AtomConstructors ATOMS = TsonInternet.LIBRARY.atoms().constructors();
    private static final RuntimeAtom<?, ?> IPV4 = ATOMS.instance("ipv4");
    private static final RuntimeAtom<?, ?> IPV6 = ATOMS.instance("ipv6");
    private static final RuntimeAtom<?, ?> CIDR4 = ATOMS.instance("cidr4");
    private static final RuntimeAtom<?, ?> CIDR6 = ATOMS.instance("cidr6");

    private static final String V4_MALFORMED = " is not a valid IPv4 address -- expected RFC 3986's dotted-quad "
            + "IPv4address production, no leading zeros or non-canonical forms (§5.5)";
    private static final String V6_MALFORMED =
            " is not a valid IPv6 address -- expected RFC 4291 §2.2's text representation (§5.5)";

    private static void refuses(Class<? extends AtomTypeException> kind, String message, String expected,
            Executable read) {
        AtomTypeException thrown = assertThrows(kind, read);
        assertEquals(message, thrown.getMessage());
        assertEquals(expected, thrown.expected());
    }

    private static List<CidrInet4Network> v4(String... networks) {
        return Arrays.stream(networks).map(CidrInet4Network::parse).toList();
    }

    private static List<CidrInet6Network> v6(String... networks) {
        return Arrays.stream(networks).map(CidrInet6Network::parse).toList();
    }

    private static RuntimeAtom<?, ?> cidr4(Long min, Long max, List<CidrInet4Network> within,
            List<CidrInet4Network> excluding) {
        return ATOMS.construct(new Cidr4Type("s", Optional.ofNullable(min), Optional.ofNullable(max),
                within.isEmpty() ? Optional.empty() : Optional.of(within), excluding));
    }

    private static RuntimeAtom<?, ?> cidr6(Long min, Long max, List<CidrInet6Network> within,
            List<CidrInet6Network> excluding) {
        return ATOMS.construct(new Cidr6Type("s", Optional.ofNullable(min), Optional.ofNullable(max),
                within.isEmpty() ? Optional.empty() : Optional.of(within), excluding));
    }

    @Test
    void anIpv4AddressNotOfTheFormatIsAParseError() {
        refuses(AtomParseException.class, "\"0177.0.0.1\"" + V4_MALFORMED, "an IPv4 address",
                () -> IPV4.read("0177.0.0.1"));
    }

    @Test
    void anIpv6AddressNotOfTheFormatIsAParseError() {
        refuses(AtomParseException.class, "\"1::2::3\"" + V6_MALFORMED, "an IPv6 address",
                () -> IPV6.read("1::2::3"));
    }

    @Test
    void anIpv4AddressOutsideItsNetworksIsAValidationError() {
        RuntimeAtom<?, ?> atom = ATOMS.construct(new Ipv4Type("s", Optional.of(v4("10.0.0.0/8", "192.168.0.0/16")),
                v4("10.1.0.0/16")));
        refuses(AtomValidationException.class, "\"172.16.0.1\" lies inside none of this type's permitted networks",
                "an address within one of 2 permitted networks", () -> atom.read("172.16.0.1"));
        refuses(AtomValidationException.class, "\"10.1.2.3\" lies inside a network this type excludes",
                "an address outside every excluded network", () -> atom.read("10.1.2.3"));
        RuntimeAtom<?, ?> one = ATOMS.construct(new Ipv4Type("s", Optional.of(v4("10.0.0.0/8")), v4("172.16.0.0/12")));
        refuses(AtomValidationException.class, "\"172.16.0.1\" lies inside none of this type's permitted networks",
                "an address within one of 1 permitted network", () -> one.read("172.16.0.1"));
    }

    @Test
    void anIpv6AddressOutsideItsNetworksIsAValidationError() {
        RuntimeAtom<?, ?> atom = ATOMS.construct(new Ipv6Type("s", Optional.of(v6("2001:db8::/32")),
                v6("2001:db8:1::/48")));
        refuses(AtomValidationException.class, "\"fe80::1\" lies inside none of this type's permitted networks",
                "an address within one of 1 permitted network", () -> atom.read("fe80::1"));
        refuses(AtomValidationException.class, "\"2001:db8:1::5\" lies inside a network this type excludes",
                "an address outside every excluded network", () -> atom.read("2001:db8:1::5"));
    }

    @Test
    void aCidrNotOfTheFormatIsAParseError() {
        refuses(AtomParseException.class, "\"10.0.0.0/08\" is not a valid IPv4 network -- expected RFC 4632's CIDR "
                        + "notation, an address followed by '/' and a prefix length of 0-32, with zero host bits "
                        + "beyond the prefix (§5.5)", "an IPv4 network in CIDR notation",
                () -> CIDR4.read("10.0.0.0/08"));
        refuses(AtomParseException.class, "\"2001:db8::/1000\" is not a valid IPv6 network -- expected RFC 4632's "
                        + "CIDR notation, an address followed by '/' and a prefix length of 0-128, with zero host "
                        + "bits beyond the prefix (§5.5)", "an IPv6 network in CIDR notation",
                () -> CIDR6.read("2001:db8::/1000"));
    }

    @Test
    void aPrefixLengthAboveTheFamilysWidthIsAValidationError() {
        refuses(AtomValidationException.class, "\"10.0.0.0/999\" has prefix length 999, outside the family range 0-32",
                ">= 0 and <= 32", () -> CIDR4.read("10.0.0.0/999"));
        refuses(AtomValidationException.class, "\"::/129\" has prefix length 129, outside the family range 0-128",
                ">= 0 and <= 128", () -> CIDR6.read("::/129"));
    }

    /** An over-long prefix on what is no address is no network at all, so the token is a parse error. */
    @Test
    void aMalformedAddressOutranksTheFamilyRange() {
        refuses(AtomParseException.class, "\"10.0.0/999\" is not a valid IPv4 network -- expected RFC 4632's CIDR "
                        + "notation, an address followed by '/' and a prefix length of 0-32, with zero host bits "
                        + "beyond the prefix (§5.5)", "an IPv4 network in CIDR notation",
                () -> CIDR4.read("10.0.0/999"));
        assertThrows(AtomParseException.class, () -> CIDR6.read("zz::/200"));
        assertThrows(AtomParseException.class, () -> CIDR4.read("10.0.0.0/8/999"));
        assertThrows(AtomParseException.class, () -> CIDR4.read("10.0.0/1000"));
    }

    @Test
    void nonzeroHostBitsAreAValidationError() {
        refuses(AtomValidationException.class, "\"10.1.0.0/8\" has nonzero host bits under prefix length 8 -- the "
                        + "value is a network, so every bit beyond the prefix must be zero",
                "zero host bits beyond the prefix", () -> CIDR4.read("10.1.0.0/8"));
        refuses(AtomValidationException.class, "\"2001:db8::1/32\" has nonzero host bits under prefix length 32 -- "
                        + "the value is a network, so every bit beyond the prefix must be zero",
                "zero host bits beyond the prefix", () -> CIDR6.read("2001:db8::1/32"));
    }

    @Test
    void thePrefixBoundsAreValidationErrors() {
        RuntimeAtom<?, ?> bounded = cidr4(16L, 24L, List.of(), List.of());
        refuses(AtomValidationException.class, "\"10.0.0.0/8\" has prefix length 8, less than the minimum 16", ">= 16",
                () -> bounded.read("10.0.0.0/8"));
        refuses(AtomValidationException.class, "\"10.0.0.0/25\" has prefix length 25, more than the maximum 24",
                "<= 24", () -> bounded.read("10.0.0.0/25"));
        RuntimeAtom<?, ?> bounded6 = cidr6(16L, 64L, List.of(), List.of());
        refuses(AtomValidationException.class, "\"2000::/8\" has prefix length 8, less than the minimum 16", ">= 16",
                () -> bounded6.read("2000::/8"));
        refuses(AtomValidationException.class, "\"2001:db8::/96\" has prefix length 96, more than the maximum 64",
                "<= 64", () -> bounded6.read("2001:db8::/96"));
    }

    @Test
    void aNetworkOutsideItsNetworksIsAValidationError() {
        RuntimeAtom<?, ?> atom = cidr4(null, null, v4("10.0.0.0/8"), v4("10.1.0.0/16"));
        refuses(AtomValidationException.class, "\"172.16.0.0/12\" is a subnet of none of this type's permitted "
                + "networks", "a subnet of one of 1 permitted network", () -> atom.read("172.16.0.0/12"));
        refuses(AtomValidationException.class, "\"10.0.0.0/8\" overlaps a network this type excludes",
                "a network overlapping none of the excluded ones", () -> atom.read("10.0.0.0/8"));
        RuntimeAtom<?, ?> atom6 = cidr6(null, null, v6("2001:db8::/32", "fd00::/8"), v6("2001:db8:1::/48"));
        refuses(AtomValidationException.class, "\"fe80::/10\" is a subnet of none of this type's permitted networks",
                "a subnet of one of 2 permitted networks", () -> atom6.read("fe80::/10"));
        refuses(AtomValidationException.class, "\"2001:db8:1:2::/64\" overlaps a network this type excludes",
                "a network overlapping none of the excluded ones", () -> atom6.read("2001:db8:1:2::/64"));
    }

    /** Host bits, then {@code min_prefix}, then {@code max_prefix}, then {@code within}, then {@code excluding}. */
    @Test
    void aNetworkBreakingSeveralFacetsIsRefusedByTheFirstInOrder() {
        RuntimeAtom<?, ?> atom = cidr4(16L, 20L, v4("192.168.0.0/16"), v4("10.0.0.0/8"));
        assertEquals("zero host bits beyond the prefix",
                assertThrows(AtomValidationException.class, () -> atom.read("10.1.0.0/8")).expected());
        assertEquals(">= 16", assertThrows(AtomValidationException.class, () -> atom.read("10.0.0.0/8")).expected());
        assertEquals("<= 20",
                assertThrows(AtomValidationException.class, () -> atom.read("10.0.0.0/24")).expected());
        assertEquals("a subnet of one of 1 permitted network",
                assertThrows(AtomValidationException.class, () -> atom.read("10.0.0.0/16")).expected());
    }

    @Test
    void anAddressBreakingBothListsIsRefusedByWithinFirst() {
        RuntimeAtom<?, ?> atom = ATOMS.construct(new Ipv4Type("s", Optional.of(v4("192.168.0.0/16")),
                v4("10.0.0.0/8")));
        assertEquals("an address within one of 1 permitted network",
                assertThrows(AtomValidationException.class, () -> atom.read("10.0.0.1")).expected());
    }
}
