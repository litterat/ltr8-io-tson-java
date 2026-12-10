package io.ltr8.internet;

/**
 * Thrown when text is not an IPv4 address (RFC 3986's {@code IPv4address}) or not an IPv6 address (RFC 4291 §2.2),
 * whichever was asked for. {@link #reason()} and {@link #index()} say what was wrong and where, and are the same in
 * every port of this library; the message is for reading, and may change.
 */
public final class InternetAddressSyntaxException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** What was wrong with the text. */
    public enum Reason {

        /**
         * A character the grammar does not allow where it stands: one outside the family's digits and separators, a
         * separator where a digit is required, or any character after a complete address.
         */
        UNEXPECTED_CHARACTER,

        /** The text ends before the address is complete; the index is its end. */
        UNEXPECTED_END,

        /** A {@code dec-octet} of two or more digits begins with {@code 0}; the index is the digit after it. */
        LEADING_ZERO,

        /** A {@code dec-octet} above 255; the index is the digit that takes it past 255. */
        OCTET_ABOVE_255,

        /** A {@code .} after the fourth {@code dec-octet}: an {@code IPv4address} is exactly four. */
        OCTET_COUNT,

        /** An IPv6 group of more than four hexadecimal digits; the index is the fifth. */
        GROUP_TOO_LONG,

        /**
         * The IPv6 groups cannot number eight: one more would pass eight, a dotted quad counting as two and {@code ::}
         * as at least one, or a dotted quad ends the address with fewer than six groups before it and no {@code ::}.
         */
        GROUP_COUNT,

        /** A second {@code ::} in an IPv6 address, which may hold one; the index is its second colon. */
        SECOND_COMPRESSION
    }

    private final Reason reason;
    private final int index;

    InternetAddressSyntaxException(AddressFamily family, long refusal, CharSequence text, int from, int to) {
        this(family, Reason.values()[AddressGrammar.reason(refusal)], AddressGrammar.index(refusal), text, from, to);
    }

    InternetAddressSyntaxException(AddressFamily family, Reason reason, int index, CharSequence text, int from,
            int to) {
        super("not an " + family.label + " address: " + reason.name().toLowerCase(java.util.Locale.ROOT)
                .replace('_', ' ') + " at index " + index + " in " + AddressGrammar.quote(text, from, to));
        this.reason = reason;
        this.index = index;
    }

    /** Why the text was refused. */
    public Reason reason() {
        return reason;
    }

    /**
     * The index, from 0, of the first character that cannot continue an address, reading left to right, or the
     * text's end where it ends early. In an IPv6 address's dotted quad, a refusal of its first {@code dec-octet} is
     * at the {@code .} after it, which is where the group is first seen to be one.
     *
     * <p>The text is the range read, and the index counts from the start of the sequence given, so a ranged parse's
     * index is into the caller's own buffer and the text's end is the range's. Every character of the text before
     * the index is ASCII, so its offset into the text is the same counted in UTF-16 units, code points or UTF-8
     * octets.
     */
    public int index() {
        return index;
    }
}
