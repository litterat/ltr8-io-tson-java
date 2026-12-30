package io.ltr8.tson.internet;

import io.ltr8.internet.Iri;
import io.ltr8.internet.IriConstraintException.Constraint;
import io.ltr8.internet.IriFormat;
import io.ltr8.internet.IriSyntaxException.Reason;
import io.ltr8.internet.JavaUriConversionException;
import io.ltr8.tson.base.diagnostics.IriDiagnostics;
import io.ltr8.tson.internet.schema.IriType;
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
 * net.tn's {@code iri_type} as the atom held in a definition's place: its natural type {@link Iri}, the text as
 * written, and {@code java.net.URI}, which holds a reference as {@link Iri#toJavaUri} converts it. Its facets are
 * {@code uri_type}'s and are judged as {@link UriTypeConstructor} judges them, under RFC 3987's grammar.
 *
 * <p>A {@code URI} is written as {@link Iri#fromJavaUri} reads it under RFC 3987, so one holding a character beyond
 * US-ASCII is written as that character, where its {@link URI#toASCIIString} would be another {@code URI}.
 */
public final class IriTypeConstructor extends AtomTypeConstructor<IriType, IriTypeConstructor.IriAtom> {

    private static final AtomMethods<IriAtom> METHODS = AtomMethods.stated(IriAtom.class)
            .atom(IriAtom.class, Iri.class);

    private IriTypeConstructor(AtomMethods<IriAtom> methods) {
        super(IriType.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<IriType, IriAtom> builder() {
        return builder(METHODS, IriTypeConstructor::new)
                .reads(String.class, IriTypeConstructor::readText)
                .reads(URI.class, IriTypeConstructor::readJavaUri)
                .writes(String.class, IriTypeConstructor::writeText)
                .writes(URI.class, IriTypeConstructor::writeJavaUri);
    }

    /** @throws IllegalStateException if {@code schemes} is empty, which coherence refuses */
    @Override
    public IriAtom construct(IriType definition) {
        IriFormat.Builder builder = IriFormat.builder().grammar(Iri.Grammar.IRI)
                .refuseRelative(definition.refuseRelative()).refuseFragment(definition.refuseFragment())
                .readRefusal(Refusal.INSTANCE).writeRefusal(Refusal.INSTANCE);
        definition.schemes().ifPresent(builder::schemes);
        IriFormat format;
        try {
            format = builder.build();
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("an iri facet reached a reader without its coherence check", e);
        }
        TextFacets facets = TextFacets.of(definition.length(), definition.minLength(), definition.maxLength(),
                definition.pattern());
        return new IriAtom(definition, format, facets, methods());
    }

    private static String readText(IriAtom atom, CharSequence text, int begin, int end) {
        atom.read(text, begin, end);
        return text.subSequence(begin, end).toString();
    }

    /**
     * @throws IllegalArgumentException where {@code java.net.URI} cannot hold the reference, which is a value of the
     *         type all the same
     */
    private static URI readJavaUri(IriAtom atom, CharSequence text, int begin, int end) {
        try {
            return atom.read(text, begin, end).toJavaUri();
        } catch (JavaUriConversionException e) {
            throw new IllegalArgumentException("java.net.URI cannot hold it (" + e.reason() + ")", e);
        }
    }

    private static void writeText(IriAtom atom, StringBuilder sink, String text) {
        int at = sink.length();
        atom.format.write(sink, text);
        atom.facets.judgeWritten(sink, at, text);
    }

    /**
     * The text {@link Iri#fromJavaUri} reads {@code value} as, which reads back to an equal {@code URI}: the format's
     * read judges it, so a refused {@code URI} is worded as a read of its text.
     */
    private static void writeJavaUri(IriAtom atom, StringBuilder sink, URI value) {
        String text = Iri.fromJavaUri(value, atom.format).text();
        int at = sink.length();
        sink.append(text);
        atom.facets.judgeWritten(sink, at, text);
    }

    /** An IRI's atom: its family's reads and writes, and those registered for its constructor beside them. */
    public static final class IriAtom extends RuntimeAtom<IriType, Iri> {

        private final IriFormat format;
        private final TextFacets facets;

        private IriAtom(IriType definition, IriFormat format, TextFacets facets, AtomMethods<IriAtom> methods) {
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
                        subject + " has no scheme, and the type requires one", "an RFC 3987 IRI");
            }
            if (reason == Reason.FRAGMENT) {
                return new AtomValidationException(subject + " has a fragment, which the type refuses", "no fragment");
            }
            return new AtomParseException(subject + " is not a valid IRI (RFC 3987): it "
                    + IriDiagnostics.detail(text, from, to, format.grammar(), reason, index), "an IRI");
        }

        @Override
        public RuntimeException length(CharSequence text, int from, int to, IriFormat format, Constraint constraint,
                long count, long bound) {
            return LengthRefusal.of("iri", bound);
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
            return LengthRefusal.of("iri", bound);
        }

        @Override
        public RuntimeException constraint(CharSequence text, IriFormat format, Constraint constraint,
                int schemeEnd) {
            return constraint(text, 0, text.length(), format, constraint, schemeEnd);
        }
    }
}
