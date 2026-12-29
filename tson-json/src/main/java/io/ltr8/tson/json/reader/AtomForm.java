package io.ltr8.tson.json.reader;

import io.ltr8.tson.json.stream.JsonEvent;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomLibrary;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.atom.constructor.EnumTypeConstructor;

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
     * §5.2's boolean half -- the kernel's {@code boolean}, the general enum rule applied: any scalar, matched on
     * content against {@code true}/{@code false}, and read as a host {@code Boolean}.
     */
    BOOLEAN(AtomCarriage.ANY),

    /** §5.3's exact tier: {@code integer} and its refinements, and {@code number}. The literal is the content. */
    NUMBER(AtomCarriage.NUMBER),

    /** §5.5, §5.6 and {@code meta.identifier}: every family whose content grammar lives above the lexer. */
    STRING(AtomCarriage.STRING),

    /**
     * §5.4's approximate families: a JSON number for the finite grid, and a JSON string for the specials
     * ({@code ".inf"}, {@code "-.inf"}, {@code ".nan"}) and the hex-float production, which JSON's number
     * grammar cannot spell; so no instance has a discrimination class, whatever its facets (§8.3).
     */
    NUMBER_OR_STRING(AtomCarriage.NUMBER_OR_STRING),

    /**
     * §5.2's general rule: an enum position matches on content, never on kind -- a string's content, a boolean's
     * literal, a number's lexeme -- against the members.
     */
    ENUM(AtomCarriage.ANY);

    /** The atom's own carriage, which decides whether a JSON string or a JSON number reaches it. */
    private final AtomCarriage carried;

    AtomForm(AtomCarriage carried) {
        this.carried = carried;
    }

    /**
     * §5's table, read off the position's atom rather than off a name -- so a schema's own refinement of a family
     * ({@code price => !decimal ^ { min: 0 }}) takes its parent's form without being listed anywhere, and a family
     * added to the vocabulary takes the form its atom states. An enum's atom carries any scalar (§5.2), and {@code
     * [true false]}'s, which reads a host {@code Boolean}, is written as a JSON boolean.
     */
    static AtomForm of(RuntimeAtom<?, ?> atom) {
        return switch (atom.carriage()) {
            case NUMBER -> NUMBER;
            case NUMBER_OR_STRING -> NUMBER_OR_STRING;
            case STRING -> STRING;
            case ANY -> atom instanceof EnumTypeConstructor.BooleanAtom ? BOOLEAN : ENUM;
        };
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
            // A boolean is no content kind a library reads a host class from: only an enum's members are matched on it.
            case JsonEvent.BooleanValue bool when carried == AtomCarriage.ANY -> String.valueOf(bool.value());
            case JsonEvent.NumberValue number when carried.admits(AtomLibrary.Content.NUMBER) -> number.literal();
            case JsonEvent.StringValue string when carried.admits(AtomLibrary.Content.STRING) -> string.value();
            default -> null;
        };
    }

    /** What this form admits, for a diagnostic's {@code expected}. */
    String describe() {
        return switch (this) {
            case BOOLEAN -> "a JSON boolean, or a string or number spelling true or false";
            case NUMBER -> "a JSON number";
            case STRING -> "a JSON string";
            case NUMBER_OR_STRING -> "a JSON number, or a string for .inf/-.inf/.nan";
            case ENUM -> "a JSON string, number or boolean naming a member";
        };
    }
}
