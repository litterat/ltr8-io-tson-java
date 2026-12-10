package io.ltr8.net;

import static io.ltr8.net.AllocationProbe.sink;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * What a parse of an address, a network or an EUI-48 or EUI-64 allocates: on success, beyond the value it returns; on a
 * refusal, by the throwing form and by the forms that do not throw. The README's table states these figures, and
 * this test holds each.
 *
 * <p>The text is read in place, so a {@code String}, another {@link CharSequence} and a range of a larger buffer
 * cost the same, and each is measured.
 */
class AddressParseAllocationTest {

    private static final String V4 = "192.0.2.1";
    private static final String V4_IN_BUFFER = "host [192.0.2.1] port";
    private static final int V4_FROM = V4_IN_BUFFER.indexOf('[') + 1;
    private static final int V4_TO = V4_IN_BUFFER.indexOf(']');
    private static final StringBuilder V4_BUILDER = new StringBuilder(V4);
    private static final String V4_REFUSED = "192.0.2.256";
    private static final byte[] V4_OCTETS = {(byte) 192, 0, 2, 1};

    private static final String V6 = "2001:db8::1";
    private static final String V6_IN_BUFFER = "host [2001:db8::1] port";
    private static final int V6_FROM = V6_IN_BUFFER.indexOf('[') + 1;
    private static final int V6_TO = V6_IN_BUFFER.indexOf(']');
    private static final StringBuilder V6_BUILDER = new StringBuilder(V6);
    private static final String V6_REFUSED = "2001:db8::g";
    private static final byte[] V6_OCTETS = {0x20, 0x01, 0x0d, (byte) 0xb8, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1};

    private static final InternetAddressParser<Inet4Address, CidrInet4Network> V4_CONFIGURED =
            InternetAddress.ipv4Parser().within(List.of(CidrInet4Network.parse("192.0.2.0/24")))
                    .excluding(List.of(CidrInet4Network.parse("192.0.2.128/25"))).build();
    private static final String V4_OUTSIDE = "198.51.100.1";
    private static final InternetAddressParser<Inet6Address, CidrInet6Network> V6_CONFIGURED =
            InternetAddress.ipv6Parser().within(List.of(CidrInet6Network.parse("2001:db8::/32")))
                    .excluding(List.of(CidrInet6Network.parse("2001:db8:ffff::/48"))).build();
    private static final String V6_OUTSIDE = "2001:db9::1";

    private static final String NET4 = "192.0.2.0/24";
    private static final String NET4_IN_BUFFER = "route 192.0.2.0/24 via";
    private static final int NET4_FROM = NET4_IN_BUFFER.indexOf(' ') + 1;
    private static final int NET4_TO = NET4_IN_BUFFER.lastIndexOf(' ');
    private static final StringBuilder NET4_BUILDER = new StringBuilder(NET4);
    private static final String NET4_REFUSED = "192.0.2.0/33";
    private static final byte[] NET4_PREFIX = {(byte) 192, 0, 2, 0};

    private static final String NET6 = "2001:db8::/32";
    private static final String NET6_IN_BUFFER = "route 2001:db8::/32 via";
    private static final int NET6_FROM = NET6_IN_BUFFER.indexOf(' ') + 1;
    private static final int NET6_TO = NET6_IN_BUFFER.lastIndexOf(' ');
    private static final StringBuilder NET6_BUILDER = new StringBuilder(NET6);
    private static final String NET6_REFUSED = "2001:db8::/129";
    private static final byte[] NET6_PREFIX = {0x20, 0x01, 0x0d, (byte) 0xb8, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};

    private static final CidrNetworkParser<CidrInet4Network> NET4_CONFIGURED = CidrInet4Network.parser()
            .minPrefix(16).maxPrefix(28).within(List.of(CidrInet4Network.parse("10.0.0.0/8")))
            .excluding(List.of(CidrInet4Network.parse("10.1.0.0/16"))).build();
    private static final String NET4_ADMITTED = "10.2.0.0/16";
    private static final byte[] NET4_ADMITTED_PREFIX = {10, 2, 0, 0};
    private static final String NET4_EXCLUDED = "10.1.2.0/24";
    private static final CidrNetworkParser<CidrInet6Network> NET6_CONFIGURED = CidrInet6Network.parser()
            .minPrefix(32).maxPrefix(64).within(List.of(CidrInet6Network.parse("2001:db8::/32")))
            .excluding(List.of(CidrInet6Network.parse("2001:db8:ffff::/48"))).build();
    private static final String NET6_ADMITTED = "2001:db8:1::/48";
    private static final byte[] NET6_ADMITTED_PREFIX = {0x20, 0x01, 0x0d, (byte) 0xb8, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
    private static final String NET6_EXCLUDED = "2001:db8:ffff::/56";

    private static final String MAC = "00:00:5e:00:53:01";
    private static final String MAC_IN_BUFFER = "ether 00:00:5e:00:53:01 up";
    private static final int MAC_FROM = MAC_IN_BUFFER.indexOf(' ') + 1;
    private static final int MAC_TO = MAC_IN_BUFFER.lastIndexOf(' ');
    private static final StringBuilder MAC_BUILDER = new StringBuilder(MAC);
    private static final String MAC_REFUSED = "00:00:5e:00:53:0g";

    private static final String EUI64 = "02:00:5e:10:00:00:00:01";
    private static final String EUI64_IN_BUFFER = "eui64 02:00:5e:10:00:00:00:01 up";
    private static final int EUI64_FROM = EUI64_IN_BUFFER.indexOf(' ') + 1;
    private static final int EUI64_TO = EUI64_IN_BUFFER.lastIndexOf(' ');
    private static final StringBuilder EUI64_BUILDER = new StringBuilder(EUI64);
    private static final String EUI64_REFUSED = "02:00:5e:10:00:00:00:0g";

    @BeforeAll
    static void measurable() {
        assumeTrue(AllocationProbe.supported(), "needs HotSpot's per-thread allocation counter");
    }

    private static Inet4Address inet4(byte[] octets) {
        try {
            return (Inet4Address) InetAddress.getByAddress(octets);
        } catch (UnknownHostException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Inet6Address inet6(byte[] octets) {
        try {
            return Inet6Address.getByAddress(null, octets, -1);
        } catch (UnknownHostException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void ipv4() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("IPv4 address");
        Runnable value = () -> sink = inet4(V4_OCTETS);
        ledger.beyondAtMost("InternetAddress.parseIpv4 \"" + V4 + "\"", () -> sink = InternetAddress.parseIpv4(V4),
                value, 32);
        ledger.beyondAtMost("InternetAddress.parseIpv4 ranged", () -> sink = InternetAddress.parseIpv4(V4_IN_BUFFER,
                V4_FROM, V4_TO), value, 32);
        ledger.beyondAtMost("InternetAddress.parseIpv4 StringBuilder", () -> sink = InternetAddress.parseIpv4(
                V4_BUILDER), value, 32);
        ledger.beyondAtMost("InternetAddress.tryParseIpv4", () -> sink = InternetAddress.tryParseIpv4(V4), value, 56);
        ledger.beyondAtMost("InternetAddress.tryParseIpv4 ranged", () -> sink = InternetAddress.tryParseIpv4(
                V4_IN_BUFFER, V4_FROM, V4_TO), value, 56);
        ledger.none("InternetAddress.isIpv4", () -> sink = InternetAddress.isIpv4(V4));
        ledger.none("InternetAddress.isIpv4 ranged", () -> sink = InternetAddress.isIpv4(V4_IN_BUFFER, V4_FROM,
                V4_TO));
        ledger.throwsAtMost("InternetAddress.parseIpv4 refused \"" + V4_REFUSED + "\"",
                InternetAddressSyntaxException.class, () -> sink = InternetAddress.parseIpv4(V4_REFUSED), 4016);
        ledger.atMost("InternetAddress.tryParseIpv4 refused", () -> sink = InternetAddress.tryParseIpv4(V4_REFUSED),
                32);
        ledger.none("InternetAddress.isIpv4 refused", () -> sink = InternetAddress.isIpv4(V4_REFUSED));

        ledger.beyondAtMost("InternetAddressParser.IPV4.parse", () -> sink = InternetAddressParser.IPV4.parse(V4),
                value, 72);
        ledger.beyondAtMost("InternetAddressParser.IPV4.parse ranged", () -> sink = InternetAddressParser.IPV4.parse(
                V4_IN_BUFFER, V4_FROM, V4_TO), value, 72);
        ledger.beyondAtMost("InternetAddressParser.IPV4.tryParse", () -> sink = InternetAddressParser.IPV4.tryParse(
                V4), value, 96);
        ledger.atMost("InternetAddressParser.IPV4.isValid", () -> sink = InternetAddressParser.IPV4.isValid(V4), 72);
        ledger.throwsAtMost("InternetAddressParser.IPV4.parse refused", InternetAddressSyntaxException.class,
                () -> sink = InternetAddressParser.IPV4.parse(V4_REFUSED), 4016);
        ledger.atMost("InternetAddressParser.IPV4.tryParse refused", () -> sink = InternetAddressParser.IPV4.tryParse(
                V4_REFUSED), 32);
        ledger.atMost("InternetAddressParser.IPV4.isValid refused", () -> sink = InternetAddressParser.IPV4.isValid(
                V4_REFUSED), 32);

        ledger.beyondAtMost("within+excluding parser .parse", () -> sink = V4_CONFIGURED.parse(V4), value, 112);
        ledger.beyondAtMost("within+excluding parser .tryParse", () -> sink = V4_CONFIGURED.tryParse(V4), value, 136);
        ledger.atMost("within+excluding parser .isValid", () -> sink = V4_CONFIGURED.isValid(V4), 112);
        ledger.throwsAtMost("within+excluding parser .parse refused \"" + V4_OUTSIDE + "\"",
                InternetAddressConstraintException.class, () -> sink = V4_CONFIGURED.parse(V4_OUTSIDE), 3936);
        ledger.atMost("within+excluding parser .tryParse refused", () -> sink = V4_CONFIGURED.tryParse(V4_OUTSIDE),
                72);
        ledger.atMost("within+excluding parser .isValid refused", () -> sink = V4_CONFIGURED.isValid(V4_OUTSIDE), 72);
    }

    @Test
    void ipv6() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("IPv6 address");
        Runnable value = () -> sink = inet6(V6_OCTETS);
        ledger.beyondAtMost("InternetAddress.parseIpv6 \"" + V6 + "\"", () -> sink = InternetAddress.parseIpv6(V6),
                value, 40);
        ledger.beyondAtMost("InternetAddress.parseIpv6 ranged", () -> sink = InternetAddress.parseIpv6(V6_IN_BUFFER,
                V6_FROM, V6_TO), value, 40);
        ledger.beyondAtMost("InternetAddress.parseIpv6 StringBuilder", () -> sink = InternetAddress.parseIpv6(
                V6_BUILDER), value, 40);
        ledger.beyondAtMost("InternetAddress.tryParseIpv6", () -> sink = InternetAddress.tryParseIpv6(V6), value, 64);
        ledger.beyondAtMost("InternetAddress.tryParseIpv6 ranged", () -> sink = InternetAddress.tryParseIpv6(
                V6_IN_BUFFER, V6_FROM, V6_TO), value, 64);
        ledger.none("InternetAddress.isIpv6", () -> sink = InternetAddress.isIpv6(V6));
        ledger.none("InternetAddress.isIpv6 ranged", () -> sink = InternetAddress.isIpv6(V6_IN_BUFFER, V6_FROM,
                V6_TO));
        ledger.throwsAtMost("InternetAddress.parseIpv6 refused \"" + V6_REFUSED + "\"",
                InternetAddressSyntaxException.class, () -> sink = InternetAddress.parseIpv6(V6_REFUSED), 4040);
        ledger.atMost("InternetAddress.tryParseIpv6 refused", () -> sink = InternetAddress.tryParseIpv6(V6_REFUSED),
                40);
        ledger.none("InternetAddress.isIpv6 refused", () -> sink = InternetAddress.isIpv6(V6_REFUSED));

        ledger.beyondAtMost("InternetAddressParser.IPV6.parse", () -> sink = InternetAddressParser.IPV6.parse(V6),
                value, 80);
        ledger.beyondAtMost("InternetAddressParser.IPV6.parse ranged", () -> sink = InternetAddressParser.IPV6.parse(
                V6_IN_BUFFER, V6_FROM, V6_TO), value, 80);
        ledger.beyondAtMost("InternetAddressParser.IPV6.tryParse", () -> sink = InternetAddressParser.IPV6.tryParse(
                V6), value, 104);
        ledger.atMost("InternetAddressParser.IPV6.isValid", () -> sink = InternetAddressParser.IPV6.isValid(V6), 80);
        ledger.throwsAtMost("InternetAddressParser.IPV6.parse refused", InternetAddressSyntaxException.class,
                () -> sink = InternetAddressParser.IPV6.parse(V6_REFUSED), 4040);
        ledger.atMost("InternetAddressParser.IPV6.tryParse refused", () -> sink = InternetAddressParser.IPV6.tryParse(
                V6_REFUSED), 40);
        ledger.atMost("InternetAddressParser.IPV6.isValid refused", () -> sink = InternetAddressParser.IPV6.isValid(
                V6_REFUSED), 40);

        ledger.beyondAtMost("within+excluding parser .parse", () -> sink = V6_CONFIGURED.parse(V6), value, 120);
        ledger.beyondAtMost("within+excluding parser .tryParse", () -> sink = V6_CONFIGURED.tryParse(V6), value, 144);
        ledger.atMost("within+excluding parser .isValid", () -> sink = V6_CONFIGURED.isValid(V6), 120);
        ledger.throwsAtMost("within+excluding parser .parse refused \"" + V6_OUTSIDE + "\"",
                InternetAddressConstraintException.class, () -> sink = V6_CONFIGURED.parse(V6_OUTSIDE), 4016);
        ledger.atMost("within+excluding parser .tryParse refused", () -> sink = V6_CONFIGURED.tryParse(V6_OUTSIDE),
                80);
        ledger.atMost("within+excluding parser .isValid refused", () -> sink = V6_CONFIGURED.isValid(V6_OUTSIDE), 80);
    }

    @Test
    void cidrIpv4() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("IPv4 CIDR network");
        Runnable value = () -> sink = new CidrInet4Network(NET4_PREFIX, 24);
        ledger.beyondAtMost("CidrInet4Network.parse \"" + NET4 + "\"", () -> sink = CidrInet4Network.parse(NET4),
                value, 32);
        ledger.beyondAtMost("CidrInet4Network.parse ranged", () -> sink = CidrInet4Network.parse(NET4_IN_BUFFER,
                NET4_FROM, NET4_TO), value, 32);
        ledger.beyondAtMost("CidrInet4Network.parse StringBuilder", () -> sink = CidrInet4Network.parse(NET4_BUILDER),
                value, 32);
        ledger.beyondAtMost("CidrInet4Network.tryParse", () -> sink = CidrInet4Network.tryParse(NET4), value, 56);
        ledger.beyondAtMost("CidrInet4Network.tryParse ranged", () -> sink = CidrInet4Network.tryParse(NET4_IN_BUFFER,
                NET4_FROM, NET4_TO), value, 56);
        ledger.none("CidrInet4Network.isWellFormed", () -> sink = CidrInet4Network.isWellFormed(NET4));
        ledger.none("CidrInet4Network.isWellFormed ranged", () -> sink = CidrInet4Network.isWellFormed(
                NET4_IN_BUFFER, NET4_FROM, NET4_TO));
        ledger.throwsAtMost("CidrInet4Network.parse refused \"" + NET4_REFUSED + "\"", CidrSyntaxException.class,
                () -> sink = CidrInet4Network.parse(NET4_REFUSED), 3936);
        ledger.atMost("CidrInet4Network.tryParse refused", () -> sink = CidrInet4Network.tryParse(NET4_REFUSED), 32);
        ledger.none("CidrInet4Network.isWellFormed refused", () -> sink = CidrInet4Network.isWellFormed(
                NET4_REFUSED));

        ledger.beyondAtMost("CidrNetworkParser.IPV4.parse", () -> sink = CidrNetworkParser.IPV4.parse(NET4), value,
                256);
        ledger.beyondAtMost("CidrNetworkParser.IPV4.parse ranged", () -> sink = CidrNetworkParser.IPV4.parse(
                NET4_IN_BUFFER, NET4_FROM, NET4_TO), value, 256);
        ledger.beyondAtMost("CidrNetworkParser.IPV4.tryParse", () -> sink = CidrNetworkParser.IPV4.tryParse(NET4),
                value, 272);
        ledger.atMost("CidrNetworkParser.IPV4.isValid", () -> sink = CidrNetworkParser.IPV4.isValid(NET4), 312);
        ledger.throwsAtMost("CidrNetworkParser.IPV4.parse refused", CidrSyntaxException.class,
                () -> sink = CidrNetworkParser.IPV4.parse(NET4_REFUSED), 3936);
        ledger.atMost("CidrNetworkParser.IPV4.tryParse refused", () -> sink = CidrNetworkParser.IPV4.tryParse(
                NET4_REFUSED), 32);
        ledger.atMost("CidrNetworkParser.IPV4.isValid refused", () -> sink = CidrNetworkParser.IPV4.isValid(
                NET4_REFUSED), 32);

        Runnable admitted = () -> sink = new CidrInet4Network(NET4_ADMITTED_PREFIX, 16);
        ledger.beyondAtMost("prefix+within+excluding parser .parse \"" + NET4_ADMITTED + "\"",
                () -> sink = NET4_CONFIGURED.parse(NET4_ADMITTED), admitted, 456);
        ledger.beyondAtMost("prefix+within+excluding parser .tryParse", () -> sink = NET4_CONFIGURED.tryParse(
                NET4_ADMITTED), admitted, 472);
        ledger.atMost("prefix+within+excluding parser .isValid", () -> sink = NET4_CONFIGURED.isValid(NET4_ADMITTED),
                512);
        ledger.throwsAtMost("prefix+within+excluding parser .parse refused \"" + NET4_EXCLUDED + "\"",
                CidrConstraintException.class, () -> sink = NET4_CONFIGURED.parse(NET4_EXCLUDED), 4264);
        ledger.atMost("prefix+within+excluding parser .tryParse refused", () -> sink = NET4_CONFIGURED.tryParse(
                NET4_EXCLUDED), 512);
        ledger.atMost("prefix+within+excluding parser .isValid refused", () -> sink = NET4_CONFIGURED.isValid(
                NET4_EXCLUDED), 512);
    }

    @Test
    void cidrIpv6() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("IPv6 CIDR network");
        Runnable value = () -> sink = new CidrInet6Network(NET6_PREFIX, 32);
        ledger.beyondAtMost("CidrInet6Network.parse \"" + NET6 + "\"", () -> sink = CidrInet6Network.parse(NET6),
                value, 40);
        ledger.beyondAtMost("CidrInet6Network.parse ranged", () -> sink = CidrInet6Network.parse(NET6_IN_BUFFER,
                NET6_FROM, NET6_TO), value, 40);
        ledger.beyondAtMost("CidrInet6Network.parse StringBuilder", () -> sink = CidrInet6Network.parse(NET6_BUILDER),
                value, 40);
        ledger.beyondAtMost("CidrInet6Network.tryParse", () -> sink = CidrInet6Network.tryParse(NET6), value, 64);
        ledger.beyondAtMost("CidrInet6Network.tryParse ranged", () -> sink = CidrInet6Network.tryParse(NET6_IN_BUFFER,
                NET6_FROM, NET6_TO), value, 64);
        ledger.none("CidrInet6Network.isWellFormed", () -> sink = CidrInet6Network.isWellFormed(NET6));
        ledger.none("CidrInet6Network.isWellFormed ranged", () -> sink = CidrInet6Network.isWellFormed(
                NET6_IN_BUFFER, NET6_FROM, NET6_TO));
        ledger.throwsAtMost("CidrInet6Network.parse refused \"" + NET6_REFUSED + "\"", CidrSyntaxException.class,
                () -> sink = CidrInet6Network.parse(NET6_REFUSED), 3952);
        ledger.atMost("CidrInet6Network.tryParse refused", () -> sink = CidrInet6Network.tryParse(NET6_REFUSED), 40);
        ledger.none("CidrInet6Network.isWellFormed refused", () -> sink = CidrInet6Network.isWellFormed(
                NET6_REFUSED));

        ledger.beyondAtMost("CidrNetworkParser.IPV6.parse", () -> sink = CidrNetworkParser.IPV6.parse(NET6), value,
                264);
        ledger.beyondAtMost("CidrNetworkParser.IPV6.tryParse", () -> sink = CidrNetworkParser.IPV6.tryParse(NET6),
                value, 280);
        ledger.atMost("CidrNetworkParser.IPV6.isValid", () -> sink = CidrNetworkParser.IPV6.isValid(NET6), 336);
        ledger.throwsAtMost("CidrNetworkParser.IPV6.parse refused", CidrSyntaxException.class,
                () -> sink = CidrNetworkParser.IPV6.parse(NET6_REFUSED), 3952);
        ledger.atMost("CidrNetworkParser.IPV6.tryParse refused", () -> sink = CidrNetworkParser.IPV6.tryParse(
                NET6_REFUSED), 40);
        ledger.atMost("CidrNetworkParser.IPV6.isValid refused", () -> sink = CidrNetworkParser.IPV6.isValid(
                NET6_REFUSED), 40);

        Runnable admitted = () -> sink = new CidrInet6Network(NET6_ADMITTED_PREFIX, 48);
        ledger.beyondAtMost("prefix+within+excluding parser .parse \"" + NET6_ADMITTED + "\"",
                () -> sink = NET6_CONFIGURED.parse(NET6_ADMITTED), admitted, 464);
        ledger.beyondAtMost("prefix+within+excluding parser .tryParse", () -> sink = NET6_CONFIGURED.tryParse(
                NET6_ADMITTED), admitted, 480);
        ledger.atMost("prefix+within+excluding parser .isValid", () -> sink = NET6_CONFIGURED.isValid(NET6_ADMITTED),
                536);
        ledger.throwsAtMost("prefix+within+excluding parser .parse refused \"" + NET6_EXCLUDED + "\"",
                CidrConstraintException.class, () -> sink = NET6_CONFIGURED.parse(NET6_EXCLUDED), 4312);
        ledger.atMost("prefix+within+excluding parser .tryParse refused", () -> sink = NET6_CONFIGURED.tryParse(
                NET6_EXCLUDED), 536);
        ledger.atMost("prefix+within+excluding parser .isValid refused", () -> sink = NET6_CONFIGURED.isValid(
                NET6_EXCLUDED), 536);
    }

    @Test
    void eui48() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("EUI-48");
        Runnable value = () -> sink = new byte[6];
        ledger.noneBeyond("MacAddress.parseEui48 \"" + MAC + "\"", () -> sink = MacAddress.parseEui48(MAC), value);
        ledger.noneBeyond("MacAddress.parseEui48 ranged", () -> sink = MacAddress.parseEui48(MAC_IN_BUFFER,
                MAC_FROM, MAC_TO), value);
        ledger.noneBeyond("MacAddress.parseEui48 StringBuilder", () -> sink = MacAddress.parseEui48(MAC_BUILDER),
                value);
        ledger.beyondAtMost("MacAddress.tryParseEui48", () -> sink = MacAddress.tryParseEui48(MAC), value, 24);
        ledger.beyondAtMost("MacAddress.tryParseEui48 ranged", () -> sink = MacAddress.tryParseEui48(MAC_IN_BUFFER,
                MAC_FROM, MAC_TO), value, 24);
        ledger.none("MacAddress.isEui48", () -> sink = MacAddress.isEui48(MAC));
        ledger.none("MacAddress.isEui48 ranged", () -> sink = MacAddress.isEui48(MAC_IN_BUFFER, MAC_FROM, MAC_TO));
        ledger.throwsAtMost("MacAddress.parseEui48 refused \"" + MAC_REFUSED + "\"", MacAddressSyntaxException.class,
                () -> sink = MacAddress.parseEui48(MAC_REFUSED), 3896);
        ledger.atMost("MacAddress.tryParseEui48 refused", () -> sink = MacAddress.tryParseEui48(MAC_REFUSED), 32);
        ledger.none("MacAddress.isEui48 refused", () -> sink = MacAddress.isEui48(MAC_REFUSED));
    }

    @Test
    void eui64() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("EUI-64");
        Runnable value = () -> sink = new byte[8];
        ledger.noneBeyond("MacAddress.parseEui64 \"" + EUI64 + "\"", () -> sink = MacAddress.parseEui64(EUI64),
                value);
        ledger.noneBeyond("MacAddress.parseEui64 ranged", () -> sink = MacAddress.parseEui64(EUI64_IN_BUFFER,
                EUI64_FROM, EUI64_TO), value);
        ledger.noneBeyond("MacAddress.parseEui64 StringBuilder", () -> sink = MacAddress.parseEui64(EUI64_BUILDER),
                value);
        ledger.beyondAtMost("MacAddress.tryParseEui64", () -> sink = MacAddress.tryParseEui64(EUI64), value, 24);
        ledger.beyondAtMost("MacAddress.tryParseEui64 ranged", () -> sink = MacAddress.tryParseEui64(
                EUI64_IN_BUFFER, EUI64_FROM, EUI64_TO), value, 24);
        ledger.none("MacAddress.isEui64", () -> sink = MacAddress.isEui64(EUI64));
        ledger.none("MacAddress.isEui64 ranged", () -> sink = MacAddress.isEui64(EUI64_IN_BUFFER, EUI64_FROM,
                EUI64_TO));
        ledger.throwsAtMost("MacAddress.parseEui64 refused \"" + EUI64_REFUSED + "\"",
                MacAddressSyntaxException.class, () -> sink = MacAddress.parseEui64(EUI64_REFUSED), 3920);
        ledger.atMost("MacAddress.tryParseEui64 refused", () -> sink = MacAddress.tryParseEui64(EUI64_REFUSED), 32);
        ledger.none("MacAddress.isEui64 refused", () -> sink = MacAddress.isEui64(EUI64_REFUSED));
    }
}
