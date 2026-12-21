package io.ltr8.tson.schema.atom;

import io.ltr8.tson.schema.meta.Atom;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * One atom constructor: the class of its resolved body, the parser that body configures, the content a value of it is
 * carried as, and whether a body's untagged values hold to one discrimination class.
 */
public record AtomFamily<B extends Atom>(Class<B> body,
        Function<? super B, ? extends AtomType<?>> parser, Form form, Predicate<? super B> classStable) {

    /** The content a value of the family is carried as ([TSON-JSON] §5). */
    public enum Form {
        /** A number: the exact tier (§5.3). */
        NUMBER,
        /** A number for the finite values, a string for the rest: the approximate tier (§5.4). */
        NUMBER_OR_STRING,
        /** A string's content (§5.5, §5.6). */
        STRING
    }

    public AtomFamily {
        Objects.requireNonNull(body, "body");
        Objects.requireNonNull(parser, "parser");
        Objects.requireNonNull(form, "form");
        Objects.requireNonNull(classStable, "classStable");
    }

    /**
     * The parser that reads against {@code resolved}.
     *
     * @throws ClassCastException where {@code resolved} is not this family's body
     */
    public AtomType<?> parserFor(Atom resolved) {
        return parser.apply(body.cast(resolved));
    }

    /**
     * Whether every untagged value of {@code resolved} lands in one discrimination class in every encoding
     * ([TSON-SCHEMA] §5.4).
     *
     * @throws ClassCastException where {@code resolved} is not this family's body
     */
    public boolean classStableFor(Atom resolved) {
        return classStable.test(body.cast(resolved));
    }
}
