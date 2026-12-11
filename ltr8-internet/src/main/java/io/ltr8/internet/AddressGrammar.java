package io.ltr8.internet;

import io.ltr8.internet.InternetAddressSyntaxException.Reason;
import java.util.Objects;

/**
 * The address and network grammars as scanners that refuse without allocating: each returns {@link #ACCEPTED} or a
 * refusal packed into a {@code long}, so a caller that only asks pays for no exception, and a caller that throws
 * builds one from the packed reason and index.
 *
 * <p>A scan reads left to right and refuses at the first character that cannot continue a valid value. It writes
 * octets into {@code out} as it goes, or nothing where {@code out} is {@code null}. The scans are the judges of why a
 * text is refused. A parse reads through the {@code admit} readers instead, which take a {@link CharSequence} or a
 * {@code byte[]}, read in one pass to numbers and only admit; a text they do not admit goes to the scan for its
 * reason, and {@code AdmitOracleTest} holds the two to one language and one value.
 */
final class AddressGrammar {

    static final long ACCEPTED = -1L;

    private static final int PREFIX_DIGITS = 3;

    /** Read once: {@code values()} copies the array on every call. */
    private static final CidrSyntaxException.Reason[] CIDR_REASONS = CidrSyntaxException.Reason.values();

    /** The value of each hexadecimal digit of ASCII, by its code; -1 for every other character. */
    private static final byte[] NIBBLES = new byte[128];

    static {
        java.util.Arrays.fill(NIBBLES, (byte) -1);
        for (char c = 0; c < 128; c++) {
            NIBBLES[c] = (byte) hex(c);
        }
    }

    private AddressGrammar() {
    }

    static long refusal(int reason, int index) {
        return (long) reason << 32 | index;
    }

    static int reason(long refusal) {
        return (int) (refusal >>> 32);
    }

    static int index(long refusal) {
        return (int) refusal;
    }

    /** RFC 3986's {@code IPv4address} over {@code [from, to)}, into {@code out[offset..offset + 4)}. */
    static long ipv4(CharSequence text, int from, int to, byte[] out, int offset) {
        return decOctets(text, from, to, 0, out, offset);
    }

    /**
     * The dec-octets from number {@code octet} (from 0) to the fourth, which must end the text. Past the first,
     * {@code pos} is at the {@code .} before the octet.
     */
    private static long decOctets(CharSequence text, int pos, int to, int octet, byte[] out, int offset) {
        for (; octet < 4; octet++) {
            if (octet > 0) {
                if (pos == to) {
                    return refusal(Reason.UNEXPECTED_END, to);
                }
                if (text.charAt(pos) != '.') {
                    return refusal(Reason.UNEXPECTED_CHARACTER, pos);
                }
                pos++;
            }
            if (pos == to) {
                return refusal(Reason.UNEXPECTED_END, to);
            }
            int value = digit(text.charAt(pos));
            if (value < 0) {
                return refusal(Reason.UNEXPECTED_CHARACTER, pos);
            }
            pos++;
            for (int d; pos < to && (d = digit(text.charAt(pos))) >= 0; pos++) {
                if (value == 0) {
                    return refusal(Reason.LEADING_ZERO, pos);
                }
                value = value * 10 + d;
                if (value > 255) {
                    return refusal(Reason.OCTET_ABOVE_255, pos);
                }
            }
            if (out != null) {
                out[offset + octet] = (byte) value;
            }
        }
        if (pos < to) {
            return refusal(text.charAt(pos) == '.' ? Reason.OCTET_COUNT : Reason.UNEXPECTED_CHARACTER, pos);
        }
        return ACCEPTED;
    }

    /** RFC 4291 §2.2's text forms over {@code [from, to)}, into {@code out[0..16)}. */
    static long ipv6(CharSequence text, int from, int to, byte[] out) {
        int groups = 0; // groups read, a dotted quad counting two
        int compressedAt = -1; // the groups before the `::`
        int pos = from;
        if (pos < to && text.charAt(pos) == ':') {
            if (pos + 1 == to) {
                return refusal(Reason.UNEXPECTED_END, to);
            }
            if (text.charAt(pos + 1) != ':') {
                return refusal(Reason.UNEXPECTED_CHARACTER, pos + 1);
            }
            compressedAt = 0;
            pos += 2;
        }
        while (pos < to || compressedAt < 0) {
            // `::` stands for at least one group, so with it there is room for seven
            int room = compressedAt < 0 ? 8 : 7;
            if (pos == to) {
                return refusal(Reason.UNEXPECTED_END, to);
            }
            if (groups == room) {
                return refusal(Reason.GROUP_COUNT, pos);
            }
            int start = pos;
            int value = hex(text.charAt(pos));
            if (value < 0) {
                return refusal(Reason.UNEXPECTED_CHARACTER, pos);
            }
            pos++;
            for (int h; pos < to && (h = hex(text.charAt(pos))) >= 0; pos++) {
                if (pos - start == 4) {
                    return refusal(Reason.GROUP_TOO_LONG, pos);
                }
                value = value << 4 | h;
            }
            if (pos < to && text.charAt(pos) == '.') {
                long tail = dottedTail(text, start, pos, to, groups, compressedAt, out);
                if (tail != ACCEPTED) {
                    return tail;
                }
                groups += 2;
                break;
            }
            if (out != null) {
                out[groups * 2] = (byte) (value >> 8);
                out[groups * 2 + 1] = (byte) value;
            }
            groups++;
            if (pos == to) {
                break;
            }
            if (text.charAt(pos) != ':') {
                return refusal(Reason.UNEXPECTED_CHARACTER, pos);
            }
            if (pos + 1 < to && text.charAt(pos + 1) == ':') {
                if (compressedAt >= 0) {
                    return refusal(Reason.SECOND_COMPRESSION, pos + 1);
                }
                if (groups == 8) {
                    return refusal(Reason.GROUP_COUNT, pos);
                }
                compressedAt = groups;
                pos += 2;
            } else {
                if (groups == room) {
                    return refusal(Reason.GROUP_COUNT, pos);
                }
                pos++;
                if (pos == to) {
                    return refusal(Reason.UNEXPECTED_END, to);
                }
            }
        }
        if (compressedAt < 0 && groups < 8) {
            return refusal(Reason.UNEXPECTED_END, to);
        }
        if (out != null && compressedAt >= 0) {
            int after = (groups - compressedAt) * 2;
            System.arraycopy(out, compressedAt * 2, out, 16 - after, after);
            java.util.Arrays.fill(out, compressedAt * 2, 16 - after, (byte) 0);
        }
        return ACCEPTED;
    }

    /**
     * A dotted quad ending an IPv6 address, whose first dec-octet {@code [start, dot)} was read as a hex group until
     * the {@code .} showed what it is: so every refusal of that first octet is at the {@code .}.
     */
    private static long dottedTail(CharSequence text, int start, int dot, int to, int groups, int compressedAt,
            byte[] out) {
        if (compressedAt < 0 ? groups != 6 : groups > 5) {
            return refusal(Reason.GROUP_COUNT, dot);
        }
        int value = 0;
        for (int i = start; i < dot; i++) {
            int d = digit(text.charAt(i));
            if (d < 0) {
                return refusal(Reason.UNEXPECTED_CHARACTER, dot);
            }
            value = value * 10 + d;
        }
        if (dot - start > 1 && text.charAt(start) == '0') {
            return refusal(Reason.LEADING_ZERO, dot);
        }
        if (value > 255) {
            return refusal(Reason.OCTET_ABOVE_255, dot);
        }
        if (out != null) {
            out[groups * 2] = (byte) value;
        }
        return decOctets(text, dot, to, 1, out, groups * 2);
    }

    /**
     * RFC 3986's {@code IPv4address} over {@code [from, to)}, read in one pass that only admits: the address as an
     * unsigned 32-bit number, the first octet most significant, or {@link #NOT_ADMITTED}. It admits exactly what
     * {@link #ipv4(CharSequence, int, int, byte[], int)} accepts, which alone says why a text is refused.
     */
    static long admitIpv4(Object text, int from, int to) {
        if (to - from < 7 || to - from > 15) {
            return NOT_ADMITTED;
        }
        long address = 0;
        int pos = from;
        for (int octet = 0; octet < 4; octet++) {
            if (octet > 0) {
                if (pos == to || Octets.at(text, pos) != '.') {
                    return NOT_ADMITTED;
                }
                pos++;
            }
            int value = pos < to ? digit(Octets.at(text, pos)) : -1;
            if (value < 0) {
                return NOT_ADMITTED;
            }
            pos++;
            int d;
            if (pos < to && (d = digit(Octets.at(text, pos))) >= 0) {
                if (value == 0) {
                    return NOT_ADMITTED;
                }
                value = value * 10 + d;
                pos++;
                if (pos < to && (d = digit(Octets.at(text, pos))) >= 0) {
                    value = value * 10 + d;
                    pos++;
                    if (value > 255) {
                        return NOT_ADMITTED;
                    }
                }
            }
            address = address << 8 | value;
        }
        return pos == to ? address : NOT_ADMITTED;
    }

    /**
     * RFC 4291 §2.2's text forms over {@code [from, end)}, read in one pass that only admits, handing the address's
     * two halves, the first eight octets and the last eight, each the first most significant, to
     * {@link Ipv6Reading#admit}, and anything it does not admit to {@link Ipv6Reading#refuse}. It admits exactly what
     * {@link #ipv6(CharSequence, int, int, byte[])} accepts, which alone says why a text is refused. {@code to},
     * {@code prefixLength}, {@code value} and {@code refusal} are the caller's, passed through.
     */
    static <T> T admitIpv6(Object text, int from, int end, int to, int prefixLength, Ipv6Reading reading,
            Object value, Object refusal) {
        long high = 0;
        long low = 0;
        int groups = 0; // groups read, a dotted quad counting two
        int compressedAt = -1; // the groups before the `::`
        int pos = from;
        if (end - from < 2) {
            return reading.refuse(text, from, to, prefixLength, value, refusal);
        }
        if (Octets.at(text, pos) == ':') {
            if (Octets.at(text, pos + 1) != ':') {
                return reading.refuse(text, from, to, prefixLength, value, refusal);
            }
            compressedAt = 0;
            pos += 2;
        }
        while (pos < end) {
            if (groups >= (compressedAt < 0 ? 8 : 7)) {
                return reading.refuse(text, from, to, prefixLength, value, refusal);
            }
            int start = pos;
            int group = 0;
            int h;
            while (pos < end && pos - start < 5 && (h = nibble(Octets.at(text, pos))) >= 0) {
                group = group << 4 | h;
                pos++;
            }
            if (pos == start || pos - start > 4) {
                return reading.refuse(text, from, to, prefixLength, value, refusal);
            }
            if (pos < end && Octets.at(text, pos) == '.') {
                long quad = (compressedAt < 0 ? groups == 6 : groups <= 5) ? admitIpv4(text, start, end)
                        : NOT_ADMITTED;
                if (quad < 0) {
                    return reading.refuse(text, from, to, prefixLength, value, refusal);
                }
                high = high << 32 | low >>> 32;
                low = low << 32 | quad;
                groups += 2;
                break;
            }
            high = high << 16 | low >>> 48;
            low = low << 16 | group;
            groups++;
            if (pos == end) {
                break;
            }
            if (Octets.at(text, pos) != ':' || ++pos == end) {
                return reading.refuse(text, from, to, prefixLength, value, refusal);
            }
            if (Octets.at(text, pos) == ':') {
                if (compressedAt >= 0) {
                    return reading.refuse(text, from, to, prefixLength, value, refusal);
                }
                compressedAt = groups;
                pos++;
            }
        }
        if (compressedAt < 0) {
            return groups == 8 ? reading.admit(text, from, to, high, low, prefixLength, value, refusal)
                    : reading.refuse(text, from, to, prefixLength, value, refusal);
        }
        if (groups == 8) {
            return reading.refuse(text, from, to, prefixLength, value, refusal);
        }
        // The groups after the `::` stay where they were read, at the bottom; those before move up past the zeros.
        int afterBits = 16 * (groups - compressedAt);
        long afterHigh = afterBits > 64 ? high & (1L << (afterBits - 64)) - 1 : 0;
        long afterLow = afterBits >= 64 ? low : low & (1L << afterBits) - 1;
        long beforeHigh = high ^ afterHigh;
        long beforeLow = low ^ afterLow;
        int gap = 16 * (8 - groups);
        if (gap >= 64) {
            beforeHigh = gap == 128 ? 0 : beforeLow << (gap - 64);
            beforeLow = 0;
        } else {
            beforeHigh = beforeHigh << gap | beforeLow >>> (64 - gap);
            beforeLow <<= gap;
        }
        return reading.admit(text, from, to, beforeHigh | afterHigh, beforeLow | afterLow, prefixLength, value,
                refusal);
    }

    /** What {@link #admitIpv4} and {@link #admitPrefixLength} answer for text they do not admit. */
    static final long NOT_ADMITTED = -1L;

    /** The index of the first {@code /} in {@code [from, to)}, or {@code to}. */
    static int slash(Object text, int from, int to) {
        int i = from;
        while (i < to && Octets.at(text, i) != '/') {
            i++;
        }
        return i;
    }

    /**
     * The prefix length over {@code [from, to)}, one to three digits without a leading zero and at most {@code bits},
     * or {@link #NOT_ADMITTED}: what {@link #cidr} accepts after the {@code /}.
     */
    static int admitPrefixLength(Object text, int from, int to, int bits) {
        if (to - from < 1 || to - from > PREFIX_DIGITS) {
            return (int) NOT_ADMITTED;
        }
        int prefixLength = 0;
        for (int i = from; i < to; i++) {
            int d = digit(Octets.at(text, i));
            if (d < 0 || i > from && prefixLength == 0) {
                return (int) NOT_ADMITTED;
            }
            prefixLength = prefixLength * 10 + d;
        }
        return prefixLength <= bits ? prefixLength : (int) NOT_ADMITTED;
    }

    /**
     * What {@link #admitIpv6} hands the outcome of its read to, with the arguments its caller passed through: the
     * reading that called it, so that an address's two halves reach it without a holder being built for them.
     */
    interface Ipv6Reading {

        <T> T admit(Object text, int from, int to, long high, long low, int prefixLength, Object value,
                Object refusal);

        /** The text is not admitted: the judge, {@link #ipv6(CharSequence, int, int, byte[])}, says why. */
        <T> T refuse(Object text, int from, int to, int prefixLength, Object value, Object refusal);
    }

    /**
     * A network's text over {@code [from, to)}: exactly one {@code /}, then the prefix length after it, then the
     * address before it. The prefix length is judged before the address so that a prefix longer than the family's
     * width is reported as that whatever the address holds. The prefix length on success, or a
     * {@link CidrSyntaxException} refusal, negative, that {@link #cidrReason} and {@link #index} read: the one judge
     * of why a network is refused, and the reading {@link CidrNetworkParser} is proved against.
     */
    static long cidr(CharSequence text, int from, int to, AddressFamily family) {
        int slash = slash(text, from, to);
        if (slash == to) {
            return cidrRefusal(CidrSyntaxException.Reason.SLASH, to);
        }
        int second = slash(text, slash + 1, to);
        if (second < to) {
            return cidrRefusal(CidrSyntaxException.Reason.SLASH, second);
        }
        int start = slash + 1;
        if (start == to) {
            return cidrRefusal(CidrSyntaxException.Reason.PREFIX_LENGTH, to);
        }
        int prefixLength = 0;
        for (int i = start; i < to; i++) {
            int d = digit(text.charAt(i));
            if (d < 0 || i - start == PREFIX_DIGITS || (i > start && prefixLength == 0)) {
                return cidrRefusal(CidrSyntaxException.Reason.PREFIX_LENGTH, i);
            }
            prefixLength = prefixLength * 10 + d;
        }
        if (prefixLength > family.bits()) {
            return cidrRefusal(CidrSyntaxException.Reason.PREFIX_ABOVE_WIDTH, start);
        }
        long address = family.scan(text, from, slash, null);
        if (address != ACCEPTED) {
            return cidrRefusal(CidrSyntaxException.Reason.ADDRESS, index(address));
        }
        return prefixLength;
    }

    private static long cidrRefusal(CidrSyntaxException.Reason reason, int index) {
        return Long.MIN_VALUE | (long) reason.ordinal() << 32 | index;
    }

    static CidrSyntaxException.Reason cidrReason(long refusal) {
        return CIDR_REASONS[(int) (refusal >>> 32) & 0xFF];
    }

    private static long refusal(Reason reason, int index) {
        return refusal(reason.ordinal(), index);
    }

    /** ASCII alone: {@link Character#digit} takes the digits of every script. */
    private static int digit(char c) {
        return c >= '0' && c <= '9' ? c - '0' : -1;
    }

    /** {@link #hex} through a table, for the readers: past U+007F, {@code 0x7F - c} is negative and fills every bit. */
    private static int nibble(char c) {
        return NIBBLES[c & 0x7F] | (0x7F - c) >> 31;
    }

    private static int hex(char c) {
        if (c >= '0' && c <= '9') {
            return c - '0';
        }
        if (c >= 'a' && c <= 'f') {
            return c - 'a' + 10;
        }
        if (c >= 'A' && c <= 'F') {
            return c - 'A' + 10;
        }
        return -1;
    }

    /**
     * The first 40 characters of {@code text} over {@code [from, to)} for a message, each outside printable ASCII
     * escaped, so that no text can break, forge or reorder a line of a log the message is written to.
     */
    static String quote(CharSequence text, int from, int to) {
        int end = to - from > 40 ? from + 40 : to;
        StringBuilder out = new StringBuilder(end - from + 5).append('"');
        for (int i = from; i < end; i++) {
            char c = text.charAt(i);
            if (c >= 0x20 && c <= 0x7E && c != '"' && c != '\\') {
                out.append(c);
            } else {
                out.append(String.format("\\u%04X", (int) c));
            }
        }
        return out.append(end < to ? "...\"" : "\"").toString();
    }

    static String quote(CharSequence text) {
        return quote(text, 0, text.length());
    }

    /** The end an unranged form reads to, a null {@code text} refused by name as {@link #checkRange} refuses it. */
    static int length(CharSequence text) {
        return Objects.requireNonNull(text, "text").length();
    }

    /** Refuses a {@code null} sequence or a range outside it, as every ranged entry point does before reading. */
    static void checkRange(CharSequence text, int from, int to) {
        Objects.checkFromToIndex(from, to, length(text));
    }
}
