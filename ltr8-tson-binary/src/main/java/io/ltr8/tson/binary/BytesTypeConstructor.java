package io.ltr8.tson.binary;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesEncoding;
import io.ltr8.bytes.BytesFormat;
import io.ltr8.bytes.BytesSyntaxException.Reason;
import io.ltr8.tson.binary.schema.BytesType;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.LengthRefusal;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.unicode.units.CodePoints;
import io.ltr8.unicode.units.Quote;
import java.nio.ByteBuffer;

/**
 * binary.tn's {@code bytes_type} as the atom held in a definition's place: its natural type {@code byte[]}, and the
 * text as written. The alphabet is the format's encoding and the length facets its options, which count octets; where
 * no facet bounds the octets the format's own maximum does, for a read and a write alike, so every value read can be
 * written back.
 */
public final class BytesTypeConstructor extends AtomTypeConstructor<BytesType, BytesTypeConstructor.BytesAtom> {

    private static final AtomMethods<BytesAtom> METHODS = AtomMethods.stated(BytesAtom.class)
            .atom(BytesAtom.class, byte[].class);

    private BytesTypeConstructor(AtomMethods<BytesAtom> methods) {
        super(BytesType.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<BytesType, BytesAtom> builder() {
        return builder(METHODS, BytesTypeConstructor::new)
                .reads(String.class, (atom, text, begin, end) -> atom.format().readString(text, begin, end))
                .writes(String.class, (atom, sink, text) -> atom.format().write(sink, text));
    }

    /**
     * @throws IllegalStateException if the length facets admit no octets, or {@code allow_missing_padding} is set
     *         beside an alphabet that does not take it, which coherence refuses
     */
    @Override
    public BytesAtom construct(BytesType definition) {
        BytesEncoding encoding = switch (definition.encoding()) {
            case BASE64 -> BytesEncoding.BASE64;
            case BASE64URL -> BytesEncoding.BASE64URL;
            case BASE32 -> BytesEncoding.BASE32;
            case BASE16 -> BytesEncoding.BASE16;
        };
        Refusal refusal = new Refusal(definition.maxLength().isPresent() || definition.length().isPresent());
        BytesFormat.Builder builder = BytesFormat.builder().encoding(encoding)
                .allowMissingPadding(definition.allowMissingPadding()).readRefusal(refusal).writeRefusal(refusal);
        definition.length().ifPresent(builder::length);
        definition.minLength().ifPresent(builder::minLength);
        definition.maxLength().ifPresent(builder::maxLength);
        BytesFormat format;
        try {
            format = builder.build();
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("a bytes facet reached a reader without its coherence check", e);
        }
        return new BytesAtom(definition, format, methods());
    }

    /** An octet sequence's atom: its family's reads and writes, and those registered for its constructor beside them. */
    public static final class BytesAtom extends RuntimeAtom<BytesType, byte[]> {

        private final BytesFormat format;

        private BytesAtom(BytesType definition, BytesFormat format, AtomMethods<BytesAtom> methods) {
            this.format = format;
            super(definition, methods);
        }

        /** The format this atom reads and writes through, its refusals installed, for a registered read or write. */
        public BytesFormat format() {
            return format;
        }

        @Override
        public byte[] read(CharSequence text, int begin, int end) {
            return format.readBytes(text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, byte[] value) {
            format.write(sink, value);
        }

        /** The write's refusal words the verdict, so a value is refused as a write of it would be. */
        @Override
        public void validate(byte[] value) {
            if (!format.isWritable(value)) {
                format.write(new StringBuilder(), value);
                throw new IllegalStateException("a write admitted " + value.length + " octets, which isWritable "
                        + "refused");
            }
        }

        /** A {@code ByteBuffer} over the array equals another by the octets it holds. */
        @Override
        protected Object key(byte[] value) {
            return ByteBuffer.wrap(value);
        }
    }

    /**
     * The format's refusals as this family's diagnostics, the one exception a refused text builds. A refused write is
     * handed no text, so it is worded by the octets' count. A maximum no facet set is the library's own, a §9.1 refusal
     * and not a verdict; the format's {@code maxLength()} answers the default as it answers a facet's, so which it is
     * is held here.
     */
    private record Refusal(boolean facetMaximum) implements BytesFormat.ReadRefusal, BytesFormat.WriteRefusal {

        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, BytesFormat format, Reason reason,
                int index) {
            return words(text.subSequence(from, to).toString(), format.encoding(), reason, index - from);
        }

        /** Decoded octets, never characters of the spelling: four characters are three octets in base64, two in hex. */
        @Override
        public RuntimeException length(CharSequence text, int from, int to, BytesFormat format, Constraint constraint,
                long count, long bound) {
            return length(Quote.of(text, from, to) + " decodes to ", constraint, count, bound);
        }

        @Override
        public RuntimeException syntax(CharSequence text, BytesFormat format, Reason reason, int index) {
            return syntax(text, 0, text.length(), format, reason, index);
        }

        @Override
        public RuntimeException length(BytesFormat format, Constraint constraint, long count, long bound) {
            return length("the value written is ", constraint, count, bound);
        }

        private RuntimeException length(String subject, Constraint constraint, long count, long bound) {
            if (constraint == Constraint.MAX_LENGTH && !facetMaximum) {
                return LengthRefusal.octets("bytes", bound);
            }
            String counted = subject + count + " bytes, ";
            return switch (constraint) {
                case MIN_LENGTH -> outside(counted + "less than the minimum ", "at least ", bound);
                case MAX_LENGTH -> outside(counted + "more than the maximum ", "at most ", bound);
                case LENGTH -> outside(counted + "not the required ", "exactly ", bound);
            };
        }
    }

    /**
     * Base64's and hex's refusals end in the words {@code java.util.Base64} and {@code java.util.HexFormat} give for
     * the same fault, built from the reason and index where the format judged the text.
     */
    private static AtomParseException words(String text, BytesEncoding encoding, Reason reason, int index) {
        return switch (encoding) {
            case BASE64 -> base64(text, reason, index, "base64");
            case BASE64URL -> base64(text, reason, index, "base64url");
            case BASE32 -> new AtomParseException(Quote.of(text) + " is not a valid base32 encoding -- " + switch (
                    reason) {
                case LENGTH -> "length must be a multiple of 8 once padded (RFC 4648 §6, §5.3)";
                case PADDING -> (text.length() - index) + " padding characters is not a legal count (RFC 4648 §6)";
                case CHARACTER -> Quote.of(text, index, index + 1) + " is not in the base32 alphabet (RFC 4648 §6)";
                case TRAILING -> throw new IllegalStateException("base32 refused for " + reason);
            }, "a base32 encoding");
            case BASE16 -> new AtomParseException(Quote.of(text) + " is not valid hex (RFC 4648 §8, §5.3): " + switch (
                    reason) {
                case LENGTH -> "string length not even: " + CodePoints.length(text);
                case CHARACTER -> "not a hexadecimal digit: " + Quote.of(text, index, index + 1) + " = "
                        + (int) text.charAt(index);
                case PADDING, TRAILING -> throw new IllegalStateException("base16 refused for " + reason);
            }, "a hex encoding");
        };
    }

    /**
     * {@code java.util.Base64}'s words: it reads text as ISO-8859-1 octets, so its words name a character by its
     * octet, signed, and every character beyond U+00FF as {@code ?}; and it tells a quantum padded after its first
     * character, whose six bits hold no octet, from every other misplaced padding.
     */
    private static AtomParseException base64(String text, Reason reason, int index, String scheme) {
        String expected = "a " + scheme + " encoding";
        if (reason == Reason.LENGTH) {
            return new AtomParseException(Quote.of(text) + " is not a valid " + scheme
                    + " encoding -- length must be a multiple of 4 once padded (RFC 4648, §5.3)", expected);
        }
        String words = switch (reason) {
            case CHARACTER -> "Illegal base64 character "
                    + Integer.toString(text.charAt(index) > 0xFF ? '?' : (byte) text.charAt(index), 16);
            case PADDING -> index % 4 == 1 ? "Last unit does not have enough valid bits"
                    : "Input byte array has wrong 4-byte ending unit";
            case TRAILING -> "Input byte array has incorrect ending byte at " + index;
            case LENGTH -> throw new IllegalStateException(reason + " reached the characters' words");
        };
        return new AtomParseException(Quote.of(text) + " is not valid " + scheme + " (RFC 4648, §5.3): " + words,
                expected);
    }

    private static AtomValidationException outside(String message, String expected, long octets) {
        return new AtomValidationException(message + octets, expected + octets + " bytes");
    }
}
