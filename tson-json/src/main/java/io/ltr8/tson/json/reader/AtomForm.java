package io.ltr8.tson.json.reader;

import io.ltr8.tson.schema.atom.AtomFamily;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.json.stream.JsonEvent;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.EnumBody;
import io.ltr8.tson.schema.meta.Top;

/**
 * Which JSON value kinds an atom family admits, and how the admitted kind becomes the text its parser reads
 * -- [TSON-JSON] §5's per-family rules, reduced to the only thing the reader has to decide.
 *
 * <p><b>§5.1 is why this is so small.</b> "Where a family's rules admit a string, the string's content is
 * handed to the atom's own parser exactly as a TSON quoted token's text would be" -- so this encoding adds no
 * atom grammar of its own, and every family's acceptance set, error split and constraint checking are the
 * shared vocabulary's ({@code AtomVocabulary}). What is genuinely this encoding's is only which of JSON's kinds
 * reach the parser at all, which is what these five members say.
 *
 * <p>A number reaches the parser as its <b>literal</b>, never through a host numeric type: §3.1 requires a
 * decoder preserve a number's digits and §5.3 preserves an exact value's digits and scale, so {@code 199.90}
 * must arrive at the parser as it was written.
 */
enum AtomForm {

    /**
     * §5.2's boolean half -- the kernel's {@code boolean}, the general enum rule applied: a JSON boolean or a JSON
     * string, matched on content against {@code true}/{@code false}, and read as a host {@code Boolean}.
     */
    BOOLEAN,

    /** §5.3's exact tier: {@code integer} and its refinements, and {@code number}. The literal is the content. */
    NUMBER,

    /** §5.5, §5.6 and {@code meta.identifier}: every family whose content grammar lives above the lexer. */
    STRING,

    /**
     * §5.4's approximate families: a JSON number for the finite grid, and a JSON string for the specials
     * ({@code ".inf"}, {@code "-.inf"}, {@code ".nan"}) and the hex-float production, which JSON's number
     * grammar cannot spell. An instance admitting the specials has no discrimination class ([TSON-SCHEMA] §5.4,
     * §8.3).
     */
    NUMBER_OR_STRING,

    /**
     * §5.2's general rule: an enum member's JSON form is the form of its <em>lexical class</em>, so an
     * identifier member arrives as a string and a boolean member as a JSON boolean. A number never does --
     * a sparse numeric value set is a member-constrained numeric atom, not an enum.
     */
    ENUM;

    /**
     * §5's table, read off the <em>resolved body</em> rather than off a name -- so a schema's own refinement
     * of a family ({@code price => !decimal ^ { min: 0 }}) takes its parent's form without being listed
     * anywhere, and a family added to {@code atoms} takes the form its {@link AtomFamily} states. An atom no
     * family declares ({@code void}) is a string.
     */
    static AtomForm of(AtomVocabulary atoms, Top body) {
        return switch (body) {
            case EnumBody ignored -> ENUM;
            case Atom atom -> atoms.familyOf(atom).map(family -> switch (family.form()) {
                case NUMBER -> NUMBER;
                case NUMBER_OR_STRING -> NUMBER_OR_STRING;
                case STRING -> STRING;
            }).orElse(STRING);
            default -> throw new IllegalStateException(
                    "an atom form was asked of a non-atom body: " + body.getClass().getSimpleName());
        };
    }

    /**
     * {@link #of(AtomVocabulary, Top)} for a body read by {@code parser}: an enum whose members stand for a {@code
     * Boolean}, as {@code boolean}'s do ({@code AtomParsers.forEntry}), is written as a JSON boolean.
     */
    static AtomForm of(AtomVocabulary atoms, Top body, AtomType<?> parser) {
        return body instanceof EnumBody && parser.boundTo(Boolean.class).isPresent() ? BOOLEAN : of(atoms, body);
    }

    /**
     * The text {@code event} carries for this form's parser, or null when the kind is one this form does not
     * admit -- §5's <em>value of the wrong form</em>, which the caller reports.
     *
     * <p>JSON null is never admitted here and returns null for every form: §5 spends it as the void
     * sentinel under §7's rules before any family rule applies, and the one position whose contract admits
     * it has a reader of its own ({@link VoidReader}).
     */
    String contentOf(JsonEvent event) {
        return switch (event) {
            case JsonEvent.BooleanValue bool when this == BOOLEAN || this == ENUM -> String.valueOf(bool.value());
            case JsonEvent.NumberValue number when this == NUMBER || this == NUMBER_OR_STRING -> number.literal();
            case JsonEvent.StringValue string
                    when this == STRING || this == NUMBER_OR_STRING || this == ENUM || this == BOOLEAN ->
                    string.value();
            default -> null;
        };
    }

    /** What this form admits, for a diagnostic's {@code expected}. */
    String describe() {
        return switch (this) {
            case BOOLEAN -> "a JSON boolean, or a string spelling true or false";
            case NUMBER -> "a JSON number";
            case STRING -> "a JSON string";
            case NUMBER_OR_STRING -> "a JSON number, or a string for .inf/-.inf/.nan";
            case ENUM -> "a JSON string or boolean naming a member";
        };
    }
}
