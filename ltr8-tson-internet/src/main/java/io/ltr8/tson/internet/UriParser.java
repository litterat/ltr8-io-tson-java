package io.ltr8.tson.internet;

import io.ltr8.tson.schema.atom.AtomTypeParser;
import io.ltr8.internet.Iri;
import io.ltr8.internet.IriConstraintException;
import io.ltr8.internet.IriReferenceParser;
import io.ltr8.internet.IriSyntaxException;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.TextRefusal;
import io.ltr8.tson.base.WriteException;
import io.ltr8.tson.base.diagnostics.IriDiagnostics;
import io.ltr8.unicode.identifier.Normalization;
import io.ltr8.iregex.IRegex;
import io.ltr8.tson.internet.schema.UriType;
import io.ltr8.unicode.units.Quote;
import java.net.URI;
import java.util.List;
import java.util.Optional;

/**
 * Parses and validates against net.tn's {@code net.uri_type} constructor (§5.5's {@code uri} and
 * {@code uri_reference} atoms). Holds a {@link UriType} -- the pure constraint values -- rather than
 * declaring those fields itself.
 *
 * <p>A URI is US-ASCII (RFC 3986 §2); text with a character beyond it is refused, its refusal naming {@link
 * IriParser}, RFC 3987's family, which reads it.
 *
 * <p><b>The grammar is RFC 3986's own, through {@link Iri}</b>, and the value is the {@link Iri} it reads to: the
 * text as written, split into its components. {@code java.net.URI} implements RFC 2396 instead, which refuses
 * {@code https://} and {@code a:} and admits {@code http://a:b/}, so it is a binding target here and never the
 * judge: a component declared {@code URI} binds every value it can hold, and a value it cannot ({@code https://}) is
 * refused at that component as a binding failure, its validity unchanged.
 *
 * <p>{@code schemes}, {@code allow_relative} and {@code allow_fragment} are the options of an {@link
 * IriReferenceParser} built once from {@link #constraints()}, judged before the {@code text_type} facets, which stay
 * here because they are any text's.
 */
final class UriParser implements AtomTypeParser<Iri> {

    /** §5.5's built-in annotation name -- {@code !uri}. */
    public static final String TYPENAME = "uri";

    /** §5.5's built-in annotation name -- {@code !uri_reference}. */
    public static final String REFERENCE_TYPENAME = "uri_reference";

    /** {@code uri => !uri_reference ^ { allow_relative: false }} -- §5.5's {@code !uri}, which has a scheme. */
    public static final UriParser UNCONSTRAINED = new UriParser(UriType.URI);

    /** {@code uri_reference => !net.uri_type {}} -- §5.5's {@code !uri_reference}, a URI or a relative reference. */
    public static final UriParser REFERENCE = new UriParser(UriType.REFERENCE);

    private final UriType constraints;
    private final IriReferenceParser<Iri> parser;

    public UriParser(UriType constraints) {
        this.constraints = constraints;
        this.parser = parser(Iri.uriParser(), constraints, Iri.Grammar.URI);
    }

    /**
     * Every facet {@code uri_type} carries except {@code spec}, which §5.5 fixes per constructor --
     * every {@link UriParser} cites RFC 3986.
     */
    public UriParser(Optional<Long> minLength, Optional<Long> maxLength, Optional<Long> length,
                      Optional<String> pattern, Optional<List<String>> schemes, boolean allowRelative,
                      boolean allowFragment) {
        this(new UriType(UriType.SPEC, minLength, maxLength, length, pattern,
                Optional.empty(), schemes, allowRelative, allowFragment, Normalization.NONE));
    }

    public UriType constraints() {
        return constraints;
    }

    @Override
    public Iri read(String written) {
        String text = constraints.normalization().apply(written);
        Iri value = ReferenceRefusal.read(parser, written, text);
        checkTextFacets(constraints, text, TextRefusal.subject(written, text, constraints.normalization()));
        return value;
    }

    /** {@link #writable}: an {@link Iri} is a record any caller can build, and is written as the text it holds. */
    @Override
    public String write(Iri value) {
        return writable(value, Iri.Grammar.URI);
    }

    /**
     * {@link Iri}, {@code java.net.URI}, and the text it was written as. A {@code uri}'s wire form is text and an
     * {@link Iri} is that text, so a component holding the validated spelling loses nothing -- which is why §5.5's
     * own facets (length, pattern) are measured on the text. The value is read first: a target chooses the
     * representation, never the rules.
     *
     * <p><b>{@link java.net.URL} is deliberately absent.</b> It is not a narrowing: {@code URI.toURL()} is
     * partial over this family's value space -- a {@code urn:}, a relative reference and a bare fragment are
     * all valid here and none of them is a URL -- and which of the rest convert depends on the protocol
     * handlers a JVM happens to have, so one document would bind on one deployment and not another. Its
     * {@code equals} resolves host names as well, which would put blocking I/O inside the {@code equals} of
     * whatever record held one.
     */
    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        if (target == Iri.class) {
            return Optional.of(this);
        }
        if (target == URI.class) {
            return Optional.of(new JavaUriAtom(this, Iri.Grammar.URI));
        }
        if (AtomTypeParser.isTextTarget(target)) {
            return asWrittenText();
        }
        return Optional.empty();
    }

    /**
     * The parser {@code builder} makes, {@code constraints}' scheme and reference facets its options, and its refusal
     * the {@link ReferenceRefusal} of {@code grammar}, {@code builder}'s.
     */
    static IriReferenceParser<Iri> parser(IriReferenceParser.Builder<Iri> builder, UriType constraints,
            Iri.Grammar grammar) {
        builder = builder.reading(Iri::of, new ReferenceRefusal(constraints, grammar));
        constraints.schemes().ifPresent(builder::schemes);
        return builder.allowRelative(constraints.allowRelative()).allowFragment(constraints.allowFragment()).build();
    }

    /** {@code value}'s text, refused where {@code grammar} does not admit it -- shared with {@link IriParser}. */
    static String writable(Iri value, Iri.Grammar grammar) {
        try {
            return Iri.parse(value.text(), grammar).text();
        } catch (IriSyntaxException e) {
            throw unwritable(value.text(), grammar, e);
        }
    }

    /**
     * A value whose text {@code grammar} does not admit, which the encoding has nowhere to put -- shared with {@link
     * IriParser} and {@link JavaUriAtom}. A character beyond US-ASCII points at the IRI family, as {@link #read}'s
     * refusal does.
     */
    static WriteException unwritable(String text, Iri.Grammar grammar, IriSyntaxException refused) {
        boolean uri = grammar == Iri.Grammar.URI;
        return new WriteException(Quote.of(text) + " cannot be written as " + (uri ? "a URI (RFC 3986)"
                : "an IRI (RFC 3987)") + ": it " + IriDiagnostics.detail(text, 0, text.length(), grammar,
                refused.reason(), refused.index())
                + (uri && refused.reason() == IriSyntaxException.Reason.NON_ASCII ? "; an IRI is written !iri" : ""),
                refused);
    }

    /**
     * {@code refused}, of a reference whose scheme is {@code scheme} or null where it has none, worded as
     * {@code uri_type}'s facets -- shared with {@link IriParser}, whose facets are the same and mean the same.
     * {@code absolute} names the form a withdrawn {@code allow_relative} requires, for {@code expected}, and
     * {@code subject} the text as read ({@code TextRefusal.subject}).
     */
    static AtomValidationException refusal(IriConstraintException.Constraint refused, String scheme,
            UriType constraints, String subject, String absolute) {
        return switch (refused) {
            case MIN_LENGTH, MAX_LENGTH -> throw new IllegalStateException(refused + " reached a reference's "
                    + "constraint refusal, which the library answers through length");
            case ALLOW_RELATIVE -> new AtomValidationException(
                    subject + " is a relative reference, and the type requires a scheme", absolute);
            case SCHEMES -> {
                String admitted = "scheme one of (" + String.join(", ", constraints.schemes().orElseThrow()) + ")";
                yield new AtomValidationException(scheme == null
                        ? subject + " has no scheme, and the type admits " + admitted
                        : subject + " has scheme " + Quote.of(scheme) + ", and the type admits " + admitted,
                        admitted);
            }
            case ALLOW_FRAGMENT -> new AtomValidationException(subject + " has a fragment, which the type refuses",
                    "no fragment");
        };
    }

    /**
     * The {@code text_type} facets {@code uri_type} composes, measured on {@code text}, the value's text in the
     * type's form, and judged after the reference's own facets -- shared with {@link IriParser}.
     */
    static void checkTextFacets(UriType constraints, String text, String subject) {
        TextRefusal.checkLengths(text, subject, constraints.length(), constraints.minLength(),
                constraints.maxLength());
        // Pattern is I-Regexp (RFC 9485), matched via ltr8-iregex (linear-time, ReDoS-safe), not
        // java.util.regex; already validated well-formed at schema resolution (see RegexParser).
        constraints.pattern().ifPresent(p -> {
            if (!IRegex.parse(p).matches(text)) {
                throw new AtomValidationException(subject + " does not match the required pattern " + p,
                        "matching " + p);
            }
        });
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof UriParser that && constraints.equals(that.constraints);
    }

    @Override
    public int hashCode() {
        return constraints.hashCode();
    }

    @Override
    public String toString() {
        return "UriParser[constraints=" + constraints + "]";
    }
}
