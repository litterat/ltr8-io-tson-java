package io.ltr8.bytes;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * Reads octets as its {@link BytesEncoding} does and judges how many there are against the options: from
 * {@link BytesEncoding#parser()}. Immutable, and safe to share between threads.
 *
 * <p>The options count octets, never characters: four characters are three octets in base64 and two in base16. The
 * count is judged in the order {@link Constraint} declares, the bounds before the exact length, and is known from the
 * text's length and padding, so a text holding the wrong number is refused before an octet is decoded. Text not of
 * the encoding is refused as such first, whatever its count.
 *
 * <p>Text is read as {@link BytesEncoding} reads it: copied only to build a refusal, and taken whole or as a range
 * {@code [from, to)}. It must not change during a call, and nothing retains it after the call returns.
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
        Constraint broken = count < 0 ? null : judge(count);
        if (broken != null) {
            Rfc4648.read(encoding, text, from, to, null, true);
            throw new BytesConstraintException(broken, count, limit(broken));
        }
        return Rfc4648.decode(encoding, text, from, to, count, true);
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
        return Optional.ofNullable(Rfc4648.decode(encoding, text, from, to, count, false));
    }

    /** Whether {@link #parse(CharSequence)} would return octets. */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** Whether {@link #parse(CharSequence, int, int)} would return octets. */
    public boolean isValid(CharSequence text, int from, int to) {
        int count = Rfc4648.count(encoding, text, from, to);
        return count >= 0 && judge(count) == null && Rfc4648.read(encoding, text, from, to, null, false);
    }

    /** The first option the number of {@code octets} breaks, or empty where every one admits it. */
    public Optional<Constraint> violation(byte[] octets) {
        return Optional.ofNullable(judge(Objects.requireNonNull(octets, "octets").length));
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
