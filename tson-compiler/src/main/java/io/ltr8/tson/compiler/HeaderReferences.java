package io.ltr8.tson.compiler;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.DiagnosticsReceiver;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.compiler.stream.DocumentStart;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * A data document's header read as schema references ([TSON-DATA] §2.2.1) on every read, schemaless included: its
 * {@code !!id} and each {@code !!import} judged alike, each refusal reported at its own argument. A schema document's
 * header is not judged here: its resolver reads it, beside the rest of the schema's problems.
 */
final class HeaderReferences {

    /**
     * The references most recently read, by their text. Reading one is a function of its text alone, and a reader's
     * documents mostly name the same few schemas, so a read finding its text here skips the parse; a slot is
     * overwritten, never grown, so nothing is retained per read.
     */
    private static final AtomicReferenceArray<Recent> RECENT = new AtomicReferenceArray<>(8);

    private record Recent(String text, SchemaReference reference) {
    }

    private HeaderReferences() {
    }

    /**
     * The header's imports as references, in header order, or {@code null} when any reference in the header was
     * refused, each refusal reported to {@code receiver}.
     *
     * @throws LimitExceededException a reference longer than this processor reads ([TSON-DATA] §9.1), at its argument
     */
    static List<SchemaReference> judged(DocumentStart start, DiagnosticsReceiver receiver) {
        boolean refused = start.id().isPresent()
                && judge(start.id().get(), start.idPosition().orElseThrow(), receiver) == null;
        List<String> imports = start.imports();
        if (imports.isEmpty()) {
            return refused ? null : List.of();
        }
        SchemaReference[] references = new SchemaReference[imports.size()];
        for (int i = 0; i < references.length; i++) {
            references[i] = judge(imports.get(i), start.importPositions().get(i), receiver);
            refused |= references[i] == null;
        }
        return refused ? null : Arrays.asList(references);
    }

    private static SchemaReference judge(String text, Position position, DiagnosticsReceiver receiver) {
        int slot = text.hashCode() & (RECENT.length() - 1);
        Recent recent = RECENT.get(slot);
        if (recent != null && recent.text().equals(text)) {
            return recent.reference();
        }
        try {
            SchemaReference reference = SchemaReference.parse(text);
            RECENT.set(slot, new Recent(text, reference));
            return reference;
        } catch (LimitExceededException e) {
            throw e.at(position);
        } catch (SchemaValidationException e) {
            receiver.report(new Diagnostic(Optional.of(""), Optional.empty(), "", Diagnostic.Code.SCHEMA_ERROR,
                    e.getMessage(), "a schema reference", text, Optional.of(position), Optional.empty()));
            return null;
        }
    }
}
