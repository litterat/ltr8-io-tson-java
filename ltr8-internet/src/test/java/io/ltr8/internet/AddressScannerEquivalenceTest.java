package io.ltr8.internet;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.InetAddress;
import java.util.Optional;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The scanning address grammar accepts exactly the language of a regex-and-split oracle written straight from the
 * RFCs' productions, and reads the same octets: every string up to length five over the grammar's alphabet, and
 * seeded fuzzed strings assembled from the fragments an address is made of.
 */
class AddressScannerEquivalenceTest {

    private static final String ALPHABET = "0125.:af%";

    private static final String[] FRAGMENTS = {"0", "1", "00", "01", "9", "10", "25", "255", "256", "300", "ff",
        "FFFF", "0db8", "12345", "abcd", "g", ":", "::", ":::", ".", "..", "1.2.3.4", "192.0.2.1", "%", "/", " "};

    @Test
    void everyShortStringOverTheAlphabet() {
        char[] text = new char[5];
        for (int length = 0; length <= text.length; length++) {
            int count = (int) Math.pow(ALPHABET.length(), length);
            for (int n = 0; n < count; n++) {
                int rest = n;
                for (int i = 0; i < length; i++) {
                    text[i] = ALPHABET.charAt(rest % ALPHABET.length());
                    rest /= ALPHABET.length();
                }
                agree(new String(text, 0, length));
            }
        }
    }

    @Test
    void fuzzedStringsOfAddressFragments() {
        Random random = new Random(1258);
        for (int n = 0; n < 300_000; n++) {
            StringBuilder text = new StringBuilder();
            int parts = random.nextInt(18);
            for (int i = 0; i < parts; i++) {
                text.append(FRAGMENTS[random.nextInt(FRAGMENTS.length)]);
                if (random.nextInt(3) > 0) {
                    text.append(random.nextBoolean() ? ':' : '.');
                }
            }
            agree(text.toString());
        }
    }

    @Test
    void groupCountsAroundEight() {
        for (int groups = 0; groups <= 10; groups++) {
            for (int at = -1; at <= groups; at++) {
                StringBuilder text = new StringBuilder();
                for (int i = 0; i < groups; i++) {
                    text.append(i == at ? "::" : i == 0 || i - 1 == at ? "" : ":").append(Integer.toHexString(i + 1));
                }
                if (at == groups) {
                    text.append("::");
                }
                agree(text.toString());
                agree(text + ":1.2.3.4");
                agree(text + "1.2.3.4");
            }
        }
    }

    private static void agree(String text) {
        byte[] v4 = Oracle.ipv4(text);
        Optional<java.net.Inet4Address> ipv4 = InternetAddress.tryParseIpv4(text);
        assertEquals(v4 != null, ipv4.isPresent(), () -> "IPv4 '" + text + "'");
        assertEquals(v4 != null, InternetAddress.isIpv4(text), () -> "IPv4 '" + text + "'");
        ipv4.map(InetAddress::getAddress).ifPresent(octets -> assertArrayEquals(v4, octets, text));
        byte[] v6 = Oracle.ipv6(text);
        Optional<java.net.Inet6Address> ipv6 = InternetAddress.tryParseIpv6(text);
        assertEquals(v6 != null, ipv6.isPresent(), () -> "IPv6 '" + text + "'");
        assertEquals(v6 != null, InternetAddress.isIpv6(text), () -> "IPv6 '" + text + "'");
        ipv6.map(InetAddress::getAddress).ifPresent(octets -> assertArrayEquals(v6, octets, text));
    }

    /** RFC 3986's {@code IPv4address} as a regex, and RFC 4291 §2.2 by splitting at {@code ::} and {@code :}. */
    private static final class Oracle {

        private static final String DEC_OCTET = "(25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9][0-9]|[0-9])";
        private static final Pattern IPV4 = Pattern.compile(
                DEC_OCTET + "\\." + DEC_OCTET + "\\." + DEC_OCTET + "\\." + DEC_OCTET);
        private static final Pattern HEX_GROUP = Pattern.compile("[0-9A-Fa-f]{1,4}");

        static byte[] ipv4(String text) {
            Matcher matcher = IPV4.matcher(text);
            if (!matcher.matches()) {
                return null;
            }
            byte[] octets = new byte[4];
            for (int i = 0; i < 4; i++) {
                octets[i] = (byte) Integer.parseInt(matcher.group(i + 1));
            }
            return octets;
        }

        static byte[] ipv6(String text) {
            int compressionAt = text.indexOf("::");
            boolean compressed = compressionAt >= 0;
            String before = compressed ? text.substring(0, compressionAt) : text;
            String after = compressed ? text.substring(compressionAt + 2) : "";
            if (compressed && after.contains("::")) {
                return null;
            }
            String[] beforeGroups = before.isEmpty() ? new String[0] : before.split(":", -1);
            String[] afterGroups = after.isEmpty() ? new String[0] : after.split(":", -1);
            for (String group : beforeGroups) {
                if (group.isEmpty()) {
                    return null;
                }
            }
            for (String group : afterGroups) {
                if (group.isEmpty()) {
                    return null;
                }
            }
            boolean tailBefore = !compressed && beforeGroups.length > 0
                    && beforeGroups[beforeGroups.length - 1].indexOf('.') >= 0;
            boolean tailAfter = compressed && afterGroups.length > 0
                    && afterGroups[afterGroups.length - 1].indexOf('.') >= 0;
            int beforeHex = beforeGroups.length - (tailBefore ? 1 : 0);
            int afterHex = afterGroups.length - (tailAfter ? 1 : 0);
            int explicit = beforeHex + afterHex + (tailBefore || tailAfter ? 2 : 0);
            if (compressed ? explicit >= 8 : explicit != 8) {
                return null;
            }
            byte[] result = new byte[16];
            int offset = 0;
            for (int i = 0; i < beforeHex; i++) {
                offset = hex(result, offset, beforeGroups[i]);
                if (offset < 0) {
                    return null;
                }
            }
            if (tailBefore) {
                offset = tail(result, offset, beforeGroups[beforeGroups.length - 1]);
                if (offset < 0) {
                    return null;
                }
            }
            if (compressed) {
                offset += (8 - explicit) * 2;
            }
            for (int i = 0; i < afterHex; i++) {
                offset = hex(result, offset, afterGroups[i]);
                if (offset < 0) {
                    return null;
                }
            }
            if (tailAfter) {
                offset = tail(result, offset, afterGroups[afterGroups.length - 1]);
                if (offset < 0) {
                    return null;
                }
            }
            return result;
        }

        private static int hex(byte[] result, int offset, String group) {
            if (!HEX_GROUP.matcher(group).matches()) {
                return -1;
            }
            int value = Integer.parseInt(group, 16);
            result[offset] = (byte) (value >> 8);
            result[offset + 1] = (byte) value;
            return offset + 2;
        }

        private static int tail(byte[] result, int offset, String group) {
            byte[] octets = ipv4(group);
            if (octets == null) {
                return -1;
            }
            System.arraycopy(octets, 0, result, offset, 4);
            return offset + 4;
        }
    }
}
