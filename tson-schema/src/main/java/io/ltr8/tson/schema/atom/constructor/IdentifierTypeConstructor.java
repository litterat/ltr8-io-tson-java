package io.ltr8.tson.schema.atom.constructor;

import io.ltr8.iregex.IRegex;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.base.diagnostics.IdentifierDiagnostics;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.LengthRefusal;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.atom.TextRefusal;
import io.ltr8.tson.schema.unicode.IdentifierType;
import io.ltr8.tson.schema.unicode.TextType;
import io.ltr8.unicode.identifier.IdentifierConstraintException.Constraint;
import io.ltr8.unicode.identifier.IdentifierFormat;
import io.ltr8.unicode.identifier.IdentifierLimitException.Limit;
import io.ltr8.unicode.identifier.IdentifierProfile;
import io.ltr8.unicode.identifier.Unicode;
import io.ltr8.unicode.identifier.Violation;
import java.util.Optional;

/**
 * The kernel's {@code unicode.identifier_type} as the atom held in a definition's place: its natural type
 * {@link String}, the identifier in the profile's normalization form, which the format answers, and the text facets
 * then judge it ([TSON-SCHEMA] §5.5), so a {@code String} position is the value and never the text as given.
 */
public final class IdentifierTypeConstructor
        extends AtomTypeConstructor<IdentifierType, IdentifierTypeConstructor.IdentifierAtom> {

    /** The one grammar {@code expected} fragment this reports, per {@code AtomTypeException}'s vocabulary. */
    private static final String EXPECTED = "an identifier";

    /** A name is not bounded short of the library's ceiling here. */
    private static final long MAX_LENGTH = IdentifierFormat.STANDARD.maxLengthCeiling();

    private static final AtomMethods<IdentifierAtom> METHODS = AtomMethods.stated(IdentifierAtom.class)
            .atom(IdentifierAtom.class, String.class);

    private IdentifierTypeConstructor(AtomMethods<IdentifierAtom> methods) {
        super(IdentifierType.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<IdentifierType, IdentifierAtom> builder() {
        return builder(METHODS, IdentifierTypeConstructor::new);
    }

    /**
     * @throws IllegalStateException if the profile facets make an incoherent profile, which coherence refuses, or the
     *         pattern is no I-Regexp, which resolution refuses
     */
    @Override
    public IdentifierAtom construct(IdentifierType definition) {
        IdentifierProfile profile;
        try {
            profile = definition.profile();
        } catch (IllegalArgumentException incoherent) {
            throw new IllegalStateException("an identifier profile reached a reader without its coherence check",
                    incoherent);
        }
        IdentifierFormat format = IdentifierFormat.builder().profile(profile).maxLength(MAX_LENGTH)
                .readRefusal(Refusal.INSTANCE).build();
        TextType facets = definition.textConstraints();
        return new IdentifierAtom(definition, format, facets, TextTypeConstructor.compiled(facets.pattern()),
                methods());
    }

    /** An identifier's atom: its public reads and writes, and those registered for its constructor beside them. */
    public static final class IdentifierAtom extends RuntimeAtom<IdentifierType, String> {

        private final IdentifierFormat format;
        private final TextType facets;
        private final Optional<IRegex> pattern;

        private IdentifierAtom(IdentifierType definition, IdentifierFormat format, TextType facets,
                Optional<IRegex> pattern, AtomMethods<IdentifierAtom> methods) {
            this.format = format;
            this.facets = facets;
            this.pattern = pattern;
            super(definition, methods);
        }

        /**
         * The format this atom reads through, its refusals installed, for a registered read or write. It judges
         * neither the type's form on a write nor the {@code text_type} facets, which only this atom's own reads and
         * writes judge.
         */
        public IdentifierFormat format() {
            return format;
        }

        /** The profile judges the value before the facets, so a facet is only ever asked of a name. */
        @Override
        public String read(CharSequence text, int begin, int end) {
            String value = format.readIdentifier(text, begin, end);
            TextTypeConstructor.judge(facets, pattern, value, text.subSequence(begin, end).toString(),
                    definition().normalization());
            return value;
        }

        /** A value judged as {@link #validate} judges it, and appended as it is. */
        @Override
        public void write(StringBuilder sink, String value) {
            validate(value);
            sink.append(value);
        }

        /**
         * A value is in the profile's form, which no read can be refused for, since a read puts its text into it;
         * the profile and the facets then judge it as a read of it would.
         */
        @Override
        public void validate(String value) {
            TextTypeConstructor.inForm(definition().normalization(), value);
            read(value);
        }

        /** No comparison goes below NFC ([TSON-SCHEMA] §5.5), whatever the profile's own form. */
        @Override
        protected Object key(String value) {
            return Unicode.nfc(value);
        }
    }

    /**
     * The format's refusals as this family's diagnostics: a name the profile refuses is a parse failure, which is this
     * position's answer rather than the profile's.
     */
    private enum Refusal implements IdentifierFormat.ReadRefusal {
        INSTANCE;

        /**
         * The value locates the character refused by its index in the value, so the value stays in its sentence; the
         * written spelling leads it wherever the form changed the text. A lone surrogate is refused before the form is
         * applied, with no value, and is located in the text.
         */
        @Override
        public RuntimeException syntax(CharSequence written, int from, int to, IdentifierFormat format,
                Violation.Rule rule, int index, Optional<String> value, int valueIndex) {
            String text = written.subSequence(from, to).toString();
            IdentifierProfile profile = format.profile();
            String why = value.isPresent()
                    ? IdentifierDiagnostics.refused(value.get(), rule, codePointAt(value.get(), valueIndex),
                            valueIndex, profile)
                    : IdentifierDiagnostics.refused(text, rule, codePointAt(text, index - from), index - from,
                            profile);
            return new AtomParseException(value.isEmpty() ? why
                    : TextRefusal.subject(text, value.get(), profile.normalization()) + ": " + why, EXPECTED);
        }

        /** The text facets' {@code min_length} is judged beside the format, which is given no {@code minLength}. */
        @Override
        public RuntimeException length(CharSequence written, int from, int to, IdentifierFormat format,
                Constraint constraint, long count, long bound) {
            return switch (constraint) {
                case MAX_LENGTH -> LengthRefusal.normalized("identifier", bound);
                case MIN_LENGTH -> new IllegalStateException("an identifier refused by a minLength it was not given");
            };
        }

        /**
         * A text past one of the library's limits may be a name another processor reads, so it is no verdict: refused
         * as [TSON-DATA] §9.1's limits are, though §9.1 states neither (SPEC-FEEDBACK.md #20).
         */
        @Override
        public RuntimeException limit(CharSequence written, int from, int to, IdentifierFormat format, Limit limit,
                long bound, int index) {
            String counted = switch (limit) {
                case INPUT_LENGTH -> " code points";
                case MARKS_IN_A_ROW -> " marks in a row";
            };
            return new LimitExceededException("an identifier past what this processor reads (at most " + bound
                    + counted + "); the document is not being judged", Math.toIntExact(bound),
                    "at most " + bound + counted, "more than " + bound + counted, null);
        }
    }

    /** The code point at {@code index}, or -1 past the end, where an empty name has none. */
    private static int codePointAt(String text, int index) {
        return index < text.length() ? text.codePointAt(index) : -1;
    }
}
