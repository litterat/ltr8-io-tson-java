package io.ltr8.tson.schema.atom.constructor;

import io.ltr8.iregex.IRegex;
import io.ltr8.iregex.IRegexConstraintException;
import io.ltr8.iregex.IRegexLimitException;
import io.ltr8.iregex.IRegexParserException;
import io.ltr8.iregex.IRegexSyntaxException;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.LengthRefusal;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.schema.unicode.RegexType;
import io.ltr8.tson.schema.unicode.TextType;
import io.ltr8.unicode.identifier.Unicode;
import io.ltr8.unicode.units.Quote;
import java.util.Optional;

/**
 * The kernel's {@code unicode.regex_type} as the atom held in a definition's place: its natural type {@link String},
 * the pattern's own source text, which the {@code text_type} facets judge as a text's and which must then be an
 * I-Regexp (RFC 9485), validated through {@code ltr8-iregex}. The parsed form is discarded once it passes.
 */
public final class RegexTypeConstructor extends AtomTypeConstructor<RegexType, RegexTypeConstructor.RegexAtom> {

    private static final AtomMethods<RegexAtom> METHODS = AtomMethods.stated(RegexAtom.class)
            .atom(RegexAtom.class, String.class);

    private RegexTypeConstructor(AtomMethods<RegexAtom> methods) {
        super(RegexType.class, methods);
    }

    /**
     * A pattern past one of {@code ltr8-iregex}'s limits may be an I-Regexp another processor reads, so it is no
     * verdict: refused as [TSON-DATA] §9.1's limits are, though §9.1 says a regular expression is none
     * (SPEC-FEEDBACK.md #21).
     */
    private static LimitExceededException limit(IRegexLimitException refused) {
        int bound = refused.bound();
        String counted = switch (refused.limit()) {
            case EXPANSION -> " instructions expanded";
            case NESTING -> " groups open at once";
            case QUANTITY -> " as a quantifier's count";
        };
        return new LimitExceededException("a regex past what this processor reads (" + refused.description()
                + ", at most " + bound + counted + "); the document is not being judged", bound,
                "at most " + bound + counted, "more than " + bound + counted, null);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<RegexType, RegexAtom> builder() {
        return builder(METHODS, RegexTypeConstructor::new);
    }

    /** @throws IllegalStateException if the {@code pattern} facet is no I-Regexp, which resolution refuses */
    @Override
    public RegexAtom construct(RegexType definition) {
        TextType facets = definition.textConstraints();
        return new RegexAtom(definition, facets, TextTypeConstructor.compiled(facets.pattern()), methods());
    }

    /** A regex's atom: its public reads and writes, and those registered for its constructor beside them. */
    public static final class RegexAtom extends RuntimeAtom<RegexType, String> {

        private final TextType facets;
        private final Optional<IRegex> pattern;

        private RegexAtom(RegexType definition, TextType facets, Optional<IRegex> pattern,
                AtomMethods<RegexAtom> methods) {
            this.facets = facets;
            this.pattern = pattern;
            super(definition, methods);
        }

        /** The value is a {@code String} in the facets' form, so the slice is taken as one, once, and parsed as that. */
        @Override
        public String read(CharSequence text, int begin, int end) {
            String written = text.subSequence(begin, end).toString();
            String value = facets.normalization().apply(written);
            TextTypeConstructor.judge(facets, pattern, value, written, facets.normalization());
            try {
                IRegex.parse(value);
            } catch (IRegexParserException e) {
                throw switch (e) {
                    case IRegexSyntaxException syntax -> new AtomParseException(Quote.of(written)
                            + " is not a valid I-Regexp (RFC 9485): " + syntax.getMessage(), "an I-Regexp pattern");
                    case IRegexConstraintException length -> LengthRefusal.of("regex", length.bound());
                    case IRegexLimitException limit -> limit(limit);
                };
            }
            return value;
        }

        /** The pattern as it is, judged by nothing. */
        @Override
        public void write(StringBuilder sink, String value) {
            sink.append(value);
        }

        /** A value is in the type's form, and is then judged as a read of it is. */
        @Override
        public void validate(String value) {
            TextTypeConstructor.inForm(facets.normalization(), value);
            read(value);
        }

        /** No comparison goes below NFC ([TSON-SCHEMA] §5.5), whatever the type's own form. */
        @Override
        protected Object key(String value) {
            return Unicode.nfc(value);
        }
    }
}
