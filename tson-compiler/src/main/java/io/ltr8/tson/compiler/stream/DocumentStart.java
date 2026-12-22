package io.ltr8.tson.compiler.stream;

import io.ltr8.tson.compiler.Position;

import java.util.List;
import java.util.Optional;

/**
 * Opens the event stream: the document's header directives ([TSON-DATA] §2.2) -- its {@code !!id} and its {@code
 * !!import}s in header order -- the arguments as written, uninterpreted, each with its argument's position, so the
 * reader that judges one as a schema reference ([TSON-DATA] §2.2.1) reports it there. Always the first event.
 *
 * <p><b>The header does not classify a document.</b> A schema document is one whose root is tagged {@code !schema}
 * (§2.2), which the events after this one say; {@code TsonDataStream.rootTag()} looks for it without consuming
 * anything. This event judges nothing either way: {@code TsonDataParser} is a Class 1 processor and refuses a schema
 * document, {@code TsonSchemaParser} requires one, and both sit on this stream.
 */
public record DocumentStart(Optional<String> id, List<String> imports, Position position,
        Optional<Position> idPosition, List<Position> importPositions) implements TsonEvent {

    /**
     * The root tag that makes a document a schema ([TSON-DATA] §2.2): the kernel root's {@code schema}, an alias of
     * {@code meta.schema}, resolved against the pre-loaded kernel as every root tag is, whatever the document imports.
     * The tag says what the document is before any import is read, so classification matches this spelling rather
     * than looking the name up; the lookup it stands for has one answer, the kernel being pre-loaded.
     */
    public static final String SCHEMA_TAG = "schema";

    /** Whether {@code rootTag}, a root's tag or its absence, makes the document a schema document. */
    public static boolean isSchemaTag(Optional<String> rootTag) {
        return rootTag.isPresent() && SCHEMA_TAG.equals(rootTag.get());
    }

    public DocumentStart {
        imports = List.copyOf(imports);
        importPositions = List.copyOf(importPositions);
        if (id.isPresent() != idPosition.isPresent() || imports.size() != importPositions.size()) {
            throw new IllegalArgumentException("every directive argument has one position");
        }
    }
}
