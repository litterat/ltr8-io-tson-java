package io.ltr8.tson.atom.parser;

import io.ltr8.tson.atom.AtomParseException;
import io.ltr8.tson.atom.AtomType;
import io.ltr8.tson.atom.BuiltinTypeVocabulary;
import io.ltr8.unicode.identifier.IdentifierProfile;
import io.ltr8.tson.schema.unicode.IdentifierType;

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
 * <p><b>The profile itself is {@link IdentifierProfile}'s</b>, beside the UCD tables it reads, built once here
 * so a read builds nothing. What is here is only the atom: the rule that a name the profile refuses is a
 * <em>parse</em> failure, which is this position's answer rather than the profile's. Every other caller of the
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

    private final IdentifierType constraints;
    private final IdentifierProfile profile;
    private final TextParser text;

    public IdentifierParser(IdentifierType constraints) {
        this.constraints = constraints;
        this.profile = constraints.profile();
        this.text = new TextParser(constraints.textConstraints());
    }

    /** The constraint values this parser reads against. */
    public IdentifierType constraints() {
        return constraints;
    }

    @Override
    public String read(String text) {
        String value = constraints.normalization().apply(text);
        String subject = TextParser.subject(text, value, constraints.normalization());
        var violation = profile.violation(value);
        if (violation.isPresent()) {
            // The profile locates a character by its index in the value, so the value stays in its sentence; the
            // written spelling leads it wherever the form changed the text.
            String why = violation.get().message();
            throw new AtomParseException(value.equals(text) ? why : subject + ": " + why, EXPECTED);
        }
        this.text.validate(value, subject);
        return value;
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
