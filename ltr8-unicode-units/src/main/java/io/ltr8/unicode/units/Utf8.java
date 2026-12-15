package io.ltr8.unicode.units;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * UTF-8 octets: how many a text encodes to, and whether that is more or fewer than a bound; the octet at which a code
 * point of octets begins; and RFC 3629's UTF-8, judged and decoded. A decode refuses octets that are not UTF-8, never
 * decoding them to U+FFFD: a decoder that substitutes turns a broken octet into content nobody wrote.
 *
 * <p>Each method has a whole form and a range form, {@code [from, to)}, which throws
 * {@code IndexOutOfBoundsException} where the range is not within the text. A {@code ByteBuffer} is read by absolute
 * index, its position and limit untouched; its whole form reads {@code [position, limit)}, and its range form takes
 * absolute indices within its limit.
 *
 * <p>Counting refuses nothing: a lone surrogate counts as U+FFFD's three octets, and an index counts each maximal
 * subpart of an ill-formed sequence as one code point.
 */
public final class Utf8 {

    private Utf8() {
    }

    // Each scan over a CharSequence has a String copy, for the reason Sequences gives.

    /**
     * The octets {@code text} encodes to in UTF-8, a lone surrogate counting three, U+FFFD's length.
     *
     * <p>It is not {@code String.getBytes(UTF_8).length}: the JDK writes {@code ?}, one octet, for a lone surrogate,
     * so a caller whose count must agree with what it writes refuses a lone surrogate first, with
     * {@link Utf16#loneSurrogateIndex}.
     *
     * @throws NullPointerException if {@code text} is null
     */
    public static long length(CharSequence text) {
        return length(text, 0, text.length());
    }

    /**
     * The octets {@code text[from, to)} encodes to in UTF-8, a lone surrogate counting three, U+FFFD's length, as does
     * the half of a pair the range cuts.
     *
     * <p>It is not {@code String.getBytes(UTF_8).length}: the JDK writes {@code ?}, one octet, for a lone surrogate,
     * so a caller whose count must agree with what it writes refuses a lone surrogate first, with
     * {@link Utf16#loneSurrogateIndex}.
     *
     * @throws IndexOutOfBoundsException if the range is not within the text
     * @throws NullPointerException      if {@code text} is null
     */
    public static long length(CharSequence text, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        return (to - from) + (text instanceof String s ? bytesPastUnits(s, from, to) : bytesPastUnits(text, from, to));
    }

    // A UTF-16 unit is one to three octets, and a pair is four for its two units: so a text's octets are its units plus
    // what each code point adds past them, 0 below U+0080, 1 below U+0800 and 2 otherwise, a pair and a lone surrogate
    // included.

    private static long bytesPastUnits(String text, int from, int to) {
        long past = 0;
        for (int i = from; i < to; ) {
            int c = Sequences.codePointAt(text, i, to);
            past += pastUnits(c);
            i += Character.charCount(c);
        }
        return past;
    }

    private static long bytesPastUnits(CharSequence text, int from, int to) {
        long past = 0;
        for (int i = from; i < to; ) {
            int c = Sequences.codePointOf(text, i, to);
            past += pastUnits(c);
            i += Character.charCount(c);
        }
        return past;
    }

    private static int pastUnits(int codePoint) {
        return codePoint < 0x80 ? 0 : codePoint < 0x800 ? 1 : 2;
    }

    /**
     * Whether {@code text}'s UTF-8 is more than {@code max} octets, as {@link #length(CharSequence)} counts them.
     *
     * @throws NullPointerException if {@code text} is null
     */
    public static boolean isLongerThan(CharSequence text, long max) {
        return isLongerThan(text, 0, text.length(), max);
    }

    /**
     * Whether {@code text[from, to)}'s UTF-8 is more than {@code max} octets, as
     * {@link #length(CharSequence, int, int)} counts them. It reads only until the characters left can change nothing,
     * and none where the length in units settles it: a unit is one to three octets.
     *
     * @throws IndexOutOfBoundsException if the range is not within the text
     * @throws NullPointerException      if {@code text} is null
     */
    public static boolean isLongerThan(CharSequence text, int from, int to, long max) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        if (max < 0) {
            return true;
        }
        long spare = max - (to - from);
        return text instanceof String s ? longer(s, from, to, spare) : longer(text, from, to, spare);
    }

    private static boolean longer(String text, int from, int to, long spare) {
        for (int i = from; spare >= 0 && spare < 2L * (to - i); ) {
            int c = Sequences.codePointAt(text, i, to);
            spare -= pastUnits(c);
            i += Character.charCount(c);
        }
        return spare < 0;
    }

    private static boolean longer(CharSequence text, int from, int to, long spare) {
        for (int i = from; spare >= 0 && spare < 2L * (to - i); ) {
            int c = Sequences.codePointOf(text, i, to);
            spare -= pastUnits(c);
            i += Character.charCount(c);
        }
        return spare < 0;
    }

    /**
     * Whether {@code text}'s UTF-8 is fewer than {@code min} octets, as {@link #length(CharSequence)} counts them.
     *
     * @throws NullPointerException if {@code text} is null
     */
    public static boolean isShorterThan(CharSequence text, long min) {
        return isShorterThan(text, 0, text.length(), min);
    }

    /**
     * Whether {@code text[from, to)}'s UTF-8 is fewer than {@code min} octets, as
     * {@link #length(CharSequence, int, int)} counts them. It reads only until the characters left can change nothing,
     * and none where the length in units settles it.
     *
     * @throws IndexOutOfBoundsException if the range is not within the text
     * @throws NullPointerException      if {@code text} is null
     */
    public static boolean isShorterThan(CharSequence text, int from, int to, long min) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        if (min <= 0) {
            return false;
        }
        long missing = min - (to - from);
        return text instanceof String s ? shorter(s, from, to, missing) : shorter(text, from, to, missing);
    }

    private static boolean shorter(String text, int from, int to, long missing) {
        for (int i = from; missing > 0 && missing <= 2L * (to - i); ) {
            int c = Sequences.codePointAt(text, i, to);
            missing -= pastUnits(c);
            i += Character.charCount(c);
        }
        return missing > 0;
    }

    private static boolean shorter(CharSequence text, int from, int to, long missing) {
        for (int i = from; missing > 0 && missing <= 2L * (to - i); ) {
            int c = Sequences.codePointOf(text, i, to);
            missing -= pastUnits(c);
            i += Character.charCount(c);
        }
        return missing > 0;
    }

    /**
     * The index of the octet at which the code point {@code codePointIndex} of {@code octets} begins, or their length
     * for the one after the last, each maximal subpart of an ill-formed sequence counting one, as
     * {@link CodePoints#length(byte[])} counts.
     *
     * @throws IndexOutOfBoundsException if {@code codePointIndex} is below 0 or past the octets' code points
     * @throws NullPointerException      if {@code octets} is null
     */
    public static int index(byte[] octets, int codePointIndex) {
        return index(octets, 0, octets.length, codePointIndex);
    }

    /**
     * The index of the octet at which the code point {@code codePointIndex} of {@code octets[from, to)}, counted from
     * {@code from}, begins, or {@code to} for the one after the last. The index is into {@code octets}.
     *
     * @throws IndexOutOfBoundsException if the range is not within the array, or {@code codePointIndex} is below 0 or
     *                                   past the range's code points
     * @throws NullPointerException      if {@code octets} is null
     */
    public static int index(byte[] octets, int from, int to, int codePointIndex) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(octets, "octets").length);
        int index = codePointIndex < 0 ? -1 : octetIndex(octets, from, to, codePointIndex);
        if (index < 0) {
            throw Sequences.codePointIndexOutside(codePointIndex);
        }
        return index;
    }

    /**
     * The buffer's absolute index at which the code point {@code codePointIndex} of its octets from its position to
     * its limit begins, or its limit for the one after the last.
     *
     * @throws IndexOutOfBoundsException if {@code codePointIndex} is below 0 or past the octets' code points
     * @throws NullPointerException      if {@code octets} is null
     */
    public static int index(ByteBuffer octets, int codePointIndex) {
        return index(octets, octets.position(), octets.limit(), codePointIndex);
    }

    /**
     * The buffer's absolute index at which the code point {@code codePointIndex} of its octets at absolute indices
     * {@code [from, to)}, counted from {@code from}, begins, or {@code to} for the one after the last.
     *
     * @throws IndexOutOfBoundsException if the range is not within the buffer's limit, or {@code codePointIndex} is
     *                                   below 0 or past the range's code points
     * @throws NullPointerException      if {@code octets} is null
     */
    public static int index(ByteBuffer octets, int from, int to, int codePointIndex) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(octets, "octets").limit());
        int index = -1;
        if (codePointIndex >= 0 && octets.hasArray()) {
            int offset = octets.arrayOffset();
            index = octetIndex(octets.array(), offset + from, offset + to, codePointIndex);
            index = index < 0 ? index : index - offset;
        } else if (codePointIndex >= 0) {
            index = octetIndex(octets, from, to, codePointIndex);
        }
        if (index < 0) {
            throw Sequences.codePointIndexOutside(codePointIndex);
        }
        return index;
    }

    /**
     * The index at which the code point {@code codePoints} after {@code i} begins, or {@code to} for the one after the
     * last; or, where the octets end first, minus the code points still wanted.
     */
    private static int octetIndex(byte[] octets, int i, int to, int codePoints) {
        while (codePoints > 0) {
            int ascii = Sequences.ascii(octets, i, (int) Math.min(to, (long) i + codePoints));
            codePoints -= ascii - i;
            if (codePoints == 0) {
                return ascii;
            }
            if (ascii == to) {
                return -codePoints;
            }
            int length = Sequences.length(octets, ascii, to);
            i = ascii + (length > 0 ? length : Sequences.subpart(octets, ascii, to));
            codePoints--;
        }
        return i;
    }

    private static int octetIndex(ByteBuffer octets, int i, int to, int codePoints) {
        while (codePoints > 0) {
            int ascii = Sequences.ascii(octets, i, (int) Math.min(to, (long) i + codePoints));
            codePoints -= ascii - i;
            if (codePoints == 0) {
                return ascii;
            }
            if (ascii == to) {
                return -codePoints;
            }
            int length = Sequences.length(octets, ascii, to);
            i = ascii + (length > 0 ? length : Sequences.subpart(octets, ascii, to));
            codePoints--;
        }
        return i;
    }

    /**
     * Whether {@code octets} are UTF-8.
     *
     * @throws NullPointerException if {@code octets} is null
     */
    public static boolean isValid(byte[] octets) {
        return isValid(octets, 0, octets.length);
    }

    /**
     * Whether {@code octets[from, to)} are UTF-8.
     *
     * @throws IndexOutOfBoundsException if the range is not within the array
     * @throws NullPointerException      if {@code octets} is null
     */
    public static boolean isValid(byte[] octets, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(octets, "octets").length);
        return Sequences.refusal(octets, from, to) == Sequences.WELL_FORMED;
    }

    /**
     * Whether the buffer's octets from its position to its limit are UTF-8.
     *
     * @throws NullPointerException if {@code octets} is null
     */
    public static boolean isValid(ByteBuffer octets) {
        return isValid(octets, octets.position(), octets.limit());
    }

    /**
     * Whether the buffer's octets at absolute indices {@code [from, to)} are UTF-8.
     *
     * @throws IndexOutOfBoundsException if the range is not within the buffer's limit
     * @throws NullPointerException      if {@code octets} is null
     */
    public static boolean isValid(ByteBuffer octets, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(octets, "octets").limit());
        return refusal(octets, from, to) == Sequences.WELL_FORMED;
    }

    /**
     * Refuses {@code octets} as {@link #decode(byte[])} would, building no text.
     *
     * @throws Utf8SyntaxException  if they are not UTF-8
     * @throws NullPointerException if {@code octets} is null
     */
    public static void check(byte[] octets) {
        read(octets, 0, octets.length, NOTHING, Utf8Refusal.throwing());
    }

    /**
     * Refuses {@code octets[from, to)} as {@link #decode(byte[], int, int)} would, building no text.
     *
     * @throws Utf8SyntaxException       if they are not UTF-8, with the index into {@code octets}
     * @throws IndexOutOfBoundsException if the range is not within the array
     * @throws NullPointerException      if {@code octets} is null
     */
    public static void check(byte[] octets, int from, int to) {
        read(octets, from, to, NOTHING, Utf8Refusal.throwing());
    }

    /**
     * Refuses the buffer's octets from its position to its limit as {@link #decode(ByteBuffer)} would, building no
     * text.
     *
     * @throws Utf8SyntaxException  if they are not UTF-8, with the buffer's absolute index
     * @throws NullPointerException if {@code octets} is null
     */
    public static void check(ByteBuffer octets) {
        read(octets, octets.position(), octets.limit(), BUFFER_NOTHING, Utf8Refusal.throwing());
    }

    /**
     * Refuses the buffer's octets at absolute indices {@code [from, to)} as {@link #decode(ByteBuffer, int, int)}
     * would, building no text.
     *
     * @throws Utf8SyntaxException       if they are not UTF-8, with the buffer's absolute index
     * @throws IndexOutOfBoundsException if the range is not within the buffer's limit
     * @throws NullPointerException      if {@code octets} is null
     */
    public static void check(ByteBuffer octets, int from, int to) {
        read(octets, from, to, BUFFER_NOTHING, Utf8Refusal.throwing());
    }

    /**
     * The text {@code octets} encode. A byte order mark ({@code EF BB BF}) is the U+FEFF it encodes, kept and counted
     * as every other code point is: RFC 3629 §6 leaves removing it to the protocol, and so to the caller.
     *
     * @throws Utf8SyntaxException  if they are not UTF-8
     * @throws NullPointerException if {@code octets} is null
     */
    public static String decode(byte[] octets) {
        return decode(octets, 0, octets.length);
    }

    /**
     * The text {@code octets[from, to)} encode.
     *
     * @throws Utf8SyntaxException       if they are not UTF-8, with the index into {@code octets}
     * @throws IndexOutOfBoundsException if the range is not within the array
     * @throws NullPointerException      if {@code octets} is null
     */
    public static String decode(byte[] octets, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(octets, "octets").length);
        String text = TEXT.value(octets, from, to);
        return text.indexOf('\uFFFD') < 0 || reported(ByteBuffer.wrap(octets, from, to - from)) ? text
                : read(octets, from, to, TEXT, Utf8Refusal.throwing());
    }

    /**
     * The text the buffer's octets from its position to its limit encode.
     *
     * @throws Utf8SyntaxException  if they are not UTF-8, with the buffer's absolute index
     * @throws NullPointerException if {@code octets} is null
     */
    public static String decode(ByteBuffer octets) {
        return decode(octets, octets.position(), octets.limit());
    }

    /**
     * The text the buffer's octets at absolute indices {@code [from, to)} encode.
     *
     * @throws Utf8SyntaxException       if they are not UTF-8, with the buffer's absolute index
     * @throws IndexOutOfBoundsException if the range is not within the buffer's limit
     * @throws NullPointerException      if {@code octets} is null
     */
    public static String decode(ByteBuffer octets, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(octets, "octets").limit());
        String text = BUFFER_TEXT.value(octets, from, to);
        return text.indexOf('\uFFFD') < 0 || reported(octets.duplicate().limit(to).position(from)) ? text
                : read(octets, from, to, BUFFER_TEXT, Utf8Refusal.throwing());
    }

    /**
     * {@code value} of {@code octets} where they are UTF-8, and otherwise {@code refusal} of their first ill-formed
     * sequence: its reason, the index of its first octet, and the length of its maximal subpart. Neither is called
     * but once, and nothing is caught.
     *
     * @throws NullPointerException if an argument is null
     */
    public static <T> T read(byte[] octets, Utf8Value<byte[], T> value, Utf8Refusal<byte[], T> refusal) {
        return read(octets, 0, octets.length, value, refusal);
    }

    /**
     * {@link #read(byte[], Utf8Value, Utf8Refusal)} of {@code octets[from, to)}, the refusal's index into
     * {@code octets}.
     *
     * @throws IndexOutOfBoundsException if the range is not within the array
     * @throws NullPointerException      if an argument is null
     */
    public static <T> T read(byte[] octets, int from, int to, Utf8Value<byte[], T> value,
            Utf8Refusal<byte[], T> refusal) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(octets, "octets").length);
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(refusal, "refusal");
        long judged = Sequences.refusal(octets, from, to);
        if (judged == Sequences.WELL_FORMED) {
            return value.value(octets, from, to);
        }
        int index = Sequences.index(judged);
        return refusal.refuse(octets, from, to, Sequences.reason(judged), index, Sequences.subpart(octets, index, to));
    }

    /**
     * {@link #read(byte[], Utf8Value, Utf8Refusal)} of the buffer's octets from its position to its limit.
     *
     * @throws NullPointerException if an argument is null
     */
    public static <T> T read(ByteBuffer octets, Utf8Value<ByteBuffer, T> value, Utf8Refusal<ByteBuffer, T> refusal) {
        return read(octets, octets.position(), octets.limit(), value, refusal);
    }

    /**
     * {@link #read(byte[], Utf8Value, Utf8Refusal)} of the buffer's octets at absolute indices {@code [from, to)},
     * the refusal's index absolute.
     *
     * @throws IndexOutOfBoundsException if the range is not within the buffer's limit
     * @throws NullPointerException      if an argument is null
     */
    public static <T> T read(ByteBuffer octets, int from, int to, Utf8Value<ByteBuffer, T> value,
            Utf8Refusal<ByteBuffer, T> refusal) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(octets, "octets").limit());
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(refusal, "refusal");
        long judged = refusal(octets, from, to);
        if (judged == Sequences.WELL_FORMED) {
            return value.value(octets, from, to);
        }
        int index = Sequences.index(judged);
        return refusal.refuse(octets, from, to, Sequences.reason(judged), index, Sequences.subpart(octets, index, to));
    }

    private static final Utf8Value<byte[], Void> NOTHING = (octets, from, to) -> null;

    private static final Utf8Value<ByteBuffer, Void> BUFFER_NOTHING = (octets, from, to) -> null;

    // A decode is the JDK's substituting decoder, which measured faster than any judgement before it: a U+FFFD in its
    // text is the octets' own or its substitute, which the JDK's reporting decoder tells apart, and only octets that
    // decoder refuses are scanned, for the reason and index it cannot give. In a read, the value is called on octets
    // already judged, so it substitutes nothing.
    private static final Utf8Value<byte[], String> TEXT =
            (octets, from, to) -> new String(octets, from, to - from, StandardCharsets.UTF_8);

    private static final Utf8Value<ByteBuffer, String> BUFFER_TEXT = (octets, from, to) -> {
        if (octets.hasArray()) {
            return new String(octets.array(), octets.arrayOffset() + from, to - from, StandardCharsets.UTF_8);
        }
        byte[] copy = new byte[to - from];
        octets.get(from, copy);
        return new String(copy, StandardCharsets.UTF_8);
    };

    /** Whether the JDK's reporting decoder reads the buffer's remaining octets as UTF-8. */
    private static boolean reported(ByteBuffer octets) {
        return !StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(octets, CharBuffer.allocate(octets.remaining()), true)
                .isError();
    }

    /** The first refusal in the buffer's range, its index absolute in the buffer, or {@link Sequences#WELL_FORMED}. */
    private static long refusal(ByteBuffer octets, int from, int to) {
        if (!octets.hasArray()) {
            return Sequences.refusal(octets, from, to);
        }
        int offset = octets.arrayOffset();
        long refusal = Sequences.refusal(octets.array(), offset + from, offset + to);
        return refusal == Sequences.WELL_FORMED ? refusal : refusal - offset;
    }
}
