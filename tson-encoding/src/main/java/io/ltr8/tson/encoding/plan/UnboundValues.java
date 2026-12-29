package io.ltr8.tson.encoding.plan;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.DiagnosticsReceiver;
import io.ltr8.tson.base.MissingBindingException;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.Entry;
import io.ltr8.tson.schema.meta.ValueEntry;
import io.ltr8.tson.tree.TsonValue;

import java.util.Map;
import java.util.Optional;

/**
 * A schema obtained to bind holds no value entry no class binds ([TSON-SCHEMA] §4.1), in every encoding. The
 * resolution core holds such an entry as a tree, so the schema loads and validates without host classes; a consumer
 * binding under it expects every value of its closure as the class its bind context names, and a tree in its place
 * is the consumer's wiring, a {@code BIND_MISMATCH} at the entry. A tree compile refuses nothing, so only a bind
 * compile asks.
 */
public final class UnboundValues {

    private UnboundValues() {
    }

    /**
     * Reports each value entry of {@code linked}'s closure that is held as a tree through {@code receiver}, or throws
     * the first where it is {@code null}; true where one was reported.
     *
     * @throws MissingBindingException for the first such entry, where {@code receiver} is {@code null}
     */
    public static boolean refuse(TsonSchema linked, DiagnosticsReceiver receiver) {
        boolean refused = false;
        for (Map.Entry<String, Entry> entry : linked.entries().entrySet()) {
            if (!(entry.getValue().value() instanceof ValueEntry value) || !(value.value() instanceof TsonValue)) {
                continue;
            }
            String name = entry.getKey();
            MissingBindingException unbound = new MissingBindingException("'" + name + "' is a value of the type '"
                    + value.type() + "', and the bind context binds no class for it -- the schema loads and validates "
                    + "with the value held as a tree, and is bound only where every value of its closure has a class "
                    + "to bind to: bind '" + value.type() + "' (and the types its fields name) to a class");
            if (receiver == null) {
                throw unbound;
            }
            receiver.report(new Diagnostic(Optional.empty(), Optional.of("/" + name), linked.originOf(name),
                    Diagnostic.Code.BIND_MISMATCH, unbound.getMessage(), "", "", Optional.empty(),
                    entry.getValue().position()));
            refused = true;
        }
        return refused;
    }
}
