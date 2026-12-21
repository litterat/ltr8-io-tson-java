package io.ltr8.tson.compiler.reader;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.compiler.SchemaLocation;
import io.ltr8.tson.compiler.TsonReadContext;
import io.ltr8.tson.compiler.TsonTypeReader;
import io.ltr8.tson.compiler.stream.VoidEvent;
import io.ltr8.tson.compiler.stream.EventSkip;
import io.ltr8.tson.compiler.stream.TsonEvent;

/**
 * Parses a {@code void_type} instance -- the kernel's {@code void} and core's sibling -- per its own
 * kernel doc, "parsing contract admits only the void sentinel {@code _}. The host value is
 * absent." That contract can't be expressed as an {@code io.ltr8.tson.schema.atom.AtomType<T>} at
 * all ({@code AtomType.read} only ever sees a token's text, and {@code _} has none), so this
 * reads the {@link DataValue} directly rather than going through {@link AtomTypeReader}.
 *
 * <p>Reads to plain Java {@code null} -- "the host value is absent" has no more specific natural
 * representation.
 *
 * <p><b>{@code _} is the only spelling accepted</b>, the unquoted token {@code null} included: absence has
 * one spelling in the notation, so there is no second one for this contract to admit. The token {@code null}
 * is ordinary text here as it is at every other position, and fails this reader the way {@code frobnicate}
 * does. A JSON document's {@code null} reaches absence through a JSON reader, which maps it in the model,
 * where the position's own state decides whether absence is admitted at all.
 */
final class VoidReader implements TsonTypeReader<Object> {

    private final SchemaLocation schemaLocation;

    VoidReader(SchemaLocation schemaLocation) {
        this.schemaLocation = schemaLocation;
    }

    @Override
    public Object read(TsonReadContext ctx) {
        ctx = ctx.underDeclaration(schemaLocation);
        EventSkip.annotationsAndTypeRef(ctx);
        TsonEvent e = ctx.peek();
        if (!(e instanceof VoidEvent)) {
            ctx.report(Diagnostic.Code.TYPE_MISMATCH,
                    "expected the void sentinel '_' for void, found " + TypeTagCheck.describe(e),
                    "the void sentinel '_'", TypeTagCheck.describe(e));
            EventSkip.coreValue(ctx);
            return null;
        }
        ctx.next();
        return null;
    }
}
