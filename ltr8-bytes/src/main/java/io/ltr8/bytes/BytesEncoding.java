package io.ltr8.bytes;

import java.util.Objects;
import java.util.Optional;

/**
 * The four base encodings of RFC 4648, each reading text to octets ({@link #parse}, {@link #tryParse},
 * {@link #isValid}) and writing octets as text ({@link #text}). What each reads, and what it refuses, is stated on its
 * constant; what they share is stated in {@link io.ltr8.bytes}.
 *
 * <p>Text is any {@link CharSequence}, and every form also takes a range {@code [from, to)} of a larger buffer. It is
 * read in place by index, but by a {@code parse} or {@code tryParse} of base64 or base64url text held in a
 * {@code String} or a {@code StringBuilder}, which copies a text long enough to gain by it to octets for
 * {@link java.util.Base64}'s faster decoder, and by a thrown refusal, which quotes it. The sequence must not change
 * during a call, and nothing retains it after the call returns. Every function refuses a null argument with a
 * {@link NullPointerException} naming it.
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
        return Rfc4648.decode(this, text, from, to, Rfc4648.count(this, text, from, to), true);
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
        return Optional.ofNullable(Rfc4648.decode(this, text, from, to, Rfc4648.count(this, text, from, to), false));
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
        return Rfc4648.count(this, text, from, to) >= 0 && Rfc4648.read(this, text, from, to, null, false);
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
        return Rfc4648.write(this, octets, from, to);
    }

    /**
     * Makes a {@link BytesParser} of this encoding that admits only the octet counts its options give. Each option is
     * unset until given, and a parser with none set reads as this encoding does.
     */
    public BytesParser.Builder parser() {
        return new BytesParser.Builder(this);
    }
}
