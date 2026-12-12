package io.ltr8.internet;

/**
 * Thrown when text is not a {@link HostPort}. {@link #reason()} and {@link #index()} say what was wrong and where, and
 * are the same in every port of this library; {@link #detail()} and the message are for reading, and may change.
 *
 * <p><b>The order a host and port is judged in</b>, which decides the reason where text breaks two rules: the
 * delimiters first -- a bracketed host's {@code ]} and what follows it, or a second {@code :} where the host is not
 * bracketed -- then the host, as {@link Host} judges it, then the port's characters, then its value.
 *
 * <p>An index counts UTF-16 units into the sequence given, and from its start where a range of it was read; read
 * from octets, it counts octets.
 */
public final class HostPortSyntaxException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** What was wrong with the text, with the index each reports. */
    public enum Reason {

        /** The text begins {@code [} and holds no {@code ]} to close it; the index is the {@code [}. */
        UNCLOSED_IP_LITERAL,

        /** A character other than {@code :} follows a bracketed host's {@code ]}; the index is that character. */
        AFTER_IP_LITERAL,

        /**
         * The text does not begin {@code [} and holds a second {@code :}. A host holds a {@code :} only as an IPv6
         * address, which RFC 3986 §3.2.2 writes in brackets so that the port can be found after it; the index is the
         * second {@code :}.
         */
        UNBRACKETED_IPV6,

        /**
         * The host, the text before the port's {@code :} or the whole text where there is none, is not a host as
         * {@link Host} judges one, an empty host included, for other than its length. The index is the one
         * {@link HostSyntaxException#index()} gives, and the {@linkplain #getCause() cause} is that exception.
         */
        HOST,

        /**
         * The host is a name of more than 253 octets as A-labels, which {@link Host} refuses as
         * {@link HostSyntaxException.Reason#NAME_TOO_LONG}; the {@linkplain #getCause() cause} is that exception,
         * and the index is -1, as a length names no position.
         */
        HOST_TOO_LONG,

        /** The port holds a character other than an ASCII digit; the index is the first. */
        PORT,

        /** The port is digits above 65535 (RFC 6335 §6); the index is its first digit. */
        PORT_RANGE
    }

    private final Reason reason;
    private final int index;
    private final String text;
    private final String detail;

    /**
     * What is wrong with {@code text} over {@code [from, to)}, which a parse refused with {@code reason} at
     * {@code index}, as {@link #detail()} words it: for a refusal function, which is handed the reason and the index
     * alone. A sequence a reader of octets handed it is read as those octets.
     *
     * @throws IllegalArgumentException if a parse does not refuse the text so
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} or {@code reason} is null
     */
    public static String detail(CharSequence text, int from, int to, Reason reason, int index) {
        Object source = Octets.source(text);
        check(source, from, to, reason, index);
        return words(source, from, to, reason, index, hostCause(source, from, to, reason, index));
    }

    /** The exception a parse throws for the refusal of {@code text} over {@code [from, to)}. */
    static HostPortSyntaxException of(CharSequence text, int from, int to, Reason reason, int index) {
        Object source = Octets.source(text);
        HostSyntaxException cause = hostCause(source, from, to, reason, index);
        return new HostPortSyntaxException(reason, index, words(source, from, to, reason, index, cause),
                Octets.string(source, from, to), cause);
    }

    private static void check(Object source, int from, int to, Reason reason, int index) {
        Octets.checkRange(source, from, to);
        Object[] refused = new Object[2];
        HostPortParser.ANY.read(source, from, to, HostPortParser.ADMITTED,
                (HostPortRefusal<Boolean>) (text, f, t, r, i) -> {
                    refused[0] = r;
                    refused[1] = i;
                    return Boolean.FALSE;
                });
        if (refused[0] != reason || !Integer.valueOf(index).equals(refused[1])) {
            throw new IllegalArgumentException(Quoting.quote(Octets.string(source, from, to)) + " is not refused as "
                    + reason + " at index " + index);
        }
    }

    /** The host's own refusal, for a reason of the host: the host runs from the start to the delimiters' end. */
    private static HostSyntaxException hostCause(Object source, int from, int to, Reason reason, int index) {
        if (reason != Reason.HOST && reason != Reason.HOST_TOO_LONG) {
            return null;
        }
        int hostTo = HostPortParser.hostEnd(HostPortParser.delimiters(source, from, to));
        long judged = HostGrammar.judge(source, from, hostTo);
        return HostSyntaxException.of(Octets.of(source), from, hostTo, HostName.REASONS[HostName.reason(judged)],
                index);
    }

    private static String words(Object source, int from, int to, Reason reason, int index,
            HostSyntaxException cause) {
        return switch (reason) {
            case UNCLOSED_IP_LITERAL -> "has '[' at index " + index + " and no ']' to close it";
            case AFTER_IP_LITERAL -> "has " + character(source, index, to) + " at index " + index + " after the "
                    + "IPv6 address's ']', where only ':' and a port may follow";
            case UNBRACKETED_IPV6 -> "has a second ':' at index " + index + ", and a host holds ':' only as an IPv6 "
                    + "address, written in brackets, as in \"[2001:db8::1]:443\"";
            case HOST, HOST_TOO_LONG -> cause.text().isEmpty() ? "has no host" + (to > from ? " before its ':'" : "")
                    : "has the host " + Quoting.quote(cause.text()) + ", which " + cause.detail();
            case PORT -> "has " + character(source, index, to) + " at index " + index + " in the port, which is "
                    + "digits only";
            case PORT_RANGE -> "has the port " + Quoting.quote(Octets.string(source, index, to)) + " at index "
                    + index + ", above 65535 (RFC 6335 §6)";
        };
    }

    /** The character at {@code index} quoted, octets read as UTF-8 and ill-formed ones as U+FFFD. */
    private static String character(Object source, int index, int to) {
        int codePoint;
        if (source instanceof byte[] octets) {
            codePoint = Octets.codePoint(octets, index, to);
        } else {
            CharSequence text = (CharSequence) source;
            char c = text.charAt(index);
            codePoint = Character.isHighSurrogate(c) && index + 1 < to && Character.isLowSurrogate(text.charAt(
                    index + 1)) ? Character.toCodePoint(c, text.charAt(index + 1)) : c;
        }
        return Quoting.quote(Character.toString(codePoint < 0 ? 0xFFFD : codePoint));
    }

    private HostPortSyntaxException(Reason reason, int index, String detail, String text, HostSyntaxException cause) {
        super(Quoting.quote(text) + " " + detail, cause);
        this.reason = reason;
        this.index = index;
        this.text = text;
        this.detail = detail;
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
     * What is wrong, for a person, as a predicate on the text: {@code has ":8a" ...}. Where the host is refused it
     * names the host and carries {@link HostSyntaxException#detail()}. Its words may change; it is not the contract
     * and not a format to parse.
     */
    public String detail() {
        return detail;
    }
}
