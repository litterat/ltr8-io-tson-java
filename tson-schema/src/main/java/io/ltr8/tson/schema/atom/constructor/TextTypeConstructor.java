package io.ltr8.tson.schema.atom.constructor;

import io.ltr8.iregex.IRegex;
import io.ltr8.iregex.IRegexParserException;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.atom.TextRefusal;
import io.ltr8.tson.schema.unicode.TextType;
import io.ltr8.unicode.identifier.Normalization;
import io.ltr8.unicode.identifier.Unicode;
import io.ltr8.unicode.units.Quote;
import java.util.List;
import java.util.Optional;

/**
 * The kernel's {@code unicode.text_type} as the atom held in a definition's place: its natural type {@link String},
 * the text put into the type's {@code normalization} form, which the facets judge ([TSON-SCHEMA] §5.5), so a
 * {@code String} position is that value and never the text as given. No format reads it: the atom holds the compiled
 * pattern, and a refusal quotes the token as written and then the value it was read as.
 */
public final class TextTypeConstructor extends AtomTypeConstructor<TextType, TextTypeConstructor.TextAtom> {

    private static final AtomMethods<TextAtom> METHODS = AtomMethods.stated(TextAtom.class)
            .atom(TextAtom.class, String.class);

    private TextTypeConstructor(AtomMethods<TextAtom> methods) {
        super(TextType.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<TextType, TextAtom> builder() {
        return builder(METHODS, TextTypeConstructor::new);
    }

    /** @throws IllegalStateException if the pattern is no I-Regexp, which resolution refuses */
    @Override
    public TextAtom construct(TextType definition) {
        return new TextAtom(definition, compiled(definition.pattern()), methods());
    }

    /**
     * A {@code pattern} facet compiled once for every read.
     *
     * @throws IllegalStateException if it is no I-Regexp, which resolution refuses as the author's error
     */
    static Optional<IRegex> compiled(Optional<String> pattern) {
        try {
            return pattern.map(IRegex::parse);
        } catch (IRegexParserException refused) {
            throw new IllegalStateException("a pattern reached a reader without its resolution's check", refused);
        }
    }

    /** Refuses {@code value} unless it is in {@code form}, which every value read is put into. */
    static void inForm(Normalization form, String value) {
        if (!form.apply(value).equals(value)) {
            throw new AtomValidationException(Quote.of(value) + " is not in " + form
                    + " form, the form this type's values are in", "text in " + form);
        }
    }

    /**
     * {@code facets} over {@code value}, a value already in their form read from {@code written} under {@code form}, a
     * refusal naming it by {@link TextRefusal#subject}, which is built only where one is raised; {@code pattern} is
     * theirs, compiled. An identifier's atom runs its profile before them.
     */
    static void judge(TextType facets, Optional<IRegex> pattern, String value, String written, Normalization form) {
        TextRefusal.checkLengths(value, written, form, facets.length(), facets.minLength(), facets.maxLength());
        if (pattern.isPresent() && !pattern.get().matches(value)) {
            throw new AtomValidationException(TextRefusal.subject(written, value, form)
                    + " does not match the required pattern " + facets.pattern().orElseThrow(),
                    "matching " + facets.pattern().orElseThrow());
        }
        // Last: a member set names the whole value space, so the other facets hold vacuously beside it.
        // Asked only where there is a member set: normalizedMembers builds its list on every call.
        Optional<List<String>> members = facets.members().isPresent() ? facets.normalizedMembers() : Optional.empty();
        if (members.isPresent() && !members.get().contains(Unicode.nfc(value))) {
            throw new AtomValidationException(TextRefusal.subject(written, value, form)
                    + " is not a member of this type -- expected one of " + members.get(),
                    "one of (" + String.join(", ", members.get()) + ")");
        }
    }

    /** A text's atom: its public reads and writes, and those registered for its constructor beside them. */
    public static final class TextAtom extends RuntimeAtom<TextType, String> {

        private final Optional<IRegex> pattern;

        private TextAtom(TextType definition, Optional<IRegex> pattern, AtomMethods<TextAtom> methods) {
            this.pattern = pattern;
            super(definition, methods);
        }

        /** The value is a {@code String}, so the slice is taken as one, once, and judged as that. */
        @Override
        public String read(CharSequence text, int begin, int end) {
            String written = text.subSequence(begin, end).toString();
            String value = definition().normalization().apply(written);
            judge(definition(), pattern, value, written, definition().normalization());
            return value;
        }

        /** The value as it is, judged by nothing. */
        @Override
        public void write(StringBuilder sink, String value) {
            sink.append(value);
        }

        /**
         * A value is in the type's form, which no read can be refused for, since a read puts its text into it; the
         * facets then judge it as a read would.
         */
        @Override
        public void validate(String value) {
            inForm(definition().normalization(), value);
            judge(definition(), pattern, value, value, definition().normalization());
        }

        /** No comparison goes below NFC ([TSON-SCHEMA] §5.5), whatever the type's own form. */
        @Override
        protected Object key(String value) {
            return Unicode.nfc(value);
        }
    }
}
