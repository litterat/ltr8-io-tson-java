package io.ltr8.bytes;

import java.util.Objects;
import java.util.Optional;

/**
 * The four base encodings of RFC 4648, each reading text to octets ({@link #parse}, {@link #tryParse},
 * {@link #isValid}) and writing octets as text ({@link #text}, {@link #writeText}). What each reads, and what it
 * refuses, is stated on its constant; what they share is stated in {@link io.ltr8.bytes}.
 *
 * <p>Text is any {@link CharSequence}, and every form also takes a range {@code [from, to)} of a larger buffer; text
 * held as ASCII octets is read from a range of a {@code byte[]}. It is read in place by index, but where base64 or
 * base64url text long enough to gain by it is decoded by {@link java.util.Base64}'s faster decoder, which takes a
 * {@code String}'s or a {@code StringBuilder}'s text as a copy in octets, and by a thrown refusal, which quotes it.
 * The octets read are written into a new array, or into the caller's from an offset, {@link #count} saying how many
 * there are before they are read; the text written goes into a new {@code String}, or into the caller's array from
 * an offset, {@link #textLength} saying how long it is. The sequence must not change during a call, and nothing
 * retains it after the call returns. Every function refuses a null argument with a {@link NullPointerException}
 * naming it.
 */
public enum BytesEncoding {

    /**
     * Base64, RFC 4648 §4: {@code A}-{@code Z}, {@code a}-{@code z}, {@code 0}-{@code 9}, {@code +} and {@code /}.
     * The text is a whole number of 4-character quanta, the last of them four characters of the alphabet, three and
     * {@code =}, or two and {@code ==}, and nothing follows the padding. The text is judged for its length, then
     * character by character from the left.
     */
    BASE64(4, "base64"),

    /**
     * Base64url, RFC 4648 §5: base64 with {@code -} and {@code _} in place of {@code +} and {@code /}, which it
     * refuses, read and written as {@link #BASE64} is, padding included.
     */
    BASE64URL(4, "base64url"),

    /**
     * Base32, RFC 4648 §6: {@code A}-{@code Z} and {@code 2}-{@code 7}, upper case only. The text is a whole number of
     * 8-character quanta, and the run of {@code =} that ends it is 0, 1, 3, 4 or 6 long; a {@code =} anywhere before
     * that run is a character outside the alphabet. The text is judged for its length, then for the run of padding
     * that ends it, then character by character from the left.
     */
    BASE32(8, "base32"),

    /**
     * Base16, RFC 4648 §8: {@code 0}-{@code 9} with {@code A}-{@code F} or {@code a}-{@code f}, in either case, mixed
     * included, written in lower case. The text has an even length and no padding. The text is judged for its
     * length, then character by character from the left.
     */
    BASE16(2, "base16");

    /** The characters of one quantum, which every text's length is a multiple of. */
    final int quantum;

    /** The encoding as a message names it. */
    final String label;

    BytesEncoding(int quantum, String label) {
        this.quantum = quantum;
        this.label = label;
    }

    /** This encoding's parser with no option set, which every read here is. */
    private BytesParser any() {
        return switch (this) {
            case BASE64 -> BytesParser.BASE64;
            case BASE64URL -> BytesParser.BASE64URL;
            case BASE32 -> BytesParser.BASE32;
            case BASE16 -> BytesParser.BASE16;
        };
    }

    /**
     * Reads the octets {@code text} spells in this encoding.
     *
     * @param text the text to read; not null
     * @return the octets
     * @throws BytesSyntaxException if the text is not of this encoding, naming why and where
     * @throws NullPointerException if {@code text} is null
     */
    public byte[] parse(CharSequence text) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * Reads the octets the text {@code text} holds over {@code [from, to)} spells in this encoding, as
     * {@link #parse(CharSequence)} reads a whole text. A refusal's {@link BytesSyntaxException#index()} is into
     * {@code text}, not into the range.
     *
     * @param text the sequence holding the text; not null
     * @param from the index of the text's first character
     * @param to the index after the text's last character
     * @return the octets
     * @throws BytesSyntaxException if the text is not of this encoding
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public byte[] parse(CharSequence text, int from, int to) {
        return any().parse(text, from, to);
    }

    /**
     * Writes the octets {@code text} spells over {@code [from, to)} into {@code destination} from {@code offset}, and
     * otherwise answers what {@code refusal} does:
     * {@link BytesParser#parse(CharSequence, int, int, byte[], int, BytesRefusal)} of the parser with no option set,
     * which refuses only text not of this encoding.
     *
     * @return the index after the last octet written; or what {@code refusal} returns
     * @throws IndexOutOfBoundsException if the range is not within {@code text}, or {@code destination} has room for
     *         fewer octets than the text holds from {@code offset}, before anything is written
     * @throws NullPointerException if an argument is null
     */
    public int parse(CharSequence text, int from, int to, byte[] destination, int offset, BytesRefusal refusal) {
        return any().parse(text, from, to, destination, offset, refusal);
    }

    /** The octets {@code text} spells, or empty where {@link #parse(CharSequence)} would refuse it. */
    public Optional<byte[]> tryParse(CharSequence text) {
        return tryParse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * The octets {@code text} spells over {@code [from, to)}, or empty where {@link #parse(CharSequence, int, int)}
     * would refuse it.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public Optional<byte[]> tryParse(CharSequence text, int from, int to) {
        return any().tryParse(text, from, to);
    }

    /** Whether {@link #parse(CharSequence)} would return octets. */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * Whether {@link #parse(CharSequence, int, int)} would return octets.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public boolean isValid(CharSequence text, int from, int to) {
        return any().isValid(text, from, to);
    }

    /**
     * Reads the octets the ASCII octets of {@code text} over {@code [from, to)} spell in this encoding:
     * {@link BytesParser#parse(byte[], int, int)} of the parser with no option set.
     *
     * @throws BytesSyntaxException if the text is not of this encoding
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public byte[] parse(byte[] text, int from, int to) {
        return any().parse(text, from, to);
    }

    /**
     * {@link #parse(CharSequence, int, int, byte[], int, BytesRefusal)} of the ASCII octets of {@code text} over
     * {@code [from, to)}, read as {@link BytesParser#parse(byte[], int, int, byte[], int, BytesRefusal)} reads them.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}, or {@code destination} has room for
     *         fewer octets than the text holds from {@code offset}, before anything is written
     * @throws NullPointerException if an argument is null
     */
    public int parse(byte[] text, int from, int to, byte[] destination, int offset, BytesRefusal refusal) {
        return any().parse(text, from, to, destination, offset, refusal);
    }

    /**
     * The octets the text held as octets over {@code [from, to)} spells, or empty where
     * {@link #parse(byte[], int, int)} would refuse it.
     */
    public Optional<byte[]> tryParse(byte[] text, int from, int to) {
        return any().tryParse(text, from, to);
    }

    /** Whether {@link #parse(byte[], int, int)} would return octets. */
    public boolean isValid(byte[] text, int from, int to) {
        return any().isValid(text, from, to);
    }

    /**
     * The number of octets the text over {@code [from, to)} holds if it is of this encoding, known from its length
     * and its padding alone, so that an array can be sized before the text is read; -1 where those already refuse
     * it. A text counted may still be refused when it is read. Its length is taken in UTF-16 units, the same as in
     * code points for any text of the encoding: a text where the two differ holds a surrogate pair, and is refused
     * whatever it counts.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public int count(CharSequence text, int from, int to) {
        return Rfc4648.count(this, text, from, to);
    }

    /** {@link #count(CharSequence, int, int)} of the ASCII octets of {@code text} over {@code [from, to)}. */
    public int count(byte[] text, int from, int to) {
        return Rfc4648.count(this, text, from, to);
    }

    /**
     * Writes {@code octets} in this encoding: padded where the encoding has padding, base32 in upper case and base16
     * in lower case. {@link #parse} reads the text back to the same octets.
     *
     * @throws NullPointerException if {@code octets} is null
     * @throws OutOfMemoryError if the text would be longer than a {@code String} can be, as
     *         {@link java.util.Base64.Encoder} throws
     */
    public String text(byte[] octets) {
        return text(octets, 0, Objects.requireNonNull(octets, "octets").length);
    }

    /**
     * Writes the octets {@code octets} holds over {@code [from, to)}, as {@link #text(byte[])} writes a whole array.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code octets}
     * @throws NullPointerException if {@code octets} is null
     * @throws OutOfMemoryError if the text would be longer than a {@code String} can be
     */
    public String text(byte[] octets, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(octets, "octets").length);
        return Rfc4648.text(this, octets, from, to);
    }

    /**
     * The number of characters {@code count} octets are written in, by {@link #text} and {@link #writeText}: a whole
     * number of quanta. A {@code long}, since the text of an array's octets can be longer than an array.
     *
     * @throws IllegalArgumentException if {@code count} is negative
     */
    public long textLength(int count) {
        if (count < 0) {
            throw new IllegalArgumentException("count is " + count + ", and no number of octets is negative");
        }
        return Rfc4648.textLength(this, count);
    }

    /**
     * Writes the text of the octets {@code octets} holds over {@code [from, to)} into {@code destination} from
     * {@code offset}, as ASCII octets: the text {@link #text(byte[], int, int)} gives, {@link #textLength} of them.
     *
     * @return the index after the last octet written, {@code offset + textLength(to - from)}
     * @throws IndexOutOfBoundsException if the range is not within {@code octets}, or {@code destination} has room
     *         for less than the text from {@code offset}, before anything is written
     * @throws NullPointerException if an argument is null
     */
    public int writeText(byte[] octets, int from, int to, byte[] destination, int offset) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(octets, "octets").length);
        long length = Rfc4648.textLength(this, to - from);
        if (offset < 0 || length > Objects.requireNonNull(destination, "destination").length - (long) offset) {
            throw new IndexOutOfBoundsException("the " + label + " text of " + (to - from) + " octets is " + length
                    + " characters, and destination is " + destination.length + " long from offset " + offset);
        }
        return Rfc4648.write(this, octets, from, to, destination, offset);
    }

    /**
     * Makes a {@link BytesParser} of this encoding that admits only the octet counts its options give. Each option is
     * unset until given, and a parser with none set reads as this encoding does.
     */
    public BytesParser.Builder parser() {
        return new BytesParser.Builder(this);
    }
}
