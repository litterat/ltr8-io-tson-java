package io.ltr8.internet;

import io.ltr8.internet.IriConstraintException.Constraint;
import io.ltr8.internet.IriSyntaxException.Reason;

/**
 * RFC 3986 Appendix A's {@code URI-reference}, and RFC 3987 §2.2's {@code IRI-reference} under the IRI grammar,
 * recognised in one left-to-right pass over a range of a {@link CharSequence} or of octets read as UTF-8.
 *
 * <p>The grammar needs no backtracking once the delimiters are found, because RFC 3986 chose them so: a scheme is
 * the leading run of scheme characters exactly when a {@code :} ends it ({@code path-noscheme} forbids a {@code :}
 * in a relative reference's first segment, §4.2), an authority is what follows a leading {@code //} up to the first
 * {@code /}, {@code ?} or {@code #}, userinfo is what precedes its first {@code @} (userinfo holds none), a
 * registered name's port follows its first {@code :} (a registered name holds none), and the query and fragment begin
 * at the first {@code ?} and {@code #}. What is left is each component's own character set, checked over its span,
 * and the two host forms with structure, IPv6 and IPv4, which are {@link InternetAddress}'s grammars: an IP
 * literal and an address are one production wherever they appear.
 *
 * <p>The read keeps each component's boundaries as it finds them and hands them to the value function, so nothing is
 * built for a reference the caller does not build. A refusal is its reason and index; the component a
 * {@link Reason#CHARACTER} refusal stands in is recovered by reading the text again, given {@link #WORDS}, which only
 * a refusal worded for a person does. The delimiters are ASCII, which no octet of a UTF-8 sequence beyond ASCII is,
 * so octets are read as the text they encode with every index counting octets.
 */
final class IriGrammar {

    /** The refusal that asks a read for its refusal packed with the component, boxed, and null for a reference. */
    static final Object WORDS = new Object();

    private static final String SUB_DELIMS = "!$&'()*+,;=";

    private static final String[] COMPONENTS = {"the userinfo", "the host", "the path", "the query", "the fragment"};
    private static final int USERINFO = 0;
    private static final int HOST = 1;
    private static final int PATH = 2;
    private static final int QUERY = 3;
    private static final int FRAGMENT = 4;

    /**
     * The ASCII each component admits as itself -- unreserved, a sub-delimiter, or one of the component's own -- as
     * the bits of two words, characters 0 to 63 and 64 to 127, so the scan tests a character once.
     */
    private static final long[] ADMITTED_LOW = new long[5];
    private static final long[] ADMITTED_HIGH = new long[5];

    static {
        String[] own = {":", "", ":@/", ":@/?", ":@/?"};
        for (int component = 0; component < own.length; component++) {
            for (char c = 0; c < 0x80; c++) {
                if (isUnreserved(c) || SUB_DELIMS.indexOf(c) >= 0 || own[component].indexOf(c) >= 0) {
                    if (c < 64) {
                        ADMITTED_LOW[component] |= 1L << c;
                    } else {
                        ADMITTED_HIGH[component] |= 1L << c;
                    }
                }
            }
        }
    }

    /** Read once: {@code values()} copies the array on every call. */
    private static final Reason[] REASONS = Reason.values();
    private static final Iri.Host.Kind[] KINDS = Iri.Host.Kind.values();

    private static final long ACCEPTED = -1L;

    private static final AddressGrammar.Ipv6Reading IPV6 = new AddressGrammar.Ipv6Reading() {
        @Override
        @SuppressWarnings("unchecked")
        public <T> T admit(Object text, int from, int to, long high, long low, int prefixLength, Object value,
                Object refusal) {
            return (T) Boolean.TRUE;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T refuse(Object text, int from, int to, int prefixLength, Object value, Object refusal) {
            return (T) Boolean.FALSE;
        }
    };

    private IriGrammar() {
    }

    /**
     * The read behind every form: what {@code value} makes of the reference {@code text} is over {@code [from, to)}
     * under {@code parser}'s grammar, if its options admit it, and otherwise what {@code refusal} answers -- an
     * {@link Answer}'s answer, or a call of an {@link IriRefusal}. {@link Iri#NEW} is built here.
     */
    @SuppressWarnings("unchecked")
    static <T> T read(Object text, int from, int to, IriReferenceParser parser, Object value, Object refusal) {
        Octets.checkRange(text, from, to);
        boolean iri = parser.grammar() == Iri.Grammar.IRI;
        int fragmentAt = HostName.indexOf(text, '#', from, to);
        int afterQuery = fragmentAt < 0 ? to : fragmentAt;
        int queryAt = HostName.indexOf(text, '?', from, afterQuery);
        int hierEnd = queryAt >= 0 ? queryAt : afterQuery;

        int schemeEnd = schemeEnd(text, from, hierEnd);
        int at = schemeEnd < 0 ? from : schemeEnd + 1;

        int userinfoEnd = -1;
        int hostFrom = -1;
        int hostTo = -1;
        int portAt = -1;
        Iri.Host.Kind kind = null;
        if (at + 2 <= to && Octets.at(text, at) == '/' && Octets.at(text, at + 1) == '/') {
            int authorityFrom = at + 2;
            int authorityEnd = HostName.indexOf(text, '/', authorityFrom, hierEnd);
            if (authorityEnd < 0) {
                authorityEnd = hierEnd;
            }
            int hostStart = authorityFrom;
            int atSign = HostName.indexOf(text, '@', authorityFrom, authorityEnd);
            if (atSign >= 0) {
                long refused = characters(text, authorityFrom, atSign, iri, USERINFO);
                if (refused != ACCEPTED) {
                    return refuse(text, from, to, iri, refusal, refused);
                }
                userinfoEnd = atSign;
                hostStart = atSign + 1;
            }
            int hostEnd;
            if (hostStart < authorityEnd && Octets.at(text, hostStart) == '[') {
                int close = HostName.indexOf(text, ']', hostStart, authorityEnd);
                if (close < 0) {
                    return refuse(text, from, to, iri, refusal, refusal(Reason.UNCLOSED_IP_LITERAL, hostStart, 0));
                }
                long literal = ipLiteral(text, hostStart + 1, close);
                if (literal >= 0) {
                    return refuse(text, from, to, iri, refusal, literal);
                }
                kind = KINDS[(int) -literal - 1];
                hostFrom = hostStart + 1;
                hostTo = close;
                hostEnd = close + 1;
                if (hostEnd < authorityEnd && Octets.at(text, hostEnd) != ':') {
                    return refuse(text, from, to, iri, refusal, refusal(Reason.AFTER_IP_LITERAL, hostEnd, 0));
                }
            } else {
                int colon = HostName.indexOf(text, ':', hostStart, authorityEnd);
                hostEnd = colon >= 0 ? colon : authorityEnd;
                if (AddressGrammar.admitIpv4(text, hostStart, hostEnd) >= 0) {
                    kind = Iri.Host.Kind.IPV4;
                } else {
                    long refused = characters(text, hostStart, hostEnd, iri, HOST);
                    if (refused != ACCEPTED) {
                        return refuse(text, from, to, iri, refusal, refused);
                    }
                    kind = Iri.Host.Kind.REG_NAME;
                }
                hostFrom = hostStart;
                hostTo = hostEnd;
            }
            if (hostEnd < authorityEnd) {
                portAt = hostEnd;
                for (int i = hostEnd + 1; i < authorityEnd; i++) {
                    if (!isDigit(Octets.at(text, i))) {
                        return refuse(text, from, to, iri, refusal, refusal(Reason.PORT, i, 0));
                    }
                }
            }
            at = authorityEnd;
        }
        int pathFrom = at;
        if (schemeEnd < 0 && hostFrom < 0) {
            int firstSegmentEnd = HostName.indexOf(text, '/', pathFrom, hierEnd);
            int colon = HostName.indexOf(text, ':', pathFrom, firstSegmentEnd < 0 ? hierEnd : firstSegmentEnd);
            if (colon >= 0) {
                return refuse(text, from, to, iri, refusal, refusal(Reason.COLON_IN_FIRST_SEGMENT, colon, 0));
            }
        }
        long refused = characters(text, pathFrom, hierEnd, iri, PATH);
        if (refused == ACCEPTED && queryAt >= 0) {
            refused = characters(text, queryAt + 1, afterQuery, iri, QUERY);
        }
        if (refused == ACCEPTED && fragmentAt >= 0) {
            refused = characters(text, fragmentAt + 1, to, iri, FRAGMENT);
        }
        if (refused != ACCEPTED) {
            return refuse(text, from, to, iri, refusal, refused);
        }
        if (refusal == WORDS) {
            return null;
        }
        Constraint broken = parser.judge(text, from, schemeEnd, fragmentAt >= 0);
        if (broken != null) {
            return refusal instanceof Answer<?> answer ? (T) answer.answer()
                    : ((IriRefusal<T>) refusal).constraint(Octets.of(text), from, to, broken, schemeEnd);
        }
        return value == Iri.NEW
                ? (T) Iri.build(text, from, to, schemeEnd, userinfoEnd, hostFrom, hostTo, kind, portAt, pathFrom,
                        queryAt, fragmentAt)
                : ((IriValue<T>) value).of(Octets.of(text), from, to, schemeEnd, userinfoEnd, hostFrom, hostTo, kind,
                        portAt, pathFrom, queryAt, fragmentAt);
    }

    @SuppressWarnings("unchecked")
    private static <T> T refuse(Object text, int from, int to, boolean iri, Object refusal, long refused) {
        if (!iri) {
            // RFC 3986 §2: a URI is US-ASCII throughout, so one character beyond it is said first, wherever it is.
            // Every check of the scan refuses one, so a reference the scan admits needs no pass looking for it.
            for (int i = from; i < to; i++) {
                if (Octets.at(text, i) > 0x7F) {
                    refused = refusal(Reason.NON_ASCII, i, 0);
                    break;
                }
            }
        }
        if (refusal == WORDS) {
            return (T) Long.valueOf(refused);
        }
        return refusal instanceof Answer<?> answer ? (T) answer.answer() : ((IriRefusal<T>) refusal).syntax(
                Octets.of(text), from, to, REASONS[reason(refused)], index(refused));
    }

    /** A refusal: the component a {@link Reason#CHARACTER} stands in above the reason above the index. */
    private static long refusal(Reason reason, int index, int component) {
        return (long) component << 40 | (long) reason.ordinal() << 32 | index & 0xFFFFFFFFL;
    }

    private static int reason(long refusal) {
        return (int) (refusal >>> 32) & 0xFF;
    }

    private static int index(long refusal) {
        return (int) refusal;
    }

    /**
     * The index of the {@code :} ending a scheme, or {@code -1} where the text has none: {@code ALPHA *( ALPHA /
     * DIGIT / "+" / "-" / "." )} and then {@code :}, before anything that ends the hierarchical part.
     */
    private static int schemeEnd(Object text, int from, int limit) {
        if (limit == from || !isAlpha(Octets.at(text, from))) {
            return -1;
        }
        int i = from + 1;
        while (i < limit && isSchemeChar(Octets.at(text, i))) {
            i++;
        }
        return i < limit && Octets.at(text, i) == ':' ? i : -1;
    }

    /**
     * {@code IPv6address / IPvFuture} between the brackets, which stay US-ASCII under either grammar: the refusal,
     * or the {@link Iri.Host.Kind} read, as its ordinal plus one negated.
     */
    private static long ipLiteral(Object text, int from, int to) {
        if (from < to && (Octets.at(text, from) | 0x20) == 'v') {
            int dot = HostName.indexOf(text, '.', from, to);
            boolean version = dot > from + 1;
            for (int i = from + 1; version && i < dot; i++) {
                version = isHex(Octets.at(text, i));
            }
            boolean tail = version && dot + 1 < to;
            for (int i = dot + 1; tail && i < to; i++) {
                char c = Octets.at(text, i);
                tail = isUnreserved(c) || SUB_DELIMS.indexOf(c) >= 0 || c == ':';
            }
            return tail ? -Iri.Host.Kind.IP_FUTURE.ordinal() - 1L : refusal(Reason.IP_FUTURE, from, 0);
        }
        return AddressGrammar.<Boolean>admitIpv6(text, from, to, to, -1, IPV6, null, null)
                ? -Iri.Host.Kind.IPV6.ordinal() - 1L : refusal(Reason.IPV6_ADDRESS, from, 0);
    }

    /**
     * Every character of {@code [from, to)} is unreserved, a sub-delimiter, one of the {@code component}'s own, or a
     * whole {@code pct-encoded} triplet -- with {@code ucschar} beside unreserved under the IRI grammar, and
     * {@code iprivate} in the query: {@link #ACCEPTED}, or the refusal. Under the URI grammar a character beyond ASCII
     * is refused, which {@link #refuse} words. Octets that are not well-formed UTF-8 are no {@code ucschar}.
     */
    private static long characters(Object text, int from, int to, boolean iri, int component) {
        long low = ADMITTED_LOW[component];
        long high = ADMITTED_HIGH[component];
        for (int i = from; i < to; ) {
            char c = Octets.at(text, i);
            if (c == '%') {
                if (i + 2 >= to || !isHex(Octets.at(text, i + 1)) || !isHex(Octets.at(text, i + 2))) {
                    return refusal(Reason.PERCENT_ENCODING, i, 0);
                }
                i += 3;
                continue;
            }
            if (c < 0x80) {
                if (((c < 64 ? low : high) >>> c & 1L) == 0) {
                    return refusal(Reason.CHARACTER, i, component);
                }
                i++;
                continue;
            }
            if (!iri) {
                return refusal(Reason.NON_ASCII, i, 0);
            }
            int codePoint = codePoint(text, i, to);
            if (!isUcschar(codePoint) && !(component == QUERY && isIprivate(codePoint))) {
                return refusal(isIprivate(codePoint) ? Reason.PRIVATE_USE : Reason.NOT_UCSCHAR, i, 0);
            }
            i += text instanceof byte[] ? Octets.length(codePoint) : Character.charCount(codePoint);
        }
        return ACCEPTED;
    }

    /** The code point at {@code index}, within {@code to}: a lone surrogate as itself, and ill-formed octets as -1. */
    private static int codePoint(Object text, int index, int to) {
        if (text instanceof byte[] octets) {
            return Octets.codePoint(octets, index, to);
        }
        CharSequence sequence = (CharSequence) text;
        char c = sequence.charAt(index);
        if (Character.isHighSurrogate(c) && index + 1 < to && Character.isLowSurrogate(sequence.charAt(index + 1))) {
            return Character.toCodePoint(c, sequence.charAt(index + 1));
        }
        return c;
    }

    /** RFC 3987 §2.2's {@code ucschar}: the BMP's letters and marks, then each supplementary plane but the last two. */
    static boolean isUcschar(int c) {
        if (c >= 0xA0 && c <= 0xD7FF || c >= 0xF900 && c <= 0xFDCF || c >= 0xFDF0 && c <= 0xFFEF) {
            return true;
        }
        int plane = c >>> 16;
        return plane >= 1 && plane <= 14 && (c & 0xFFFF) <= 0xFFFD && (plane != 14 || c >= 0xE1000);
    }

    /** RFC 3987 §2.2's {@code iprivate}: the private-use area and planes 15 and 16. */
    static boolean isIprivate(int c) {
        return c >= 0xE000 && c <= 0xF8FF || c >= 0xF0000 && (c & 0xFFFF) <= 0xFFFD;
    }

    private static boolean isUnreserved(char c) {
        return isAlpha(c) || isDigit(c) || c == '-' || c == '.' || c == '_' || c == '~';
    }

    private static boolean isSchemeChar(char c) {
        return isAlpha(c) || isDigit(c) || c == '+' || c == '-' || c == '.';
    }

    private static boolean isAlpha(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z';
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isHex(char c) {
        return isDigit(c) || c >= 'a' && c <= 'f' || c >= 'A' && c <= 'F';
    }

    /**
     * What is wrong with {@code text} over {@code [from, to)}, which {@code grammar} refuses with {@code reason} at
     * {@code index}: the sentence {@link IriSyntaxException#detail()} holds, every part of which the text and the
     * index recover.
     *
     * @throws IllegalArgumentException if the grammar does not refuse the text so
     */
    static String detail(Object text, int from, int to, Iri.Grammar grammar, Reason reason, int index) {
        Object refused = read(text, from, to, grammar == Iri.Grammar.IRI ? IriReferenceParser.IRI_REFERENCE
                : IriReferenceParser.URI_REFERENCE, null, WORDS);
        if (!(refused instanceof Long packed) || REASONS[reason(packed)] != reason || index(packed) != index) {
            throw new IllegalArgumentException(Quoting.quote(Octets.string(text, from, to)) + " is not "
                    + "refused as " + reason + " at index " + index + " under the " + grammar + " grammar");
        }
        int i = index;
        return switch (reason) {
            case NON_ASCII -> "has U+" + hex(codePointAt(text, i, to)) + " at index " + i + ", beyond the US-ASCII of "
                    + "a URI (RFC 3986 §2)";
            case CHARACTER -> at(text, i, to) + ", which " + (grammar == Iri.Grammar.IRI ? "an IRI" : "a URI")
                    + " may not hold in " + COMPONENTS[(int) (packed >>> 40)];
            case PERCENT_ENCODING -> "has a '%' at index " + i + " not followed by two hex digits";
            case PRIVATE_USE -> "has U+" + hex(codePointAt(text, i, to)) + " at index " + i + ", a private-use "
                    + "character RFC 3987 admits only in the query";
            case NOT_UCSCHAR -> "has U+" + hex(codePointAt(text, i, to)) + " at index " + i + ", which RFC 3987 admits "
                    + "nowhere in an IRI";
            case UNCLOSED_IP_LITERAL -> "has an IP literal opened at index " + i + " and never closed";
            case AFTER_IP_LITERAL -> at(text, i, to) + ", where only a port may follow an IP literal";
            // An IP literal is refused at its first character, and runs to the first ']' after its '['.
            case IPV6_ADDRESS -> "has " + Quoting.quote("[" + Octets.string(text, i, HostName.indexOf(text, ']', i, to))
                    + "]") + ", which is not an IPv6 address (RFC 3986 §3.2.2)";
            case IP_FUTURE -> "has " + Quoting.quote("[" + Octets.string(text, i, HostName.indexOf(text, ']', i, to))
                    + "]") + ", which is not an IPvFuture literal (RFC 3986 §3.2.2)";
            case PORT -> at(text, i, to) + " in the port, which is digits only";
            case COLON_IN_FIRST_SEGMENT -> "has ':' at index " + i + " in its first segment, which a relative "
                    + "reference may not hold (RFC 3986 §4.2) and a scheme may not precede";
        };
    }

    /** The code point at {@code index} as a refusal names it: ill-formed octets as U+FFFD. */
    private static int codePointAt(Object text, int index, int to) {
        int codePoint = codePoint(text, index, to);
        return codePoint < 0 ? 0xFFFD : codePoint;
    }

    private static String at(Object text, int i, int to) {
        return "has " + Quoting.quote(Character.toString(codePointAt(text, i, to))) + " at index " + i;
    }

    private static String hex(int c) {
        return String.format("%04X", c);
    }
}
