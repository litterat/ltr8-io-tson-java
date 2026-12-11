package io.ltr8.tson.atom.parser;

import io.ltr8.internet.Iri;
import io.ltr8.internet.IriConstraintException;
import io.ltr8.internet.IriReader;
import io.ltr8.internet.IriReferenceParser;
import io.ltr8.internet.IriRefusal;
import io.ltr8.internet.IriSyntaxException;
import io.ltr8.tson.atom.AtomParseException;
import io.ltr8.tson.schema.net.UriType;
import io.ltr8.unicode.identifier.Normalization;

/**
 * A reference's refusal as {@link UriParser}'s or {@link IriParser}'s diagnostic, the one exception a refused text
 * builds. {@code written} is the text before the type's normalization, which names the subject, or null where the
 * type normalizes nothing and the text read is the text written: then one serves every read.
 */
record ReferenceRefusal(UriType constraints, Iri.Grammar grammar, String written) implements IriRefusal<Iri> {

    /** {@code parser} bound to its refusal, or null where the type normalizes and a read needs the text written. */
    static IriReader<Iri> bound(IriReferenceParser parser, UriType constraints, Iri.Grammar grammar) {
        return constraints.normalization() == Normalization.NONE
                ? parser.reader(Iri::of, new ReferenceRefusal(constraints, grammar, null)) : null;
    }

    /** The reference {@code text} is, read by {@code reader} where there is one and otherwise with a refusal. */
    static Iri read(IriReader<Iri> reader, IriReferenceParser parser, UriType constraints, Iri.Grammar grammar,
            String written, String text) {
        return reader != null ? reader.read(text)
                : parser.parse(text, Iri::of, new ReferenceRefusal(constraints, grammar, written));
    }

    @Override
    public Iri syntax(CharSequence text, int from, int to, IriSyntaxException.Reason reason, int index) {
        String read = text.toString();
        String subject = subject(read);
        if (grammar == Iri.Grammar.IRI) {
            throw new AtomParseException(subject + " is not a valid IRI (RFC 3987): it " + IriSyntaxException.detail(
                    text, from, to, grammar, reason, index), "an IRI");
        }
        // A character beyond US-ASCII makes the text an IRI (RFC 3987), which is iri_type's family, so the refusal
        // points at the other family rather than at the URI grammar; the library says it first.
        throw new AtomParseException(reason == IriSyntaxException.Reason.NON_ASCII
                ? subject + " has U+" + String.format("%04X", read.codePointAt(index)) + " at index " + index
                        + ", beyond the US-ASCII of a URI (RFC 3986 §2); an IRI is written !iri"
                : subject + " is not a valid URI (RFC 3986): it " + IriSyntaxException.detail(text, from, to, grammar,
                        reason, index), "a URI");
    }

    @Override
    public Iri constraint(CharSequence text, int from, int to, IriConstraintException.Constraint constraint,
            int schemeEnd) {
        throw UriParser.refusal(constraint, schemeEnd < 0 ? null : text.subSequence(from, schemeEnd).toString(),
                constraints, subject(text.toString()), grammar == Iri.Grammar.IRI ? "an RFC 3987 IRI"
                        : "an RFC 3986 URI");
    }

    private String subject(String read) {
        return TextParser.subject(written == null ? read : written, read, constraints.normalization());
    }
}
