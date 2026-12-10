package io.ltr8.internet;

import io.ltr8.internet.InternetAddressSyntaxException.Reason;
import java.util.Objects;

/**
 * The address and network grammars as scanners that refuse without allocating: each returns {@link #ACCEPTED} or a
 * refusal packed into a {@code long}, so a caller that only asks pays for no exception, and a caller that throws
 * builds one from the packed reason and index.
 *
 * <p>A scan reads left to right and refuses at the first character that cannot continue a valid value. It writes
 * octets into {@code out} as it goes, or nothing where {@code out} is {@code null}.
 */
final class AddressGrammar {

    static final long ACCEPTED = -1L;

    private static final int PREFIX_DIGITS = 3;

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
     * A network's text over {@code [from, to)}: exactly one {@code /}, then the prefix length after it, then the
     * address before it. The prefix length is judged before the address so that a prefix longer than the family's
     * width is reported as that whatever the address holds. The prefix length on success, or a
     * {@link CidrSyntaxException} refusal, negative, that {@link #cidrReason}, {@link #addressReason} and
     * {@link #index} read.
     */
    static long cidr(CharSequence text, int from, int to, AddressFamily family, byte[] out) {
        int slash = slash(text, from, to);
        if (slash == to) {
            return cidrRefusal(CidrSyntaxException.Reason.SLASH, -1, to);
        }
        int second = slash(text, slash + 1, to);
        if (second < to) {
            return cidrRefusal(CidrSyntaxException.Reason.SLASH, -1, second);
        }
        int start = slash + 1;
        if (start == to) {
            return cidrRefusal(CidrSyntaxException.Reason.PREFIX_LENGTH, -1, to);
        }
        int prefixLength = 0;
        for (int i = start; i < to; i++) {
            int d = digit(text.charAt(i));
            if (d < 0 || i - start == PREFIX_DIGITS || (i > start && prefixLength == 0)) {
                return cidrRefusal(CidrSyntaxException.Reason.PREFIX_LENGTH, -1, i);
            }
            prefixLength = prefixLength * 10 + d;
        }
        if (prefixLength > family.bits()) {
            return cidrRefusal(CidrSyntaxException.Reason.PREFIX_ABOVE_WIDTH, -1, start);
        }
        long address = family.scan(text, from, slash, out);
        if (address != ACCEPTED) {
            return cidrRefusal(CidrSyntaxException.Reason.ADDRESS, reason(address), index(address));
        }
        return prefixLength;
    }

    /** The index of the first {@code /} in {@code [from, to)}, or {@code to}. */
    static int slash(CharSequence text, int from, int to) {
        int i = from;
        while (i < to && text.charAt(i) != '/') {
            i++;
        }
        return i;
    }

    private static long cidrRefusal(CidrSyntaxException.Reason reason, int addressReason, int index) {
        return Long.MIN_VALUE | (long) (addressReason + 1) << 40 | (long) reason.ordinal() << 32 | index;
    }

    static CidrSyntaxException.Reason cidrReason(long refusal) {
        return CidrSyntaxException.Reason.values()[(int) (refusal >>> 32) & 0xFF];
    }

    /** The address's own refusal under {@link CidrSyntaxException.Reason#ADDRESS}, or -1. */
    static int addressReason(long refusal) {
        return ((int) (refusal >>> 40) & 0xFF) - 1;
    }

    private static long refusal(Reason reason, int index) {
        return refusal(reason.ordinal(), index);
    }

    /** ASCII alone: {@link Character#digit} takes the digits of every script. */
    private static int digit(char c) {
        return c >= '0' && c <= '9' ? c - '0' : -1;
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
