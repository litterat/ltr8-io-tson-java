package io.ltr8.unicode.units;

import java.nio.ByteBuffer;

/**
 * RFC 3629's well-formed sequences, judged octet by octet as the Unicode Standard's table of well-formed byte sequences
 * (§3.9, Table 3-7) judges them, so that an overlong form, a surrogate and a value past U+10FFFF are refused at the
 * first octet the table refuses rather than decoded first.
 *
 * <p>{@link #length} answers the length of the well-formed sequence at an index, or the {@link Utf8SyntaxException.Reason}
 * it breaks as {@code -(ordinal + 1)}; {@link #refusal} answers a range's first refusal packed as {@code ordinal << 32 |
 * index}, or -1. The reason is not the subpart's length, which {@link #subpart} counts: a sequence broken at its third
 * octet and one broken at its fourth both break {@code INVALID_CONTINUATION}. The array and the buffer each have their own
 * copy, a shared one through an interface costing a call per octet.
 *
 * <p>It also holds the reads more than one public class makes: what octets decode to, and the code point at a UTF-16
 * index.
 */
final class Sequences {

    static final long WELL_FORMED = -1;

    private static final int INVALID_START = -(Utf8SyntaxException.Reason.INVALID_START.ordinal() + 1);
    private static final int INVALID_CONTINUATION = -(Utf8SyntaxException.Reason.INVALID_CONTINUATION.ordinal() + 1);
    private static final int TRUNCATED = -(Utf8SyntaxException.Reason.TRUNCATED.ordinal() + 1);

    private Sequences() {
    }

    static long refusal(byte[] octets, int from, int to) {
        int i = from;
        while (i < to) {
            if (octets[i] >= 0) {
                i++;
                continue;
            }
            int length = length(octets, i, to);
            if (length < 0) {
                return pack(length, i);
            }
            i += length;
        }
        return WELL_FORMED;
    }

    static long refusal(ByteBuffer octets, int from, int to) {
        int i = from;
        while (i < to) {
            if (octets.get(i) >= 0) {
                i++;
                continue;
            }
            int length = length(octets, i, to);
            if (length < 0) {
                return pack(length, i);
            }
            i += length;
        }
        return WELL_FORMED;
    }

    /** {@code values()} copies its array on every call; a refusal handed to a function allocates nothing. */
    private static final Utf8SyntaxException.Reason[] REASONS = Utf8SyntaxException.Reason.values();

    static Utf8SyntaxException.Reason reason(long refusal) {
        return REASONS[(int) (refusal >>> 32)];
    }

    static int index(long refusal) {
        return (int) refusal;
    }

    private static long pack(int length, int index) {
        return (long) (-length - 1) << 32 | index;
    }

    static int length(byte[] octets, int i, int to) {
        int lead = octets[i] & 0xFF;
        if (lead < 0x80) {
            return 1;
        }
        if (lead < 0xC2 || lead > 0xF4) {
            return INVALID_START;
        }
        int length = lead < 0xE0 ? 2 : lead < 0xF0 ? 3 : 4;
        if (i + 1 >= to) {
            return TRUNCATED;
        }
        int second = octets[i + 1] & 0xFF;
        int refused = second(lead, second);
        if (refused < 0) {
            return refused;
        }
        for (int k = 2; k < length; k++) {
            if (i + k >= to) {
                return TRUNCATED;
            }
            if ((octets[i + k] & 0xC0) != 0x80) {
                return INVALID_CONTINUATION;
            }
        }
        return length;
    }

    static int length(ByteBuffer octets, int i, int to) {
        int lead = octets.get(i) & 0xFF;
        if (lead < 0x80) {
            return 1;
        }
        if (lead < 0xC2 || lead > 0xF4) {
            return INVALID_START;
        }
        int length = lead < 0xE0 ? 2 : lead < 0xF0 ? 3 : 4;
        if (i + 1 >= to) {
            return TRUNCATED;
        }
        int second = octets.get(i + 1) & 0xFF;
        int refused = second(lead, second);
        if (refused < 0) {
            return refused;
        }
        for (int k = 2; k < length; k++) {
            if (i + k >= to) {
                return TRUNCATED;
            }
            if ((octets.get(i + k) & 0xC0) != 0x80) {
                return INVALID_CONTINUATION;
            }
        }
        return length;
    }

    /** 0 where {@code second} may follow {@code lead}, a lead of 0xC2 to 0xF4, or the reason it may not. */
    private static int second(int lead, int second) {
        if ((second & 0xC0) != 0x80) {
            return INVALID_CONTINUATION;
        }
        boolean admitted = switch (lead) {
            case 0xE0 -> second >= 0xA0;
            case 0xED -> second <= 0x9F;
            case 0xF0 -> second >= 0x90;
            case 0xF4 -> second <= 0x8F;
            default -> true;
        };
        return admitted ? 0 : INVALID_CONTINUATION;
    }

    /** The code point of the well-formed sequence of {@code length} octets at {@code i}. */
    static int codePoint(byte[] octets, int i, int length) {
        int c = octets[i] & (length == 1 ? 0x7F : length == 2 ? 0x1F : length == 3 ? 0x0F : 0x07);
        for (int k = 1; k < length; k++) {
            c = c << 6 | octets[i + k] & 0x3F;
        }
        return c;
    }

    /** What the octets decode to, a four-octet sequence counting {@code wide}. */
    static int decoded(byte[] octets, int from, int to, int wide) {
        int count = 0;
        int i = from;
        while (i < to) {
            if (octets[i] >= 0) {
                i++;
            } else {
                int length = length(octets, i, to);
                i += length > 0 ? length : subpart(octets, i, to);
                count += length == 4 ? wide - 1 : 0;
            }
            count++;
        }
        return count;
    }

    static int decoded(ByteBuffer octets, int from, int to, int wide) {
        int count = 0;
        int i = from;
        while (i < to) {
            if (octets.get(i) >= 0) {
                i++;
            } else {
                int length = length(octets, i, to);
                i += length > 0 ? length : subpart(octets, i, to);
                count += length == 4 ? wide - 1 : 0;
            }
            count++;
        }
        return count;
    }

    // A loop over CharSequence called with a String and with other types makes its charAt call site megamorphic, which
    // measured ten times slower for a 40-character String than a loop of its own over String. So each scan over a text
    // has two copies, each a method of its own small enough to inline, and so has the read of one code point below.

    /**
     * The code point at {@code index}: a high surrogate paired with the low one after it only where that is before
     * {@code to}, and a lone surrogate itself.
     */
    static int codePointAt(String text, int index, int to) {
        char c = text.charAt(index);
        char low;
        return Character.isHighSurrogate(c) && index + 1 < to && Character.isLowSurrogate(low = text.charAt(index + 1))
                ? Character.toCodePoint(c, low) : c;
    }

    static int codePointOf(CharSequence text, int index, int to) {
        char c = text.charAt(index);
        char low;
        return Character.isHighSurrogate(c) && index + 1 < to && Character.isLowSurrogate(low = text.charAt(index + 1))
                ? Character.toCodePoint(c, low) : c;
    }

    /**
     * The octets of the maximal subpart at {@code i}, an index {@link #length} refuses: the longest prefix of a
     * well-formed sequence there, and at least one octet (Unicode §3.9, "U+FFFD Substitution of Maximal Subparts").
     */
    static int subpart(byte[] octets, int i, int to) {
        int lead = octets[i] & 0xFF;
        if (lead < 0xC2 || lead > 0xF4 || i + 1 >= to || second(lead, octets[i + 1] & 0xFF) < 0) {
            return 1;
        }
        int length = lead < 0xE0 ? 2 : lead < 0xF0 ? 3 : 4;
        int k = 2;
        while (k < length && i + k < to && (octets[i + k] & 0xC0) == 0x80) {
            k++;
        }
        return k;
    }

    static int subpart(ByteBuffer octets, int i, int to) {
        int lead = octets.get(i) & 0xFF;
        if (lead < 0xC2 || lead > 0xF4 || i + 1 >= to || second(lead, octets.get(i + 1) & 0xFF) < 0) {
            return 1;
        }
        int length = lead < 0xE0 ? 2 : lead < 0xF0 ? 3 : 4;
        int k = 2;
        while (k < length && i + k < to && (octets.get(i + k) & 0xC0) == 0x80) {
            k++;
        }
        return k;
    }
}
