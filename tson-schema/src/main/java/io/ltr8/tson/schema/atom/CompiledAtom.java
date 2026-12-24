package io.ltr8.tson.schema.atom;

import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.Top;
import java.util.Objects;
import java.util.Optional;

/**
 * One atom declaration as a processor holds it: its resolved definition, the parser that reads against it, and what
 * its family states of it. Built once from the definition, by {@link CompiledAtoms}, and immutable, so one is shared by
 * every reader, writer and check that asks about the declaration.
 */
public final class CompiledAtom {

    private final Top definition;
    private final AtomType<?> parser;
    private final AtomFamily.Form form;
    private final boolean classStable;

    private CompiledAtom(Top definition, AtomType<?> parser, AtomFamily.Form form, boolean classStable) {
        this.definition = definition;
        this.parser = parser;
        this.form = form;
        this.classStable = classStable;
    }

    /** {@code definition}, an instance of {@code family}, read by the parser the family builds for it. */
    static CompiledAtom of(AtomFamily<?> family, Atom definition) {
        return new CompiledAtom(definition, family.parserFor(definition), family.form(),
                family.classStableFor(definition));
    }

    /** {@code definition}, which no family declares (an enum), read by {@code parser}. */
    static CompiledAtom of(Atom definition, AtomType<?> parser) {
        return new CompiledAtom(definition, Objects.requireNonNull(parser, "parser"), null, false);
    }

    public Top definition() {
        return definition;
    }

    public AtomType<?> parser() {
        return parser;
    }

    /** The content a value is carried as ([TSON-JSON] §5), as the family states it; empty for an enum. */
    public Optional<AtomFamily.Form> form() {
        return Optional.ofNullable(form);
    }

    /**
     * Whether every untagged value lands in one discrimination class in every encoding ([TSON-SCHEMA] §5.4), as the
     * family states it; {@code false} for an enum, whose class is its members'.
     */
    public boolean classStable() {
        return classStable;
    }
}
