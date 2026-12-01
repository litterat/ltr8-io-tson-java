package io.ltr8.tson.compiler.ast.schema;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A schema document (Part 2 §2.1, §12.1): a header -- optional {@code !!id}, then any number of {@code !!import}s in
 * declaration order -- followed by the {@link SchemaMap} body, the root tagged {@code !schema}. Every directive value
 * is a URL string, preserved uninterpreted here (§2.2): resolving them against the schema library (§10) is a
 * semantic-layer concern this grammar-only stage doesn't implement.
 *
 * <p>{@code contentHash} is the document's content hash ([TSON-DATA] §2.2.1) as its parser read the source text,
 * empty where the document cannot be content-addressed (no line terminator after its first line). Taken from the
 * text here, so every schema read from a document carries it on to the schema it links to, and a pinned reference
 * is checked against that.
 */
public record SchemaDocument(Optional<String> id, List<String> imports, SchemaMap body,
                             Optional<String> contentHash) {

    public SchemaDocument {
        imports = List.copyOf(imports);
        Objects.requireNonNull(contentHash, "contentHash");
    }
}
