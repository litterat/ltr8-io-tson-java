package io.ltr8.internet;

import io.ltr8.internet.IriSyntaxException.Reason;
import java.util.Optional;

/**
 * RFC 3986 Appendix A's {@code URI-reference}, and RFC 3987 §2.2's {@code IRI-reference} where {@link #iri} is set,
 * recognised in one left-to-right pass.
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
 * <p>A refusal is a value: {@link #reference()} answers null and keeps the reason and index, and only
 * {@link #refusal()} builds the exception and its sentence from them, so the forms that do not throw build neither.
 * Each step answers null or false where it refused, and its caller returns at once.
 */
final class IriGrammar {

    private static final String SUB_DELIMS = "!$&'()*+,;=";

    private final String text;
    private final boolean iri;
    private Reason refused;
    private int refusedAt;
    /** The component a {@link Reason#CHARACTER} refusal stands in. */
    private String refusedIn;

    IriGrammar(String text, boolean iri) {
        this.text = text;
        this.iri = iri;
    }

    /** The reference the text is, or null where the grammar refuses it, {@link #refusal()} then saying why. */
    Iri reference() {
        if (!iri) {
            // RFC 3986 §2: a URI is US-ASCII throughout, so one character beyond it is said first, wherever it is.
            for (int i = 0; i < text.length(); i++) {
                if (text.charAt(i) > 0x7F) {
                    return refuse(Reason.NON_ASCII, i);
                }
            }
        }
        int end = text.length();
        int fragmentAt = text.indexOf('#');
        int afterQuery = fragmentAt < 0 ? end : fragmentAt;
        int queryAt = text.indexOf('?');
        if (queryAt > afterQuery) {
            queryAt = -1;
        }
        int hierEnd = queryAt >= 0 ? queryAt : afterQuery;

        int schemeEnd = schemeEnd(hierEnd);
        Optional<String> scheme = schemeEnd < 0 ? Optional.empty() : Optional.of(text.substring(0, schemeEnd));
        int at = schemeEnd < 0 ? 0 : schemeEnd + 1;

        Optional<Iri.Authority> authority = Optional.empty();
        if (text.startsWith("//", at)) {
            int authorityEnd = text.indexOf('/', at + 2);
            authorityEnd = authorityEnd < 0 || authorityEnd > hierEnd ? hierEnd : authorityEnd;
            Iri.Authority read = authority(at + 2, authorityEnd);
            if (read == null) {
                return null;
            }
            authority = Optional.of(read);
            at = authorityEnd;
        }
        String path = path(at, hierEnd, scheme.isPresent(), authority.isPresent());
        if (path == null) {
            return null;
        }

        Optional<String> query = Optional.empty();
        if (queryAt >= 0) {
            if (!characters(queryAt + 1, afterQuery, ":@/?", true, "the query")) {
                return null;
            }
            query = Optional.of(text.substring(queryAt + 1, afterQuery));
        }
        Optional<String> fragment = Optional.empty();
        if (fragmentAt >= 0) {
            if (!characters(fragmentAt + 1, end, ":@/?", false, "the fragment")) {
                return null;
            }
            fragment = Optional.of(text.substring(fragmentAt + 1));
        }
        return new Iri(text, scheme, authority, path, query, fragment);
    }

    /**
     * The index of the {@code :} ending a scheme, or {@code -1} where the text has none: {@code ALPHA *( ALPHA /
     * DIGIT / "+" / "-" / "." )} and then {@code :}, before anything that ends the hierarchical part.
     */
    private int schemeEnd(int limit) {
        if (limit == 0 || !isAlpha(text.charAt(0))) {
            return -1;
        }
        int i = 1;
        while (i < limit && isSchemeChar(text.charAt(i))) {
            i++;
        }
        return i < limit && text.charAt(i) == ':' ? i : -1;
    }

    /** {@code [ userinfo "@" ] host [ ":" port ]} over {@code [from, to)}. */
    private Iri.Authority authority(int from, int to) {
        Optional<String> userinfo = Optional.empty();
        int hostFrom = from;
        int at = text.indexOf('@', from);
        if (at >= 0 && at < to) {
            if (!characters(from, at, ":", false, "the userinfo")) {
                return null;
            }
            userinfo = Optional.of(text.substring(from, at));
            hostFrom = at + 1;
        }
        Iri.Host host;
        int hostTo;
        if (hostFrom < to && text.charAt(hostFrom) == '[') {
            int close = text.indexOf(']', hostFrom);
            if (close < 0 || close >= to) {
                return refuse(Reason.UNCLOSED_IP_LITERAL, hostFrom);
            }
            host = ipLiteral(hostFrom + 1, close);
            if (host == null) {
                return null;
            }
            hostTo = close + 1;
            if (hostTo < to && text.charAt(hostTo) != ':') {
                return refuse(Reason.AFTER_IP_LITERAL, hostTo);
            }
        } else {
            int colon = text.indexOf(':', hostFrom);
            hostTo = colon >= 0 && colon < to ? colon : to;
            host = isIpv4(hostFrom, hostTo)
                    ? new Iri.Host(Iri.Host.Kind.IPV4, text.substring(hostFrom, hostTo))
                    : registeredName(hostFrom, hostTo);
            if (host == null) {
                return null;
            }
        }
        Optional<String> port = Optional.empty();
        if (hostTo < to) {
            for (int i = hostTo + 1; i < to; i++) {
                if (!isDigit(text.charAt(i))) {
                    return refuse(Reason.PORT, i);
                }
            }
            port = Optional.of(text.substring(hostTo + 1, to));
        }
        return new Iri.Authority(userinfo, host, port);
    }

    private Iri.Host registeredName(int from, int to) {
        return characters(from, to, "", false, "the host")
                ? new Iri.Host(Iri.Host.Kind.REG_NAME, text.substring(from, to)) : null;
    }

    /** {@code IPv6address / IPvFuture} between the brackets, which stay US-ASCII under either grammar. */
    private Iri.Host ipLiteral(int from, int to) {
        String literal = text.substring(from, to);
        if (!literal.isEmpty() && (literal.charAt(0) == 'v' || literal.charAt(0) == 'V')) {
            int dot = literal.indexOf('.');
            boolean version = dot > 1;
            for (int i = 1; version && i < dot; i++) {
                version = isHex(literal.charAt(i));
            }
            boolean tail = version && dot + 1 < literal.length();
            for (int i = dot + 1; tail && i < literal.length(); i++) {
                char c = literal.charAt(i);
                tail = isUnreserved(c) || SUB_DELIMS.indexOf(c) >= 0 || c == ':';
            }
            if (!tail) {
                return refuse(Reason.IP_FUTURE, from);
            }
            return new Iri.Host(Iri.Host.Kind.IP_FUTURE, literal);
        }
        if (!InternetAddress.isIpv6(literal)) {
            return refuse(Reason.IPV6_ADDRESS, from);
        }
        return new Iri.Host(Iri.Host.Kind.IPV6, literal);
    }

    /**
     * The path over {@code [from, to)}, by the production its context selects: {@code path-abempty} after an
     * authority, and otherwise absolute, rootless or empty -- with {@code path-noscheme}'s rule that a relative
     * reference's first segment holds no {@code :}, which is what keeps it from reading as a scheme.
     */
    private String path(int from, int to, boolean hasScheme, boolean hasAuthority) {
        if (!hasScheme && !hasAuthority) {
            int firstSegmentEnd = text.indexOf('/', from);
            firstSegmentEnd = firstSegmentEnd < 0 || firstSegmentEnd > to ? to : firstSegmentEnd;
            int colon = text.indexOf(':', from);
            if (colon >= 0 && colon < firstSegmentEnd) {
                return refuse(Reason.COLON_IN_FIRST_SEGMENT, colon);
            }
        }
        return characters(from, to, ":@/", false, "the path") ? text.substring(from, to) : null;
    }

    /**
     * Every character of {@code [from, to)} is unreserved, a sub-delimiter, one of {@code extra}, or a whole {@code
     * pct-encoded} triplet -- with {@code ucschar} beside unreserved under the IRI grammar, and {@code iprivate}
     * where {@code privateUse} says the component is the query. False where one is not, the refusal kept.
     */
    private boolean characters(int from, int to, String extra, boolean privateUse, String component) {
        for (int i = from; i < to; ) {
            int c = text.codePointAt(i);
            if (c == '%') {
                if (i + 2 >= to || !isHex(text.charAt(i + 1)) || !isHex(text.charAt(i + 2))) {
                    refuse(Reason.PERCENT_ENCODING, i);
                    return false;
                }
                i += 3;
                continue;
            }
            if (c < 0x80) {
                if (!isUnreserved((char) c) && SUB_DELIMS.indexOf(c) < 0 && extra.indexOf(c) < 0) {
                    refusedIn = component;
                    refuse(Reason.CHARACTER, i);
                    return false;
                }
            } else if (!isUcschar(c) && !(privateUse && isIprivate(c))) {
                refuse(isIprivate(c) ? Reason.PRIVATE_USE : Reason.NOT_UCSCHAR, i);
                return false;
            }
            i += Character.charCount(c);
        }
        return true;
    }

    /** RFC 3986's {@code IPv4address}, by {@link InternetAddress}'s grammar, which the IPv4 family shares. */
    private boolean isIpv4(int from, int to) {
        return AddressGrammar.ipv4(text, from, to, null, 0) == AddressGrammar.ACCEPTED;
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

    private static String hex(int c) {
        return String.format("%04X", c);
    }

    private String at(int i) {
        return "has '" + Character.toString(text.codePointAt(i)) + "' at index " + i;
    }

    /** Keeps the refusal, and answers null for the step that made it to return. */
    private <T> T refuse(Reason reason, int index) {
        this.refused = reason;
        this.refusedAt = index;
        return null;
    }

    /** The refusal {@link #reference()} kept, as the exception the throwing form raises. */
    IriSyntaxException refusal() {
        return new IriSyntaxException(refused, refusedAt, detail(), text);
    }

    /** The refusal's sentence, every part of which the text and the index recover. */
    private String detail() {
        int i = refusedAt;
        return switch (refused) {
            case NON_ASCII -> "has U+" + hex(text.codePointAt(i)) + " at index " + i + ", beyond the US-ASCII of a URI "
                    + "(RFC 3986 §2)";
            case CHARACTER -> at(i) + ", which " + (iri ? "an IRI" : "a URI") + " may not hold in " + refusedIn;
            case PERCENT_ENCODING -> "has a '%' at index " + i + " not followed by two hex digits";
            case PRIVATE_USE -> "has U+" + hex(text.codePointAt(i)) + " at index " + i + ", a private-use character "
                    + "RFC 3987 admits only in the query";
            case NOT_UCSCHAR -> "has U+" + hex(text.codePointAt(i)) + " at index " + i + ", which RFC 3987 admits "
                    + "nowhere in an IRI";
            case UNCLOSED_IP_LITERAL -> "has an IP literal opened at index " + i + " and never closed";
            case AFTER_IP_LITERAL -> at(i) + ", where only a port may follow an IP literal";
            // An IP literal is refused at its first character, and runs to the first ']' after its '['.
            case IPV6_ADDRESS -> "has '[" + text.substring(i, text.indexOf(']', i)) + "]', which is not an IPv6 "
                    + "address (RFC 3986 §3.2.2)";
            case IP_FUTURE -> "has '[" + text.substring(i, text.indexOf(']', i)) + "]', which is not an IPvFuture "
                    + "literal (RFC 3986 §3.2.2)";
            case PORT -> at(i) + " in the port, which is digits only";
            case COLON_IN_FIRST_SEGMENT -> "has ':' at index " + i + " in its first segment, which a relative "
                    + "reference may not hold (RFC 3986 §4.2) and a scheme may not precede";
        };
    }
}
