package io.ltr8.unicode.units;

/**
 * Thrown when octets are not UTF-8, by {@link Utf8#decode} and {@link Utf8#check}. {@link #reason()},
 * {@link #index()} and {@link #length()} say what was wrong and where, and are the contract; the message is for
 * reading, and may change.
 *
 * <p>The index is of the first octet of the sequence refused, whichever of its octets broke the rule, into the
 * caller's array, or the buffer's absolute index for a {@code ByteBuffer}. The length is of the sequence's maximal
 * subpart (Unicode §3.9): the longest prefix of a well-formed sequence at the index, and at least one octet, so a
 * caller that resynchronises at {@code index() + length()} skips the octets §3.9 replaces with one U+FFFD.
 */
public final class Utf8SyntaxException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /**
     * Why a sequence is not RFC 3629's UTF-8: which of the three checks of the Unicode Standard's table of well-formed
     * byte sequences (§3.9, Table 3-7) it fails first, reading its octets in order. These are Python's three, and Rust's
     * {@code Utf8Error} tells the same three apart. An overlong form, a surrogate and a value past U+10FFFF are no
     * reason of their own: each is refused at the octet the table first refuses, and the message names it.
     */
    public enum Reason {

        /** The first octet begins no sequence: 0x80 to 0xBF, which only continue one, 0xC0, 0xC1, or 0xF5 to 0xFF. */
        INVALID_START,

        /**
         * An octet after the first is outside the range the table gives it there: not 0x80 to 0xBF, or after 0xE0,
         * 0xED, 0xF0 or 0xF4 outside that lead's narrower range for the second octet.
         */
        INVALID_CONTINUATION,

        /** The input ends inside a sequence whose octets so far are admitted. */
        TRUNCATED
    }

    private final Reason reason;
    private final int index;
    private final int length;

    /** {@code lead} is the octet at the index, and {@code next} the one after the subpart, or -1 where there is none. */
    Utf8SyntaxException(Reason reason, int index, int length, int lead, int next) {
        super("not UTF-8: " + words(reason, index, length, lead, next));
        this.reason = reason;
        this.index = index;
        this.length = length;
    }

    private static String words(Reason reason, int index, int length, int lead, int next) {
        String octet = "0x%02X at index %d".formatted(lead, index);
        return switch (reason) {
            case INVALID_START -> octet + (lead < 0xC0 ? " continues a sequence, and none begins before it"
                    : lead < 0xC2 ? " can begin only an overlong form, longer than its value needs"
                    : lead < 0xF8 ? " can begin only a value past U+10FFFF, the last code point"
                    : " is never in UTF-8");
            // The second octet within 0x80 to 0xBF and still refused: the lead's narrower range is the reason.
            case INVALID_CONTINUATION -> length == 1 && next >= 0x80 && next <= 0xBF
                    ? octet + switch (lead) {
                        case 0xE0, 0xF0 -> " begins an overlong form, longer than its value needs";
                        case 0xED -> " begins a surrogate code point, which UTF-8 does not encode";
                        default -> " begins a value past U+10FFFF, the last code point";
                    }
                    : octet + " begins a sequence that 0x%02X at index %d does not continue"
                            .formatted(next, index + length);
            case TRUNCATED -> octet + " begins a sequence the input ends inside";
        };
    }

    /** Why the octets were refused. */
    public Reason reason() {
        return reason;
    }

    /** The index of the first octet of the sequence refused. */
    public int index() {
        return index;
    }

    /**
     * The octets of the maximal subpart refused, from {@link #index()}: for {@link Reason#TRUNCATED}, every octet to
     * the end of the range judged.
     */
    public int length() {
        return length;
    }
}
