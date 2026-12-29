package io.ltr8.tson.base.diagnostics;

import io.ltr8.internet.HostNameFormat;
import io.ltr8.internet.HostSyntaxException;
import io.ltr8.internet.Idna;
import io.ltr8.unicode.identifier.Unicode;
import io.ltr8.unicode.units.Quote;
import java.util.Locale;

/**
 * A text {@code ltr8-internet} refuses as a host or a host name, in TSON's words: the label quoted, the character by
 * its code point, and the fix where there is one. The library's refusal holds a reason and an index and nothing of
 * the text, so what the words name is read back from the text at the index: the label the index falls in, its U-label
 * where it is written as an A-label, and the IDNA2008 rule its U-label breaks.
 */
public final class HostDiagnostics {

    private HostDiagnostics() {
    }

    /** What is wrong with {@code text} over {@code [from, to)}, refused with {@code reason} at {@code index}. */
    public static String detail(CharSequence text, int from, int to, HostSyntaxException.Reason reason, int index) {
        String name = text.subSequence(from, to).toString();
        int at = index < 0 ? -1 : index - from;
        return switch (reason) {
            case EMPTY -> "is empty, and a host name has at least one label";
            case PERCENT_ENCODED -> "is percent-encoded, which is URI syntax rather than a host name -- write the "
                    + "characters themselves";
            case TRAILING_DOT -> "ends with a dot, and a host name carries no trailing dot -- write "
                    + Quote.of(name.substring(0, name.length() - 1));
            case EMPTY_LABEL -> "has an empty label -- two dots together, or a leading dot";
            case LAST_LABEL_DIGIT -> "ends in a label beginning with a digit, and a host name's last label begins with "
                    + "a letter -- a dotted-quad is an IPv4 address, not a host name";
            case NAME_TOO_LONG -> "is " + nameOctets(name) + " octets as A-labels, and a host name is at most 253";
            case ZONE_IDENTIFIER -> "carries a zone identifier, which is local to one machine and not part of a host";
            case NOT_IPV6 -> "is not an IPv6 address, and a host holding ':' or '[' must be one";
            case NOT_IPV4 -> "is not an IPv4 address, and a host name's last label begins with a letter";
            case BIDI_RULE -> bidi(Label.at(name, at));
            default -> label(name, Label.at(name, at), reason, at);
        };
    }

    /** A label's own refusal, {@code at} its index in {@code name}. */
    private static String label(String name, Label label, HostSyntaxException.Reason reason, int at) {
        if (label.kind == Kind.LDH) {
            String predicate = switch (reason) {
                case LABEL_CHARACTER -> name.charAt(at) == '_'
                        ? "holds '_', a DNS name character and not a host name one: a label is letters, digits and "
                                + "hyphens"
                        : "holds " + Quote.of(String.valueOf(name.charAt(at))) + ", and a label is letters, digits and "
                                + "hyphens";
                case LABEL_HYPHEN -> "begins or ends with a hyphen";
                case RESERVED_HYPHENS -> "has hyphens in its third and fourth places, which are reserved for A-labels "
                        + "(RFC 5890 §2.3.1)";
                case LABEL_TOO_LONG -> "is " + label.written.length() + " octets as an A-label, and a label is at "
                        + "most 63";
                default -> throw new IllegalStateException("an LDH label refused as " + reason);
            };
            return "has the label " + Quote.of(label.written) + ", which " + predicate;
        }
        if (label.kind == Kind.A_LABEL) {
            return switch (reason) {
                case NOT_AN_A_LABEL -> label.uLabel == null || isAscii(label.uLabel)
                        ? "has the label " + Quote.of(label.written) + ", which begins 'xn--' and is not an A-label: "
                                + "its rest does not decode to an internationalized label"
                        : "has the label " + Quote.of(label.written) + ", which is not the A-label of its own U-label "
                                + Quote.of(label.uLabel);
                case LABEL_TOO_LONG -> "has the label " + Quote.of(label.written) + ", which is "
                        + label.written.length() + " octets as an A-label, and a label is at most 63";
                default -> "has the A-label " + Quote.of(label.written) + ", whose U-label " + Quote.of(label.uLabel)
                        + " " + uLabelPredicate(label.uLabel, reason);
            };
        }
        if (reason == HostSyntaxException.Reason.LABEL_TOO_LONG) {
            String encoded = Idna.encodePunycode(label.uLabel).orElse(null);
            return "has the label " + Quote.of(label.written) + (encoded == null ? ", too long to encode"
                    : ", which is " + (4 + encoded.length()) + " octets as an A-label, and a label is at most 63");
        }
        return "has the label " + Quote.of(label.written) + ", which " + uLabelPredicate(label.uLabel, reason)
                + suggestion(name);
    }

    /** RFC 5891 §5.4's checks of a U-label, as the predicate its refusal states. */
    private static String uLabelPredicate(String uLabel, HostSyntaxException.Reason reason) {
        return switch (reason) {
            case NOT_NFC -> "is not in Normalization Form C";
            case RESERVED_HYPHENS -> "has hyphens in its third and fourth places (RFC 5891 §4.2.3.1)";
            case LABEL_HYPHEN -> "begins or ends with a hyphen";
            case LEADING_COMBINING_MARK -> "begins with a combining mark (RFC 5891 §4.2.3.2)";
            case CHARACTER_NOT_PERMITTED -> {
                Idna.Violation violation = Idna.characterViolation(uLabel).orElseThrow(() ->
                        new IllegalStateException(Quote.of(uLabel) + " is not refused for a character"));
                int cp = uLabel.codePointAt(violation.index());
                yield switch (violation.rule()) {
                    case CHARACTER_OUT_OF_CONTEXT ->
                            "holds U+%04X where RFC 5892's contextual rule for it does not hold".formatted(cp);
                    case UNASSIGNED_CHARACTER -> "holds U+%04X, which is not assigned in Unicode %s, this processor's "
                            .formatted(cp, Unicode.runtime().version()) + "version";
                    default -> !Character.toString(cp).toLowerCase(Locale.ROOT).equals(Character.toString(cp))
                            ? "holds the uppercase U+%04X, and a host name has no uppercase beyond ASCII".formatted(cp)
                            : "holds U+%04X, which IDNA2008 does not permit in a host name (RFC 5892)".formatted(cp);
                };
            }
            default -> throw new IllegalStateException("a U-label refused as " + reason);
        };
    }

    /** RFC 5893's Bidi rule broken by {@code label}, as its U-label. */
    private static String bidi(Label label) {
        String uLabel = label.uLabel;
        Idna.Violation violation = Idna.bidiViolation(uLabel).orElseThrow(() ->
                new IllegalStateException(Quote.of(uLabel) + " meets the Bidi rule"));
        String broken = switch (violation.rule()) {
            case BIDI_RULE_1 -> uLabel.isEmpty()
                    ? "it is empty, and a label of a name holding right-to-left text must begin with a left-to-right "
                            + "or right-to-left character (RFC 5893 §2 rule 1)"
                    : "its first character is neither left-to-right nor right-to-left, which a label of a name "
                            + "holding right-to-left text must begin with (RFC 5893 §2 rule 1)";
            case BIDI_RULE_2, BIDI_RULE_5 -> {
                boolean rtl = violation.rule() == Idna.Violation.Rule.BIDI_RULE_2;
                yield "U+%04X has a bidi class a %s label cannot hold (RFC 5893 §2 rule %d)".formatted(
                        uLabel.codePointAt(violation.index()), rtl ? "right-to-left" : "left-to-right", rtl ? 2 : 5);
            }
            case BIDI_RULE_3 -> "a right-to-left label must end in a right-to-left character or a digit (RFC 5893 §2 "
                    + "rule 3)";
            case BIDI_RULE_4 -> "a right-to-left label cannot mix European and Arabic-Indic digits (RFC 5893 §2 rule 4)";
            case BIDI_RULE_6 -> "a left-to-right label must end in a left-to-right character or a digit (RFC 5893 §2 "
                    + "rule 6)";
            default -> throw new IllegalStateException("a Bidi refusal with the rule " + violation.rule());
        };
        return "holds right-to-left text, and its label " + Quote.of(uLabel) + " breaks the Bidi rule: " + broken;
    }

    /** The lowercase, NFC spelling of {@code name} as a fix to name, where that is a host name. */
    private static String suggestion(String name) {
        String fixed = Unicode.nfc(name.toLowerCase(Locale.ROOT));
        return !fixed.equals(name) && HostNameFormat.STANDARD.isValid(fixed) ? " -- write " + Quote.of(fixed) : "";
    }

    /** The name's length in its A-label form, every label of it already judged. */
    private static int nameOctets(String name) {
        int octets = -1;
        int start = 0;
        while (true) {
            int dot = name.indexOf('.', start);
            Label label = Label.of(name, start, dot < 0 ? name.length() : dot);
            octets += 1 + (label.kind == Kind.U_LABEL
                    ? 4 + Idna.encodePunycode(label.uLabel).map(String::length).orElse(0) : label.written.length());
            if (dot < 0) {
                return octets;
            }
            start = dot + 1;
        }
    }

    private static boolean isAscii(String text) {
        return text.chars().allMatch(c -> c < 0x80);
    }

    private enum Kind { LDH, A_LABEL, U_LABEL }

    /**
     * One label of a name: as written, and the U-label it stands for -- its ASCII-folded self where it is written
     * beyond ASCII, its Punycode decoded where it is written as an A-label, or null where that does not decode.
     */
    private record Label(String written, Kind kind, String uLabel) {

        /** The label {@code at} falls in: the one beginning there, or holding it. */
        static Label at(String name, int at) {
            int start = name.lastIndexOf('.', at - 1) + 1;
            int dot = name.indexOf('.', at);
            return of(name, start, dot < 0 ? name.length() : dot);
        }

        static Label of(String name, int start, int end) {
            String written = name.substring(start, end);
            String folded = asciiLowercase(written);
            if (!isAscii(written)) {
                return new Label(written, Kind.U_LABEL, folded);
            }
            if (!folded.startsWith("xn--")) {
                return new Label(written, Kind.LDH, folded);
            }
            return new Label(written, Kind.A_LABEL, Idna.decodePunycode(folded.substring(4)).orElse(null));
        }

        private static String asciiLowercase(String text) {
            StringBuilder folded = new StringBuilder(text.length());
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                folded.append(c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c);
            }
            return folded.toString();
        }
    }
}
