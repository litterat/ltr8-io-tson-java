package io.ltr8.tson.atom.parser;

import io.ltr8.internet.Iri;
import io.ltr8.internet.IriConstraintException;
import io.ltr8.internet.IriReferenceParser;
import io.ltr8.internet.IriSyntaxException;
import io.ltr8.tson.atom.AtomParseException;
import io.ltr8.tson.atom.AtomType;
import io.ltr8.tson.schema.net.IriType;
import java.net.URI;
import java.util.Optional;

/**
 * Parses and validates against the kernel's {@code iri_type} constructor (§5.5's {@code iri} and {@code
 * iri_reference} atoms), RFC 3987.
 *
 * <p><b>The grammar is RFC 3987's own, through {@link Iri}</b>: every character beyond US-ASCII is a {@code
 * ucschar}, or an {@code iprivate} inside the query, and the rest is RFC 3986's grammar. The facets are {@code
 * uri_type}'s and mean what they mean there ({@link UriParser}). RFC 3987 §4's bidirectional-text rules are a SHOULD
 * and are not checked.
 *
 * <p><b>The value is the {@link Iri}</b> -- the text as written, split into its components. {@code java.net.URI} is
 * a binding target, holding the value as {@link Iri#toJavaUri} converts it, and a value RFC 2396 cannot hold is
 * refused at a {@code URI} component as a binding failure, as {@link UriParser}'s is.
 */
public final class IriParser implements AtomTypeParser<Iri> {

    /** §5.5's built-in annotation name -- {@code !iri}. */
    public static final String TYPENAME = "iri";

    /** §5.5's built-in annotation name -- {@code !iri_reference}. */
    public static final String REFERENCE_TYPENAME = "iri_reference";

    /** {@code iri => !iri_reference ^ { allow_relative: false }} -- §5.5's {@code !iri}, which has a scheme. */
    public static final IriParser UNCONSTRAINED = new IriParser(IriType.IRI);

    /** {@code iri_reference => !net.iri_type {}} -- §5.5's {@code !iri_reference}, an IRI or a relative reference. */
    public static final IriParser REFERENCE = new IriParser(IriType.REFERENCE);

    /** {@link #REFERENCE} bound to {@code java.net.URI}, the reading a {@code URI} component gets. */
    public static final AtomType<?> REFERENCE_AS_JAVA_URI = REFERENCE.boundTo(URI.class).orElseThrow();

    private final IriType constraints;
    private final IriReferenceParser parser;

    public IriParser(IriType constraints) {
        this.constraints = constraints;
        this.parser = UriParser.parser(Iri.iriParser(), constraints.uriFacets());
    }

    public IriType constraints() {
        return constraints;
    }

    @Override
    public Iri read(String written) {
        String text = constraints.normalization().apply(written);
        String subject = TextParser.subject(written, text, constraints.normalization());
        Iri value;
        try {
            value = parser.parse(text);
        } catch (IriSyntaxException e) {
            throw new AtomParseException(subject + " is not a valid IRI (RFC 3987): it " + e.detail(), "an IRI");
        } catch (IriConstraintException e) {
            throw UriParser.refusal(e, constraints.uriFacets(), subject, "an RFC 3987 IRI");
        }
        UriParser.checkTextFacets(constraints.uriFacets(), text, subject);
        return value;
    }

    /** {@link UriParser#writable}, under RFC 3987's grammar. */
    @Override
    public String write(Iri value) {
        return UriParser.writable(value, Iri.Grammar.IRI);
    }

    /** {@link Iri}, {@code URI}, and the text it was written as -- {@link UriParser#boundTo}'s reasons, unchanged. */
    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        if (target == Iri.class) {
            return Optional.of(this);
        }
        if (target == URI.class) {
            return Optional.of(new JavaUriAtom(this, Iri.Grammar.IRI));
        }
        if (AtomTypeParser.isTextTarget(target)) {
            return asWrittenText();
        }
        return Optional.empty();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof IriParser that && constraints.equals(that.constraints);
    }

    @Override
    public int hashCode() {
        return constraints.hashCode();
    }

    @Override
    public String toString() {
        return "IriParser[constraints=" + constraints + "]";
    }
}
