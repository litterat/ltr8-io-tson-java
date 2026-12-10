package io.ltr8.datetime;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * The text a scan reads, a {@link CharSequence} or the octets of a {@code byte[]}, each octet the character of its
 * value: one scanner serves both, and octets are never copied into characters to be read.
 */
final class Input {

    private Input() {
    }

    static char charAt(Object text, int index) {
        return text instanceof byte[] octets ? (char) (octets[index] & 0xFF) : ((CharSequence) text).charAt(index);
    }

    /**
     * The text as a caller's refusal is handed it: the sequence itself, or a view of the octets made for the refusal,
     * so that an index into it is an index into the array.
     */
    static CharSequence sequence(Object text) {
        return text instanceof byte[] octets ? new Octets(octets) : (CharSequence) text;
    }

    /** What {@code toString} and {@code subSequence} return is a copy. */
    private static final class Octets implements CharSequence {

        private final byte[] octets;

        Octets(byte[] octets) {
            this.octets = octets;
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
}
