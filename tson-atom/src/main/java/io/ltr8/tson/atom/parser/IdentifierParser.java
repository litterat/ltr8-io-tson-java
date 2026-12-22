package io.ltr8.tson.atom.parser;

import io.ltr8.tson.schema.atom.AtomTypeParser;
import io.ltr8.tson.schema.atom.LengthRefusal;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.atom.TextRefusal;
import io.ltr8.tson.atom.BuiltinTypeVocabulary;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.base.diagnostics.IdentifierDiagnostics;
import io.ltr8.tson.schema.unicode.IdentifierType;
import io.ltr8.unicode.identifier.IdentifierConstraintException.Constraint;
import io.ltr8.unicode.identifier.IdentifierLimitException.Limit;
import io.ltr8.unicode.identifier.IdentifierProfile;
import io.ltr8.unicode.identifier.IdentifierRefusal;
import io.ltr8.unicode.identifier.Violation;

import java.util.Optional;

/**
 * Parses and validates against the kernel's {@code identifier_type} constructor -- a UAX #31 identifier profile with
 * {@code text_type}'s facets inside it. The kernel's {@code meta.identifier} instance is the type of every naming position
 * in the series: type names and parameter names through the {@code meta.type_name}/{@code meta.param_name} roles, the
 * field names of a record that states no name type, and {@code enum}'s members, its {@code type}. Other instances name
 * an outside system's positions under that system's own profile.
 *
 * <p><b>The text is put into the {@code normalization} form, then the profile judges it, then the text
 * facets.</b> The value is the normalised text ([TSON-SCHEMA] §5.5), so the profile asks whether the
 * <em>value</em> is a name: under {@code NFKC_CASEFOLD}, a profile of lowercase letters admits
 * {@code Content-Type}. A name the profile refuses is a grammar violation whatever its facets say, so a
 * refinement's {@code pattern} or {@code members} is only ever asked of a well-formed name; the facets are
 * {@link TextParser}'s, applied to the same value.
 *
 * <p><b>The profile itself is {@link IdentifierProfile}'s</b>, beside the UCD tables it reads, and the read is the
 * library's {@link io.ltr8.unicode.identifier.IdentifierParser}, built once here so a read builds nothing. What is
 * here is only the atom: the rule that a name the profile refuses is a <em>parse</em> failure, which is this
 * position's answer rather than the profile's. Every other caller of the
 * profile -- the lexer's grammar, the schema parser, the resolver, the linker -- owes a different one, which is
 * why the check reports a violation and each caller decides what it becomes.
 *
 * <p>Not part of Part 1's published built-in vocabulary (§5) -- like {@link TextParser} and {@link EnumParser},
 * never registered in {@link BuiltinTypeVocabulary} and has no {@code TYPENAME} constant.
 */
public final class IdentifierParser implements AtomTypeParser<String> {

    /** {@code identifier => !unicode.identifier_type { continue_add: "-" }} -- [TSON-DATA] §7.7's identifier. */
    public static final IdentifierParser IDENTIFIER = new IdentifierParser(IdentifierType.IDENTIFIER);

    /** The one grammar {@code expected} fragment this reports, per {@code AtomTypeException}'s vocabulary. */
    private static final String EXPECTED = "an identifier";

    /** The library's greatest {@code maxLength}, of the value: a name is not bounded short of it here. */
    private static final int MAX_LENGTH = 2_048;

    private final IdentifierType constraints;
    private final IdentifierProfile profile;
    private final io.ltr8.unicode.identifier.IdentifierParser<String> parser;
    private final TextParser text;

    public IdentifierParser(IdentifierType constraints) {
        this.constraints = constraints;
        this.profile = constraints.profile();
        this.parser = io.ltr8.unicode.identifier.IdentifierParser.builder(profile).maxLength(MAX_LENGTH)
                .reading((written, from, to, name) -> name,
                        IdentifierRefusal.of(this::refused, IdentifierParser::tooLong, IdentifierParser::limit))
                .build();
        this.text = new TextParser(constraints.textConstraints());
    }

    /** The constraint values this parser reads against. */
    public IdentifierType constraints() {
        return constraints;
    }

    @Override
    public String read(String text) {
        String value = parser.parse(text);
        this.text.validate(value, TextRefusal.subject(text, value, constraints.normalization()));
        return value;
    }

    /**
     * The value locates the character refused by its index in the value, so the value stays in its sentence; the
     * written spelling leads it wherever the form changed the text. A lone surrogate is refused before the form is
     * applied, with no value, and is located in the text.
     */
    private String refused(CharSequence written, int from, int to, Violation.Rule rule, int index,
                           Optional<String> value, int valueIndex) {
        String text = written.toString();
        String why = value.isPresent()
                ? IdentifierDiagnostics.refused(value.get(), rule, codePointAt(value.get(), valueIndex), valueIndex,
                        profile)
                : IdentifierDiagnostics.refused(text, rule, codePointAt(text, index), index, profile);
        throw new AtomParseException(value.isEmpty() ? why
                : TextRefusal.subject(text, value.get(), constraints.normalization()) + ": " + why, EXPECTED);
    }

    /** The text facets' {@code min_length} is {@link TextParser}'s, so the library is given no {@code minLength}. */
    private static String tooLong(CharSequence written, int from, int to, Constraint constraint, int bound) {
        throw switch (constraint) {
            case MAX_LENGTH -> LengthRefusal.normalized("identifier", bound);
            case MIN_LENGTH -> new IllegalStateException("an identifier refused by a minLength it was not given");
        };
    }

    /**
     * A text past one of the library's limits may be a name another processor reads, so it is no verdict: refused as
     * [TSON-DATA] §9.1's limits are, though §9.1 states neither (SPEC-FEEDBACK.md #20).
     */
    private static String limit(CharSequence written, int from, int to, Limit limit, int bound, int index) {
        String counted = switch (limit) {
            case INPUT_LENGTH -> " code points";
            case MARKS_IN_A_ROW -> " marks in a row";
        };
        throw new LimitExceededException("an identifier past what this processor reads (at most " + bound + counted
                + "); the document is not being judged", bound, "at most " + bound + counted,
                "more than " + bound + counted, null);
    }

    /** The code point at {@code index}, or -1 past the end, where an empty name has none. */
    private static int codePointAt(String text, int index) {
        return index < text.length() ? text.codePointAt(index) : -1;
    }

    @Override
    public String write(String value) {
        return value;
    }

    /** This family already reads to text, so a string target is its own value and nothing else is. */
    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        return natural(String.class, target);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof IdentifierParser that && constraints.equals(that.constraints);
    }

    @Override
    public int hashCode() {
        return constraints.hashCode();
    }

    @Override
    public String toString() {
        return "IdentifierParser[" + constraints + "]";
    }
}
