package io.ltr8.internet;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * Octets read as text, each the character of its value, so that an index into it is an index into the array: what a
 * caller's function is handed for text read from a {@code byte[]}, made only for that call. A view: what it returns
 * from {@code toString} and {@code subSequence} is a copy.
 *
 * <p>The formats that admit characters beyond ASCII read octets as UTF-8, by {@link #codePoint}; an index into them
 * counts octets, and the library's own functions handed this view read it as UTF-8 again, by {@link #string}.
 */
final class Octets implements CharSequence {

    private final byte[] octets;

    Octets(byte[] octets) {
        this.octets = octets;
    }

    /** {@code text} as a sequence: itself, or a view of its octets. */
    static CharSequence of(Object text) {
        return text instanceof byte[] octets ? new Octets(octets) : (CharSequence) text;
    }

    /** What a sequence handed to a caller's function was made from: the octets of a view, or the sequence itself. */
    static Object source(CharSequence text) {
        return text instanceof Octets view ? view.octets : text;
    }

    /**
     * The character at {@code index} of a {@link CharSequence} or of a {@code byte[]} read as octets: the readers that
     * take both are written once over this, and every verdict over octets is the verdict over their {@link Octets}.
     */
    static char at(Object text, int index) {
        // A String first: through CharSequence the call is an interface one the JIT does not always inline.
        if (text instanceof String string) {
            return string.charAt(index);
        }
        return text instanceof byte[] octets ? (char) (octets[index] & 0xFF) : ((CharSequence) text).charAt(index);
    }

    /** Refuses a {@code null} text or a range outside it, as every ranged entry point does before reading. */
    static void checkRange(Object text, int from, int to) {
        Objects.requireNonNull(text, "text");
        Objects.checkFromToIndex(from, to, text instanceof byte[] octets ? octets.length
                : ((CharSequence) text).length());
    }

    /** Whether every unit of {@code [from, to)} is ASCII. */
    static boolean isAscii(Object text, int from, int to) {
        for (int i = from; i < to; i++) {
            if (at(text, i) >= 0x80) {
                return false;
            }
        }
        return true;
    }

    /**
     * The text over {@code [from, to)}: a sequence's characters, or octets read as UTF-8, each octet that does not
     * begin or continue a well-formed sequence read as U+FFFD, which no format here admits as itself.
     */
    static String string(Object text, int from, int to) {
        // Kept small, every other text apart: a value's components are each one call, which the JIT inlines only so.
        return text instanceof String string ? string.substring(from, to) : notString(text, from, to);
    }

    private static String notString(Object text, int from, int to) {
        if (!(text instanceof byte[] octets)) {
            CharSequence sequence = (CharSequence) text;
            return from == 0 && to == sequence.length() ? sequence.toString()
                    : sequence.subSequence(from, to).toString();
        }
        return decoded(octets, from, to);
    }

    private static String decoded(byte[] octets, int from, int to) {
        if (isAscii(octets, from, to)) {
            return new String(octets, from, to - from, StandardCharsets.ISO_8859_1);
        }
        StringBuilder out = new StringBuilder(to - from);
        for (int i = from; i < to; ) {
            int c = codePoint(octets, i, to);
            out.appendCodePoint(c < 0 ? 0xFFFD : c);
            i += c < 0 ? 1 : length(c);
        }
        return out.toString();
    }

    /** The index into {@code text} of index {@code index} into {@link #string string(text, from, to)}. */
    static int index(Object text, int from, int to, int index) {
        if (!(text instanceof byte[] octets)) {
            return from + index;
        }
        int at = from;
        for (int units = 0; units < index && at < to; ) {
            int c = codePoint(octets, at, to);
            units += c < 0 ? 1 : Character.charCount(c);
            at += c < 0 ? 1 : length(c);
        }
        return at;
    }

    /**
     * The code point of the well-formed UTF-8 sequence (RFC 3629 §4) at {@code index}, within {@code to}, or -1
     * where the octets there are none: no overlong form, surrogate or value beyond U+10FFFF.
     */
    static int codePoint(byte[] octets, int index, int to) {
        int lead = octets[index] & 0xFF;
        if (lead < 0x80) {
            return lead;
        }
        int count;
        int low = 0x80;
        int high = 0xBF;
        int value;
        if (lead >= 0xC2 && lead <= 0xDF) {
            count = 1;
            value = lead & 0x1F;
        } else if (lead >= 0xE0 && lead <= 0xEF) {
            count = 2;
            value = lead & 0x0F;
            low = lead == 0xE0 ? 0xA0 : 0x80;
            high = lead == 0xED ? 0x9F : 0xBF;
        } else if (lead >= 0xF0 && lead <= 0xF4) {
            count = 3;
            value = lead & 0x07;
            low = lead == 0xF0 ? 0x90 : 0x80;
            high = lead == 0xF4 ? 0x8F : 0xBF;
        } else {
            return -1;
        }
        if (index + count >= to) {
            return -1;
        }
        for (int k = 1; k <= count; k++) {
            int next = octets[index + k] & 0xFF;
            if (next < (k == 1 ? low : 0x80) || next > (k == 1 ? high : 0xBF)) {
                return -1;
            }
            value = value << 6 | next & 0x3F;
        }
        return value;
    }

    /** The octets of {@code codePoint} in UTF-8. */
    static int length(int codePoint) {
        return codePoint < 0x80 ? 1 : codePoint < 0x800 ? 2 : codePoint < 0x10000 ? 3 : 4;
    }

    @Override
    public int length() {
        return octets.length;
    }

    @Override
    public char charAt(int index) {
        return (char) (octets[index] & 0xFF);
    }

    @Override
    public CharSequence subSequence(int start, int end) {
        Objects.checkFromToIndex(start, end, octets.length);
        return new String(octets, start, end - start, StandardCharsets.ISO_8859_1);
    }

    @Override
    public String toString() {
        return new String(octets, StandardCharsets.ISO_8859_1);
    }
}
