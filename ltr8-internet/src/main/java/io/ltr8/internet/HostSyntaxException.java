package io.ltr8.internet;

import java.util.Optional;

/**
 * Thrown when text is not a {@link HostName}, or for {@link Host}, not a host name or an IP address.
 * {@link #reason()} and {@link #index()} say what was wrong and where, and are the same in every port of this
 * library; {@link #detail()} and the message are for reading, and may change.
 *
 * <p><b>The order a name is judged in</b>, which decides the reason where text breaks two rules: the whole text
 * ({@code EMPTY}, {@code PERCENT_ENCODED}, {@code TRAILING_DOT}); then each label from the left, wholly before the
 * next; then the name ({@code LAST_LABEL_DIGIT}, {@code BIDI_RULE}, {@code NAME_TOO_LONG}). A label is
 * {@code EMPTY_LABEL}, or else judged by its form, then {@code LABEL_TOO_LONG}. An ASCII label beginning
 * {@code xn--} (any case) is an A-label: {@code NOT_AN_A_LABEL} where it does not decode to a label beyond ASCII,
 * its U-label's checks, then {@code NOT_AN_A_LABEL} where the U-label does not encode back to it. Another ASCII
 * label is an LDH label: {@code LABEL_CHARACTER}, {@code LABEL_HYPHEN}, {@code RESERVED_HYPHENS}. A label beyond
 * ASCII is a U-label, as is an A-label's decoded form: {@code NOT_NFC}, {@code RESERVED_HYPHENS},
 * {@code LABEL_HYPHEN}, {@code LEADING_COMBINING_MARK}, {@code CHARACTER_NOT_PERMITTED}. {@link Host} judges
 * {@code ZONE_IDENTIFIER}, {@code NOT_IPV6} and {@code NOT_IPV4} before any of these.
 *
 * <p>An index counts UTF-16 units into the sequence given, and from its start where a range of it was read; read
 * from octets, it counts octets. ASCII letters are folded before a label is judged, which moves no index.
 */
public final class HostSyntaxException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** What was wrong with the text, with the index each reports. */
    public enum Reason {

        /** The text is empty, and a host name has at least one label; the index is 0. */
        EMPTY,

        /** The text holds a {@code %}, which is URI syntax and no character of a name; the index is the first. */
        PERCENT_ENCODED,

        /** The text ends with a {@code .}, and a host name is written without the root's; the index is the dot. */
        TRAILING_DOT,

        /** A label is empty: the text begins with a dot or holds two together; the index is the dot ending it. */
        EMPTY_LABEL,

        /**
         * A label beginning {@code xn--} is not the A-label of a U-label: the rest does not decode by Punycode to a
         * label beyond ASCII, or the U-label it decodes to does not encode back to it. The index is the label's
         * first character.
         */
        NOT_AN_A_LABEL,

        /**
         * An LDH label holds a character other than an ASCII letter, digit or hyphen (RFC 1123 §2.1); the index is
         * that character.
         */
        LABEL_CHARACTER,

        /**
         * A label begins or ends with a hyphen; the index is the hyphen, the first where both, or the label's first
         * character where the label is written as an A-label.
         */
        LABEL_HYPHEN,

        /**
         * A label that is not an A-label has hyphens in its third and fourth places (RFC 5890 §2.3.1, RFC 5891
         * §4.2.3.1); the index is the first of them, or the label's first character where it is written as an
         * A-label.
         */
        RESERVED_HYPHENS,

        /** A U-label is not in Normalization Form C (RFC 5891 §5.4); the index is the label's first character. */
        NOT_NFC,

        /** A U-label begins with a combining mark (RFC 5891 §4.2.3.2); the index is the label's first character. */
        LEADING_COMBINING_MARK,

        /**
         * A U-label holds a code point IDNA2008 does not permit where it stands (RFC 5892): {@link #idnaViolation()}
         * says which rule, {@code DISALLOWED_CHARACTER}, {@code UNASSIGNED_CHARACTER} or
         * {@code CHARACTER_OUT_OF_CONTEXT}. The index is that code point, or the label's first character where it is
         * written as an A-label. Uppercase beyond ASCII is refused as this, being {@code DISALLOWED}.
         */
        CHARACTER_NOT_PERMITTED,

        /**
         * A label is more than 63 octets in its A-label form, or a U-label too long for Punycode to encode; the
         * index is the label's first character.
         */
        LABEL_TOO_LONG,

        /**
         * The last label begins with a digit, which keeps a dotted-quad from ever being a host name; the index is
         * the last label's first character.
         */
        LAST_LABEL_DIGIT,

        /**
         * The name holds right-to-left text and a label breaks RFC 5893's Bidi rule: {@link #idnaViolation()} says
         * which condition. The index is the first character of the first label that breaks it.
         */
        BIDI_RULE,

        /** The name is more than 253 octets in its A-label form; the index is -1. */
        NAME_TOO_LONG,

        /**
         * A host holding {@code :} or beginning {@code [} carries a zone identifier, which is local to one machine;
         * the index is its {@code %}.
         */
        ZONE_IDENTIFIER,

        /**
         * A host holding {@code :} or beginning {@code [} is not an IPv6 address, bare or in brackets that close at
         * the end. The index is where RFC 4291 §2.2's grammar refuses the address; where it is complete, the
         * character after the {@code ]} that does not end the text, or the text's length where no {@code ]} closes
         * it.
         */
        NOT_IPV6,

        /**
         * A host of digits and dots alone is not an IPv4 address; the index is where RFC 3986's {@code IPv4address}
         * refuses it.
         */
        NOT_IPV4
    }

    private final Reason reason;
    private final int index;
    private final String text;
    private final String detail;
    private final transient Idna.Violation idnaViolation;

    /**
     * What is wrong with {@code text} over {@code [from, to)}, which a parse refused with {@code reason} at
     * {@code index}, as {@link #detail()} words it: for a refusal function, which is handed the reason and the index
     * alone. A sequence a reader of octets handed it is read as those octets.
     *
     * @throws IllegalArgumentException if a host or host name parse does not refuse the text so
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} or {@code reason} is null
     */
    public static String detail(CharSequence text, int from, int to, Reason reason, int index) {
        Object source = Octets.source(text);
        return judgement(source, from, to, reason, index).detail(Octets.string(source, from, to));
    }

    /** The exception a parse throws for the refusal of {@code text} over {@code [from, to)}. */
    static HostSyntaxException of(CharSequence text, int from, int to, Reason reason, int index) {
        Object source = Octets.source(text);
        HostJudgement judgement = judgement(source, from, to, reason, index);
        String written = Octets.string(source, from, to);
        return new HostSyntaxException(reason, index, judgement.detail(written), judgement.idnaViolation(), written);
    }

    /** The refusal worded, by the judgement that makes it: {@link Host}'s for its own reasons, else the name's. */
    private static HostJudgement judgement(Object source, int from, int to, Reason reason, int index) {
        Octets.checkRange(source, from, to);
        HostJudgement judgement;
        if (reason == Reason.ZONE_IDENTIFIER || reason == Reason.NOT_IPV6 || reason == Reason.NOT_IPV4) {
            judgement = HostGrammar.read(source, from, to, null, HostJudgement.WORDS);
        } else {
            HostJudgement[] words = new HostJudgement[1];
            judgement = HostName.judgeAny(source, from, to, words) >= 0 ? words[0] : null;
        }
        if (judgement == null || judgement.reason() != reason || judgement.index() != index) {
            throw new IllegalArgumentException(AddressGrammar.quote(Octets.string(source, from, to)) + " is not "
                    + "refused as " + reason + " at index " + index);
        }
        return judgement;
    }

    HostSyntaxException(Reason reason, int index, String detail, Idna.Violation idnaViolation, String text) {
        super("'" + text + "' " + detail);
        this.reason = reason;
        this.index = index;
        this.text = text;
        this.detail = detail;
        this.idnaViolation = idnaViolation;
    }

    /** Why the text was refused. */
    public Reason reason() {
        return reason;
    }

    /** The index, from 0, the {@link Reason} names, or -1 where it names none. */
    public int index() {
        return index;
    }

    /** The text that failed to parse. */
    public String text() {
        return text;
    }

    /**
     * What is wrong, for a person, as a predicate on the text that names the label and, where there is one, what to
     * write instead: {@code "ends with a dot, and a host name carries no trailing dot -- write 'example.com'"}. Its
     * words may change; it is not the contract and not a format to parse.
     */
    public String detail() {
        return detail;
    }

    /**
     * The IDNA2008 rule broken, its index in the label judged -- the U-label, where the text wrote an A-label --
     * for {@link Reason#CHARACTER_NOT_PERMITTED} and {@link Reason#BIDI_RULE}; empty for every other reason.
     */
    public Optional<Idna.Violation> idnaViolation() {
        return Optional.ofNullable(idnaViolation);
    }
}
