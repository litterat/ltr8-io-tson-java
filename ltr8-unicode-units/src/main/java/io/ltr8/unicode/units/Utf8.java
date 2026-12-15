package io.ltr8.unicode.units;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * UTF-8 octets: how many a text encodes to, and whether that is more or fewer than a bound; and RFC 3629's UTF-8,
 * judged and decoded. Octets that are not UTF-8 are refused, never decoded to U+FFFD: a decoder that substitutes turns
 * a broken octet into content nobody wrote.
 *
 * <p>Each method has a whole form and a range form, {@code [from, to)}, which throws
 * {@code IndexOutOfBoundsException} where the range is not within the text. A {@code ByteBuffer} is read by absolute
 * index, its position and limit untouched; its whole form reads {@code [position, limit)}, and its range form takes
 * absolute indices within its limit.
 *
 * <p>Counting refuses nothing: a lone surrogate counts as U+FFFD's three octets.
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
        return read(octets, 0, octets.length, TEXT, Utf8Refusal.throwing());
    }

    /**
     * The text {@code octets[from, to)} encode.
     *
     * @throws Utf8SyntaxException       if they are not UTF-8, with the index into {@code octets}
     * @throws IndexOutOfBoundsException if the range is not within the array
     * @throws NullPointerException      if {@code octets} is null
     */
    public static String decode(byte[] octets, int from, int to) {
        return read(octets, from, to, TEXT, Utf8Refusal.throwing());
    }

    /**
     * The text the buffer's octets from its position to its limit encode.
     *
     * @throws Utf8SyntaxException  if they are not UTF-8, with the buffer's absolute index
     * @throws NullPointerException if {@code octets} is null
     */
    public static String decode(ByteBuffer octets) {
        return read(octets, octets.position(), octets.limit(), BUFFER_TEXT, Utf8Refusal.throwing());
    }

    /**
     * The text the buffer's octets at absolute indices {@code [from, to)} encode.
     *
     * @throws Utf8SyntaxException       if they are not UTF-8, with the buffer's absolute index
     * @throws IndexOutOfBoundsException if the range is not within the buffer's limit
     * @throws NullPointerException      if {@code octets} is null
     */
    public static String decode(ByteBuffer octets, int from, int to) {
        return read(octets, from, to, BUFFER_TEXT, Utf8Refusal.throwing());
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

    // The JDK's decoder, which substitutes U+FFFD for what it cannot decode, is safe only because read calls a value on
    // octets it has judged; it is many times faster than building the string here.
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
