package io.ltr8.tson.atom;

import io.ltr8.tson.schema.meta.Atom;
import java.util.Objects;
import java.util.function.Function;

/** One atom constructor: the class of its resolved body, and the parser that body configures. */
public record AtomFamily<B extends Atom>(Class<B> body, Function<? super B, ? extends AtomType<?>> parser) {

    public AtomFamily {
        Objects.requireNonNull(body, "body");
        Objects.requireNonNull(parser, "parser");
    }

    /**
     * The parser that reads against {@code resolved}.
     *
     * @throws ClassCastException where {@code resolved} is not this family's body
     */
    public AtomType<?> parserFor(Atom resolved) {
        return parser.apply(body.cast(resolved));
    }
}
