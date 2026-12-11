package io.ltr8.internet;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.Inet6Address;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Each value written from its numbers is the text its value's {@code text()} gives, into octets at an offset with the
 * index after it returned and nothing else changed, or appended to a builder; a destination too short is refused
 * before anything is written.
 */
class WriteTextTest {

    @Test
    void anIpv6AddressIsRfc5952sText() {
        for (String[] pair : List.of(new String[] {"2001:db8:0:0:1:0:0:1", "2001:db8::1:0:0:1"},
                new String[] {"2001:0db8:0:0:0:0:2:1", "2001:db8::2:1"}, new String[] {"2001:db8:0:1:1:1:1:1",
                        "2001:db8:0:1:1:1:1:1"}, new String[] {"0:0:0:0:0:0:0:0", "::"},
                new String[] {"0:0:0:0:0:0:0:1", "::1"}, new String[] {"1:0:0:0:0:0:0:0", "1::"},
                new String[] {"1:0:0:2:0:0:0:3", "1:0:0:2::3"}, new String[] {"1:0:0:0:2:0:0:3", "1::2:0:0:3"},
                new String[] {"0:0:0:0:0:ffff:c000:201", "::ffff:192.0.2.1"},
                new String[] {"0:0:0:0:0:fffe:c000:201", "::fffe:c000:201"},
                new String[] {"ABCD:EF01:2345:6789:ABCD:EF01:2345:6789", "abcd:ef01:2345:6789:abcd:ef01:2345:6789"})) {
            byte[] octets = InternetAddress.parseIpv6(pair[0]).getAddress();
            assertEquals(pair[1], written(Networks.high(octets), Networks.low(octets)), pair[0]);
        }
    }

    @Test
    void everyValueWrittenIsItsText() {
        Random random = new Random(5952);
        for (int n = 0; n < 2_000; n++) {
            byte[] octets = new byte[16];
            random.nextBytes(octets);
            for (int g = random.nextInt(8), end = Math.min(8, g + random.nextInt(8)); g < end; g++) {
                octets[2 * g] = 0;
                octets[2 * g + 1] = 0;
            }
            long high = Networks.high(octets);
            long low = Networks.low(octets);
            Inet6Address address = InternetAddress.inet6Address(high, low);
            assertEquals(InternetAddress.text(address), written(high, low));
            int prefixLength = random.nextInt(129);
            String network = new CidrInet6Network(octets, prefixLength).text();
            byte[] destination = new byte[48];
            int end = CidrInet6Network.writeText(high, low, prefixLength, destination, 1);
            assertEquals(network, new String(destination, 1, end - 1, StandardCharsets.US_ASCII));
            byte[] exactNetwork = new byte[network.length() + 2];
            assertEquals(exactNetwork.length, CidrInet6Network.writeText(high, low, prefixLength, exactNetwork, 2));

            int v4 = random.nextInt() >>> random.nextInt(32);
            StringBuilder text = new StringBuilder("x");
            InternetAddress.writeIpv4(v4, text);
            assertEquals("x" + InternetAddress.text(InternetAddress.inet4Address(v4)), text.toString());
            byte[] exact = new byte[text.length() - 1];
            assertEquals(exact.length, InternetAddress.writeIpv4(v4, exact, 0));
            assertEquals(text.substring(1), new String(exact, StandardCharsets.US_ASCII));
            StringBuilder net4 = new StringBuilder();
            CidrInet4Network.writeText(v4, prefixLength % 33, net4);
            assertEquals(CidrInet4Network.of(v4, prefixLength % 33).text(), net4.toString());
            byte[] exactNet4 = new byte[net4.length()];
            assertEquals(exactNet4.length, CidrInet4Network.writeText(v4, prefixLength % 33, exactNet4, 0));
            assertEquals(net4.toString(), new String(exactNet4, StandardCharsets.US_ASCII));

            long eui = random.nextLong();
            byte[] mac = new byte[24];
            assertEquals(24, MacAddress.writeEui64(eui, mac, 1));
            assertEquals(eui, number(MacAddress.parseEui64(new String(mac, 1, 23, StandardCharsets.US_ASCII))));
            byte[] mac48 = new byte[17];
            assertEquals(17, MacAddress.writeEui48(eui, mac48, 0));
            assertEquals(eui & 0xFFFF_FFFF_FFFFL, number(MacAddress.parseEui48(new String(mac48,
                    StandardCharsets.US_ASCII))));
        }
    }

    @Test
    void anEuiIsRfc9542sNotation() {
        byte[] eui48 = new byte[17];
        MacAddress.writeEui48(0x00005E005301L, eui48, 0);
        assertEquals("00-00-5E-00-53-01", new String(eui48, StandardCharsets.US_ASCII));
        byte[] octets = new byte[23];
        MacAddress.writeEui64(0x02005E10000000FFL, octets, 0);
        assertEquals("02-00-5E-10-00-00-00-FF", new String(octets, StandardCharsets.US_ASCII));
    }

    @Test
    void aDestinationTooShortIsRefusedBeforeAnythingIsWritten() {
        List<Runnable> writes = new ArrayList<>();
        byte[] destination = new byte[40];
        writes.add(() -> InternetAddress.writeIpv4(0xC0000201, destination, 32));
        writes.add(() -> InternetAddress.writeIpv6(0x20010DB800000000L, 1, destination, 30));
        writes.add(() -> InternetAddress.writeIpv6(0, 0xFFFFC0000201L, destination, 25));
        writes.add(() -> CidrInet4Network.writeText(0xC0000200, 24, destination, 29));
        writes.add(() -> CidrInet6Network.writeText(0x20010DB800000000L, 0, 32, destination, 28));
        writes.add(() -> MacAddress.writeEui48(0, destination, 24));
        writes.add(() -> MacAddress.writeEui64(0, destination, 18));
        writes.add(() -> MacAddress.writeEui64(0, destination, -1));
        for (Runnable write : writes) {
            Arrays.fill(destination, (byte) '?');
            assertThrows(IndexOutOfBoundsException.class, write::run);
            byte[] untouched = new byte[40];
            Arrays.fill(untouched, (byte) '?');
            assertArrayEquals(untouched, destination);
        }
        assertThrows(IllegalArgumentException.class, () -> CidrInet4Network.writeText(0, 33, new StringBuilder()));
        assertThrows(IllegalArgumentException.class, () -> CidrInet6Network.writeText(0, 0, -1, destination, 0));
        assertThrows(NullPointerException.class, () -> InternetAddress.writeIpv4(0, (byte[]) null, 0));
    }

    /** Written with room to spare, and into an array of exactly its length, which is measured before writing. */
    private static String written(long high, long low) {
        byte[] octets = new byte[41];
        int end = InternetAddress.writeIpv6(high, low, octets, 2);
        String text = new String(octets, 2, end - 2, StandardCharsets.US_ASCII);
        byte[] exact = new byte[text.length()];
        assertEquals(exact.length, InternetAddress.writeIpv6(high, low, exact, 0));
        assertEquals(text, new String(exact, StandardCharsets.US_ASCII));
        return text;
    }

    private static long number(byte[] octets) {
        long number = 0;
        for (byte octet : octets) {
            number = number << 8 | octet & 0xFF;
        }
        return number;
    }
}
