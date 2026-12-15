package io.ltr8.unicode.units;

import java.nio.ByteBuffer;
import java.util.Objects;

/**
 * UTF-16 units: how many UTF-8 octets decode to, where a text holds a surrogate not paired, and the index at which a
 * text's code point begins.
 *
 * <p>Each method has a whole form and a range form, {@code [from, to)}, which throws
 * {@code IndexOutOfBoundsException} where the range is not within the text. A {@code byte[]} or {@code ByteBuffer} is
 * read as UTF-8; a {@code ByteBuffer} by absolute index, its position and limit untouched, its whole form reading
 * {@code [position, limit)} and its range form taking absolute indices within its limit.
 *
 * <p>Nothing here refuses ill-formed octets: each maximal subpart of an ill-formed sequence counts as the one U+FFFD
 * Unicode §3.9 substitutes for it. {@link Utf8} is the judge of whether octets are UTF-8.
 */
public final class Utf16 {

    private Utf16() {
    }

    // Each scan over a CharSequence has a String copy, for the reason Sequences gives.

    /**
     * The UTF-16 units {@code octets} decode to, each maximal subpart of an ill-formed sequence counting one.
     *
     * @throws NullPointerException if {@code octets} is null
     */
    public static int length(byte[] octets) {
        return length(octets, 0, octets.length);
    }

    /**
     * The UTF-16 units {@code octets[from, to)} decode to, each maximal subpart of an ill-formed sequence counting one.
     *
     * @throws IndexOutOfBoundsException if the range is not within the array
     * @throws NullPointerException      if {@code octets} is null
     */
    public static int length(byte[] octets, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(octets, "octets").length);
        return Sequences.decoded(octets, from, to, 2);
    }

    /**
     * The UTF-16 units the buffer's octets from its position to its limit decode to, each maximal subpart of an
     * ill-formed sequence counting one.
     *
     * @throws NullPointerException if {@code octets} is null
     */
    public static int length(ByteBuffer octets) {
        return length(octets, octets.position(), octets.limit());
    }

    /**
     * The UTF-16 units the buffer's octets at absolute indices {@code [from, to)} decode to, each maximal subpart
     * of an ill-formed sequence counting one.
     *
     * @throws IndexOutOfBoundsException if the range is not within the buffer's limit
     * @throws NullPointerException      if {@code octets} is null
     */
    public static int length(ByteBuffer octets, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(octets, "octets").limit());
        return octets.hasArray()
                ? Sequences.decoded(octets.array(), octets.arrayOffset() + from, octets.arrayOffset() + to, 2)
                : Sequences.decoded(octets, from, to, 2);
    }

    /**
     * The UTF-16 index at which the code point {@code codePointIndex} of {@code text} begins, or the text's length for
     * the one after the last, a lone surrogate counting one.
     *
     * @throws IndexOutOfBoundsException if {@code codePointIndex} is below 0 or past the text's code points
     * @throws NullPointerException      if {@code text} is null
     */
    public static int index(CharSequence text, int codePointIndex) {
        return index(text, 0, text.length(), codePointIndex);
    }

    /**
     * The UTF-16 index at which the code point {@code codePointIndex} of {@code text[from, to)}, counted from
     * {@code from}, begins, or {@code to} for the one after the last. The index is absolute, and a pair counts one
     * only where both halves are within the range, as {@link CodePoints#length(CharSequence, int, int)} counts.
     *
     * @throws IndexOutOfBoundsException if the range is not within the text, or {@code codePointIndex} is below 0 or
     *                                   past the range's code points
     * @throws NullPointerException      if {@code text} is null
     */
    public static int index(CharSequence text, int from, int to, int codePointIndex) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        int index = codePointIndex < 0 ? -1 : codePointIndex > to - from ? -codePointIndex
                : text instanceof String s ? unitIndex(s, from, to, codePointIndex)
                : unitIndex(text, from, to, codePointIndex);
        if (index < 0) {
            throw Sequences.codePointIndexOutside(codePointIndex);
        }
        return index;
    }

    /**
     * The index at which the code point {@code codePoints} after {@code i} begins, or {@code to} for the one after the
     * last; or, where the text ends first, minus the code points still wanted.
     */
    private static int unitIndex(String text, int i, int to, int codePoints) {
        // String.codePointCount counts units faster than a scan reads them, and a Latin-1 String's without reading:
        // each step asks it for the code points in as many units as are still wanted, a pair the step cuts counting
        // one and the step moving past its low half.
        while (codePoints > 0) {
            int step = (int) Math.min(to, (long) i + codePoints);
            if (step == i) {
                return -codePoints;
            }
            codePoints -= text.codePointCount(i, step);
            i = step < to && Character.isHighSurrogate(text.charAt(step - 1))
                    && Character.isLowSurrogate(text.charAt(step)) ? step + 1 : step;
        }
        return i;
    }

    private static int unitIndex(CharSequence text, int i, int to, int codePoints) {
        for (; codePoints > 0; codePoints--) {
            if (i == to) {
                return -codePoints;
            }
            i += Character.isHighSurrogate(text.charAt(i)) && i + 1 < to && Character.isLowSurrogate(text.charAt(i + 1))
                    ? 2 : 1;
        }
        return i;
    }

    /**
     * The index of the first surrogate in {@code text} not paired, or -1.
     *
     * @throws NullPointerException if {@code text} is null
     */
    public static int loneSurrogateIndex(CharSequence text) {
        return loneSurrogateIndex(text, 0, text.length());
    }

    /**
     * The index of the first surrogate in {@code text[from, to)} not paired within the range, or -1: a high
     * surrogate pairs with a low one after it only where that is before {@code to}, and a low one with a high one
     * before it only where that is at or after {@code from}.
     *
     * @throws IndexOutOfBoundsException if the range is not within the text
     * @throws NullPointerException      if {@code text} is null
     */
    public static int loneSurrogateIndex(CharSequence text, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        return text instanceof String s ? loneSurrogate(s, from, to) : loneSurrogate(text, from, to);
    }

    private static int loneSurrogate(String text, int from, int to) {
        for (int i = from; i < to; i++) {
            char c = text.charAt(i);
            if (Character.isSurrogate(c)) {
                if (!Character.isHighSurrogate(c) || i + 1 == to || !Character.isLowSurrogate(text.charAt(i + 1))) {
                    return i;
                }
                i++;
            }
        }
        return -1;
    }

    private static int loneSurrogate(CharSequence text, int from, int to) {
        for (int i = from; i < to; i++) {
            char c = text.charAt(i);
            if (Character.isSurrogate(c)) {
                if (!Character.isHighSurrogate(c) || i + 1 == to || !Character.isLowSurrogate(text.charAt(i + 1))) {
                    return i;
                }
                i++;
            }
        }
        return -1;
    }
}
