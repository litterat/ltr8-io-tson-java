package io.ltr8.internet;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Optional;

/**
 * IPv4 and IPv6 addresses read from text and written back: RFC 3986's {@code IPv4address} (four {@code dec-octet}s,
 * no leading zeros, no short or integer forms) and RFC 4291 §2.2's IPv6 text forms, written in RFC 5952's spelling.
 * The value is the JDK's {@link Inet4Address} or {@link Inet6Address}; {@link #ipv4Parser()} and
 * {@link #ipv6Parser()} add the networks an address must lie within or outside, and the caller's own functions in
 * place of the JDK's value and the library's exceptions. Each form here is that of
 * {@link InternetAddressParser#IPV4} or {@link InternetAddressParser#IPV6}.
 *
 * <p><b>Not {@code java.net.InetAddress}'s parsing.</b> Its literal parsing is far more lenient than the RFC
 * grammars: it accepts {@code 0177.0.0.1}, the BSD short form {@code 1.2.3} and a bare 32-bit integer, the leniency
 * behind well-known SSRF filter bypasses. The text is read here, and the JDK's value is built from the octets.
 *
 * <p><b>Text is any {@link CharSequence}, read in place.</b> A parse reads it by index and copies none of it, a
 * {@code String} included, unless it refuses it; each form also takes a range {@code [from, to)} of a larger buffer.
 * The sequence must not change during a call, and nothing retains it after the call returns.
 *
 * <p><b>An address is also written from its bits</b>, into the caller's {@code byte[]}, and an IPv4 address into a
 * {@link StringBuilder} too, so that a caller holding them builds no {@code InetAddress} and no {@code String} to
 * write one. An IPv6 address has no {@code StringBuilder} writer: appending its {@link #text(Inet6Address)}, written as
 * octets and made a {@code String} once, is no slower than a builder taking it a character at a time.
 */
public final class InternetAddress {

    private static final byte[] HEX = "0123456789abcdef".getBytes(StandardCharsets.US_ASCII);

    /**
     * The longest text of each family, {@code 255.255.255.255} and eight groups of four: a destination with this much
     * room from the offset is not measured first.
     */
    static final int IPV4_LONGEST = 15;
    static final int IPV6_LONGEST = 39;

    private InternetAddress() {
    }

    /**
     * The IPv4 address {@code text} names.
     *
     * @throws InternetAddressSyntaxException if it is not RFC 3986's {@code IPv4address}
     * @throws NullPointerException if {@code text} is null
     */
    public static Inet4Address parseIpv4(CharSequence text) {
        return InternetAddressParser.IPV4.parse(text);
    }

    /**
     * The IPv4 address {@code text} names over {@code [from, to)}.
     *
     * @throws InternetAddressSyntaxException if it is not RFC 3986's {@code IPv4address}
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static Inet4Address parseIpv4(CharSequence text, int from, int to) {
        return InternetAddressParser.IPV4.parse(text, from, to);
    }

    public static Optional<Inet4Address> tryParseIpv4(CharSequence text) {
        return InternetAddressParser.IPV4.tryParse(text);
    }

    public static Optional<Inet4Address> tryParseIpv4(CharSequence text, int from, int to) {
        return InternetAddressParser.IPV4.tryParse(text, from, to);
    }

    public static boolean isIpv4(CharSequence text) {
        return InternetAddressParser.IPV4.isValid(text);
    }

    public static boolean isIpv4(CharSequence text, int from, int to) {
        return InternetAddressParser.IPV4.isValid(text, from, to);
    }

    /**
     * The IPv6 address {@code text} names, always an {@link Inet6Address}, an IPv4-mapped one included.
     *
     * @throws InternetAddressSyntaxException if it is not one of RFC 4291 §2.2's text forms
     * @throws NullPointerException if {@code text} is null
     */
    public static Inet6Address parseIpv6(CharSequence text) {
        return InternetAddressParser.IPV6.parse(text);
    }

    /**
     * The IPv6 address {@code text} names over {@code [from, to)}, always an {@link Inet6Address}.
     *
     * @throws InternetAddressSyntaxException if it is not one of RFC 4291 §2.2's text forms
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static Inet6Address parseIpv6(CharSequence text, int from, int to) {
        return InternetAddressParser.IPV6.parse(text, from, to);
    }

    public static Optional<Inet6Address> tryParseIpv6(CharSequence text) {
        return InternetAddressParser.IPV6.tryParse(text);
    }

    public static Optional<Inet6Address> tryParseIpv6(CharSequence text, int from, int to) {
        return InternetAddressParser.IPV6.tryParse(text, from, to);
    }

    public static boolean isIpv6(CharSequence text) {
        return InternetAddressParser.IPV6.isValid(text);
    }

    public static boolean isIpv6(CharSequence text, int from, int to) {
        return InternetAddressParser.IPV6.isValid(text, from, to);
    }

    /**
     * The JDK's value of the IPv4 address {@code address}, as {@link Inet4AddressValue#of} receives one: the value
     * {@link #parseIpv4(CharSequence)} makes, so that {@code InternetAddress::inet4Address} is that function.
     */
    public static Inet4Address inet4Address(int address) {
        return (Inet4Address) AddressFamily.IPV4.address(Networks.octets(0, address & 0xFFFFFFFFL, 4));
    }

    /**
     * The JDK's value of the IPv6 address whose halves are {@code high} and {@code low}, as
     * {@link Inet6AddressValue#of} receives them: the value {@link #parseIpv6(CharSequence)} makes, an
     * {@link Inet6Address} for an IPv4-mapped address too, so that {@code InternetAddress::inet6Address} is that
     * function.
     */
    public static Inet6Address inet6Address(long high, long low) {
        return (Inet6Address) AddressFamily.IPV6.address(Networks.octets(high, low, 16));
    }

    /** {@code address} as dotted-quad text. */
    public static String text(Inet4Address address) {
        return ipv4Text(address.getAddress());
    }

    /** {@code address} in RFC 5952's text, its scope, if it has one, not written. */
    public static String text(Inet6Address address) {
        return ipv6Text(address.getAddress());
    }

    /**
     * Writes the IPv4 address {@code address}, as {@link Inet4AddressValue#of} receives one, into {@code destination}
     * from {@code offset}: its dotted-quad text, as {@link #text(Inet4Address)} writes it, in ASCII octets.
     *
     * @return the index after the last octet written
     * @throws IndexOutOfBoundsException if {@code destination} has too few octets from {@code offset} for the text,
     *         before anything is written
     * @throws NullPointerException if {@code destination} is null
     */
    public static int writeIpv4(int address, byte[] destination, int offset) {
        Objects.requireNonNull(destination, "destination");
        if (offset < 0 || destination.length - offset < IPV4_LONGEST) {
            Objects.checkFromIndexSize(offset, ipv4Length(address), destination.length);
        }
        return writeIpv4(address, (Object) destination, offset);
    }

    /**
     * Appends the IPv4 address {@code address} to {@code destination}, as {@link #writeIpv4(int, byte[], int)} writes
     * it. The builder grows as it does for any append.
     *
     * @throws NullPointerException if {@code destination} is null
     */
    public static void writeIpv4(int address, StringBuilder destination) {
        writeIpv4(address, Objects.requireNonNull(destination, "destination"), 0);
    }

    /**
     * Writes the IPv6 address whose halves are {@code high} and {@code low}, as {@link Inet6AddressValue#of} receives
     * them, into {@code destination} from {@code offset}: RFC 5952's text, as {@link #text(Inet6Address)} writes it,
     * in ASCII octets.
     *
     * @return the index after the last octet written
     * @throws IndexOutOfBoundsException if {@code destination} has too few octets from {@code offset} for the text,
     *         before anything is written
     * @throws NullPointerException if {@code destination} is null
     */
    public static int writeIpv6(long high, long low, byte[] destination, int offset) {
        Objects.requireNonNull(destination, "destination");
        if (offset < 0 || destination.length - offset < IPV6_LONGEST) {
            Objects.checkFromIndexSize(offset, ipv6Length(high, low), destination.length);
        }
        return writeIpv6(high, low, (Object) destination, offset);
    }

    /** A builder of a parser of IPv4 addresses that lie within or outside networks. */
    public static InternetAddressParser.Builder<Inet4Address, CidrInet4Network> ipv4Parser() {
        return new InternetAddressParser.Builder<>(AddressFamily.IPV4);
    }

    /** A builder of a parser of IPv6 addresses that lie within or outside networks. */
    public static InternetAddressParser.Builder<Inet6Address, CidrInet6Network> ipv6Parser() {
        return new InternetAddressParser.Builder<>(AddressFamily.IPV6);
    }

    /** {@code octets} as dotted-quad text. */
    static String ipv4Text(byte[] octets) {
        int address = (int) Networks.low(octets);
        byte[] text = new byte[IPV4_LONGEST];
        return new String(text, 0, writeIpv4(address, (Object) text, 0), StandardCharsets.ISO_8859_1);
    }

    /**
     * {@code octets} in RFC 5952's canonical form: lowercase hex, no leading zeros in a group, and the
     * longest run of two or more zero groups replaced by {@code ::} -- the leftmost such run where two tie.
     *
     * <p>Canonical rather than the uncompressed eight-group spelling, because this is what a network writes
     * back through: {@code 2001:db8::/32} returning as {@code 2001:db8:0:0:0:0:0:0/32} would be legal and
     * useless. A non-canonical input is still normalised -- {@code 2001:0db8:0000:...} comes back compressed
     * -- which is what it means for the value to be the octets rather than the text.
     */
    static String ipv6Text(byte[] octets) {
        long high = Networks.high(octets);
        long low = Networks.low(octets);
        // Written as octets and made a String once: quicker than through a StringBuilder, a character at a time.
        byte[] text = new byte[IPV6_LONGEST];
        return new String(text, 0, writeIpv6(high, low, (Object) text, 0), StandardCharsets.ISO_8859_1);
    }

    static int ipv4Length(int address) {
        return decimalLength(address >>> 24) + decimalLength(address >>> 16 & 0xFF)
                + decimalLength(address >>> 8 & 0xFF) + decimalLength(address & 0xFF) + 3;
    }

    /** Into a {@code byte[]} from {@code at}, or appended to a {@link StringBuilder}; the index after it either way. */
    static int writeIpv4(int address, Object destination, int at) {
        for (int shift = 24; shift >= 0; shift -= 8) {
            if (shift < 24) {
                at = put(destination, at, '.');
            }
            int octet = address >>> shift & 0xFF;
            if (octet >= 100) {
                at = put(destination, at, (char) ('0' + octet / 100));
            }
            if (octet >= 10) {
                at = put(destination, at, (char) ('0' + octet / 10 % 10));
            }
            at = put(destination, at, (char) ('0' + octet % 10));
        }
        return at;
    }

    static int ipv6Length(long high, long low) {
        if (isIpv4Mapped(high, low)) {
            return 7 + ipv4Length((int) low);
        }
        long run = longestZeroRun(high, low);
        int start = (int) (run >> 32);
        int end = start + (int) run;
        int length = 0;
        int written = 0;
        for (int i = 0; i < 8; i++) {
            if (i < start || i >= end) {
                length += hexLength(group(high, low, i));
                written++;
            }
        }
        // A colon between every two groups written, where `::` takes the place of one, and one more at either end.
        return start < 0 ? length + 7 : length + written + (start == 0 ? 1 : 0) + (end == 8 ? 1 : 0);
    }

    static int writeIpv6(long high, long low, Object destination, int at) {
        if (isIpv4Mapped(high, low)) {
            // RFC 5952 §5: an IPv4-mapped address keeps its dotted tail, which is the spelling it was written
            // in and the one a reader of it expects back.
            at = put(destination, at, ':');
            at = put(destination, at, ':');
            for (int i = 0; i < 4; i++) {
                at = put(destination, at, 'f');
            }
            at = put(destination, at, ':');
            return writeIpv4((int) low, destination, at);
        }
        long run = longestZeroRun(high, low);
        int start = (int) (run >> 32);
        int end = start + (int) run;
        for (int i = 0; i < 8; i++) {
            if (i == start) {
                // Always both colons: the run may end the address, and there is then no group after it to
                // supply the second one.
                at = put(destination, at, ':');
                at = put(destination, at, ':');
                i = end - 1;
                continue;
            }
            if (i > 0 && i != end) {
                at = put(destination, at, ':');
            }
            int group = group(high, low, i);
            for (int shift = (hexLength(group) - 1) * 4; shift >= 0; shift -= 4) {
                at = put(destination, at, (char) HEX[group >>> shift & 0xF]);
            }
        }
        return at;
    }

    /** A network's {@code /} and prefix length, into {@code destination} from {@code at}; the index after them. */
    static int writePrefixLength(int prefixLength, Object destination, int at) {
        at = put(destination, at, '/');
        if (prefixLength >= 100) {
            at = put(destination, at, (char) ('0' + prefixLength / 100));
        }
        if (prefixLength >= 10) {
            at = put(destination, at, (char) ('0' + prefixLength / 10 % 10));
        }
        return put(destination, at, (char) ('0' + prefixLength % 10));
    }

    private static boolean isIpv4Mapped(long high, long low) {
        return high == 0 && low >>> 32 == 0xFFFF;
    }

    /**
     * The leftmost longest run of two or more zero groups, as its first group in the high 32 bits and its length in
     * the low; a first group of -1 where there is none, since RFC 5952 §4.2.2 never compresses a single group.
     */
    private static long longestZeroRun(long high, long low) {
        int bestStart = -1;
        int bestLength = 1;
        for (int i = 0; i < 8; i++) {
            if (group(high, low, i) != 0) {
                continue;
            }
            int end = i;
            while (end < 8 && group(high, low, end) == 0) {
                end++;
            }
            if (end - i > bestLength) {
                bestStart = i;
                bestLength = end - i;
            }
            i = end;
        }
        return (long) bestStart << 32 | (bestStart < 0 ? 0 : bestLength);
    }

    private static int group(long high, long low, int i) {
        return (int) ((i < 4 ? high : low) >>> 16 * (3 - (i & 3))) & 0xFFFF;
    }

    private static int hexLength(int group) {
        return group == 0 ? 1 : (35 - Integer.numberOfLeadingZeros(group)) / 4;
    }

    private static int decimalLength(int octet) {
        return octet >= 100 ? 3 : octet >= 10 ? 2 : 1;
    }

    private static int put(Object destination, int at, char c) {
        if (destination instanceof byte[] octets) {
            octets[at] = (byte) c;
        } else {
            ((StringBuilder) destination).append(c);
        }
        return at + 1;
    }
}
