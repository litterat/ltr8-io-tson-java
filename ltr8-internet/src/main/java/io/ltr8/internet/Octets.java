package io.ltr8.internet;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * Octets read as text, each the character of its value, so that an index into it is an index into the array: what a
 * caller's refusal is handed for text read from a {@code byte[]}, made only for that refusal. A view: what it returns
 * from {@code toString} and {@code subSequence} is a copy.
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

    /**
     * The character at {@code index} of a {@link CharSequence} or of a {@code byte[]} read as octets: the readers that
     * take both are written once over this, and every verdict over octets is the verdict over their {@link Octets}.
     */
    static char at(Object text, int index) {
        return text instanceof byte[] octets ? (char) (octets[index] & 0xFF) : ((CharSequence) text).charAt(index);
    }

    /** Refuses a {@code null} text or a range outside it, as every ranged entry point does before reading. */
    static void checkRange(Object text, int from, int to) {
        Objects.requireNonNull(text, "text");
        Objects.checkFromToIndex(from, to, text instanceof byte[] octets ? octets.length
                : ((CharSequence) text).length());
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
