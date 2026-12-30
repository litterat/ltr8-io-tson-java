package io.ltr8.tson.internet;

import io.ltr8.internet.Iri;
import io.ltr8.internet.IriConstraintException.Constraint;
import io.ltr8.internet.IriFormat;
import io.ltr8.internet.IriSyntaxException.Reason;
import io.ltr8.internet.JavaUriConversionException;
import io.ltr8.tson.base.diagnostics.IriDiagnostics;
import io.ltr8.tson.internet.schema.UriType;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.LengthRefusal;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.unicode.identifier.Normalization;
import io.ltr8.unicode.units.Quote;
import java.net.URI;

/**
 * net.tn's {@code uri_type} as the atom held in a definition's place: its natural type {@link Iri}, the text as
 * written, and {@code java.net.URI}, which holds a reference as {@link Iri#toJavaUri} converts it.
 *
 * <p>{@code schemes}, {@code refuse_relative} and {@code refuse_fragment} are the format's options of those names.
 * The {@code text_type} facets are judged beside the format,
 * after the reference's, on the text in the type's form ({@link TextFacets}), and the format's own maximum stands, a
 * text past it a refusal.
 *
 * <p>A {@code URI} that RFC 2396 holds and RFC 3986 does not write ({@code http://a:b/}) is refused on write as a read
 * of its text is; a reference {@code URI} cannot hold ({@code https://}) is refused at a {@code URI} read as a binding
 * failure, an {@link IllegalArgumentException}, its validity unchanged.
 */
public final class UriTypeConstructor extends AtomTypeConstructor<UriType, UriTypeConstructor.UriAtom> {

    private static final AtomMethods<UriAtom> METHODS = AtomMethods.stated(UriAtom.class)
            .atom(UriAtom.class, Iri.class);

    private UriTypeConstructor(AtomMethods<UriAtom> methods) {
        super(UriType.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<UriType, UriAtom> builder() {
        return builder(METHODS, UriTypeConstructor::new)
                .reads(String.class, UriTypeConstructor::readText)
                .reads(URI.class, UriTypeConstructor::readJavaUri)
                .writes(String.class, UriTypeConstructor::writeText)
                .writes(URI.class, UriTypeConstructor::writeJavaUri);
    }

    /** @throws IllegalStateException if {@code schemes} is empty, which coherence refuses */
    @Override
    public UriAtom construct(UriType definition) {
        IriFormat.Builder builder = IriFormat.builder().grammar(Iri.Grammar.URI)
                .refuseRelative(definition.refuseRelative()).refuseFragment(definition.refuseFragment())
                .readRefusal(Refusal.INSTANCE).writeRefusal(Refusal.INSTANCE);
        definition.schemes().ifPresent(builder::schemes);
        IriFormat format;
        try {
            format = builder.build();
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("a uri facet reached a reader without its coherence check", e);
        }
        TextFacets facets = TextFacets.of(definition.length(), definition.minLength(), definition.maxLength(),
                definition.pattern());
        return new UriAtom(definition, format, facets, methods());
    }

    private static String readText(UriAtom atom, CharSequence text, int begin, int end) {
        atom.read(text, begin, end);
        return text.subSequence(begin, end).toString();
    }

    /**
     * @throws IllegalArgumentException where {@code java.net.URI} cannot hold the reference, which is a value of the
     *         type all the same
     */
    private static URI readJavaUri(UriAtom atom, CharSequence text, int begin, int end) {
        try {
            return atom.read(text, begin, end).toJavaUri();
        } catch (JavaUriConversionException e) {
            throw new IllegalArgumentException("java.net.URI cannot hold it (" + e.reason() + ")", e);
        }
    }

    private static void writeText(UriAtom atom, StringBuilder sink, String text) {
        int at = sink.length();
        atom.format.write(sink, text);
        atom.facets.judgeWritten(sink, at, text);
    }

    /**
     * The text {@link Iri#fromJavaUri} reads {@code value} as, which reads back to an equal {@code URI}: the format's
     * read judges it, so a refused {@code URI} is worded as a read of its text.
     */
    private static void writeJavaUri(UriAtom atom, StringBuilder sink, URI value) {
        String text = Iri.fromJavaUri(value, atom.format).text();
        int at = sink.length();
        sink.append(text);
        atom.facets.judgeWritten(sink, at, text);
    }

    /** A URI's atom: its family's reads and writes, and those registered for its constructor beside them. */
    public static final class UriAtom extends RuntimeAtom<UriType, Iri> {

        private final IriFormat format;
        private final TextFacets facets;

        private UriAtom(UriType definition, IriFormat format, TextFacets facets, AtomMethods<UriAtom> methods) {
            this.format = format;
            this.facets = facets;
            super(definition, methods);
        }

        /**
         * The format this atom reads and writes through, its refusals installed, for a registered read or write. It
         * judges neither the normalization nor the {@code text_type} facets, which only this family's reads and
         * writes judge.
         */
        public IriFormat format() {
            return format;
        }

        @Override
        public Iri read(CharSequence text, int begin, int end) {
            // Normalization applies to a String alone (no apply(CharSequence, int, int)), and the facets judge one.
            String written = text.subSequence(begin, end).toString();
            Normalization form = definition().normalization();
            String value = form.apply(written);
            Iri read = format.readIri(WrittenText.of(written, value, form));
            facets.judge(value, written, form);
            return read;
        }

        @Override
        public void write(StringBuilder sink, Iri value) {
            int at = sink.length();
            format.write(sink, value);
            facets.judgeWritten(sink, at, value.text());
        }
    }

    /**
     * The format's refusals as this family's diagnostics, the one exception a refused text builds. A value written is
     * quoted by its text, in the words of a read of that text; a read's subject is the text as written
     * ({@link WrittenText}).
     */
    private enum Refusal implements IriFormat.ReadRefusal, IriFormat.WriteRefusal {
        INSTANCE;

        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, IriFormat format, Reason reason,
                int index) {
            String subject = WrittenText.subject(text, from, to);
            // A facet's refusal, and not the grammar's, is the type excluding a value that is one.
            if (reason == Reason.MISSING_SCHEME) {
                return new AtomValidationException(
                        subject + " has no scheme, and the type requires one", "an RFC 3986 URI");
            }
            if (reason == Reason.FRAGMENT) {
                return new AtomValidationException(subject + " has a fragment, which the type refuses", "no fragment");
            }
            // A character beyond US-ASCII makes the text an IRI (RFC 3987), which is iri_type's family, so the
            // refusal points at the other family rather than at the URI grammar; the library says it first.
            return new AtomParseException(reason == Reason.NON_ASCII
                    ? subject + " has U+" + String.format("%04X", Character.codePointAt(text, index)) + " at index "
                            + (index - from) + ", beyond the US-ASCII of a URI (RFC 3986 §2); an IRI is written !iri"
                    : subject + " is not a valid URI (RFC 3986): it " + IriDiagnostics.detail(text, from, to,
                            format.grammar(), reason, index), "a URI");
        }

        @Override
        public RuntimeException length(CharSequence text, int from, int to, IriFormat format, Constraint constraint,
                long count, long bound) {
            return LengthRefusal.of("uri", bound);
        }

        @Override
        public RuntimeException constraint(CharSequence text, int from, int to, IriFormat format,
                Constraint constraint, int schemeEnd) {
            String subject = WrittenText.subject(text, from, to);
            return switch (constraint) {
                case MIN_LENGTH, MAX_LENGTH -> new IllegalStateException(constraint + " reached a reference's "
                        + "constraint refusal, which the library answers through length");
                case SCHEMES -> {
                    String admitted = "scheme one of (" + String.join(", ", format.schemes().orElseThrow()) + ")";
                    yield new AtomValidationException(schemeEnd < 0
                            ? subject + " has no scheme, and the type admits " + admitted
                            : subject + " has scheme " + Quote.of(text.subSequence(from, schemeEnd).toString())
                                    + ", and the type admits " + admitted, admitted);
                }
            };
        }

        @Override
        public RuntimeException syntax(CharSequence text, IriFormat format, Reason reason, int index) {
            return syntax(text, 0, text.length(), format, reason, index);
        }

        @Override
        public RuntimeException length(IriFormat format, Constraint constraint, long count, long bound) {
            return LengthRefusal.of("uri", bound);
        }

        @Override
        public RuntimeException constraint(CharSequence text, IriFormat format, Constraint constraint,
                int schemeEnd) {
            return constraint(text, 0, text.length(), format, constraint, schemeEnd);
        }
    }
}
