package io.ltr8.tson.atom.parser;

import io.ltr8.bytes.BytesConstraintException;
import io.ltr8.bytes.BytesEncoding;
import io.ltr8.bytes.BytesSyntaxException;
import io.ltr8.tson.atom.AtomParseException;
import io.ltr8.tson.atom.AtomType;
import io.ltr8.tson.atom.AtomValidationException;
import io.ltr8.tson.schema.binary.BytesType;
import java.util.Optional;

/**
 * Parses and validates against the kernel's {@code binary.bytes_type} constructor ([TSON-SCHEMA] §5.5, RFC 4648).
 *
 * <p>The text, its alphabet and the length facets are judged by an {@link io.ltr8.bytes.BytesParser} built once from
 * {@link #constraints()}, the alphabet read off the type's own {@code encoding} selector; this class words its
 * refusals.
 */
public final class BytesParser implements AtomTypeParser<byte[]> {

    /**
     * Part 1's built-in annotation name -- {@code !bytes}, and only that.
     *
     * <p>The alphabets are not built-in type annotations. A schemaless document has no schema, so it has no
     * type to carry the selector and no way for one spelling to be more right than another: [TSON-DATA]
     * §5.3 fixes base64 and offers no override. Under a schema the type decides ({@code bytes_type}'s
     * {@code encoding} facet), which is where the choice belongs -- and it means {@code !bytes} names one
     * type in both conformance classes rather than one type in Part 2 and four in Part 1.
     */
    public static final String TYPENAME = "bytes";

    /**
     * Part 1's one binary tag, {@code !bytes}, and the alphabet it reads in: base64 ([TSON-DATA] §5.3,
     * padded). A schemaless document has no type to carry a selector, so there is nothing for a reader to
     * consult and no way one spelling could be more right than another.
     */
    public static final BytesParser BASE64 = new BytesParser(BytesType.UNCONSTRAINED);

    private final BytesType constraints;
    private final io.ltr8.bytes.BytesParser parser;

    /** @throws IllegalStateException if the length facets admit no octets, which coherence refuses */
    public BytesParser(BytesType constraints) {
        this.constraints = constraints;
        io.ltr8.bytes.BytesParser.Builder builder = switch (constraints.encoding()) {
            case BASE64 -> BytesEncoding.BASE64.parser();
            case BASE64URL -> BytesEncoding.BASE64URL.parser();
            case BASE32 -> BytesEncoding.BASE32.parser();
            case HEX -> BytesEncoding.BASE16.parser();
        };
        constraints.length().ifPresent(builder::length);
        constraints.minLength().ifPresent(builder::minLength);
        constraints.maxLength().ifPresent(builder::maxLength);
        try {
            this.parser = builder.build();
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("a length facet reached a reader without its coherence check", e);
        }
    }

    public BytesType constraints() {
        return constraints;
    }

    /** The alphabet this parser reads and writes -- the type's own selector. */
    public BytesType.Encoding encoding() {
        return constraints.encoding();
    }

    @Override
    public byte[] read(String text) {
        try {
            return parser.parse(text);
        } catch (BytesSyntaxException e) {
            throw syntax(text, e);
        } catch (BytesConstraintException e) {
            throw length(text, e);
        }
    }

    /**
     * Encodes with padding, always -- the inverse of {@link #read}'s own padding requirement, which
     * {@code java.util.Base64}'s decoder does not hold.
     */
    @Override
    public String write(byte[] value) {
        return parser.encoding().text(value);
    }

    /**
     * Base64's and hex's refusals end in the words {@code java.util.Base64} and {@code java.util.HexFormat} give for
     * the same fault, built from the reason and index where the library's scanner judged the text.
     */
    private AtomParseException syntax(String text, BytesSyntaxException refused) {
        return switch (encoding()) {
            case BASE64 -> base64(text, refused, "base64");
            case BASE64URL -> base64(text, refused, "base64url");
            case BASE32 -> new AtomParseException("'" + text + "' is not a valid base32 encoding -- " + switch (
                    refused.reason()) {
                case LENGTH -> "length must be a multiple of 8 once padded (RFC 4648 §6, §5.3)";
                case PADDING -> (text.length() - refused.index())
                        + " padding characters is not a legal count (RFC 4648 §6)";
                case CHARACTER -> "'" + text.charAt(refused.index()) + "' is not in the base32 alphabet (RFC 4648 §6)";
                case TRAILING, DECODER -> throw new IllegalStateException("base32 refused for " + refused.reason());
            }, "a base32 encoding");
            case HEX -> new AtomParseException("'" + text + "' is not valid hex (RFC 4648 §8, §5.3): " + switch (
                    refused.reason()) {
                case LENGTH -> "string length not even: " + text.length();
                case CHARACTER -> "not a hexadecimal digit: \"" + text.charAt(refused.index()) + "\" = "
                        + (int) text.charAt(refused.index());
                case PADDING, TRAILING, DECODER -> throw new IllegalStateException("base16 refused for "
                        + refused.reason());
            }, "a hex encoding");
        };
    }

    /**
     * Where {@code java.util.Base64} judged the text, its words are the cause's. Elsewhere they are rebuilt:
     * {@code java.util.Base64} reads text as ISO-8859-1 octets, so its words name a character by its octet, signed,
     * and every character beyond U+00FF as {@code ?}; and it tells a quantum padded after its first character, whose
     * six bits hold no octet, from every other misplaced padding.
     */
    private static AtomParseException base64(String text, BytesSyntaxException refused, String scheme) {
        String expected = "a " + scheme + " encoding";
        if (refused.reason() == BytesSyntaxException.Reason.LENGTH) {
            return new AtomParseException("'" + text + "' is not a valid " + scheme
                    + " encoding -- length must be a multiple of 4 once padded (RFC 4648, §5.3)", expected);
        }
        int index = refused.index();
        String words = switch (refused.reason()) {
            case CHARACTER -> "Illegal base64 character "
                    + Integer.toString(text.charAt(index) > 0xFF ? '?' : (byte) text.charAt(index), 16);
            case PADDING -> index % 4 == 1 ? "Last unit does not have enough valid bits"
                    : "Input byte array has wrong 4-byte ending unit";
            case TRAILING -> "Input byte array has incorrect ending byte at " + index;
            case DECODER -> refused.getCause().getMessage();
            case LENGTH -> throw new IllegalStateException("a length refusal reached the characters' words");
        };
        return new AtomParseException("'" + text + "' is not valid " + scheme + " (RFC 4648, §5.3): " + words,
                expected);
    }

    /** Decoded octets, never characters of the spelling: four characters are three octets in base64 and two in hex. */
    private AtomValidationException length(String text, BytesConstraintException refused) {
        String decodes = "'" + text + "' decodes to " + refused.count() + " bytes, ";
        return switch (refused.constraint()) {
            case MIN_LENGTH -> outside(decodes + "less than the minimum ", "at least ", constraints.minLength());
            case MAX_LENGTH -> outside(decodes + "more than the maximum ", "at most ", constraints.maxLength());
            case LENGTH -> outside(decodes + "not the required ", "exactly ", constraints.length());
        };
    }

    private static AtomValidationException outside(String message, String expected, Optional<Long> limit) {
        long octets = limit.orElseThrow();
        return new AtomValidationException(message + octets, expected + octets + " bytes");
    }

    /**
     * Its own value, or the base64 (or base16) text §5.3 wrote -- this family's wire form is text, so a
     * component keeping the spelling it validated loses nothing. The value is read first either way: a text
     * target chooses the representation, never the rules.
     */
    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        return AtomTypeParser.isTextTarget(target) ? asWrittenText() : natural(byte[].class, target);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof BytesParser that && constraints.equals(that.constraints);
    }

    @Override
    public int hashCode() {
        return constraints.hashCode();
    }

    @Override
    public String toString() {
        return "BytesParser[constraints=" + constraints + "]";
    }
}
