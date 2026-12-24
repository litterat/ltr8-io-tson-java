package io.ltr8.tson.schema.atom;

import io.ltr8.tson.schema.TsonKernel;
import io.ltr8.tson.schema.atom.parser.TypeRefParser;
import io.ltr8.tson.schema.atom.parser.ValueRefParser;
import io.ltr8.tson.schema.meta.RefBody;
import io.ltr8.tson.schema.meta.Top;
import java.util.List;
import java.util.Optional;

/**
 * The parsers read without a schema's {@link CompiledAtoms}: a kernel constant's, and a reference's as a schema
 * document's own value reads it.
 */
public final class AtomParsers {

    private static final AtomVocabulary KERNEL = AtomVocabulary.of(List.of(TsonKernel.LIBRARY.atoms()));

    private AtomParsers() {
    }

    /**
     * {@link CompiledAtoms#forType(Top)}'s parser in {@link TsonKernel#LIBRARY}'s atoms alone, for a kernel constant,
     * built on each call.
     */
    public static Optional<AtomType<?>> forType(Top body) {
        return new CompiledAtoms(KERNEL).forType(body).map(CompiledAtom::parser);
    }

    /**
     * How a value read at a position typed by {@code body} reads in a schema document's value -- a constructor's or
     * a value entry's payload -- where that differs from a data document's ({@link CompiledAtoms#forRead}): a
     * reference that names types reads the type-name grammar alone ({@link TypeRefParser#namesOnly}), and one that
     * names values its qualified name alone ({@link ValueRefParser#namesOnly}). A name there resolves in the schema
     * being resolved, which the closure the reference was linked over does not hold, so the read records it and the
     * schema's link judges it ([TSON-SCHEMA] §4.2, §5.12).
     * Empty for every other body, which reads alike in both.
     */
    public static Optional<AtomType<?>> inSchemaDocument(Top body) {
        return switch (body) {
            case RefBody reference -> Optional.of(reference.namesTypes() ? TypeRefParser.namesOnly(reference)
                    : ValueRefParser.namesOnly(reference));
            default -> Optional.empty();
        };
    }
}
