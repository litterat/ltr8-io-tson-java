package io.ltr8.internet;

import io.ltr8.internet.HostSyntaxException.Reason;
import io.ltr8.unicode.identifier.Unicode;

import java.util.Locale;
import java.util.Optional;

/**
 * A domain name as a host names it: labels of letters, digits and hyphens (RFC 1123 §2.1), or internationalized
 * labels judged by IDNA2008 (RFC 5890-5893), written as U-labels or as their A-labels in any mix. The value is the
 * name, so every spelling of one name is one value: {@code Example.COM} and {@code example.com}, and
 * {@code xn--bcher-kva.example} and {@code bücher.example}.
 *
 * <p><b>Two forms of one value.</b> {@link #unicode()} is the name with each label as its U-label where it has one,
 * for display and an IRI; {@link #ascii()} is the name with each such label as its A-label, for DNS, a URI and
 * HTTP. Each is recovered from the other by Punycode alone, so neither is lost. {@link #toString()} is the U-label
 * form, the canonical text.
 *
 * <p><b>Validity is IDNA2008's, and nothing is mapped.</b> A U-label must already be in its one valid form -- NFC,
 * every code point {@code PVALID} or meeting its contextual rule ({@link Idna#characterViolation}), the name meeting RFC
 * 5893's Bidi rule -- and text that is not is refused with what to write instead, never rewritten into it. UTS
 * #46's mapping is what would rewrite it, and its tables move with each Unicode release. The one fold is ASCII's:
 * {@code A}-{@code Z} read as {@code a}-{@code z}, in an LDH label, an A-label or a U-label alike, which is how DNS
 * has always compared.
 *
 * <p><b>The boundaries an operator meets</b>, each refused with its fix: uppercase beyond ASCII ({@code BÜCHER} --
 * IDNA2008 has no uppercase U-label), a trailing dot ({@code example.com.}), percent-encoding (URI syntax, not a
 * name), and a last label beginning with a digit, which keeps a dotted-quad from ever being a host name. Labels
 * are at most 63 octets and the name at most 253, counted in the A-label form.
 *
 * <p>Text is any {@link CharSequence}, taken whole or as a range {@code [from, to)}, read in place by {@code charAt}
 * and copied only where a label is internationalized or a refusal is worded. A name whose labels are letters,
 * digits and hyphens is judged without copying, and its value holds the text's {@code String} where that is the
 * whole text and already lowercase, which is safe to share since a {@code String} cannot change; any other name's
 * value holds names the parse builds. It must not change during a call, and nothing else retains it after the call
 * returns. A {@link HostNameParser} reads octets too.
 */
public final class HostName implements Host {

    /** What {@link #judge} answers for a name it admits with no internationalized label. */
    static final long LDH = -1L;

    /** What {@link #judge} answers for a name it admits with an internationalized label. */
    static final long IDN = -2L;

    /** Read once: {@code values()} copies the array on every call. */
    static final Reason[] REASONS = Reason.values();

    /** The value function of {@link #parse}: a reader given it builds the name itself, and judges it once. */
    static final HostNameValue<HostName> NEW = HostName::of;

    private final String unicode;
    private final String ascii;
    private final boolean idn;

    private HostName(String unicode, String ascii, boolean idn) {
        this.unicode = unicode;
        this.ascii = ascii;
        this.idn = idn;
    }

    /**
     * The host name {@code text} spells, in any spelling of it.
     *
     * @throws HostSyntaxException if it is not a host name
     * @throws NullPointerException if {@code text} is null
     */
    public static HostName parse(CharSequence text) {
        return HostNameParser.ANY.parse(text);
    }

    /**
     * The host name {@code text} spells over {@code [from, to)}.
     *
     * @throws HostSyntaxException if it is not a host name
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static HostName parse(CharSequence text, int from, int to) {
        return HostNameParser.ANY.parse(text, from, to);
    }

    public static Optional<HostName> tryParse(CharSequence text) {
        return HostNameParser.ANY.tryParse(text);
    }

    public static Optional<HostName> tryParse(CharSequence text, int from, int to) {
        return HostNameParser.ANY.tryParse(text, from, to);
    }

    /** Whether {@code text} is a host name; allocates nothing for a name of letters, digits and hyphens. */
    public static boolean isValid(CharSequence text) {
        return HostNameParser.ANY.isValid(text);
    }

    public static boolean isValid(CharSequence text, int from, int to) {
        return HostNameParser.ANY.isValid(text, from, to);
    }

    /** A builder of a parser of host names that may refuse an internationalized one. */
    public static HostNameParser.Builder parser() {
        return new HostNameParser.Builder();
    }

    /**
     * The value function {@link #parse} makes its value with, for a reader of {@code HostName} values: a reader given
     * it builds the name it has judged. Called directly, it judges the text over {@code [from, to)} as {@code parse}
     * does, a sequence a reader of octets hands it read as UTF-8, and throws an {@link IllegalArgumentException} where
     * that is not a host name whose {@link #isIdn()} is {@code idn}.
     */
    public static HostNameValue<HostName> value() {
        return NEW;
    }

    private static HostName of(CharSequence text, int from, int to, boolean idn) {
        Octets.checkRange(text, from, to);
        Object source = Octets.source(text);
        if (judgeAny(source, from, to, null) != (idn ? IDN : LDH)) {
            throw new IllegalArgumentException(Quoting.quote(Octets.string(source, from, to)) + " is not a host "
                    + "name " + (idn ? "with" : "without") + " an internationalized label");
        }
        return build(source, from, to, idn);
    }

    /** The value of a name {@link #judge} admitted, with {@code idn} as it answered. */
    static HostName build(Object text, int from, int to, boolean idn) {
        if (!idn) {
            String name = asciiLowercase(Octets.string(text, from, to));
            return new HostName(name, name, false);
        }
        String written = Octets.string(text, from, to);
        StringBuilder unicode = new StringBuilder(written.length() + 8);
        StringBuilder ascii = new StringBuilder(written.length() + 16);
        int start = 0;
        while (true) {
            int dot = written.indexOf('.', start);
            String label = asciiLowercase(written.substring(start, dot < 0 ? written.length() : dot));
            if (!isAscii(label)) {
                unicode.append(label);
                ascii.append("xn--").append(Punycode.encode(label));
            } else {
                unicode.append(label.startsWith("xn--") ? Punycode.decode(label.substring(4)) : label);
                ascii.append(label);
            }
            if (dot < 0) {
                return new HostName(unicode.toString(), ascii.toString(), true);
            }
            unicode.append('.');
            ascii.append('.');
            start = dot + 1;
        }
    }

    /**
     * {@link #judge} of a {@link CharSequence} or of octets read as UTF-8: octets beyond ASCII are judged as the text
     * they encode, and the index of a refusal is moved back into the octets.
     */
    static long judgeAny(Object text, int from, int to, HostJudgement[] words) {
        if (!(text instanceof byte[] octets) || Octets.isAscii(octets, from, to)) {
            return judge(text, from, to, words);
        }
        String decoded = Octets.string(octets, from, to);
        long judged = judge(decoded, 0, decoded.length(), words);
        if (judged < 0 || index(judged) < 0) {
            return judged;
        }
        int index = Octets.index(octets, from, to, index(judged));
        if (words != null) {
            words[0] = words[0].at(index);
        }
        return refusal(REASONS[reason(judged)], index);
    }

    /**
     * The one judgement of a host name, over {@code [from, to)} of a {@link CharSequence} or of octets that are all
     * ASCII: {@link #LDH} or {@link #IDN} where it admits the name, and otherwise the refusal, its reason and index
     * packed by {@link #refusal}. A name of letters, digits and hyphens is judged in place and allocates nothing; an
     * internationalized label is judged as the strings IDNA2008's checks read. With {@code words}, a refusal also
     * leaves in it the {@link HostJudgement} that words it.
     */
    static long judge(Object text, int from, int to, HostJudgement[] words) {
        if (plainLdh(text, from, to) != NOT_PLAIN) {
            return LDH;
        }
        if (from == to) {
            return refuse(Reason.EMPTY, from, words, "is empty, and a host name has at least one label");
        }
        int percent = indexOf(text, '%', from, to);
        if (percent >= 0) {
            return refuse(Reason.PERCENT_ENCODED, percent, words, "is percent-encoded, which is URI syntax rather "
                    + "than a host name -- write the characters themselves");
        }
        if (Octets.at(text, to - 1) == '.') {
            return refuse(Reason.TRAILING_DOT, to - 1, words, words == null ? null : "ends with a dot, and a host "
                    + "name carries no trailing dot -- write " + Quoting.quote(Octets.string(text, from, to - 1)));
        }
        boolean idn = false;
        boolean rightToLeft = false;
        int nameOctets = -1;
        int start = from;
        int lastStart;
        int lastFirst;
        while (true) {
            lastStart = start;
            int dot = indexOf(text, '.', start, to);
            int end = dot < 0 ? to : dot;
            if (end == start) {
                return refuse(Reason.EMPTY_LABEL, start, words, "has an empty label -- two dots together, or a "
                        + "leading dot");
            }
            int labelOctets;
            if (Octets.isAscii(text, start, end) && !isALabel(text, start, end)) {
                long problem = ldhProblem(text, start, end);
                if (problem != LDH) {
                    Reason reason = REASONS[reason(problem)];
                    int index = start + index(problem);
                    return refuse(reason, index, words, words == null ? null : "has the label "
                            + Quoting.quote(Octets.string(text, start, end)) + ", which "
                            + ldhPredicate(reason, Octets.at(text, index)));
                }
                labelOctets = end - start;
                lastFirst = Octets.at(text, start);
            } else {
                String written = Octets.string(text, start, end);
                String label = asciiLowercase(written);
                String uLabel;
                if (isAscii(label)) {
                    uLabel = Punycode.decode(label.substring(4));
                    if (uLabel == null || isAscii(uLabel)) {
                        return refuse(Reason.NOT_AN_A_LABEL, start, words, words == null ? null : "has the label "
                                + Quoting.quote(written) + ", which begins 'xn--' and is not an A-label: its rest does "
                                + "not decode to an internationalized label");
                    }
                    Problem problem = uLabelProblem(uLabel);
                    if (problem != null) {
                        return refuse(problem.reason, start, words, words == null ? null : "has the A-label "
                                + Quoting.quote(written) + ", whose U-label " + Quoting.quote(uLabel) + " "
                                + problem.predicate, problem.idnaViolation, false);
                    }
                    String reencoded = Punycode.encode(uLabel);
                    if (reencoded == null || !reencoded.equals(label.substring(4))) {
                        return refuse(Reason.NOT_AN_A_LABEL, start, words, words == null ? null : "has the label "
                                + Quoting.quote(written) + ", which is not the A-label of its own U-label "
                                + Quoting.quote(uLabel));
                    }
                    labelOctets = label.length();
                } else {
                    Problem problem = uLabelProblem(label);
                    if (problem != null) {
                        return refuse(problem.reason, start + problem.offset, words, words == null ? null
                                : "has the label " + Quoting.quote(written) + ", which " + problem.predicate,
                                problem.idnaViolation, true);
                    }
                    String encoded = Punycode.encode(label);
                    if (encoded == null) {
                        return refuse(Reason.LABEL_TOO_LONG, start, words, words == null ? null : "has the label "
                                + Quoting.quote(written) + ", too long to encode");
                    }
                    uLabel = label;
                    labelOctets = 4 + encoded.length();
                }
                idn = true;
                rightToLeft |= Idna.hasRightToLeft(uLabel);
                lastFirst = uLabel.codePointAt(0);
            }
            if (labelOctets > 63) {
                return refuse(Reason.LABEL_TOO_LONG, start, words, words == null ? null : "has the label "
                        + Quoting.quote(Octets.string(text, start, end)) + ", which is " + labelOctets + " octets as "
                        + "an A-label, and a label is at most 63");
            }
            nameOctets += labelOctets + 1;
            if (dot < 0) {
                break;
            }
            start = dot + 1;
        }
        if (Character.getType(lastFirst) == Character.DECIMAL_DIGIT_NUMBER) {
            return refuse(Reason.LAST_LABEL_DIGIT, lastStart, words, "ends in a label beginning with a digit, and a "
                    + "host name's last label begins with a letter -- a dotted-quad is an IPv4 address, not a host "
                    + "name");
        }
        if (rightToLeft) {
            long bidi = bidi(text, from, to, words);
            if (bidi != LDH) {
                return bidi;
            }
        }
        if (nameOctets > 253) {
            return refuse(Reason.NAME_TOO_LONG, -1, words, words == null ? null : "is " + nameOctets + " octets as "
                    + "A-labels, and a host name is at most 253");
        }
        return idn ? IDN : LDH;
    }

    /**
     * RFC 5893's Bidi rule over every label of a name already judged label by label, which holds right-to-left text:
     * the refusal of the first label that breaks it, or {@link #LDH}.
     */
    private static long bidi(Object text, int from, int to, HostJudgement[] words) {
        int start = from;
        while (true) {
            int dot = indexOf(text, '.', start, to);
            String label = asciiLowercase(Octets.string(text, start, dot < 0 ? to : dot));
            if (label.startsWith("xn--")) {
                label = Punycode.decode(label.substring(4));
            }
            Idna.Violation violation = Idna.bidiViolation(label).orElse(null);
            if (violation != null) {
                return refuse(Reason.BIDI_RULE, start, words, words == null ? null : "holds right-to-left text, and "
                        + "its label " + Quoting.quote(label) + " breaks the Bidi rule: " + violation.message(),
                        violation, false);
            }
            if (dot < 0) {
                return LDH;
            }
            start = dot + 1;
        }
    }

    private static long refuse(Reason reason, int index, HostJudgement[] words, String detail) {
        return refuse(reason, index, words, detail, null, false);
    }

    private static long refuse(Reason reason, int index, HostJudgement[] words, String detail,
            Idna.Violation idnaViolation, boolean suggestsFix) {
        if (words != null) {
            words[0] = new HostJudgement(reason, index, detail, idnaViolation, suggestsFix);
        }
        return refusal(reason, index);
    }

    /** A refusal as {@link #judge} answers it: non-negative, the reason above the index, which may be -1. */
    static long refusal(Reason reason, int index) {
        return (long) reason.ordinal() << 32 | index & 0xFFFFFFFFL;
    }

    static int reason(long refusal) {
        return (int) (refusal >>> 32);
    }

    static int index(long refusal) {
        return (int) refusal;
    }

    /** The name with each internationalized label as its U-label: the canonical text, for display and an IRI. */
    public String unicode() {
        return unicode;
    }

    /** The name with each internationalized label as its A-label, for DNS, a URI and HTTP. */
    public String ascii() {
        return ascii;
    }

    /** Whether any label is internationalized -- written as a U-label or an A-label alike. */
    public boolean isIdn() {
        return idn;
    }

    @Override
    public String text() {
        return unicode;
    }

    /** Two host names are equal when they name one domain, however each was spelled. */
    @Override
    public boolean equals(Object other) {
        return other instanceof HostName that && ascii.equals(that.ascii);
    }

    @Override
    public int hashCode() {
        return ascii.hashCode();
    }

    /** The canonical text: {@link #unicode()}. */
    @Override
    public String toString() {
        return unicode;
    }

    /**
     * Why a label is not one, as a value: the reason, the offset in the label of the index it reports, the
     * predicate a detail ends with, and the IDNA2008 rule where one was broken.
     */
    private record Problem(Reason reason, int offset, String predicate, Idna.Violation idnaViolation) {

        Problem(Reason reason, int offset, String predicate) {
            this(reason, offset, predicate, null);
        }
    }

    /** Whether an ASCII label begins {@code xn--} in any case, and so is judged as an A-label. */
    private static boolean isALabel(Object text, int start, int end) {
        return end - start >= 4 && (Octets.at(text, start) | 0x20) == 'x' && (Octets.at(text, start + 1) | 0x20) == 'n'
                && Octets.at(text, start + 2) == '-' && Octets.at(text, start + 3) == '-';
    }

    /** {@link #plainLdh}'s answers: not decided, a plain name with an ASCII capital, a plain name already lowercase. */
    static final int NOT_PLAIN = 0;
    static final int PLAIN = 1;
    static final int PLAIN_LOWERCASE = 2;

    /**
     * Whether {@link #judge} admits the name as {@link #LDH} with no A-label, decided in one pass: the common name,
     * which the full judgement would otherwise scan four times, and whether it is already in its one form.
     * {@link #NOT_PLAIN} decides nothing, and the full judgement words the refusal; {@code HostEquivalenceTest} holds
     * what this admits to the oracle.
     */
    static int plainLdh(Object text, int from, int to) {
        if (from == to || to - from > 253) {
            return NOT_PLAIN;
        }
        if (text instanceof String string) {
            return plainLdh(string, from, to);
        }
        boolean capital = false;
        int start = from;
        for (int i = from; i <= to; i++) {
            char c = i < to ? Octets.at(text, i) : '.';
            if (c == '.') {
                int length = i - start;
                if (length == 0 || length > 63 || Octets.at(text, start) == '-' || Octets.at(text, i - 1) == '-'
                        || (length >= 4 && Octets.at(text, start + 2) == '-' && Octets.at(text, start + 3) == '-')) {
                    return NOT_PLAIN;
                }
                if (i == to) {
                    char first = Octets.at(text, start);
                    return first >= '0' && first <= '9' ? NOT_PLAIN : capital ? PLAIN : PLAIN_LOWERCASE;
                }
                start = i + 1;
            } else if (c >= 'A' && c <= 'Z') {
                capital = true;
            } else if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-')) {
                return NOT_PLAIN;
            }
        }
        throw new IllegalStateException("unreachable: the last label ends the loop");
    }

    /** {@link #plainLdh(Object, int, int)} of a {@code String}, the common text, through its intrinsic search. */
    private static int plainLdh(String text, int from, int to) {
        boolean capital = false;
        int start = from;
        while (true) {
            int dot = text.indexOf('.', start, to);
            int end = dot < 0 ? to : dot;
            if (end == start || end - start > 63 || text.charAt(start) == '-' || text.charAt(end - 1) == '-'
                    || (end - start >= 4 && text.charAt(start + 2) == '-' && text.charAt(start + 3) == '-')) {
                return NOT_PLAIN;
            }
            for (int i = start; i < end; i++) {
                char c = text.charAt(i);
                if (c >= 'A' && c <= 'Z') {
                    capital = true;
                } else if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-')) {
                    return NOT_PLAIN;
                }
            }
            if (dot < 0) {
                char first = text.charAt(start);
                return first >= '0' && first <= '9' ? NOT_PLAIN : capital ? PLAIN : PLAIN_LOWERCASE;
            }
            start = dot + 1;
        }
    }

    /** The value of a name {@link #plainLdh} answered {@code plain} for, other than {@link #NOT_PLAIN}. */
    static HostName plain(Object text, int from, int to, int plain) {
        String written = Octets.string(text, from, to);
        String name = plain == PLAIN_LOWERCASE ? written : asciiLowercase(written);
        return new HostName(name, name, false);
    }

    /**
     * RFC 1123 §2.1 over an ASCII label that is not an A-label, read in place with ASCII's letters folded: why it is
     * not one, its reason and its offset in the label packed as {@link #refusal}, or {@link #LDH}.
     */
    private static long ldhProblem(Object text, int start, int end) {
        for (int i = start; i < end; i++) {
            char c = Octets.at(text, i);
            if (!((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '-')) {
                return refusal(Reason.LABEL_CHARACTER, i - start);
            }
        }
        if (Octets.at(text, start) == '-' || Octets.at(text, end - 1) == '-') {
            return refusal(Reason.LABEL_HYPHEN, Octets.at(text, start) == '-' ? 0 : end - 1 - start);
        }
        if (end - start >= 4 && Octets.at(text, start + 2) == '-' && Octets.at(text, start + 3) == '-') {
            return refusal(Reason.RESERVED_HYPHENS, 2);
        }
        return LDH;
    }

    /** What {@link #ldhProblem}'s refusal says of the label, {@code c} the character its index names. */
    private static String ldhPredicate(Reason reason, char c) {
        return switch (reason) {
            case LABEL_CHARACTER -> c == '_'
                    ? "holds '_', a DNS name character and not a host name one: a label is letters, digits and hyphens"
                    : "holds " + Quoting.quote(String.valueOf(c)) + ", and a label is letters, digits and hyphens";
            case LABEL_HYPHEN -> "begins or ends with a hyphen";
            case RESERVED_HYPHENS -> "has hyphens in its third and fourth places, which are reserved for A-labels "
                    + "(RFC 5890 §2.3.1)";
            default -> throw new IllegalStateException("an LDH label refused as " + reason);
        };
    }

    /** RFC 5891 §5.4's U-label checks over an ASCII-folded label: why it is not one, or null. */
    private static Problem uLabelProblem(String label) {
        if (!Unicode.nfc(label).equals(label)) {
            return new Problem(Reason.NOT_NFC, 0, "is not in Normalization Form C");
        }
        if (label.length() >= 4 && label.charAt(2) == '-' && label.charAt(3) == '-') {
            return new Problem(Reason.RESERVED_HYPHENS, 2, "has hyphens in its third and fourth places (RFC 5891 "
                    + "§4.2.3.1)");
        }
        if (label.charAt(0) == '-' || label.charAt(label.length() - 1) == '-') {
            return new Problem(Reason.LABEL_HYPHEN, label.charAt(0) == '-' ? 0 : label.length() - 1,
                    "begins or ends with a hyphen");
        }
        int firstType = Character.getType(label.codePointAt(0));
        if (firstType == Character.NON_SPACING_MARK || firstType == Character.COMBINING_SPACING_MARK
                || firstType == Character.ENCLOSING_MARK) {
            return new Problem(Reason.LEADING_COMBINING_MARK, 0, "begins with a combining mark (RFC 5891 §4.2.3.2)");
        }
        Idna.Violation violation = Idna.characterViolation(label).orElse(null);
        if (violation == null) {
            return null;
        }
        int cp = violation.codePoint();
        String predicate = switch (violation.rule()) {
            case CHARACTER_OUT_OF_CONTEXT ->
                    "holds U+%04X where RFC 5892's contextual rule for it does not hold".formatted(cp);
            case UNASSIGNED_CHARACTER -> "holds U+%04X, which is not assigned in Unicode %s, this processor's version"
                    .formatted(cp, Unicode.runtime().version());
            case DISALLOWED_CHARACTER -> !Character.toString(cp).toLowerCase(Locale.ROOT).equals(Character.toString(cp))
                    ? "holds the uppercase U+%04X, and a host name has no uppercase beyond ASCII".formatted(cp)
                    : "holds U+%04X, which IDNA2008 does not permit in a host name (RFC 5892)".formatted(cp);
            default -> throw new IllegalStateException("a character violation with the rule " + violation.rule());
        };
        return new Problem(Reason.CHARACTER_NOT_PERMITTED, violation.index(), predicate, violation);
    }

    /** The lowercase, NFC spelling of {@code text} as a fix to name, where that would be a host name. */
    static String suggestion(String text) {
        String fixed = Unicode.nfc(text.toLowerCase(Locale.ROOT));
        return !fixed.equals(text) && judge(fixed, 0, fixed.length(), null) < 0 ? " -- write " + Quoting.quote(fixed) : "";
    }

    /** The first index of {@code c} in {@code [from, to)}, or -1. */
    static int indexOf(Object text, char c, int from, int to) {
        if (text instanceof String string) {
            return string.indexOf(c, from, to);
        }
        for (int i = from; i < to; i++) {
            if (Octets.at(text, i) == c) {
                return i;
            }
        }
        return -1;
    }

    private static String asciiLowercase(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                char[] chars = text.toCharArray();
                for (int j = i; j < chars.length; j++) {
                    if (chars[j] >= 'A' && chars[j] <= 'Z') {
                        chars[j] += 'a' - 'A';
                    }
                }
                return new String(chars);
            }
        }
        return text;
    }

    private static boolean isAscii(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) >= 0x80) {
                return false;
            }
        }
        return true;
    }
}
