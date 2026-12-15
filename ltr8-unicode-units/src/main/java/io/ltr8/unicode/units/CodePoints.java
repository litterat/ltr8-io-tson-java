package io.ltr8.unicode.units;

import java.nio.ByteBuffer;
import java.util.Objects;

/**
 * Code points: how many a text holds, or UTF-8 octets decode to, whether that is more or fewer than a bound, the
 * one at an index, and the code-point index of a UTF-16 or octet index.
 *
 * <p>Each method but {@link #at} has a whole form and a range form, {@code [from, to)}, which throws
 * {@code IndexOutOfBoundsException} where the range is not within the text. A {@code byte[]} or {@code ByteBuffer} is
 * read as UTF-8; a {@code ByteBuffer} by absolute index, its position and limit untouched, its whole form reading
 * {@code [position, limit)} and its range form taking absolute indices within its limit.
 *
 * <p>Nothing here refuses ill-formed text: over UTF-16 a lone surrogate counts as the one code point it is; over UTF-8
 * each maximal subpart of an ill-formed sequence counts as the one U+FFFD Unicode §3.9 substitutes for it.
 * {@link Utf8} is the judge of whether octets are UTF-8.
 */
public final class CodePoints {

    private CodePoints() {
    }

    // Each scan over a CharSequence has a String copy, for the reason Sequences gives.

    /**
     * The code points in {@code text}, a lone surrogate counting one.
     *
     * @throws NullPointerException if {@code text} is null
     */
    public static int length(CharSequence text) {
        return length(text, 0, text.length());
    }

    /**
     * The code points in {@code text[from, to)}, a lone surrogate counting one, as does the half of a pair it cuts.
     *
     * @throws IndexOutOfBoundsException if the range is not within the text
     * @throws NullPointerException      if {@code text} is null
     */
    public static int length(CharSequence text, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        return text instanceof String s ? s.codePointCount(from, to) : (to - from) - pairs(text, from, to);
    }

    private static int pairs(CharSequence text, int from, int to) {
        int pairs = 0;
        for (int i = from; i < to - 1; i++) {
            if (Character.isHighSurrogate(text.charAt(i)) && Character.isLowSurrogate(text.charAt(i + 1))) {
                pairs++;
                i++;
            }
        }
        return pairs;
    }

    /**
     * The code points {@code octets} decode to, each maximal subpart of an ill-formed sequence counting one.
     *
     * @throws NullPointerException if {@code octets} is null
     */
    public static int length(byte[] octets) {
        return length(octets, 0, octets.length);
    }

    /**
     * The code points {@code octets[from, to)} decode to, each maximal subpart of an ill-formed sequence counting one.
     *
     * @throws IndexOutOfBoundsException if the range is not within the array
     * @throws NullPointerException      if {@code octets} is null
     */
    public static int length(byte[] octets, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(octets, "octets").length);
        return Sequences.decoded(octets, from, to, 1);
    }

    /**
     * The code points the buffer's octets from its position to its limit decode to, each maximal subpart of an
     * ill-formed sequence counting one.
     *
     * @throws NullPointerException if {@code octets} is null
     */
    public static int length(ByteBuffer octets) {
        return length(octets, octets.position(), octets.limit());
    }

    /**
     * The code points the buffer's octets at absolute indices {@code [from, to)} decode to, each maximal subpart of
     * an ill-formed sequence counting one.
     *
     * @throws IndexOutOfBoundsException if the range is not within the buffer's limit
     * @throws NullPointerException      if {@code octets} is null
     */
    public static int length(ByteBuffer octets, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(octets, "octets").limit());
        return octets.hasArray()
                ? Sequences.decoded(octets.array(), octets.arrayOffset() + from, octets.arrayOffset() + to, 1)
                : Sequences.decoded(octets, from, to, 1);
    }

    // A text of n units holds n code points less one per pair, so between ceil(n / 2) and n, and the length in units
    // alone settles a bound outside that. Otherwise a String is counted whole: String.codePointCount reads a Latin-1
    // String not at all, and any other faster than a scan of one unit at a time, which measured three times its cost
    // over a text it read to the end. Any other CharSequence is scanned: each pair read narrows the question, and the
    // scan ends once the pairs the units left could hold can no longer change the answer.

    /**
     * Whether {@code text} holds more than {@code max} code points, as {@link #length(CharSequence)} counts them.
     *
     * @throws NullPointerException if {@code text} is null
     */
    public static boolean isLongerThan(CharSequence text, long max) {
        return isLongerThan(text, 0, text.length(), max);
    }

    /**
     * Whether {@code text[from, to)} holds more than {@code max} code points, as
     * {@link #length(CharSequence, int, int)} counts them. It reads no character where the length in units settles
     * it; otherwise it counts a {@code String} with {@link String#codePointCount}, and reads any other text only until
     * the characters left can change nothing.
     *
     * @throws IndexOutOfBoundsException if the range is not within the text
     * @throws NullPointerException      if {@code text} is null
     */
    public static boolean isLongerThan(CharSequence text, int from, int to, long max) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        if (max < 0) {
            return true;
        }
        // Longer unless at least this many pairs are found.
        long pairs = (to - from) - max;
        return text instanceof String s
                ? pairs > 0 && (pairs > (to - from) / 2 || s.codePointCount(from, to) > max)
                : pairsShort(text, from, to, pairs) > 0;
    }

    /**
     * Whether {@code text} holds fewer than {@code min} code points, as {@link #length(CharSequence)} counts them.
     *
     * @throws NullPointerException if {@code text} is null
     */
    public static boolean isShorterThan(CharSequence text, long min) {
        return isShorterThan(text, 0, text.length(), min);
    }

    /**
     * Whether {@code text[from, to)} holds fewer than {@code min} code points, as
     * {@link #length(CharSequence, int, int)} counts them. It reads no character where the length in units settles
     * it; otherwise it counts a {@code String} with {@link String#codePointCount}, and reads any other text only until
     * the characters left can change nothing.
     *
     * @throws IndexOutOfBoundsException if the range is not within the text
     * @throws NullPointerException      if {@code text} is null
     */
    public static boolean isShorterThan(CharSequence text, int from, int to, long min) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        if (min <= 0) {
            return false;
        }
        // Shorter once this many pairs are found.
        long pairs = (to - from) - min + 1;
        return text instanceof String s
                ? pairs <= 0 || pairs <= (to - from) / 2 && s.codePointCount(from, to) < min
                : pairsShort(text, from, to, pairs) <= 0;
    }

    /**
     * {@code wanted} less the pairs found in {@code text[from, to)}, reading only while the outcome, whether that is
     * above zero, is open: while some are still wanted and the units left could hold them.
     */
    private static long pairsShort(CharSequence text, int from, int to, long wanted) {
        for (int i = from; wanted > 0 && wanted <= (to - i) / 2; i++) {
            if (Character.isHighSurrogate(text.charAt(i)) && Character.isLowSurrogate(text.charAt(i + 1))) {
                wanted--;
                i++;
            }
        }
        return wanted;
    }

    // Over UTF-8, n octets decode to n code points less what each sequence saves, three for four octets at most, so
    // between ceil(n / 4) and n: each sequence read narrows the question, as a pair does over UTF-16.

    /**
     * Whether {@code octets} decode to more than {@code max} code points, as {@link #length(byte[])} counts them.
     *
     * @throws NullPointerException if {@code octets} is null
     */
    public static boolean isLongerThan(byte[] octets, long max) {
        return isLongerThan(octets, 0, octets.length, max);
    }

    /**
     * Whether {@code octets[from, to)} decode to more than {@code max} code points, as
     * {@link #length(byte[], int, int)} counts them. It reads only until the octets left can change nothing, and none
     * where their number settles it.
     *
     * @throws IndexOutOfBoundsException if the range is not within the array
     * @throws NullPointerException      if {@code octets} is null
     */
    public static boolean isLongerThan(byte[] octets, int from, int to, long max) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(octets, "octets").length);
        return max < 0 || savedShort(octets, from, to, (to - from) - max) > 0;
    }

    /**
     * Whether the buffer's octets from its position to its limit decode to more than {@code max} code points.
     *
     * @throws NullPointerException if {@code octets} is null
     */
    public static boolean isLongerThan(ByteBuffer octets, long max) {
        return isLongerThan(octets, octets.position(), octets.limit(), max);
    }

    /**
     * Whether the buffer's octets at absolute indices {@code [from, to)} decode to more than {@code max} code points,
     * reading as {@link #isLongerThan(byte[], int, int, long)} does.
     *
     * @throws IndexOutOfBoundsException if the range is not within the buffer's limit
     * @throws NullPointerException      if {@code octets} is null
     */
    public static boolean isLongerThan(ByteBuffer octets, int from, int to, long max) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(octets, "octets").limit());
        return max < 0 || savedShort(octets, from, to, (to - from) - max) > 0;
    }

    /**
     * Whether {@code octets} decode to fewer than {@code min} code points, as {@link #length(byte[])} counts them.
     *
     * @throws NullPointerException if {@code octets} is null
     */
    public static boolean isShorterThan(byte[] octets, long min) {
        return isShorterThan(octets, 0, octets.length, min);
    }

    /**
     * Whether {@code octets[from, to)} decode to fewer than {@code min} code points, as
     * {@link #length(byte[], int, int)} counts them. It reads only until the octets left can change nothing, and none
     * where their number settles it.
     *
     * @throws IndexOutOfBoundsException if the range is not within the array
     * @throws NullPointerException      if {@code octets} is null
     */
    public static boolean isShorterThan(byte[] octets, int from, int to, long min) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(octets, "octets").length);
        return min > 0 && savedShort(octets, from, to, (to - from) - min + 1) <= 0;
    }

    /**
     * Whether the buffer's octets from its position to its limit decode to fewer than {@code min} code points.
     *
     * @throws NullPointerException if {@code octets} is null
     */
    public static boolean isShorterThan(ByteBuffer octets, long min) {
        return isShorterThan(octets, octets.position(), octets.limit(), min);
    }

    /**
     * Whether the buffer's octets at absolute indices {@code [from, to)} decode to fewer than {@code min} code points,
     * reading as {@link #isShorterThan(byte[], int, int, long)} does.
     *
     * @throws IndexOutOfBoundsException if the range is not within the buffer's limit
     * @throws NullPointerException      if {@code octets} is null
     */
    public static boolean isShorterThan(ByteBuffer octets, int from, int to, long min) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(octets, "octets").limit());
        return min > 0 && savedShort(octets, from, to, (to - from) - min + 1) <= 0;
    }

    /**
     * {@code wanted} less the octets the sequences of {@code octets[from, to)} save over one each, reading only while
     * the outcome, whether that is above zero, is open: while some are still wanted and the octets left could save
     * them, three in every four at most. ASCII saves nothing, so a run of it is skipped, but not past {@code last}, the
     * last index from which what is wanted could still be saved.
     */
    private static long savedShort(byte[] octets, int from, int to, long wanted) {
        for (int i = from; wanted > 0; ) {
            long last = to - (4 * wanted + 2) / 3;
            if (i > last || (i = Sequences.ascii(octets, i, (int) last + 1)) > last) {
                break;
            }
            int length = Sequences.length(octets, i, to);
            int step = length > 0 ? length : Sequences.subpart(octets, i, to);
            wanted -= step - 1;
            i += step;
        }
        return wanted;
    }

    private static long savedShort(ByteBuffer octets, int from, int to, long wanted) {
        if (octets.hasArray()) {
            int offset = octets.arrayOffset();
            return savedShort(octets.array(), offset + from, offset + to, wanted);
        }
        for (int i = from; wanted > 0; ) {
            long last = to - (4 * wanted + 2) / 3;
            if (i > last || (i = Sequences.ascii(octets, i, (int) last + 1)) > last) {
                break;
            }
            int length = Sequences.length(octets, i, to);
            int step = length > 0 ? length : Sequences.subpart(octets, i, to);
            wanted -= step - 1;
            i += step;
        }
        return wanted;
    }

    /**
     * The code point at {@code index}: a high surrogate paired with the low one after it only where that is before
     * {@code to}, and a lone surrogate itself.
     *
     * @throws IndexOutOfBoundsException if {@code index} is not before {@code to}, or {@code to} is past the text
     * @throws NullPointerException      if {@code text} is null
     */
    public static int at(CharSequence text, int index, int to) {
        Objects.checkFromToIndex(index, to, Objects.requireNonNull(text, "text").length());
        Objects.checkIndex(index, to);
        return text instanceof String s ? Sequences.codePointAt(s, index, to) : Sequences.codePointOf(text, index, to);
    }

    // An index inside a character answers that character's code-point index rather than refusing: the conversion
    // mostly words a position for a person while a fault is being reported, and throwing there would replace that
    // fault with one of its own.

    /**
     * The code-point index of the UTF-16 index {@code utf16Index} into {@code text}: the code points before it, a lone
     * surrogate counting one, or, between a pair's halves, the pair's. The text's length is an index, of the code
     * point after the last.
     *
     * @throws IndexOutOfBoundsException if {@code utf16Index} is below 0 or past the text's length
     * @throws NullPointerException      if {@code text} is null
     */
    public static int index(CharSequence text, int utf16Index) {
        return index(text, 0, text.length(), utf16Index);
    }

    /**
     * The code-point index, counted from {@code from}, of the absolute UTF-16 index {@code utf16Index} into
     * {@code text[from, to)}, a pair counting one only where both halves are within the range, as
     * {@link #length(CharSequence, int, int)} counts.
     *
     * @throws IndexOutOfBoundsException if the range is not within the text, or {@code utf16Index} is not within
     *                                   {@code [from, to]}
     * @throws NullPointerException      if {@code text} is null
     */
    public static int index(CharSequence text, int from, int to, int utf16Index) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        checkUnitIndex("UTF-16", utf16Index, from, to);
        return text instanceof String s ? codePointIndex(s, from, to, utf16Index)
                : codePointIndex(text, from, to, utf16Index);
    }

    private static int codePointIndex(String text, int from, int to, int index) {
        if (index > from && index < to
                && Character.isLowSurrogate(text.charAt(index)) && Character.isHighSurrogate(text.charAt(index - 1))) {
            index--;
        }
        return text.codePointCount(from, index);
    }

    private static int codePointIndex(CharSequence text, int from, int to, int index) {
        if (index > from && index < to
                && Character.isLowSurrogate(text.charAt(index)) && Character.isHighSurrogate(text.charAt(index - 1))) {
            index--;
        }
        return (index - from) - pairs(text, from, index);
    }

    /**
     * The code-point index of the octet index {@code octetIndex} into {@code octets}: the code points the octets
     * before it decode to, each maximal subpart of an ill-formed sequence counting one, or, after the first octet of
     * a sequence or a maximal subpart, that character's. Their length is an index, of the code point after the last.
     *
     * @throws IndexOutOfBoundsException if {@code octetIndex} is below 0 or past the array's length
     * @throws NullPointerException      if {@code octets} is null
     */
    public static int index(byte[] octets, int octetIndex) {
        return index(octets, 0, octets.length, octetIndex);
    }

    /**
     * The code-point index, counted from {@code from}, of the octet index {@code octetIndex} into
     * {@code octets[from, to)}, an index into {@code octets}. A sequence is judged within the range, as
     * {@link #length(byte[], int, int)} judges it.
     *
     * @throws IndexOutOfBoundsException if the range is not within the array, or {@code octetIndex} is not within
     *                                   {@code [from, to]}
     * @throws NullPointerException      if {@code octets} is null
     */
    public static int index(byte[] octets, int from, int to, int octetIndex) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(octets, "octets").length);
        checkUnitIndex("octet", octetIndex, from, to);
        return codePointsTo(octets, from, to, octetIndex);
    }

    /**
     * The code-point index of the buffer's absolute index {@code octetIndex} into its octets from its position to its
     * limit, the code points counted from its position.
     *
     * @throws IndexOutOfBoundsException if {@code octetIndex} is not within {@code [position, limit]}
     * @throws NullPointerException      if {@code octets} is null
     */
    public static int index(ByteBuffer octets, int octetIndex) {
        return index(octets, octets.position(), octets.limit(), octetIndex);
    }

    /**
     * The code-point index, counted from {@code from}, of the buffer's absolute index {@code octetIndex} into its
     * octets at absolute indices {@code [from, to)}.
     *
     * @throws IndexOutOfBoundsException if the range is not within the buffer's limit, or {@code octetIndex} is not
     *                                   within {@code [from, to]}
     * @throws NullPointerException      if {@code octets} is null
     */
    public static int index(ByteBuffer octets, int from, int to, int octetIndex) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(octets, "octets").limit());
        checkUnitIndex("octet", octetIndex, from, to);
        if (octets.hasArray()) {
            int offset = octets.arrayOffset();
            return codePointsTo(octets.array(), offset + from, offset + to, offset + octetIndex);
        }
        return codePointsTo(octets, from, to, octetIndex);
    }

    /** Refuses a UTF-16 or octet {@code index} outside {@code [from, to]}: the end is an index, as a length is. */
    private static void checkUnitIndex(String unit, int index, int from, int to) {
        if (index < from || index > to) {
            throw new IndexOutOfBoundsException(unit + " index " + index + " is not within [" + from + ", " + to + "]");
        }
    }

    /**
     * The code points {@code octets[from, index)} decode to, a sequence or maximal subpart {@code index} stands inside
     * not among them. Each is judged against {@code to}, not {@code index}, so that a character the index cuts is
     * found rather than counted as the subpart the cut leaves.
     */
    private static int codePointsTo(byte[] octets, int from, int to, int index) {
        int count = 0;
        for (int i = from; ; count++) {
            int ascii = Sequences.ascii(octets, i, index);
            count += ascii - i;
            if (ascii == index) {
                return count;
            }
            int length = Sequences.length(octets, ascii, to);
            i = ascii + (length > 0 ? length : Sequences.subpart(octets, ascii, to));
            if (i > index) {
                return count;
            }
        }
    }

    private static int codePointsTo(ByteBuffer octets, int from, int to, int index) {
        int count = 0;
        for (int i = from; ; count++) {
            int ascii = Sequences.ascii(octets, i, index);
            count += ascii - i;
            if (ascii == index) {
                return count;
            }
            int length = Sequences.length(octets, ascii, to);
            i = ascii + (length > 0 ? length : Sequences.subpart(octets, ascii, to));
            if (i > index) {
                return count;
            }
        }
    }
}
