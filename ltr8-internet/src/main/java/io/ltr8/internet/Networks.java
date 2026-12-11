package io.ltr8.internet;

import java.util.List;

/**
 * A parser's networks of one family as numbers, so that an address or a network read as numbers is judged against
 * them in place, nothing built. An address of either family is two halves: an IPv6 address its first eight octets
 * and its last eight, an IPv4 address {@code 0} and its four octets as an unsigned number; each half's first octet is
 * the most significant. Each network's prefix is held with its host bits cleared, so that a comparison masks only the
 * address it is given.
 */
final class Networks {

    private final int bits;
    private final long[] high;
    private final long[] low;
    private final int[] prefixLength;

    Networks(AddressFamily family, List<? extends CidrNetwork> networks) {
        this.bits = family.bits();
        int count = networks.size();
        this.high = new long[count];
        this.low = new long[count];
        this.prefixLength = new int[count];
        for (int i = 0; i < count; i++) {
            CidrNetwork network = networks.get(i);
            byte[] prefix = network.prefix();
            int length = network.prefixLength();
            prefixLength[i] = length;
            high[i] = high(prefix) & maskHigh(length, bits);
            low[i] = low(prefix) & maskLow(length, bits);
        }
    }

    boolean isEmpty() {
        return prefixLength.length == 0;
    }

    /** Whether the address lies inside one of these networks. */
    boolean anyContains(long addressHigh, long addressLow) {
        for (int i = 0; i < prefixLength.length; i++) {
            if (contains(i, addressHigh, addressLow)) {
                return true;
            }
        }
        return false;
    }

    /** Whether the network lies wholly inside one of these: as specific or more, and its prefix inside. */
    boolean anyContains(long networkHigh, long networkLow, int networkLength) {
        for (int i = 0; i < prefixLength.length; i++) {
            if (networkLength >= prefixLength[i] && contains(i, networkHigh, networkLow)) {
                return true;
            }
        }
        return false;
    }

    /** Whether the network shares an address with one of these, which for a prefix tree is one holding the other. */
    boolean anyOverlaps(long networkHigh, long networkLow, int networkLength) {
        long maskHigh = maskHigh(networkLength, bits);
        long maskLow = maskLow(networkLength, bits);
        for (int i = 0; i < prefixLength.length; i++) {
            if (networkLength >= prefixLength[i] ? contains(i, networkHigh, networkLow)
                    : (high[i] & maskHigh) == (networkHigh & maskHigh) && (low[i] & maskLow) == (networkLow & maskLow)) {
                return true;
            }
        }
        return false;
    }

    private boolean contains(int i, long addressHigh, long addressLow) {
        int length = prefixLength[i];
        return (addressHigh & maskHigh(length, bits)) == high[i] && (addressLow & maskLow(length, bits)) == low[i];
    }

    /** Whether a bit past the first {@code prefixLength} of the address is set. */
    static boolean hasHostBits(long addressHigh, long addressLow, int prefixLength, int bits) {
        return (addressHigh & ~maskHigh(prefixLength, bits)) != 0 || (addressLow & ~maskLow(prefixLength, bits)) != 0;
    }

    /** The bits of the high half a prefix of {@code prefixLength} fixes, in a family {@code bits} wide. */
    static long maskHigh(int prefixLength, int bits) {
        if (bits == 32 || prefixLength == 0) {
            return 0;
        }
        return prefixLength >= 64 ? -1L : -1L << (64 - prefixLength);
    }

    /** The bits of the low half a prefix of {@code prefixLength} fixes. */
    static long maskLow(int prefixLength, int bits) {
        if (prefixLength == 0 || prefixLength <= bits - 64) {
            return 0;
        }
        return bits == 32 ? -1L << (32 - prefixLength) & 0xFFFFFFFFL : -1L << (128 - prefixLength);
    }

    /** The high half of an address's octets: the first eight of sixteen, or nothing of four. */
    static long high(byte[] octets) {
        return octets.length == 16 ? half(octets, 0) : 0;
    }

    /** The low half: the last eight of sixteen, or all four. */
    static long low(byte[] octets) {
        return octets.length == 16 ? half(octets, 8) : half(octets, 0) & 0xFFFFFFFFL;
    }

    private static long half(byte[] octets, int from) {
        long half = 0;
        for (int i = from; i < Math.min(from + 8, octets.length); i++) {
            half = half << 8 | octets[i] & 0xFF;
        }
        return half;
    }

    /** {@code count} octets of the address, the first the most significant, as a JDK factory or a record takes them. */
    static byte[] octets(long addressHigh, long addressLow, int count) {
        byte[] octets = new byte[count];
        long low = addressLow;
        for (int i = count - 1; i >= Math.max(0, count - 8); i--, low >>>= 8) {
            octets[i] = (byte) low;
        }
        long high = addressHigh;
        for (int i = count - 9; i >= 0; i--, high >>>= 8) {
            octets[i] = (byte) high;
        }
        return octets;
    }
}
