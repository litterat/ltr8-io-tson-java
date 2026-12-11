package io.ltr8.internet;

import static io.ltr8.internet.AllocationProbe.sink;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * What a parse of an address, a network or an EUI-48 or EUI-64 allocates: on success, beyond the value it returns; on a
 * refusal, by the throwing form and by the forms that do not throw; and with the caller's functions, of octets, and
 * written. The README's table states these figures, and this test holds each.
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

    /** A caller's functions that build nothing: what the library itself allocates around them. */
    private static final Inet4AddressValue<Object> V4_VALUE = address -> Boolean.TRUE;
    private static final Inet6AddressValue<Object> V6_VALUE = (high, low) -> Boolean.TRUE;
    private static final Inet4AddressRefusal<Object> V4_REFUSAL = new Inet4AddressRefusal<>() {
        @Override
        public Object syntax(CharSequence text, int from, int to, InternetAddressSyntaxException.Reason reason,
                int index) {
            return Boolean.FALSE;
        }

        @Override
        public Object constraint(CharSequence text, int from, int to,
                InternetAddressConstraintException.Constraint constraint, int address) {
            return Boolean.FALSE;
        }
    };
    private static final Inet6AddressRefusal<Object> V6_REFUSAL = new Inet6AddressRefusal<>() {
        @Override
        public Object syntax(CharSequence text, int from, int to, InternetAddressSyntaxException.Reason reason,
                int index) {
            return Boolean.FALSE;
        }

        @Override
        public Object constraint(CharSequence text, int from, int to,
                InternetAddressConstraintException.Constraint constraint, long high, long low) {
            return Boolean.FALSE;
        }
    };
    private static final byte[] V4_BYTES = V4_IN_BUFFER.getBytes(StandardCharsets.US_ASCII);
    private static final byte[] V6_BYTES = V6_IN_BUFFER.getBytes(StandardCharsets.US_ASCII);
    private static final byte[] V4_REFUSED_BYTES = V4_REFUSED.getBytes(StandardCharsets.US_ASCII);
    private static final byte[] V6_REFUSED_BYTES = V6_REFUSED.getBytes(StandardCharsets.US_ASCII);
    private static final InternetAddressReader<Object> V4_READER = V4_CONFIGURED.reader(V4_VALUE, V4_REFUSAL);
    private static final InternetAddressReader<Object> V6_READER = V6_CONFIGURED.reader(V6_VALUE, V6_REFUSAL);
    private static final byte[] DESTINATION = new byte[64];
    private static final StringBuilder BUILDER = new StringBuilder(64);
    private static final int V4_ADDRESS = 0xC0000201;
    private static final long V6_HIGH = 0x20010DB800000000L;
    private static final long V6_LOW = 1L;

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

    private static final CidrInet4NetworkValue<Object> NET4_VALUE = (address, prefixLength) -> Boolean.TRUE;
    private static final CidrInet6NetworkValue<Object> NET6_VALUE = (high, low, prefixLength) -> Boolean.TRUE;
    private static final CidrInet4NetworkRefusal<Object> NET4_REFUSAL = new CidrInet4NetworkRefusal<>() {
        @Override
        public Object syntax(CharSequence text, int from, int to, CidrSyntaxException.Reason reason, int index) {
            return Boolean.FALSE;
        }

        @Override
        public Object constraint(CharSequence text, int from, int to, CidrConstraintException.Constraint constraint,
                int address, int prefixLength) {
            return Boolean.FALSE;
        }
    };
    private static final CidrInet6NetworkRefusal<Object> NET6_REFUSAL = new CidrInet6NetworkRefusal<>() {
        @Override
        public Object syntax(CharSequence text, int from, int to, CidrSyntaxException.Reason reason, int index) {
            return Boolean.FALSE;
        }

        @Override
        public Object constraint(CharSequence text, int from, int to, CidrConstraintException.Constraint constraint,
                long high, long low, int prefixLength) {
            return Boolean.FALSE;
        }
    };
    private static final byte[] NET4_BYTES = NET4_ADMITTED.getBytes(StandardCharsets.US_ASCII);
    private static final byte[] NET6_BYTES = NET6_ADMITTED.getBytes(StandardCharsets.US_ASCII);
    private static final CidrNetworkReader<Object> NET4_READER = NET4_CONFIGURED.reader(NET4_VALUE, NET4_REFUSAL);
    private static final CidrNetworkReader<Object> NET6_READER = NET6_CONFIGURED.reader(NET6_VALUE, NET6_REFUSAL);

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

    private static final MacAddressValue<Object> MAC_VALUE = address -> Boolean.TRUE;
    private static final MacAddressRefusal<Object> MAC_REFUSAL = (text, from, to, bits, reason, index) -> Boolean.FALSE;
    private static final byte[] MAC_BYTES = MAC_IN_BUFFER.getBytes(StandardCharsets.US_ASCII);
    private static final byte[] EUI64_BYTES = EUI64_IN_BUFFER.getBytes(StandardCharsets.US_ASCII);
    private static final MacAddressReader<Object> MAC_READER = MacAddress.eui48Reader(MAC_VALUE, MAC_REFUSAL);
    private static final MacAddressReader<Object> EUI64_READER = MacAddress.eui64Reader(MAC_VALUE, MAC_REFUSAL);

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
                InternetAddressSyntaxException.class, () -> sink = InternetAddress.parseIpv4(V4_REFUSED), 3984);
        ledger.none("InternetAddress.tryParseIpv4 refused", () -> sink = InternetAddress.tryParseIpv4(V4_REFUSED));
        ledger.none("InternetAddress.isIpv4 refused", () -> sink = InternetAddress.isIpv4(V4_REFUSED));

        ledger.beyondAtMost("InternetAddressParser.IPV4.parse", () -> sink = InternetAddressParser.IPV4.parse(V4),
                value, 32);
        ledger.beyondAtMost("InternetAddressParser.IPV4.parse ranged", () -> sink = InternetAddressParser.IPV4.parse(
                V4_IN_BUFFER, V4_FROM, V4_TO), value, 32);
        ledger.beyondAtMost("InternetAddressParser.IPV4.tryParse", () -> sink = InternetAddressParser.IPV4.tryParse(
                V4), value, 56);
        ledger.none("InternetAddressParser.IPV4.isValid", () -> sink = InternetAddressParser.IPV4.isValid(V4));
        ledger.throwsAtMost("InternetAddressParser.IPV4.parse refused", InternetAddressSyntaxException.class,
                () -> sink = InternetAddressParser.IPV4.parse(V4_REFUSED), 3984);
        ledger.none("InternetAddressParser.IPV4.tryParse refused", () -> sink = InternetAddressParser.IPV4.tryParse(
                V4_REFUSED));
        ledger.none("InternetAddressParser.IPV4.isValid refused", () -> sink = InternetAddressParser.IPV4.isValid(
                V4_REFUSED));

        ledger.beyondAtMost("within+excluding parser .parse", () -> sink = V4_CONFIGURED.parse(V4), value, 32);
        ledger.beyondAtMost("within+excluding parser .tryParse", () -> sink = V4_CONFIGURED.tryParse(V4), value, 56);
        ledger.none("within+excluding parser .isValid", () -> sink = V4_CONFIGURED.isValid(V4));
        ledger.throwsAtMost("within+excluding parser .parse refused \"" + V4_OUTSIDE + "\"",
                InternetAddressConstraintException.class, () -> sink = V4_CONFIGURED.parse(V4_OUTSIDE), 3896);
        ledger.none("within+excluding parser .tryParse refused", () -> sink = V4_CONFIGURED.tryParse(V4_OUTSIDE));
        ledger.none("within+excluding parser .isValid refused", () -> sink = V4_CONFIGURED.isValid(V4_OUTSIDE));

        ledger.none("the same parser, .parse with functions that build nothing", () -> sink = V4_CONFIGURED.parse(
                V4, V4_VALUE, V4_REFUSAL));
        ledger.none("the same, refused by an option", () -> sink = V4_CONFIGURED.parse(V4_OUTSIDE, V4_VALUE,
                V4_REFUSAL));
        ledger.none("the same, refused as text", () -> sink = V4_CONFIGURED.parse(V4_REFUSED, V4_VALUE, V4_REFUSAL));
        ledger.none("the same, of octets", () -> sink = V4_CONFIGURED.parse(V4_BYTES, V4_FROM, V4_TO, V4_VALUE,
                V4_REFUSAL));
        ledger.atMost("the same, of octets refused as text: the view the refusal is handed", () -> sink =
                V4_CONFIGURED.parse(V4_REFUSED_BYTES, 0, V4_REFUSED_BYTES.length, V4_VALUE, V4_REFUSAL), 24);
        ledger.none("its reader, .read", () -> sink = V4_READER.read(V4));
        ledger.none("its reader, .read of octets", () -> sink = V4_READER.read(V4_BYTES, V4_FROM, V4_TO));
        ledger.none("InternetAddress.writeIpv4 to octets", () -> sink = InternetAddress.writeIpv4(V4_ADDRESS,
                DESTINATION, 0));
        ledger.none("InternetAddress.writeIpv4 to a StringBuilder", () -> {
            BUILDER.setLength(0);
            InternetAddress.writeIpv4(V4_ADDRESS, BUILDER);
        });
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
                InternetAddressSyntaxException.class, () -> sink = InternetAddress.parseIpv6(V6_REFUSED), 3984);
        ledger.none("InternetAddress.tryParseIpv6 refused", () -> sink = InternetAddress.tryParseIpv6(V6_REFUSED));
        ledger.none("InternetAddress.isIpv6 refused", () -> sink = InternetAddress.isIpv6(V6_REFUSED));

        ledger.beyondAtMost("InternetAddressParser.IPV6.parse", () -> sink = InternetAddressParser.IPV6.parse(V6),
                value, 40);
        ledger.beyondAtMost("InternetAddressParser.IPV6.parse ranged", () -> sink = InternetAddressParser.IPV6.parse(
                V6_IN_BUFFER, V6_FROM, V6_TO), value, 40);
        ledger.beyondAtMost("InternetAddressParser.IPV6.tryParse", () -> sink = InternetAddressParser.IPV6.tryParse(
                V6), value, 64);
        ledger.none("InternetAddressParser.IPV6.isValid", () -> sink = InternetAddressParser.IPV6.isValid(V6));
        ledger.throwsAtMost("InternetAddressParser.IPV6.parse refused", InternetAddressSyntaxException.class,
                () -> sink = InternetAddressParser.IPV6.parse(V6_REFUSED), 3984);
        ledger.none("InternetAddressParser.IPV6.tryParse refused", () -> sink = InternetAddressParser.IPV6.tryParse(
                V6_REFUSED));
        ledger.none("InternetAddressParser.IPV6.isValid refused", () -> sink = InternetAddressParser.IPV6.isValid(
                V6_REFUSED));

        ledger.beyondAtMost("within+excluding parser .parse", () -> sink = V6_CONFIGURED.parse(V6), value, 40);
        ledger.beyondAtMost("within+excluding parser .tryParse", () -> sink = V6_CONFIGURED.tryParse(V6), value, 64);
        ledger.none("within+excluding parser .isValid", () -> sink = V6_CONFIGURED.isValid(V6));
        ledger.throwsAtMost("within+excluding parser .parse refused \"" + V6_OUTSIDE + "\"",
                InternetAddressConstraintException.class, () -> sink = V6_CONFIGURED.parse(V6_OUTSIDE), 4016);
        ledger.none("within+excluding parser .tryParse refused", () -> sink = V6_CONFIGURED.tryParse(V6_OUTSIDE));
        ledger.none("within+excluding parser .isValid refused", () -> sink = V6_CONFIGURED.isValid(V6_OUTSIDE));

        ledger.none("the same parser, .parse with functions that build nothing", () -> sink = V6_CONFIGURED.parse(
                V6, V6_VALUE, V6_REFUSAL));
        ledger.none("the same, refused by an option", () -> sink = V6_CONFIGURED.parse(V6_OUTSIDE, V6_VALUE,
                V6_REFUSAL));
        ledger.none("the same, refused as text", () -> sink = V6_CONFIGURED.parse(V6_REFUSED, V6_VALUE, V6_REFUSAL));
        ledger.none("the same, of octets", () -> sink = V6_CONFIGURED.parse(V6_BYTES, V6_FROM, V6_TO, V6_VALUE,
                V6_REFUSAL));
        ledger.atMost("the same, of octets refused as text: the view the refusal is handed", () -> sink =
                V6_CONFIGURED.parse(V6_REFUSED_BYTES, 0, V6_REFUSED_BYTES.length, V6_VALUE, V6_REFUSAL), 24);
        ledger.none("its reader, .read", () -> sink = V6_READER.read(V6));
        ledger.none("its reader, .read of octets", () -> sink = V6_READER.read(V6_BYTES, V6_FROM, V6_TO));
        ledger.none("InternetAddress.writeIpv6 to octets", () -> sink = InternetAddress.writeIpv6(V6_HIGH, V6_LOW,
                DESTINATION, 0));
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
                () -> sink = CidrInet4Network.parse(NET4_REFUSED), 3864);
        ledger.none("CidrInet4Network.tryParse refused", () -> sink = CidrInet4Network.tryParse(NET4_REFUSED));
        ledger.none("CidrInet4Network.isWellFormed refused", () -> sink = CidrInet4Network.isWellFormed(
                NET4_REFUSED));

        ledger.beyondAtMost("CidrNetworkParser.IPV4.parse", () -> sink = CidrNetworkParser.IPV4.parse(NET4), value,
                32);
        ledger.beyondAtMost("CidrNetworkParser.IPV4.parse ranged", () -> sink = CidrNetworkParser.IPV4.parse(
                NET4_IN_BUFFER, NET4_FROM, NET4_TO), value, 32);
        ledger.beyondAtMost("CidrNetworkParser.IPV4.tryParse", () -> sink = CidrNetworkParser.IPV4.tryParse(NET4),
                value, 56);
        ledger.none("CidrNetworkParser.IPV4.isValid", () -> sink = CidrNetworkParser.IPV4.isValid(NET4));
        ledger.throwsAtMost("CidrNetworkParser.IPV4.parse refused", CidrSyntaxException.class,
                () -> sink = CidrNetworkParser.IPV4.parse(NET4_REFUSED), 3864);
        ledger.none("CidrNetworkParser.IPV4.tryParse refused", () -> sink = CidrNetworkParser.IPV4.tryParse(
                NET4_REFUSED));
        ledger.none("CidrNetworkParser.IPV4.isValid refused", () -> sink = CidrNetworkParser.IPV4.isValid(
                NET4_REFUSED));

        Runnable admitted = () -> sink = new CidrInet4Network(NET4_ADMITTED_PREFIX, 16);
        ledger.beyondAtMost("prefix+within+excluding parser .parse \"" + NET4_ADMITTED + "\"",
                () -> sink = NET4_CONFIGURED.parse(NET4_ADMITTED), admitted, 32);
        ledger.beyondAtMost("prefix+within+excluding parser .tryParse", () -> sink = NET4_CONFIGURED.tryParse(
                NET4_ADMITTED), admitted, 56);
        ledger.none("prefix+within+excluding parser .isValid", () -> sink = NET4_CONFIGURED.isValid(NET4_ADMITTED));
        ledger.throwsAtMost("prefix+within+excluding parser .parse refused \"" + NET4_EXCLUDED + "\"",
                CidrConstraintException.class, () -> sink = NET4_CONFIGURED.parse(NET4_EXCLUDED), 3840);
        ledger.none("prefix+within+excluding parser .tryParse refused", () -> sink = NET4_CONFIGURED.tryParse(
                NET4_EXCLUDED));
        ledger.none("prefix+within+excluding parser .isValid refused", () -> sink = NET4_CONFIGURED.isValid(
                NET4_EXCLUDED));

        ledger.none("the same parser, .parse with functions that build nothing", () -> sink = NET4_CONFIGURED.parse(
                NET4_ADMITTED, NET4_VALUE, NET4_REFUSAL));
        ledger.none("the same, refused by an option", () -> sink = NET4_CONFIGURED.parse(NET4_EXCLUDED, NET4_VALUE,
                NET4_REFUSAL));
        ledger.none("the same, refused as text", () -> sink = NET4_CONFIGURED.parse(NET4_REFUSED, NET4_VALUE,
                NET4_REFUSAL));
        ledger.none("its reader, .read of octets", () -> sink = NET4_READER.read(NET4_BYTES, 0, NET4_BYTES.length));
        ledger.none("CidrInet4Network.writeText to octets", () -> sink = CidrInet4Network.writeText(0xC0000200, 24,
                DESTINATION, 0));
        ledger.none("CidrInet4Network.writeText to a StringBuilder", () -> {
            BUILDER.setLength(0);
            CidrInet4Network.writeText(0xC0000200, 24, BUILDER);
        });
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
                () -> sink = CidrInet6Network.parse(NET6_REFUSED), 3872);
        ledger.none("CidrInet6Network.tryParse refused", () -> sink = CidrInet6Network.tryParse(NET6_REFUSED));
        ledger.none("CidrInet6Network.isWellFormed refused", () -> sink = CidrInet6Network.isWellFormed(
                NET6_REFUSED));

        ledger.beyondAtMost("CidrNetworkParser.IPV6.parse", () -> sink = CidrNetworkParser.IPV6.parse(NET6), value,
                40);
        ledger.beyondAtMost("CidrNetworkParser.IPV6.tryParse", () -> sink = CidrNetworkParser.IPV6.tryParse(NET6),
                value, 64);
        ledger.none("CidrNetworkParser.IPV6.isValid", () -> sink = CidrNetworkParser.IPV6.isValid(NET6));
        ledger.throwsAtMost("CidrNetworkParser.IPV6.parse refused", CidrSyntaxException.class,
                () -> sink = CidrNetworkParser.IPV6.parse(NET6_REFUSED), 3872);
        ledger.none("CidrNetworkParser.IPV6.tryParse refused", () -> sink = CidrNetworkParser.IPV6.tryParse(
                NET6_REFUSED));
        ledger.none("CidrNetworkParser.IPV6.isValid refused", () -> sink = CidrNetworkParser.IPV6.isValid(
                NET6_REFUSED));

        Runnable admitted = () -> sink = new CidrInet6Network(NET6_ADMITTED_PREFIX, 48);
        ledger.beyondAtMost("prefix+within+excluding parser .parse \"" + NET6_ADMITTED + "\"",
                () -> sink = NET6_CONFIGURED.parse(NET6_ADMITTED), admitted, 40);
        ledger.beyondAtMost("prefix+within+excluding parser .tryParse", () -> sink = NET6_CONFIGURED.tryParse(
                NET6_ADMITTED), admitted, 64);
        ledger.none("prefix+within+excluding parser .isValid", () -> sink = NET6_CONFIGURED.isValid(NET6_ADMITTED));
        ledger.throwsAtMost("prefix+within+excluding parser .parse refused \"" + NET6_EXCLUDED + "\"",
                CidrConstraintException.class, () -> sink = NET6_CONFIGURED.parse(NET6_EXCLUDED), 3896);
        ledger.none("prefix+within+excluding parser .tryParse refused", () -> sink = NET6_CONFIGURED.tryParse(
                NET6_EXCLUDED));
        ledger.none("prefix+within+excluding parser .isValid refused", () -> sink = NET6_CONFIGURED.isValid(
                NET6_EXCLUDED));

        ledger.none("the same parser, .parse with functions that build nothing", () -> sink = NET6_CONFIGURED.parse(
                NET6_ADMITTED, NET6_VALUE, NET6_REFUSAL));
        ledger.none("the same, refused by an option", () -> sink = NET6_CONFIGURED.parse(NET6_EXCLUDED, NET6_VALUE,
                NET6_REFUSAL));
        ledger.none("the same, refused as text", () -> sink = NET6_CONFIGURED.parse(NET6_REFUSED, NET6_VALUE,
                NET6_REFUSAL));
        ledger.none("its reader, .read of octets", () -> sink = NET6_READER.read(NET6_BYTES, 0, NET6_BYTES.length));
        ledger.none("CidrInet6Network.writeText to octets", () -> sink = CidrInet6Network.writeText(
                0x20010DB800000000L, 0, 32, DESTINATION, 0));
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
                () -> sink = MacAddress.parseEui48(MAC_REFUSED), 3864);
        ledger.none("MacAddress.tryParseEui48 refused", () -> sink = MacAddress.tryParseEui48(MAC_REFUSED));
        ledger.none("MacAddress.isEui48 refused", () -> sink = MacAddress.isEui48(MAC_REFUSED));

        ledger.none("MacAddress.parseEui48 with functions that build nothing", () -> sink = MacAddress.parseEui48(
                MAC, MAC_VALUE, MAC_REFUSAL));
        ledger.none("the same, refused", () -> sink = MacAddress.parseEui48(MAC_REFUSED, MAC_VALUE, MAC_REFUSAL));
        ledger.none("the same, of octets", () -> sink = MacAddress.parseEui48(MAC_BYTES, MAC_FROM, MAC_TO, MAC_VALUE,
                MAC_REFUSAL));
        ledger.none("its reader, .read", () -> sink = MAC_READER.read(MAC));
        ledger.none("its reader, .read of octets", () -> sink = MAC_READER.read(MAC_BYTES, MAC_FROM, MAC_TO));
        ledger.none("MacAddress.writeEui48 to octets", () -> sink = MacAddress.writeEui48(0x00005E005301L,
                DESTINATION, 0));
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
                MacAddressSyntaxException.class, () -> sink = MacAddress.parseEui64(EUI64_REFUSED), 3896);
        ledger.none("MacAddress.tryParseEui64 refused", () -> sink = MacAddress.tryParseEui64(EUI64_REFUSED));
        ledger.none("MacAddress.isEui64 refused", () -> sink = MacAddress.isEui64(EUI64_REFUSED));

        ledger.none("MacAddress.parseEui64 with functions that build nothing", () -> sink = MacAddress.parseEui64(
                EUI64, MAC_VALUE, MAC_REFUSAL));
        ledger.none("its reader, .read", () -> sink = EUI64_READER.read(EUI64));
        ledger.none("its reader, .read of octets", () -> sink = EUI64_READER.read(EUI64_BYTES, EUI64_FROM,
                EUI64_TO));
        ledger.none("MacAddress.writeEui64 to octets", () -> sink = MacAddress.writeEui64(0x02005E1000000001L,
                DESTINATION, 0));
    }
}
