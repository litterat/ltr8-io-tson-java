package io.ltr8.tson.internet;

import io.ltr8.tson.schema.atom.LengthRefusal;
import io.ltr8.internet.Iri;
import io.ltr8.internet.IriConstraintException;
import io.ltr8.internet.IriReferenceParser;
import io.ltr8.internet.IriRefusal;
import io.ltr8.internet.IriSyntaxException;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.TextRefusal;
import io.ltr8.tson.base.diagnostics.IriDiagnostics;
import io.ltr8.tson.internet.schema.UriType;

/**
 * A reference's refusal as {@link UriParser}'s or {@link IriParser}'s diagnostic, the one exception a refused text
 * builds. It is bound once to the parser, so the text written before the type's normalization, which names the
 * subject, reaches it as the text read, {@link Written}.
 */
record ReferenceRefusal(UriType constraints, Iri.Grammar grammar) implements IriRefusal<Iri> {

    /** The reference {@code text} is, {@code written} before the type's normalization. */
    static Iri read(IriReferenceParser<Iri> parser, String written, String text) {
        return parser.parse(written.equals(text) ? text : new Written(written, text));
    }

    /**
     * The text read, carrying the text written, which only a refusal consults. A value built from it holds the text
     * read, as one built from the {@code String} would.
     */
    private record Written(String written, String read) implements CharSequence {

        @Override
        public int length() {
            return read.length();
        }

        @Override
        public char charAt(int index) {
            return read.charAt(index);
        }

        @Override
        public CharSequence subSequence(int from, int to) {
            return read.subSequence(from, to);
        }

        @Override
        public String toString() {
            return read;
        }
    }

    @Override
    public Iri syntax(CharSequence text, int from, int to, IriSyntaxException.Reason reason, int index) {
        String read = text.toString();
        String subject = subject(text);
        if (grammar == Iri.Grammar.IRI) {
            throw new AtomParseException(subject + " is not a valid IRI (RFC 3987): it " + IriDiagnostics.detail(
                    text, from, to, grammar, reason, index), "an IRI");
        }
        // A character beyond US-ASCII makes the text an IRI (RFC 3987), which is iri_type's family, so the refusal
        // points at the other family rather than at the URI grammar; the library says it first.
        throw new AtomParseException(reason == IriSyntaxException.Reason.NON_ASCII
                ? subject + " has U+" + String.format("%04X", read.codePointAt(index)) + " at index " + index
                        + ", beyond the US-ASCII of a URI (RFC 3986 §2); an IRI is written !iri"
                : subject + " is not a valid URI (RFC 3986): it " + IriDiagnostics.detail(text, from, to, grammar,
                        reason, index), "a URI");
    }

    /** The library's default maximum: the type's own length facets are judged on the text after the read. */
    @Override
    public Iri length(CharSequence text, int from, int to, IriConstraintException.Constraint constraint, int bound) {
        throw LengthRefusal.of(grammar == Iri.Grammar.IRI ? "iri" : "uri", bound);
    }

    @Override
    public Iri constraint(CharSequence text, int from, int to, IriConstraintException.Constraint constraint,
            int schemeEnd) {
        throw UriParser.refusal(constraint, schemeEnd < 0 ? null : text.subSequence(from, schemeEnd).toString(),
                constraints, subject(text), grammar == Iri.Grammar.IRI ? "an RFC 3987 IRI"
                        : "an RFC 3986 URI");
    }

    private String subject(CharSequence text) {
        String read = text.toString();
        return TextRefusal.subject(text instanceof Written w ? w.written() : read, read, constraints.normalization());
    }
}
