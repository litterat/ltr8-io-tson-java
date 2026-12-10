package io.ltr8.internet;

import io.ltr8.internet.HostSyntaxException.Reason;
import io.ltr8.unicode.identifier.Unicode;

import java.util.ArrayList;
import java.util.List;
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
 * <p>Text is any {@link CharSequence}, read as the {@code String} it converts to: a {@code String} is not copied, and
 * any other sequence once. It must not change during a call. A name already in its one form, lowercase LDH labels,
 * is held by the value as that {@code String}, the caller's own where the text is one, which is safe to share since a
 * {@code String} cannot change; any other name is held as names the parse builds. Nothing else retains the text
 * after the call returns.
 */
public final class HostName implements Host {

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
        String written = text.toString();
        Object judged = judge(written);
        if (judged instanceof HostRefusal refusal) {
            throw refusal.exception(written);
        }
        return (HostName) judged;
    }

    public static Optional<HostName> tryParse(CharSequence text) {
        return judge(text.toString()) instanceof HostName name ? Optional.of(name) : Optional.empty();
    }

    public static boolean isValid(CharSequence text) {
        return judge(text.toString()) instanceof HostName;
    }

    /** A builder of a parser of host names that may refuse an internationalized one. */
    public static HostNameParser.Builder parser() {
        return new HostNameParser.Builder();
    }

    /** The name {@code text} spells, or the {@link HostRefusal} of it: the one judgement every form shares. */
    static Object judge(String text) {
        if (isLowercaseLdhName(text)) {
            return new HostName(text, text, false);
        }
        if (text.isEmpty()) {
            return new HostRefusal(Reason.EMPTY, 0, "is empty, and a host name has at least one label");
        }
        int percent = text.indexOf('%');
        if (percent >= 0) {
            return new HostRefusal(Reason.PERCENT_ENCODED, percent, "is percent-encoded, which is URI syntax rather "
                    + "than a host name -- write the characters themselves");
        }
        if (text.endsWith(".")) {
            return new HostRefusal(Reason.TRAILING_DOT, text.length() - 1, "ends with a dot, and a host name carries "
                    + "no trailing dot -- write '" + text.substring(0, text.length() - 1) + "'");
        }
        List<String> unicodeLabels = new ArrayList<>(4);
        List<String> asciiLabels = new ArrayList<>(4);
        boolean idn = false;
        int start = 0;
        int lastStart;
        while (true) {
            lastStart = start;
            int dot = text.indexOf('.', start);
            String written = text.substring(start, dot < 0 ? text.length() : dot);
            if (written.isEmpty()) {
                return new HostRefusal(Reason.EMPTY_LABEL, start, "has an empty label -- two dots together, or a "
                        + "leading dot");
            }
            String label = asciiLowercase(written);
            if (isAscii(label)) {
                if (label.startsWith("xn--")) {
                    String uLabel = Punycode.decode(label.substring(4));
                    if (uLabel == null || isAscii(uLabel)) {
                        return new HostRefusal(Reason.NOT_AN_A_LABEL, start, "has the label '" + written + "', which "
                                + "begins 'xn--' and is not an A-label: its rest does not decode to an "
                                + "internationalized label");
                    }
                    Problem problem = uLabelProblem(uLabel);
                    if (problem != null) {
                        return new HostRefusal(problem.reason, start, "has the A-label '" + written + "', whose "
                                + "U-label '" + uLabel + "' " + problem.predicate, problem.idnaViolation);
                    }
                    String reencoded = Punycode.encode(uLabel);
                    if (reencoded == null || !reencoded.equals(label.substring(4))) {
                        return new HostRefusal(Reason.NOT_AN_A_LABEL, start, "has the label '" + written + "', which "
                                + "is not the A-label of its own U-label '" + uLabel + "'");
                    }
                    unicodeLabels.add(uLabel);
                    idn = true;
                } else {
                    Problem problem = ldhProblem(label);
                    if (problem != null) {
                        return new HostRefusal(problem.reason, start + problem.offset, "has the label '" + written
                                + "', which " + problem.predicate);
                    }
                    unicodeLabels.add(label);
                }
                asciiLabels.add(label);
            } else {
                Problem problem = uLabelProblem(label);
                if (problem != null) {
                    return new HostRefusal(problem.reason, start + problem.offset, "has the label '" + written
                            + "', which " + problem.predicate, problem.idnaViolation, true);
                }
                String encoded = Punycode.encode(label);
                if (encoded == null) {
                    return new HostRefusal(Reason.LABEL_TOO_LONG, start, "has the label '" + written + "', too long "
                            + "to encode");
                }
                unicodeLabels.add(label);
                asciiLabels.add("xn--" + encoded);
                idn = true;
            }
            String asciiLabel = asciiLabels.getLast();
            if (asciiLabel.length() > 63) {
                return new HostRefusal(Reason.LABEL_TOO_LONG, start, "has the label '" + written + "', which is "
                        + asciiLabel.length() + " octets as an A-label, and a label is at most 63");
            }
            if (dot < 0) {
                break;
            }
            start = dot + 1;
        }
        String last = unicodeLabels.getLast();
        if (Character.getType(last.codePointAt(0)) == Character.DECIMAL_DIGIT_NUMBER) {
            return new HostRefusal(Reason.LAST_LABEL_DIGIT, lastStart, "ends in a label beginning with a digit, and "
                    + "a host name's last label begins with a letter -- a dotted-quad is an IPv4 address, not a host "
                    + "name");
        }
        if (idn && anyHasRightToLeft(unicodeLabels)) {
            int labelStart = 0;
            for (String label : unicodeLabels) {
                Idna.Violation violation = Idna.bidiViolation(label).orElse(null);
                if (violation != null) {
                    return new HostRefusal(Reason.BIDI_RULE, labelStart, "holds right-to-left text, and its label '"
                            + label + "' breaks the Bidi rule: " + violation.message(), violation);
                }
                labelStart = text.indexOf('.', labelStart) + 1;
            }
        }
        String ascii = String.join(".", asciiLabels);
        if (ascii.length() > 253) {
            return new HostRefusal(Reason.NAME_TOO_LONG, -1, "is " + ascii.length() + " octets as A-labels, and a "
                    + "host name is at most 253");
        }
        return new HostName(idn ? String.join(".", unicodeLabels) : ascii, ascii, idn);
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

    /** RFC 1123 §2.1 over a lowercase ASCII label that is not an A-label: why it is not one, or null. */
    private static Problem ldhProblem(String label) {
        for (int i = 0; i < label.length(); i++) {
            char c = label.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-')) {
                return new Problem(Reason.LABEL_CHARACTER, i, c == '_'
                        ? "holds '_', a DNS name character and not a host name one: a label is letters, digits and "
                                + "hyphens"
                        : "holds '" + c + "', and a label is letters, digits and hyphens");
            }
        }
        if (label.charAt(0) == '-' || label.charAt(label.length() - 1) == '-') {
            return new Problem(Reason.LABEL_HYPHEN, hyphenOffset(label), "begins or ends with a hyphen");
        }
        if (label.length() >= 4 && label.charAt(2) == '-' && label.charAt(3) == '-') {
            return new Problem(Reason.RESERVED_HYPHENS, 2, "has hyphens in its third and fourth places, which are "
                    + "reserved for A-labels (RFC 5890 §2.3.1)");
        }
        return null;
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
            return new Problem(Reason.LABEL_HYPHEN, hyphenOffset(label), "begins or ends with a hyphen");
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

    private static boolean anyHasRightToLeft(List<String> labels) {
        for (int i = 0; i < labels.size(); i++) {
            if (Idna.hasRightToLeft(labels.get(i))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether {@code text} is a name of LDH labels already lowercase, judged in place without the per-label copies of
     * {@link #judge}: true only for a name that judgement admits as written, so false decides nothing and sends the
     * text to it, which keeps every refusal's order and index.
     */
    private static boolean isLowercaseLdhName(String text) {
        if (text.isEmpty() || text.length() > 253) {
            return false;
        }
        int start = 0;
        while (true) {
            int dot = text.indexOf('.', start);
            int end = dot < 0 ? text.length() : dot;
            if (end == start || end - start > 63 || text.charAt(start) == '-' || text.charAt(end - 1) == '-'
                    || end - start >= 4 && text.charAt(start + 2) == '-' && text.charAt(start + 3) == '-') {
                return false;
            }
            for (int i = start; i < end; i++) {
                char c = text.charAt(i);
                if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-')) {
                    return false;
                }
            }
            if (dot < 0) {
                return !(text.charAt(start) >= '0' && text.charAt(start) <= '9');
            }
            start = dot + 1;
        }
    }

    private static int hyphenOffset(String label) {
        return label.charAt(0) == '-' ? 0 : label.length() - 1;
    }

    /** The lowercase, NFC spelling of {@code text} as a fix to name, where that would be a host name. */
    static String suggestion(String text) {
        String fixed = Unicode.nfc(text.toLowerCase(Locale.ROOT));
        return !fixed.equals(text) && judge(fixed) instanceof HostName ? " -- write '" + fixed + "'" : "";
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
