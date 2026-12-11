package io.ltr8.bytes;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.Rfc4648.Octets;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.stream.Stream;

/**
 * Reads octets as its {@link BytesEncoding} does and judges how many there are against the options: from
 * {@link BytesEncoding#parser()}. Immutable, and safe to share between threads.
 *
 * <p>The options count octets, never characters: four characters are three octets in base64 and two in base16. The
 * count is judged in the order {@link Constraint} declares, the bounds before the exact length, and is known from the
 * text's length and padding, so a text holding the wrong number is refused before an octet is decoded. Text not of
 * the encoding is refused as such first, whatever its count.
 *
 * <p>The caller decides what a refusal is where it gives the array the octets are written into:
 * {@link #parse(CharSequence, int, int, byte[], int, BytesRefusal)} calls a {@link BytesRefusal} in place of
 * throwing. {@code tryParse}, {@code isValid} and {@link #violation} consult no caller's function: they state what
 * the options admit.
 *
 * <p>Text is read as {@link BytesEncoding} reads it, whole or as a range {@code [from, to)}, or as a range of octets
 * in a {@code byte[]}. It must not change during a call, and nothing retains it after the call returns.
 */
public final class BytesParser {

    /** The parser of every base64 text: no option set. */
    public static final BytesParser BASE64 = BytesEncoding.BASE64.parser().build();

    /** The parser of every base64url text: no option set. */
    public static final BytesParser BASE64URL = BytesEncoding.BASE64URL.parser().build();

    /** The parser of every base32 text: no option set. */
    public static final BytesParser BASE32 = BytesEncoding.BASE32.parser().build();

    /** The parser of every base16 text: no option set. */
    public static final BytesParser BASE16 = BytesEncoding.BASE16.parser().build();

    /** The answer of {@code tryParse} to every refusal, which no octets' end is, so that none allocates. */
    private static final BytesRefusal NONE = (text, from, to, encoding, reason, index) -> -1;

    /** The array a refused count is read into, which a read never reaches: the count is refused first. */
    private static final byte[] NOWHERE = new byte[0];

    /** What {@link #violation} answers, by the constraint's ordinal, so that it allocates nothing. */
    private static final List<Optional<Constraint>> VIOLATIONS = Stream.of(Constraint.values()).map(Optional::of)
            .toList();

    private final BytesEncoding encoding;
    /** Each -1 where unset, which no coherent option is. */
    private final long length;
    private final long minLength;
    private final long maxLength;

    private BytesParser(Builder builder) {
        this.encoding = builder.encoding;
        this.length = builder.length == null ? -1 : builder.length;
        this.minLength = builder.minLength == null ? -1 : builder.minLength;
        this.maxLength = builder.maxLength == null ? -1 : builder.maxLength;
    }

    /**
     * The octets {@code text} spells, if the options admit their number.
     *
     * @return the octets
     * @throws BytesSyntaxException if the text is not of the encoding
     * @throws BytesConstraintException if it is and an option refuses the number of octets it holds
     * @throws NullPointerException if {@code text} is null
     */
    public byte[] parse(CharSequence text) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * The octets {@code text} spells over {@code [from, to)}, if the options admit their number.
     *
     * @return the octets
     * @throws BytesSyntaxException if the text is not of the encoding
     * @throws BytesConstraintException if it is and an option refuses the number of octets it holds
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public byte[] parse(CharSequence text, int from, int to) {
        int count = Rfc4648.count(encoding, text, from, to);
        boolean counted = count >= 0 && judge(count) == null;
        if (counted && JdkBase64.decodes(encoding, text, from, to)) {
            return JdkBase64.decode(encoding, text, from, to, true);
        }
        byte[] octets = counted ? new byte[count] : NOWHERE;
        read(text, from, to, octets, 0, BytesRefusal.throwing());
        return octets;
    }

    /**
     * Writes the octets {@code text} spells over {@code [from, to)} into {@code destination} from {@code offset}, if
     * the options admit their number, and otherwise answers what {@code refusal} does:
     * {@link #parse(CharSequence, int, int)} with the caller deciding what a refusal is. {@link BytesEncoding#count}
     * says how many octets a text holds, so that the array can be sized first.
     *
     * <p>The text's length is judged first, then the options, then the room in {@code destination}, and only then
     * is an octet written; a refusal found after that may leave some of the octets written.
     *
     * @return the index after the last octet written, {@code offset} and the count; or what {@code refusal} returns
     * @throws IndexOutOfBoundsException if the range is not within {@code text}, or {@code destination} has room for
     *         fewer octets than the text holds from {@code offset}, before anything is written
     * @throws NullPointerException if an argument is null
     */
    public int parse(CharSequence text, int from, int to, byte[] destination, int offset, BytesRefusal refusal) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(destination, "destination");
        Objects.requireNonNull(refusal, "refusal");
        return read(text, from, to, destination, offset, refusal);
    }

    /** The octets {@code text} spells, or empty where it is not of the encoding or an option refuses them. */
    public Optional<byte[]> tryParse(CharSequence text) {
        return tryParse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** The octets {@code text} spells over {@code [from, to)}, or empty where it is not of the encoding or is refused. */
    public Optional<byte[]> tryParse(CharSequence text, int from, int to) {
        int count = Rfc4648.count(encoding, text, from, to);
        if (count < 0 || judge(count) != null) {
            return Optional.empty();
        }
        if (JdkBase64.decodes(encoding, text, from, to)) {
            return Optional.ofNullable(JdkBase64.decode(encoding, text, from, to, false));
        }
        byte[] octets = new byte[count];
        return decode(text, from, to, count, octets, 0, NONE) < 0 ? Optional.empty() : Optional.of(octets);
    }

    /** Whether {@link #parse(CharSequence)} would return octets. */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** Whether {@link #parse(CharSequence, int, int)} would return octets. */
    public boolean isValid(CharSequence text, int from, int to) {
        int count = Rfc4648.count(encoding, text, from, to);
        return count >= 0 && judge(count) == null
                && Rfc4648.scan(encoding, text, from, to, null, 0) == Rfc4648.ADMITTED;
    }

    /**
     * The octets the ASCII octets of {@code text} over {@code [from, to)} spell, if the options admit their number:
     * {@link #parse(CharSequence, int, int)} of the text they hold, read in place. A refusal's index counts octets
     * into {@code text}; every octet before it is an ASCII character, so it counts characters too.
     *
     * @throws BytesSyntaxException if the text is not of the encoding
     * @throws BytesConstraintException if it is and an option refuses the number of octets it holds
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public byte[] parse(byte[] text, int from, int to) {
        int count = Rfc4648.count(encoding, text, from, to);
        boolean counted = count >= 0 && judge(count) == null;
        if (counted && JdkBase64.decodes(encoding, from, to)) {
            return JdkBase64.decode(encoding, text, from, to, true);
        }
        byte[] octets = counted ? new byte[count] : NOWHERE;
        read(text, from, to, octets, 0, BytesRefusal.throwing());
        return octets;
    }

    /**
     * {@link #parse(CharSequence, int, int, byte[], int, BytesRefusal)} of the octets of {@code text} over
     * {@code [from, to)}, read as {@link #parse(byte[], int, int)} reads them. A refusal function is handed the octets
     * as a {@link CharSequence} whose every character is the octet of its value, made only for it.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}, or {@code destination} has room for
     *         fewer octets than the text holds from {@code offset}, before anything is written
     * @throws NullPointerException if an argument is null
     */
    public int parse(byte[] text, int from, int to, byte[] destination, int offset, BytesRefusal refusal) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(destination, "destination");
        Objects.requireNonNull(refusal, "refusal");
        return read(text, from, to, destination, offset, refusal);
    }

    /**
     * The octets the text held as octets over {@code [from, to)} spells, or empty where it is not of the encoding or
     * is refused.
     */
    public Optional<byte[]> tryParse(byte[] text, int from, int to) {
        int count = Rfc4648.count(encoding, text, from, to);
        if (count < 0 || judge(count) != null) {
            return Optional.empty();
        }
        if (JdkBase64.decodes(encoding, from, to)) {
            return Optional.ofNullable(JdkBase64.decode(encoding, text, from, to, false));
        }
        byte[] octets = new byte[count];
        return decode(text, from, to, count, octets, 0, NONE) < 0 ? Optional.empty() : Optional.of(octets);
    }

    /** Whether {@link #parse(byte[], int, int)} would return octets. */
    public boolean isValid(byte[] text, int from, int to) {
        int count = Rfc4648.count(encoding, text, from, to);
        return count >= 0 && judge(count) == null && Rfc4648.admits(encoding, text, from, to, null, 0);
    }

    /** The first option the number of {@code octets} breaks, or empty where every one admits it. */
    public Optional<Constraint> violation(byte[] octets) {
        Constraint broken = judge(Objects.requireNonNull(octets, "octets").length);
        return broken == null ? Optional.empty() : VIOLATIONS.get(broken.ordinal());
    }

    public BytesEncoding encoding() {
        return encoding;
    }

    public OptionalLong length() {
        return option(length);
    }

    public OptionalLong minLength() {
        return option(minLength);
    }

    public OptionalLong maxLength() {
        return option(maxLength);
    }

    private static OptionalLong option(long value) {
        return value < 0 ? OptionalLong.empty() : OptionalLong.of(value);
    }

    /**
     * The read behind every form that writes octets: the text's length, then the options, where a text of the wrong
     * count is scanned first so that text not of the encoding is refused as such, then the decode.
     */
    private int read(CharSequence text, int from, int to, byte[] destination, int offset, BytesRefusal refusal) {
        int count = Rfc4648.count(encoding, text, from, to);
        if (count < 0) {
            return refused(text, from, to, refusal, Rfc4648.scan(encoding, text, from, to, null, 0));
        }
        Constraint broken = judge(count);
        if (broken != null) {
            long scanned = Rfc4648.scan(encoding, text, from, to, null, 0);
            return scanned != Rfc4648.ADMITTED ? refused(text, from, to, refusal, scanned)
                    : refusal.constraint(text, from, to, broken, count, limit(broken));
        }
        return decode(text, from, to, count, destination, offset, refusal);
    }

    private int decode(CharSequence text, int from, int to, int count, byte[] destination, int offset,
            BytesRefusal refusal) {
        Objects.checkFromIndexSize(offset, count, destination.length);
        if (JdkBase64.decodes(encoding, text, from, to)) {
            IllegalArgumentException refused = JdkBase64.decode(encoding, text, from, to, destination, offset);
            return refused == null ? offset + count : refusal.decoder(text, from, to, encoding, refused);
        }
        long scanned = Rfc4648.scan(encoding, text, from, to, destination, offset);
        return scanned == Rfc4648.ADMITTED ? offset + count : refused(text, from, to, refusal, scanned);
    }

    /** {@link #read(CharSequence, int, int, byte[], int, BytesRefusal)} of octets, each the character of its value. */
    private int read(byte[] text, int from, int to, byte[] destination, int offset, BytesRefusal refusal) {
        int count = Rfc4648.count(encoding, text, from, to);
        if (count < 0) {
            return refused(text, from, to, refusal);
        }
        Constraint broken = judge(count);
        if (broken != null) {
            return !Rfc4648.admits(encoding, text, from, to, null, 0) ? refused(text, from, to, refusal)
                    : refusal.constraint(new Octets(text), from, to, broken, count, limit(broken));
        }
        return decode(text, from, to, count, destination, offset, refusal);
    }

    private int decode(byte[] text, int from, int to, int count, byte[] destination, int offset,
            BytesRefusal refusal) {
        Objects.checkFromIndexSize(offset, count, destination.length);
        if (JdkBase64.decodes(encoding, from, to)) {
            IllegalArgumentException refused = JdkBase64.decode(encoding, text, from, to, destination, offset);
            return refused == null ? offset + count
                    : refusal == NONE ? -1 : refusal.decoder(new Octets(text), from, to, encoding, refused);
        }
        return Rfc4648.admits(encoding, text, from, to, destination, offset) ? offset + count
                : refused(text, from, to, refusal);
    }

    /**
     * Octets {@link Rfc4648#admits} refused, scanned again as text for the reason and index, so that one scanner
     * judges why; {@code tryParse}'s refusal answers the same whatever the reason, so they are not scanned for it.
     */
    private int refused(byte[] text, int from, int to, BytesRefusal refusal) {
        if (refusal == NONE) {
            return -1;
        }
        Octets octets = new Octets(text);
        return report(octets, from, to, refusal, Rfc4648.scan(encoding, octets, from, to, null, 0));
    }

    /** A text's refusal, its length judged in code points, where a reason is asked for. */
    private int refused(CharSequence text, int from, int to, BytesRefusal refusal, long scanned) {
        return refusal == NONE ? -1
                : report(text, from, to, refusal, Rfc4648.inCodePoints(encoding, text, from, to, scanned));
    }

    private int report(CharSequence text, int from, int to, BytesRefusal refusal, long scanned) {
        if (scanned == Rfc4648.ADMITTED) {
            throw new IllegalStateException("a text the scanner admits was refused as " + encoding.label);
        }
        return refusal.syntax(text, from, to, encoding, Rfc4648.reason(scanned), Rfc4648.index(scanned));
    }

    private Constraint judge(int count) {
        if (minLength >= 0 && count < minLength) {
            return Constraint.MIN_LENGTH;
        }
        if (maxLength >= 0 && count > maxLength) {
            return Constraint.MAX_LENGTH;
        }
        return length >= 0 && count != length ? Constraint.LENGTH : null;
    }

    private long limit(Constraint constraint) {
        return switch (constraint) {
            case MIN_LENGTH -> minLength;
            case MAX_LENGTH -> maxLength;
            case LENGTH -> length;
        };
    }

    /** The options of a {@link BytesParser}, each unset until given; an option given twice is the second. */
    public static final class Builder {

        private final BytesEncoding encoding;
        private Long length;
        private Long minLength;
        private Long maxLength;

        Builder(BytesEncoding encoding) {
            this.encoding = encoding;
        }

        /** The exact number of octets admitted. */
        public Builder length(long length) {
            this.length = length;
            return this;
        }

        /** The fewest octets admitted. */
        public Builder minLength(long minLength) {
            this.minLength = minLength;
            return this;
        }

        /** The most octets admitted. */
        public Builder maxLength(long maxLength) {
            this.maxLength = maxLength;
            return this;
        }

        /**
         * The parser of these options.
         *
         * @throws IllegalArgumentException naming the options, where one is negative, {@code minLength} is above
         *         {@code maxLength}, or {@code length} is below {@code minLength} or above {@code maxLength}: options
         *         that admit no number of octets
         */
        public BytesParser build() {
            nonNegative("minLength", minLength);
            nonNegative("maxLength", maxLength);
            if (minLength != null && maxLength != null && minLength > maxLength) {
                throw new IllegalArgumentException("minLength " + minLength + " is above maxLength " + maxLength
                        + ", so the parser would admit nothing");
            }
            nonNegative("length", length);
            if (length != null && minLength != null && length < minLength) {
                throw new IllegalArgumentException("length " + length + " is below minLength " + minLength
                        + ", so the parser would admit nothing");
            }
            if (length != null && maxLength != null && length > maxLength) {
                throw new IllegalArgumentException("length " + length + " is above maxLength " + maxLength
                        + ", so the parser would admit nothing");
            }
            return new BytesParser(this);
        }

        private static void nonNegative(String option, Long value) {
            if (value != null && value < 0) {
                throw new IllegalArgumentException(option + " is " + value + ", and no number of octets is negative");
            }
        }
    }
}
