package io.ltr8.tson.base.diagnostics;

import io.ltr8.internet.Iri;
import io.ltr8.internet.IriSyntaxException;
import io.ltr8.unicode.units.Quote;

/**
 * A reference {@code ltr8-internet} refuses as a URI or an IRI, in TSON's words: the character quoted or named by its
 * code point, with its index, and the component it stands in. The library's refusal holds a reason and an index and
 * nothing of the text, so the component and an IP literal's text are read back from the text, split as RFC 3986
 * §3 splits a reference.
 */
public final class IriDiagnostics {

    private IriDiagnostics() {
    }

    /**
     * What is wrong with {@code text} over {@code [from, to)}, which {@code grammar} refuses with {@code reason} at
     * {@code index}, an index into {@code text}.
     */
    public static String detail(CharSequence text, int from, int to, Iri.Grammar grammar,
                                IriSyntaxException.Reason reason, int index) {
        String reference = text.subSequence(from, to).toString();
        int i = index - from;
        return switch (reason) {
            case NON_ASCII -> "has U+" + hex(reference.codePointAt(i)) + " at index " + index
                    + ", beyond the US-ASCII of a URI (RFC 3986 §2)";
            case CHARACTER -> at(reference, i, index) + ", which " + (grammar == Iri.Grammar.IRI ? "an IRI" : "a URI")
                    + " may not hold in " + component(reference, i);
            case PERCENT_ENCODING -> "has a '%' at index " + index + " not followed by two hex digits";
            case PRIVATE_USE -> "has U+" + hex(reference.codePointAt(i)) + " at index " + index + ", a private-use "
                    + "character RFC 3987 admits only in the query";
            case NOT_UCSCHAR -> "has U+" + hex(reference.codePointAt(i)) + " at index " + index
                    + ", which RFC 3987 admits nowhere in an IRI";
            case UNCLOSED_IP_LITERAL -> "has an IP literal opened at index " + index + " and never closed";
            case AFTER_IP_LITERAL -> at(reference, i, index) + ", where only a port may follow an IP literal";
            case IPV6_ADDRESS -> "has " + literal(reference, i) + ", which is not an IPv6 address (RFC 3986 §3.2.2)";
            case IP_FUTURE -> "has " + literal(reference, i) + ", which is not an IPvFuture literal (RFC 3986 §3.2.2)";
            case PORT -> at(reference, i, index) + " in the port, which is digits only";
            case COLON_IN_FIRST_SEGMENT -> "has ':' at index " + index + " in its first segment, which a relative "
                    + "reference may not hold (RFC 3986 §4.2) and a scheme may not precede";
            // A minor version of the library may add a reason, and a consumer may resolve one newer than this.
            default -> "is refused as " + reason + " at index " + index;
        };
    }

    /** The IP literal an index inside its brackets falls in, brackets and all. */
    private static String literal(String reference, int i) {
        int close = reference.indexOf(']', i);
        return Quote.of("[" + reference.substring(i, close < 0 ? reference.length() : close) + "]");
    }

    /** The component {@code i} stands in: the fragment, the query, or within the hierarchical part. */
    private static String component(String reference, int i) {
        int fragmentAt = reference.indexOf('#');
        if (fragmentAt >= 0 && i > fragmentAt) {
            return "the fragment";
        }
        int afterQuery = fragmentAt < 0 ? reference.length() : fragmentAt;
        int question = reference.indexOf('?');
        int queryAt = question < afterQuery ? question : -1;
        if (queryAt >= 0 && i > queryAt) {
            return "the query";
        }
        int hierEnd = queryAt >= 0 ? queryAt : afterQuery;
        int schemeEnd = schemeEnd(reference, hierEnd);
        int at = schemeEnd < 0 ? 0 : schemeEnd + 1;
        if (reference.startsWith("//", at)) {
            int authorityEnd = reference.indexOf('/', at + 2);
            if (authorityEnd < 0 || authorityEnd > hierEnd) {
                authorityEnd = hierEnd;
            }
            if (i < authorityEnd) {
                int atSign = reference.indexOf('@', at + 2);
                return atSign >= 0 && atSign < authorityEnd && i < atSign ? "the userinfo" : "the host";
            }
        }
        return "the path";
    }

    private static int schemeEnd(String reference, int limit) {
        if (limit == 0 || !isAlpha(reference.charAt(0))) {
            return -1;
        }
        int i = 1;
        while (i < limit && isSchemeChar(reference.charAt(i))) {
            i++;
        }
        return i < limit && reference.charAt(i) == ':' ? i : -1;
    }

    private static boolean isAlpha(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z';
    }

    private static boolean isSchemeChar(char c) {
        return isAlpha(c) || c >= '0' && c <= '9' || c == '+' || c == '-' || c == '.';
    }

    private static String at(String reference, int i, int index) {
        return "has " + Quote.of(Character.toString(reference.codePointAt(i))) + " at index " + index;
    }

    private static String hex(int c) {
        return String.format("%04X", c);
    }
}
